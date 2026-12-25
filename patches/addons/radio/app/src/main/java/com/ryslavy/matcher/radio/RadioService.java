package com.ryslavy.matcher.radio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Background internet radio playback service integrating directly with Android's system
 * {@link MediaSession} so Matcher's Home vinyl pill, Media Mini-Player, 4K Aerial Screensaver
 * Now Playing card, Sleep Timer, and Headphones add-on all stay live-synced.
 */
public final class RadioService extends Service {

    static final int STATE_IDLE = 0;
    static final int STATE_BUFFERING = 1;
    static final int STATE_PLAYING = 2;
    static final int STATE_PAUSED = 3;
    static final int STATE_ERROR = 4;
    static final int STATE_RECONNECTING = 5;

    private static final String ACTION_PLAY = "com.ryslavy.matcher.radio.PLAY";
    private static final String ACTION_TOGGLE = "com.ryslavy.matcher.radio.TOGGLE";
    private static final String ACTION_STOP = "com.ryslavy.matcher.radio.STOP";
    private static final String ACTION_NEXT = "com.ryslavy.matcher.radio.NEXT";
    private static final String ACTION_PREV = "com.ryslavy.matcher.radio.PREV";
    private static final String EXTRA_ID = "station_id";
    private static final String EXTRA_NAME = "station_name";
    private static final String EXTRA_URL = "station_url";

    private static final String CHANNEL_ID = "matcher_radio_playback";
    private static final int NOTIF_ID = 4721;
    private static final int MAX_RETRIES = 3;

    static final class Snapshot {
        final int state;
        final String stationId;
        final String stationName;
        final String stationUrl;
        final String trackTitle;
        final String trackArtist;

        Snapshot(int state, String stationId, String stationName, String stationUrl,
                 String trackTitle, String trackArtist) {
            this.state = state;
            this.stationId = stationId == null ? "" : stationId;
            this.stationName = stationName == null ? "" : stationName;
            this.stationUrl = stationUrl == null ? "" : stationUrl;
            this.trackTitle = trackTitle == null ? "" : trackTitle;
            this.trackArtist = trackArtist == null ? "" : trackArtist;
        }

        boolean isActive() {
            return state == STATE_BUFFERING || state == STATE_PLAYING || state == STATE_RECONNECTING;
        }
    }

    interface StateListener {
        void onStateChanged(Snapshot snapshot);
    }

    private static final CopyOnWriteArrayList<StateListener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Snapshot currentSnapshot = new Snapshot(STATE_IDLE, "", "", "", "", "");

    static Snapshot snapshot() {
        return currentSnapshot;
    }

    static void addListener(StateListener listener) {
        if (listener != null) {
            LISTENERS.addIfAbsent(listener);
            listener.onStateChanged(currentSnapshot);
        }
    }

    static void removeListener(StateListener listener) {
        LISTENERS.remove(listener);
    }

    static void playStation(Context ctx, RadioStore.Station station) {
        if (ctx == null || station == null) return;
        playRaw(ctx, station.id, station.name, station.url);
    }

    static void playRaw(Context ctx, String id, String name, String url) {
        if (ctx == null || !RadioStore.isAllowedStreamUrl(url)) return;
        Intent i = new Intent(ctx, RadioService.class)
                .setAction(ACTION_PLAY)
                .putExtra(EXTRA_ID, id == null ? "" : id)
                .putExtra(EXTRA_NAME, name == null ? "" : name)
                .putExtra(EXTRA_URL, url.trim());
        startCompat(ctx, i);
    }

    static void togglePlayPause(Context ctx) {
        if (ctx == null) return;
        startCompat(ctx, new Intent(ctx, RadioService.class).setAction(ACTION_TOGGLE));
    }

    static void skipNext(Context ctx) {
        if (ctx == null) return;
        startCompat(ctx, new Intent(ctx, RadioService.class).setAction(ACTION_NEXT));
    }

    static void skipPrevious(Context ctx) {
        if (ctx == null) return;
        startCompat(ctx, new Intent(ctx, RadioService.class).setAction(ACTION_PREV));
    }

    static void stopPlayback(Context ctx) {
        if (ctx == null) return;
        try {
            ctx.startService(new Intent(ctx, RadioService.class).setAction(ACTION_STOP));
        } catch (RuntimeException ignored) {
        }
    }

    private static final String EXTRA_STARTED_AS_FGS = "started_as_fgs";

    private static void startCompat(Context ctx, Intent intent) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                intent.putExtra(EXTRA_STARTED_AS_FGS, true);
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "radio-io");
        t.setDaemon(true);
        return t;
    });
    private final AtomicInteger playGen = new AtomicInteger();

    private RadioStore store;
    private MediaSession mediaSession;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;
    private MediaPlayer mediaPlayer;
    private IcyStreamProxy icyProxy;
    private Bitmap sessionArtwork;

    private String curId = "";
    private String curName = "";
    private String curUrl = "";
    private String curTrackTitle = "";
    private String curTrackArtist = "";
    private int retryCount;
    private boolean foregroundStarted;
    private boolean pausedForTransientFocus;

    private final Runnable retryTask = () -> {
        if (!curUrl.isEmpty()) {
            startStreamInternal(curId, curName, curUrl, true);
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            pausedForTransientFocus = false;
            pauseInternal();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (currentSnapshot.isActive() && !curUrl.isEmpty()) {
                pausedForTransientFocus = true;
                main.removeCallbacks(retryTask);
                playGen.incrementAndGet();
                releasePlayerAndProxy();
                releaseLocks();
                publishState(STATE_PAUSED);
                demoteForeground(false);
            }
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (mediaPlayer != null) {
                try { mediaPlayer.setVolume(0.25f, 0.25f); } catch (RuntimeException ignored) { }
            }
        } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (pausedForTransientFocus && !curUrl.isEmpty()) {
                pausedForTransientFocus = false;
                retryCount = 0;
                startStreamInternal(curId, curName, curUrl, false);
            } else if (mediaPlayer != null) {
                try { mediaPlayer.setVolume(1f, 1f); } catch (RuntimeException ignored) { }
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        store = new RadioStore(this);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        ensureNotificationChannel();
        sessionArtwork = renderSessionArtwork();
        setupMediaSession();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getBooleanExtra(EXTRA_STARTED_AS_FGS, false) && !foregroundStarted) {
            // Android 8-14 requires startForeground() for every startForegroundService() invocation even if
            // the requested action pauses, fails validation, or finds an empty station list.
            String title = !curName.isEmpty() ? curName : getString(R.string.app_name);
            promoteToForeground(title, getString(R.string.radio_status_buffering));
        }
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_PLAY.equals(action)) {
            pausedForTransientFocus = false;
            String id = intent.getStringExtra(EXTRA_ID);
            String name = intent.getStringExtra(EXTRA_NAME);
            String url = intent.getStringExtra(EXTRA_URL);
            if (RadioStore.isAllowedStreamUrl(url)) {
                retryCount = 0;
                if (id != null && !id.isEmpty()) store.setLastStationId(id);
                startStreamInternal(id == null ? "" : id, name == null ? "" : name, url, false);
            } else {
                stopAndRelease(true);
            }
        } else if (ACTION_TOGGLE.equals(action)) {
            pausedForTransientFocus = false;
            if (currentSnapshot.isActive()) {
                pauseInternal();
            } else if (!curUrl.isEmpty()) {
                retryCount = 0;
                startStreamInternal(curId, curName, curUrl, false);
            } else {
                playFirstOrLastSaved();
                if (!currentSnapshot.isActive()) {
                    demoteForeground(true);
                    stopSelf();
                }
            }
        } else if (ACTION_NEXT.equals(action)) {
            pausedForTransientFocus = false;
            skipBy(+1);
            if (!currentSnapshot.isActive()) {
                demoteForeground(true);
                stopSelf();
            }
        } else if (ACTION_PREV.equals(action)) {
            pausedForTransientFocus = false;
            skipBy(-1);
            if (!currentSnapshot.isActive()) {
                demoteForeground(true);
                stopSelf();
            }
        } else if (ACTION_STOP.equals(action)) {
            pausedForTransientFocus = false;
            stopAndRelease(true);
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        stopAndRelease(false);
        if (mediaSession != null) {
            try {
                mediaSession.setMetadata(null);
                mediaSession.setActive(false);
                mediaSession.release();
            } catch (RuntimeException ignored) {
            }
            mediaSession = null;
        }
        sessionArtwork = null;
        io.shutdownNow();
        super.onDestroy();
    }

    private void setupMediaSession() {
        mediaSession = new MediaSession(this, "MatcherRadio");
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                if (!curUrl.isEmpty()) {
                    retryCount = 0;
                    startStreamInternal(curId, curName, curUrl, false);
                } else {
                    playFirstOrLastSaved();
                }
            }

            @Override
            public void onPause() {
                pauseInternal();
            }

            @Override
            public void onStop() {
                stopAndRelease(true);
            }

            @Override
            public void onSkipToNext() {
                skipBy(+1);
            }

            @Override
            public void onSkipToPrevious() {
                skipBy(-1);
            }
        });
    }

    private void playFirstOrLastSaved() {
        List<RadioStore.Station> list = store.loadOrdered();
        if (list.isEmpty()) {
            stopAndRelease(true);
            return;
        }
        String lastId = store.lastStationId();
        RadioStore.Station pick = list.get(0);
        for (RadioStore.Station s : list) {
            if (s.id.equals(lastId)) {
                pick = s;
                break;
            }
        }
        retryCount = 0;
        store.setLastStationId(pick.id);
        startStreamInternal(pick.id, pick.name, pick.url, false);
    }

    private void skipBy(int delta) {
        List<RadioStore.Station> list = store.loadOrdered();
        if (list.isEmpty()) return;
        int idx = 0;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(curId)) {
                idx = i;
                break;
            }
        }
        int nextIdx = (idx + delta + list.size()) % list.size();
        RadioStore.Station next = list.get(nextIdx);
        retryCount = 0;
        store.setLastStationId(next.id);
        startStreamInternal(next.id, next.name, next.url, false);
    }

    private void startStreamInternal(String id, String name, String url, boolean reconnecting) {
        main.removeCallbacks(retryTask);
        final int gen = playGen.incrementAndGet();
        releasePlayerAndProxy();

        curId = id;
        curName = (name == null || name.isEmpty()) ? RadioStore.deriveNameFromUrl(url) : name;
        curUrl = url;
        if (!reconnecting) {
            curTrackTitle = "";
            curTrackArtist = "";
        }

        promoteToForeground(curName, getString(reconnecting ? R.string.radio_status_reconnecting : R.string.radio_status_buffering));
        publishState(reconnecting ? STATE_RECONNECTING : STATE_BUFFERING);
        requestAudioFocus();
        acquireLocks();

        io.execute(() -> {
            if (gen != playGen.get()) return;
            StreamResolver.ResolvedStream resolved = StreamResolver.resolve(url);
            if (gen != playGen.get()) return;
            if (resolved.url.isEmpty()) {
                main.post(() -> handlePlaybackFailure(gen));
                return;
            }

            String dataSource = resolved.url;
            IcyStreamProxy proxy = null;
            if (!resolved.hls) {
                try {
                    proxy = new IcyStreamProxy(resolved.url, (artist, title, rawTitle) -> main.post(() -> {
                        if (gen != playGen.get()) return;
                        curTrackArtist = artist == null ? "" : artist;
                        curTrackTitle = (title != null && !title.isEmpty()) ? title : (rawTitle == null ? "" : rawTitle);
                        if (currentSnapshot.state == STATE_PLAYING) {
                            publishState(STATE_PLAYING);
                            updateNotification(curName, curTrackTitle.isEmpty() ? getString(R.string.radio_status_live) : curTrackTitle);
                        }
                    }));
                    dataSource = proxy.start();
                } catch (Exception ignored) {
                    if (proxy != null) proxy.stop();
                    proxy = null;
                    dataSource = resolved.url;
                }
            }

            final IcyStreamProxy finalProxy = proxy;
            final String finalSource = dataSource;
            main.post(() -> {
                if (gen != playGen.get()) {
                    if (finalProxy != null) finalProxy.stop();
                    return;
                }
                icyProxy = finalProxy;
                beginMediaPlayer(gen, finalSource);
            });
        });
    }

    private void beginMediaPlayer(int gen, String dataSource) {
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            mp.setDataSource(dataSource);
            mp.setOnPreparedListener(player -> {
                if (gen != playGen.get() || player != mediaPlayer) return;
                retryCount = 0;
                player.setVolume(1f, 1f);
                player.start();
                publishState(STATE_PLAYING);
                updateNotification(curName, curTrackTitle.isEmpty() ? getString(R.string.radio_status_live) : curTrackTitle);
            });
            mp.setOnInfoListener((player, what, extra) -> {
                if (gen != playGen.get() || player != mediaPlayer) return false;
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                    publishState(STATE_BUFFERING);
                } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                    publishState(STATE_PLAYING);
                }
                return false;
            });
            mp.setOnErrorListener((player, what, extra) -> {
                if (gen == playGen.get()) {
                    handlePlaybackFailure(gen);
                }
                return true;
            });
            mp.setOnCompletionListener(player -> {
                if (gen == playGen.get()) {
                    handlePlaybackFailure(gen);
                }
            });
            mediaPlayer = mp;
            mp.prepareAsync();
        } catch (Exception e) {
            handlePlaybackFailure(gen);
        }
    }

    private void handlePlaybackFailure(int gen) {
        if (gen != playGen.get()) return;
        releasePlayerAndProxy();
        if (retryCount < MAX_RETRIES && !curUrl.isEmpty()) {
            retryCount++;
            publishState(STATE_RECONNECTING);
            updateNotification(curName, getString(R.string.radio_status_reconnecting));
            main.removeCallbacks(retryTask);
            main.postDelayed(retryTask, 1800L * retryCount);
        } else {
            abandonAudioFocus();
            releaseLocks();
            publishState(STATE_ERROR);
            demoteForeground(true);
        }
    }

    private void pauseInternal() {
        main.removeCallbacks(retryTask);
        playGen.incrementAndGet();
        releasePlayerAndProxy();
        abandonAudioFocus();
        releaseLocks();
        if (curUrl.isEmpty()) {
            publishState(STATE_IDLE);
            demoteForeground(true);
        } else {
            publishState(STATE_PAUSED);
            demoteForeground(false);
        }
    }

    private void stopAndRelease(boolean stopService) {
        main.removeCallbacks(retryTask);
        playGen.incrementAndGet();
        releasePlayerAndProxy();
        abandonAudioFocus();
        releaseLocks();
        curTrackTitle = "";
        curTrackArtist = "";
        publishState(STATE_IDLE);
        demoteForeground(true);
        if (stopService) {
            stopSelf();
        }
    }

    private void releasePlayerAndProxy() {
        final MediaPlayer mp = mediaPlayer;
        mediaPlayer = null;
        if (mp != null) {
            try {
                mp.setOnPreparedListener(null);
                mp.setOnErrorListener(null);
                mp.setOnCompletionListener(null);
                mp.setOnInfoListener(null);
                mp.stop();
            } catch (Exception ignored) {
            }
            try { mp.release(); } catch (Exception ignored) { }
        }
        final IcyStreamProxy p = icyProxy;
        icyProxy = null;
        if (p != null) {
            p.stop();
        }
    }

    private void publishState(int state) {
        Snapshot snap = new Snapshot(state, curId, curName, curUrl, curTrackTitle, curTrackArtist);
        currentSnapshot = snap;
        syncMediaSession(snap);
        for (StateListener l : LISTENERS) {
            try {
                l.onStateChanged(snap);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void syncMediaSession(Snapshot snap) {
        if (mediaSession == null) return;
        boolean active = snap.state != STATE_IDLE && snap.state != STATE_ERROR;
        mediaSession.setActive(active);
        if (!active) {
            PlaybackState stopped = new PlaybackState.Builder()
                    .setState(PlaybackState.STATE_STOPPED, 0L, 0f)
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PLAY_PAUSE)
                    .build();
            mediaSession.setPlaybackState(stopped);
            return;
        }

        int pbState;
        float speed = 0f;
        switch (snap.state) {
            case STATE_PLAYING:
                pbState = PlaybackState.STATE_PLAYING;
                speed = 1f;
                break;
            case STATE_BUFFERING:
            case STATE_RECONNECTING:
                pbState = PlaybackState.STATE_BUFFERING;
                break;
            case STATE_PAUSED:
                pbState = PlaybackState.STATE_PAUSED;
                break;
            default:
                pbState = PlaybackState.STATE_STOPPED;
                break;
        }
        long actions = PlaybackState.ACTION_PLAY
                | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_STOP
                | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        mediaSession.setPlaybackState(new PlaybackState.Builder()
                .setState(pbState, 0L, speed)
                .setActions(actions)
                .build());

        String title = !snap.trackTitle.isEmpty() ? snap.trackTitle : snap.stationName;
        String artist;
        if (!snap.trackTitle.isEmpty() && !snap.trackArtist.isEmpty()
                && !snap.trackArtist.equalsIgnoreCase(snap.stationName)) {
            artist = snap.trackArtist + " \u00B7 " + snap.stationName;
        } else {
            artist = snap.stationName;
        }
        MediaMetadata.Builder mb = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, snap.stationName)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 0L);
        if (sessionArtwork != null && !sessionArtwork.isRecycled()) {
            mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, sessionArtwork);
        }
        mediaSession.setMetadata(mb.build());
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, getString(R.string.radio_notif_channel), NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
        }
    }

    private Notification buildNotification(String title, String subtitle) {
        Intent open = new Intent(this, RadioActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent contentPi = PendingIntent.getActivity(this, 0, open, piFlags);

        Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        nb.setSmallIcon(R.drawable.ic_radio_notif)
                .setContentTitle(title == null || title.isEmpty() ? getString(R.string.app_name) : title)
                .setContentText(subtitle == null || subtitle.isEmpty() ? getString(R.string.radio_notif_playing) : subtitle)
                .setContentIntent(contentPi)
                .setOngoing(true);
        if (mediaSession != null) {
            nb.setStyle(new Notification.MediaStyle().setMediaSession(mediaSession.getSessionToken()));
        }
        return nb.build();
    }

    private void promoteToForeground(String title, String subtitle) {
        Notification n = buildNotification(title, subtitle);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, n);
            }
            foregroundStarted = true;
        } catch (RuntimeException ignored) {
        }
    }

    private void updateNotification(String title, String subtitle) {
        if (!foregroundStarted) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            try { nm.notify(NOTIF_ID, buildNotification(title, subtitle)); } catch (RuntimeException ignored) { }
        }
    }

    @SuppressWarnings("deprecation")
    private void demoteForeground(boolean removeNotif) {
        if (!foregroundStarted) return;
        foregroundStarted = false;
        try {
            if (Build.VERSION.SDK_INT >= 24) {
                stopForeground(removeNotif ? STOP_FOREGROUND_REMOVE : STOP_FOREGROUND_DETACH);
            } else {
                stopForeground(removeNotif);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private void requestAudioFocus() {
        if (audioManager == null) return;
        abandonAudioFocus();
        if (Build.VERSION.SDK_INT >= 26) {
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setOnAudioFocusChangeListener(focusListener)
                    .build();
            audioManager.requestAudioFocus(focusRequest);
        }
    }

    private void abandonAudioFocus() {
        if (audioManager == null) return;
        if (Build.VERSION.SDK_INT >= 26 && focusRequest != null) {
            try { audioManager.abandonAudioFocusRequest(focusRequest); } catch (RuntimeException ignored) { }
            focusRequest = null;
        }
    }

    @SuppressWarnings("deprecation")
    private void acquireLocks() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MatcherRadio:Playback");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) wakeLock.acquire(6 * 3_600_000L);
        } catch (RuntimeException ignored) {
        }
        try {
            if (wifiLock == null) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wm != null) {
                    wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "MatcherRadio:Wifi");
                    wifiLock.setReferenceCounted(false);
                }
            }
            if (wifiLock != null && !wifiLock.isHeld()) wifiLock.acquire();
        } catch (RuntimeException ignored) {
        }
    }

    private void releaseLocks() {
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (RuntimeException ignored) { }
        try { if (wifiLock != null && wifiLock.isHeld()) wifiLock.release(); } catch (RuntimeException ignored) { }
    }

    private Bitmap renderSessionArtwork() {
        try {
            Drawable d = getDrawable(R.drawable.icon);
            if (d == null) return null;
            Bitmap bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            d.setBounds(0, 0, 256, 256);
            d.draw(c);
            return bmp;
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }
}
