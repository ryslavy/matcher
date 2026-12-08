package com.ryslavy.matcher.radio;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Liquid Glass 2.0 internet radio add-on for Matcher Android TV.
 * Starts clean with zero preloaded stations; users add their own streams via phone QR editor
 * (with CSV/M3U/PLS/ASX playlist import/export), manual URL entry, or optional
 * open-source Radio Browser search. Plays in the background with live ICY metadata and full
 * system MediaSession integration (Home vinyl pill, Media Mini-Player, 4K Aerial Screensaver).
 */
public final class RadioActivity extends Activity {

    private static final int ACCENT_ROSE = 0xFFF43F5E;
    private static final int ACCENT_SKY = 0xFF38BDF8;
    private static final int ACCENT_GREEN = 0xFF4ADE80;
    private static final int ACCENT_AMBER = 0xFFFBBF24;
    private static final int ACCENT_RED = 0xFFF87171;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService searchExec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "radio-search");
        t.setDaemon(true);
        return t;
    });

    private GlassKit.Modal modal;
    private RadioStore store;
    private Dialog activeDialog;
    private RadioQrServer qrServer;
    private boolean resumed;

    // Header & status views
    private TextView subtitleView;
    private TextView btnAdd;
    private TextView btnQr;
    private TextView btnSearch;

    // Now Playing bar
    private LinearLayout nowPlayingCard;
    private EqualizerIndicatorView eqView;
    private TextView npStation;
    private TextView npTrack;
    private TextView npBadge;
    private ImageView npBtnPlayPause;

    // Station list / empty state
    private ScrollView listScroll;
    private LinearLayout listContainer;
    private TextView footerHint;
    private final java.util.List<StationRowHolder> rowHolders = new java.util.ArrayList<>();
    private int searchSeq;

    private static final class StationRowHolder {
        final RadioStore.Station station;
        final LinearLayout row;
        final EqualizerIndicatorView miniEq;
        final ImageView leadIcon;
        final TextView subTv;
        final TextView statePill;
        boolean currentActive;

        StationRowHolder(RadioStore.Station station, LinearLayout row,
                         EqualizerIndicatorView miniEq, ImageView leadIcon,
                         TextView subTv, TextView statePill) {
            this.station = station;
            this.row = row;
            this.miniEq = miniEq;
            this.leadIcon = leadIcon;
            this.subTv = subTv;
            this.statePill = statePill;
        }
    }

    private final RadioService.StateListener serviceListener = snap -> main.post(() -> {
        if (!isFinishing() && !isDestroyed()) {
            bindNowPlaying(snap);
            if (!rowHolders.isEmpty()) {
                updateStationRowStatesInPlace(snap);
            } else {
                ensurePanelFocus();
            }
        }
    });

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        modal = GlassKit.installModal(this, 860, 520, false, 0x381828);
        store = new RadioStore(this);
        buildUi();
        bindNowPlaying(RadioService.snapshot());
        rebuildStationList(true);
        modal.reveal();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (modal != null) modal.onNewIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (modal != null) modal.onResume();
        resumed = true;
        RadioService.addListener(serviceListener);
        if (listContainer.getChildCount() == 0) {
            rebuildStationList(true);
        } else {
            ensurePanelFocus();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        RadioService.removeListener(serviceListener);
        stopQrServer();
        dismissActiveDialog();
        if (modal != null) modal.onPause();
    }

    @Override
    protected void onDestroy() {
        stopQrServer();
        dismissActiveDialog();
        RadioService.removeListener(serviceListener);
        searchExec.shutdownNow();
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int kc = event.getKeyCode();
            if (kc == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || kc == KeyEvent.KEYCODE_MEDIA_PLAY
                    || kc == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                RadioService.togglePlayPause(this);
                return true;
            }
            if (kc == KeyEvent.KEYCODE_MEDIA_NEXT || kc == KeyEvent.KEYCODE_CHANNEL_UP) {
                RadioService.skipNext(this);
                return true;
            }
            if (kc == KeyEvent.KEYCODE_MEDIA_PREVIOUS || kc == KeyEvent.KEYCODE_CHANNEL_DOWN) {
                RadioService.skipPrevious(this);
                return true;
            }
            if (kc == KeyEvent.KEYCODE_MEDIA_STOP) {
                RadioService.stopPlayback(this);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void buildUi() {
        float d = modal.density;
        LinearLayout panel = modal.panel;
        panel.setPadding(dp(12), dp(18), dp(12), dp(16));

        // ---- Header Row ----
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClipChildren(false);
        header.setClipToPadding(false);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView title = GlassKit.makeTitle(this, getString(R.string.radio_title));
        titleCol.addView(title);
        subtitleView = GlassKit.makeSubtitle(this, getString(R.string.radio_subtitle));
        titleCol.addView(subtitleView);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));

        btnQr = GlassKit.makePillButton(this, getString(R.string.radio_btn_qr), ACCENT_ROSE);
        btnQr.setOnClickListener(v -> {
            GlassKit.pulseClick(v, 1.05f);
            showQrManagerDialog();
        });
        LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(-2, dp(38));
        qrLp.setMarginEnd(dp(8));
        header.addView(btnQr, qrLp);

        btnSearch = GlassKit.makePillButton(this, getString(R.string.radio_btn_search), ACCENT_SKY);
        btnSearch.setOnClickListener(v -> {
            GlassKit.pulseClick(v, 1.05f);
            showSearchDialog();
        });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-2, dp(38));
        sLp.setMarginEnd(dp(8));
        header.addView(btnSearch, sLp);

        btnAdd = GlassKit.makePillButton(this, getString(R.string.radio_btn_add), 0);
        btnAdd.setOnClickListener(v -> {
            GlassKit.pulseClick(v, 1.05f);
            showAddOrEditDialog(null);
        });
        header.addView(btnAdd, new LinearLayout.LayoutParams(-2, dp(38)));
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(-1, -2);
        headLp.leftMargin = dp(12);
        headLp.rightMargin = dp(12);
        panel.addView(header, headLp);

        // ---- Now Playing Bar (auto-shown while active or paused) ----
        nowPlayingCard = new LinearLayout(this);
        nowPlayingCard.setOrientation(LinearLayout.HORIZONTAL);
        nowPlayingCard.setGravity(Gravity.CENTER_VERTICAL);
        nowPlayingCard.setPadding(dp(14), dp(10), dp(12), dp(10));
        nowPlayingCard.setBackground(GlassKit.makeStaticCardBg(d, 16f));
        nowPlayingCard.setClipChildren(false);
        nowPlayingCard.setClipToPadding(false);
        nowPlayingCard.setVisibility(View.GONE);

        eqView = new EqualizerIndicatorView(this);
        eqView.setAccentRgb(0xFB7185);
        LinearLayout.LayoutParams eqLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        eqLp.setMarginEnd(dp(12));
        nowPlayingCard.addView(eqView, eqLp);

        LinearLayout npInfo = new LinearLayout(this);
        npInfo.setOrientation(LinearLayout.VERTICAL);

        LinearLayout npTop = new LinearLayout(this);
        npTop.setOrientation(LinearLayout.HORIZONTAL);
        npTop.setGravity(Gravity.CENTER_VERTICAL);

        npStation = new TextView(this);
        npStation.setTextColor(Color.WHITE);
        npStation.setTextSize(15.5f);
        npStation.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        npStation.setSingleLine(true);
        npStation.setEllipsize(TextUtils.TruncateAt.END);
        npTop.addView(npStation, new LinearLayout.LayoutParams(0, -2, 1f));

        npBadge = new TextView(this);
        npBadge.setTextSize(11.5f);
        npBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        npBadge.setPadding(dp(8), 0, dp(4), 0);
        npTop.addView(npBadge, new LinearLayout.LayoutParams(-2, -2));
        npInfo.addView(npTop, new LinearLayout.LayoutParams(-1, -2));

        npTrack = new TextView(this);
        npTrack.setTextColor(0xB3FFFFFF);
        npTrack.setTextSize(13f);
        npTrack.setSingleLine(true);
        npTrack.setEllipsize(TextUtils.TruncateAt.END);
        npInfo.addView(npTrack, new LinearLayout.LayoutParams(-1, -2));
        nowPlayingCard.addView(npInfo, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView btnPrev = makeMiniControlBtn(R.drawable.ic_media_prev, 0, () -> RadioService.skipPrevious(this));
        npBtnPlayPause = makeMiniControlBtn(R.drawable.ic_media_pause, ACCENT_ROSE, () -> RadioService.togglePlayPause(this));
        ImageView btnNext = makeMiniControlBtn(R.drawable.ic_media_next, 0, () -> RadioService.skipNext(this));
        ImageView btnStop = makeMiniControlBtn(R.drawable.ic_media_stop, 0, () -> RadioService.stopPlayback(this));

        addMiniControl(nowPlayingCard, btnPrev, dp(6));
        addMiniControl(nowPlayingCard, npBtnPlayPause, dp(6));
        addMiniControl(nowPlayingCard, btnNext, dp(6));
        addMiniControl(nowPlayingCard, btnStop, 0);

        LinearLayout.LayoutParams npLp = new LinearLayout.LayoutParams(-1, -2);
        npLp.leftMargin = dp(12);
        npLp.rightMargin = dp(12);
        npLp.topMargin = dp(12);
        panel.addView(nowPlayingCard, npLp);

        View divider = GlassKit.makeDivider(this, 10, 8);
        LinearLayout.LayoutParams divLp = (LinearLayout.LayoutParams) divider.getLayoutParams();
        if (divLp != null) {
            divLp.leftMargin = dp(12);
            divLp.rightMargin = dp(12);
        }
        panel.addView(divider);

        // ---- Scrollable Station List ----
        listScroll = new ScrollView(this);
        listScroll.setVerticalScrollBarEnabled(false);
        listScroll.setVerticalFadingEdgeEnabled(true);
        listScroll.setFadingEdgeLength(dp(18));
        listScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        listScroll.setFocusable(false);
        listScroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        GlassKit.clipScrollContainers(listScroll);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setClipChildren(false);
        listContainer.setClipToPadding(false);
        // 12dp horizontal gutter inside listScroll keeps 1.015x focused/clicked station rows completely unclipped
        // while staying flush with the 24dp-inset header and Now Playing card at rest.
        listContainer.setPadding(dp(12), dp(8), dp(12), dp(10));
        listScroll.addView(listContainer, new FrameLayout.LayoutParams(-1, -2));

        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        panel.addView(listScroll, scLp);

        footerHint = GlassKit.makeHint(this, getString(R.string.radio_hint_menu));
        footerHint.setPadding(dp(4), dp(6), dp(4), 0);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(-1, -2);
        footLp.leftMargin = dp(12);
        footLp.rightMargin = dp(12);
        panel.addView(footerHint, footLp);

        GlassKit.applyAdaptiveContentTheme(panel);
    }

    private ImageView makeMiniControlBtn(int iconRes, int accent, Runnable action) {
        float d = modal.density;
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setImageTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = dp(9);
        iv.setPadding(pad, pad, pad, pad);
        iv.setBackground(GlassKit.makePillBg(d, 19f));
        iv.setFocusable(true);
        iv.setFocusableInTouchMode(true);
        iv.setClickable(true);
        GlassKit.attachPillFocus(iv, 1.08f, 1.5f, d, GlassKit.RADIUS_CAPSULE, accent);
        iv.setOnClickListener(v -> {
            GlassKit.pulseClick(v, 1.08f);
            action.run();
        });
        return iv;
    }

    private void addMiniControl(LinearLayout parent, View btn, int endMarginPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(38), dp(38));
        lp.setMarginStart(dp(4));
        lp.setMarginEnd(endMarginPx);
        parent.addView(btn, lp);
    }

    private void bindNowPlaying(RadioService.Snapshot snap) {
        boolean wasVisible = nowPlayingCard.getVisibility() == View.VISIBLE;
        if (snap == null || snap.state == RadioService.STATE_IDLE) {
            if (wasVisible && isDescendantOf(getCurrentFocus(), nowPlayingCard)) {
                View fallback = !rowHolders.isEmpty() ? rowHolders.get(0).row : btnQr;
                if (fallback != null) fallback.requestFocus();
            }
            nowPlayingCard.setVisibility(View.GONE);
            eqView.setPlaying(false);
            if (wasVisible) {
                modal.panel.post(() -> {
                    if (!isFinishing() && !isDestroyed()) modal.refreshFocus();
                });
            }
            return;
        }
        nowPlayingCard.setVisibility(View.VISIBLE);
        if (!wasVisible) {
            modal.panel.post(() -> {
                if (!isFinishing() && !isDestroyed()) modal.refreshFocus();
            });
        }
        npStation.setText(snap.stationName);
        boolean isLive = snap.state == RadioService.STATE_PLAYING;
        boolean isBusy = snap.state == RadioService.STATE_BUFFERING || snap.state == RadioService.STATE_RECONNECTING;
        eqView.setPlaying(isLive);

        if (isLive) {
            npBadge.setText("\u25CF  " + getString(R.string.radio_status_live));
            npBadge.setTextColor(GlassKit.adaptiveAccentTextColor(ACCENT_GREEN));
            npBtnPlayPause.setImageResource(R.drawable.ic_media_pause);
        } else if (snap.state == RadioService.STATE_BUFFERING) {
            npBadge.setText(getString(R.string.radio_status_buffering));
            npBadge.setTextColor(GlassKit.adaptiveAccentTextColor(ACCENT_SKY));
            npBtnPlayPause.setImageResource(R.drawable.ic_media_pause);
        } else if (snap.state == RadioService.STATE_RECONNECTING) {
            npBadge.setText(getString(R.string.radio_status_reconnecting));
            npBadge.setTextColor(GlassKit.adaptiveAccentTextColor(ACCENT_AMBER));
            npBtnPlayPause.setImageResource(R.drawable.ic_media_pause);
        } else if (snap.state == RadioService.STATE_ERROR) {
            npBadge.setText(getString(R.string.radio_status_error));
            npBadge.setTextColor(GlassKit.adaptiveAccentTextColor(ACCENT_RED));
            npBtnPlayPause.setImageResource(R.drawable.ic_media_play);
        } else {
            npBadge.setText(getString(R.string.radio_status_paused));
            npBadge.setTextColor(GlassKit.adaptiveSecondaryTextColor());
            npBtnPlayPause.setImageResource(R.drawable.ic_media_play);
        }

        String trackLine;
        if (!snap.trackTitle.isEmpty()) {
            trackLine = (!snap.trackArtist.isEmpty() && !snap.trackArtist.equalsIgnoreCase(snap.stationName))
                    ? (snap.trackArtist + " \u2014 " + snap.trackTitle)
                    : snap.trackTitle;
        } else if (isBusy) {
            trackLine = snap.stationUrl;
        } else {
            trackLine = snap.stationUrl;
        }
        npTrack.setText(trackLine);
    }

    private void rebuildStationList(boolean requestInitialFocus) {
        List<RadioStore.Station> stations = store.loadOrdered();
        RadioService.Snapshot snap = RadioService.snapshot();
        float d = modal.density;

        // Preserve currently focused station ID or detect if focus was inside listContainer / missing
        String prevFocusedId = null;
        View curFocus = getCurrentFocus();
        boolean focusWasInList = isDescendantOf(curFocus, listContainer);
        boolean focusMissing = curFocus == null || !isDescendantOf(curFocus, modal.panel);
        if (curFocus != null && curFocus.getTag() instanceof String) {
            prevFocusedId = (String) curFocus.getTag();
        }

        listContainer.removeAllViews();
        rowHolders.clear();
        if (stations.isEmpty()) {
            subtitleView.setText(R.string.radio_subtitle);
            footerHint.setVisibility(View.GONE);
            View emptyFirst = buildEmptyState(d);
            GlassKit.applyAdaptiveContentTheme(listContainer);
            if ((requestInitialFocus || focusWasInList || focusMissing) && emptyFirst != null) {
                focusAndRefresh(emptyFirst);
            }
            return;
        }

        subtitleView.setText(getString(R.string.radio_stations_count, stations.size()));
        footerHint.setVisibility(View.VISIBLE);

        View focusTarget = null;
        for (int i = 0; i < stations.size(); i++) {
            final RadioStore.Station st = stations.get(i);
            boolean isCurrent = isStationCurrent(st, snap);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setFocusableInTouchMode(true);
            row.setClickable(true);
            row.setLongClickable(true);
            row.setTag(st.id);
            row.setPadding(dp(14), dp(11), dp(14), dp(11));

            int initialAccent = isCurrent && snap.state != RadioService.STATE_IDLE ? ACCENT_ROSE
                    : (st.favorite ? ACCENT_AMBER : ACCENT_SKY);
            GlassKit.attachRowFocus(row, d, 14f, initialAccent);

            // Fixed-size lead slot containing BOTH equalizer and vector icon so toggling never re-lays out or destroys views
            FrameLayout leadSlot = new FrameLayout(this);
            LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(dp(16), dp(16));
            lsLp.setMarginEnd(dp(12));

            EqualizerIndicatorView miniEq = new EqualizerIndicatorView(this);
            miniEq.setAccentRgb(0xFB7185);
            leadSlot.addView(miniEq, new FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER));

            ImageView leadIcon = new ImageView(this);
            leadIcon.setImageResource(st.favorite ? R.drawable.ic_star : R.drawable.ic_media_play);
            leadIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            leadIcon.setImageTintList(android.content.res.ColorStateList.valueOf(st.favorite
                    ? GlassKit.adaptiveAccentTextColor(ACCENT_AMBER)
                    : GlassKit.adaptiveHintTextColor()));
            GlassKit.markPreserveImage(leadIcon);
            leadSlot.addView(leadIcon, new FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER));
            row.addView(leadSlot, lsLp);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);

            TextView nameTv = new TextView(this);
            nameTv.setText(st.name);
            nameTv.setTextColor(Color.WHITE);
            nameTv.setTextSize(15.5f);
            nameTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(nameTv);

            TextView subTv = new TextView(this);
            subTv.setText(st.url);
            subTv.setTextColor(0x99FFFFFF);
            subTv.setTextSize(12f);
            subTv.setSingleLine(true);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(subTv);
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView statePill = new TextView(this);
            statePill.setTextSize(11.5f);
            statePill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            GlassKit.markPreserveTextColor(statePill);
            statePill.setPadding(dp(10), 0, 0, 0);
            statePill.setVisibility(View.GONE);
            row.addView(statePill, new LinearLayout.LayoutParams(-2, -2));

            StationRowHolder holder = new StationRowHolder(st, row, miniEq, leadIcon, subTv, statePill);
            bindStationRow(holder, snap, true);
            rowHolders.add(holder);

            row.setOnClickListener(v -> {
                GlassKit.pulseClick(v, 1.015f);
                RadioService.Snapshot cur = RadioService.snapshot();
                if (st.id.equals(cur.stationId) && cur.isActive()) {
                    RadioService.togglePlayPause(this);
                } else {
                    RadioService.playStation(this, st);
                }
            });
            row.setOnLongClickListener(v -> {
                showStationContextMenu(st);
                return true;
            });
            row.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_MENU) {
                    showStationContextMenu(st);
                    return true;
                }
                return false;
            });

            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) rLp.topMargin = dp(6);
            listContainer.addView(row, rLp);

            if (prevFocusedId != null && prevFocusedId.equals(st.id)) {
                focusTarget = row;
            } else if (focusTarget == null && (isCurrent || i == 0)) {
                focusTarget = row;
            }
        }

        GlassKit.applyAdaptiveContentTheme(listContainer);
        if ((requestInitialFocus || focusWasInList || focusMissing || prevFocusedId != null) && focusTarget != null) {
            focusAndRefresh(focusTarget);
        }
    }

    private static boolean isStationCurrent(RadioStore.Station st, RadioService.Snapshot snap) {
        if (st == null || snap == null) return false;
        return st.id.equals(snap.stationId)
                || (!snap.stationUrl.isEmpty() && RadioStore.normalizeUrlKey(st.url)
                .equals(RadioStore.normalizeUrlKey(snap.stationUrl)));
    }

    private void updateStationRowStatesInPlace(RadioService.Snapshot snap) {
        for (int i = 0; i < rowHolders.size(); i++) {
            bindStationRow(rowHolders.get(i), snap, false);
        }
    }

    private void bindStationRow(StationRowHolder h, RadioService.Snapshot snap, boolean forceBg) {
        boolean isCurrent = isStationCurrent(h.station, snap);
        boolean isActive = isCurrent && snap != null && snap.state != RadioService.STATE_IDLE;
        boolean isPlaying = isCurrent && snap != null && snap.state == RadioService.STATE_PLAYING;
        boolean isBusy = isCurrent && snap != null && (snap.state == RadioService.STATE_BUFFERING
                || snap.state == RadioService.STATE_RECONNECTING);

        if (forceBg || isActive != h.currentActive) {
            h.currentActive = isActive;
            float d = modal.density;
            int rowAccent = isActive ? ACCENT_ROSE : (h.station.favorite ? ACCENT_AMBER : ACCENT_SKY);
            h.row.setSelected(isActive);
            h.row.setBackground(isActive
                    ? GlassKit.makeChoiceBg(d, 14f, ACCENT_ROSE)
                    : GlassKit.makeRowBg(d, 14f));
            GlassKit.configureFocus(h.row, 1.015f, 1.5f, 14f, rowAccent);
            if (!forceBg && h.row.isFocused()) {
                modal.refreshFocus();
            }
        }

        h.miniEq.setVisibility(isPlaying ? View.VISIBLE : View.GONE);
        h.miniEq.setPlaying(isPlaying);
        h.leadIcon.setVisibility(isPlaying ? View.GONE : View.VISIBLE);

        String nextSub;
        if (isPlaying && !snap.trackTitle.isEmpty()) {
            nextSub = !snap.trackArtist.isEmpty() && !snap.trackArtist.equalsIgnoreCase(h.station.name)
                    ? (snap.trackArtist + " \u2014 " + snap.trackTitle) : snap.trackTitle;
        } else {
            nextSub = h.station.url;
        }
        if (!TextUtils.equals(h.subTv.getText(), nextSub)) {
            h.subTv.setText(nextSub);
        }

        if (isPlaying || isBusy) {
            String pillText = isPlaying
                    ? "\u25CF " + getString(R.string.radio_status_live)
                    : getString(R.string.radio_status_buffering);
            if (!TextUtils.equals(h.statePill.getText(), pillText)) {
                h.statePill.setText(pillText);
            }
            h.statePill.setTextColor(GlassKit.adaptiveAccentTextColor(isPlaying ? ACCENT_GREEN : ACCENT_SKY));
            h.statePill.setVisibility(View.VISIBLE);
        } else {
            h.statePill.setVisibility(View.GONE);
        }
    }

    private void focusAndRefresh(View target) {
        if (target == null) return;
        target.requestFocus();
        modal.panel.post(() -> {
            if (!isFinishing() && !isDestroyed() && target.isAttachedToWindow()) {
                if (!target.isFocused()) target.requestFocus();
                modal.refreshFocus();
            }
        });
    }

    private void ensurePanelFocus() {
        View cur = getCurrentFocus();
        if (cur != null && cur.isAttachedToWindow() && isDescendantOf(cur, modal.panel)) {
            modal.panel.post(() -> {
                if (!isFinishing() && !isDestroyed()) modal.refreshFocus();
            });
            return;
        }
        View first = listContainer.findFocus();
        if (first == null && listContainer.getChildCount() > 0) {
            first = findFirstFocusable(listContainer);
        }
        if (first == null) first = btnQr;
        focusAndRefresh(first);
    }

    private static View findFirstFocusable(View root) {
        if (root == null || root.getVisibility() != View.VISIBLE) return null;
        if (root.isFocusable() && !(root instanceof ScrollView)) return root;
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View found = findFirstFocusable(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean isDescendantOf(View child, View ancestor) {
        if (child == null || ancestor == null) return false;
        View cur = child;
        while (cur != null) {
            if (cur == ancestor) return true;
            if (cur.getParent() instanceof View) cur = (View) cur.getParent();
            else break;
        }
        return false;
    }

    private View buildEmptyState(float d) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(24), dp(28), dp(24), dp(24));
        card.setBackground(GlassKit.makeStaticCardBg(d, 18f));
        card.setClipChildren(false);
        card.setClipToPadding(false);

        TextView head = new TextView(this);
        head.setText(R.string.radio_empty_title);
        head.setTextColor(Color.WHITE);
        head.setTextSize(19f);
        head.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.setGravity(Gravity.CENTER);
        card.addView(head);

        TextView body = new TextView(this);
        body.setText(R.string.radio_empty_body);
        body.setTextColor(0xB3FFFFFF);
        body.setTextSize(14f);
        body.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, -2);
        bLp.topMargin = dp(8);
        bLp.bottomMargin = dp(20);
        card.addView(body, bLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        actions.setClipChildren(false);
        actions.setClipToPadding(false);

        TextView bigQr = GlassKit.makePillButton(this, getString(R.string.radio_btn_qr), ACCENT_ROSE);
        bigQr.setOnClickListener(v -> showQrManagerDialog());
        LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(-2, dp(42));
        qLp.setMarginEnd(dp(10));
        actions.addView(bigQr, qLp);

        TextView bigSearch = GlassKit.makePillButton(this, getString(R.string.radio_btn_search), ACCENT_SKY);
        bigSearch.setOnClickListener(v -> showSearchDialog());
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-2, dp(42));
        sLp.setMarginEnd(dp(10));
        actions.addView(bigSearch, sLp);

        TextView bigAdd = GlassKit.makePillButton(this, getString(R.string.radio_btn_add), 0);
        bigAdd.setOnClickListener(v -> showAddOrEditDialog(null));
        actions.addView(bigAdd, new LinearLayout.LayoutParams(-2, dp(42)));

        card.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2);
        cLp.topMargin = dp(18);
        listContainer.addView(card, cLp);
        return bigQr;
    }

    private void showStationContextMenu(RadioStore.Station st) {
        RadioService.Snapshot snap = RadioService.snapshot();
        boolean isPlayingThis = st.id.equals(snap.stationId) && snap.isActive();
        CharSequence[] items = new CharSequence[]{
                getString(isPlayingThis ? R.string.radio_ctx_stop : R.string.radio_ctx_play),
                getString(st.favorite ? R.string.radio_ctx_fav_remove : R.string.radio_ctx_fav_add),
                getString(R.string.radio_ctx_edit),
                getString(R.string.radio_ctx_move_up),
                getString(R.string.radio_ctx_move_down),
                getString(R.string.radio_ctx_delete)
        };
        trackDialog(GlassKit.showListDialog(
                this, modal, st.name, items, -1, ACCENT_ROSE, null, null,
                which -> {
                    if (which == 0) {
                        if (isPlayingThis) RadioService.stopPlayback(this);
                        else RadioService.playStation(this, st);
                    } else if (which == 1) {
                        store.toggleFavorite(st.id);
                        rebuildStationList(false);
                    } else if (which == 2) {
                        showAddOrEditDialog(st);
                    } else if (which == 3) {
                        store.move(st.id, -1);
                        rebuildStationList(false);
                    } else if (which == 4) {
                        store.move(st.id, +1);
                        rebuildStationList(false);
                    } else if (which == 5) {
                        if (st.id.equals(RadioService.snapshot().stationId)) {
                            RadioService.stopPlayback(this);
                        }
                        store.delete(st.id);
                        Toast.makeText(this, R.string.radio_deleted_toast, Toast.LENGTH_SHORT).show();
                        rebuildStationList(true);
                    }
                }));
    }

    private void showAddOrEditDialog(RadioStore.Station editing) {
        float d = modal.density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GlassKit.applyPanelSurface(box, d, 24f, true, false, 0x381828);
        box.setPadding(dp(22), dp(18), dp(22), dp(16));
        box.setClipChildren(false);
        box.setClipToPadding(false);

        TextView title = GlassKit.makeTitle(this,
                getString(editing == null ? R.string.radio_add_title : R.string.radio_edit_title));
        title.setTextSize(20f);
        title.setPadding(dp(4), 0, dp(4), dp(10));
        box.addView(title);

        box.addView(GlassKit.makeSectionHeading(this, getString(R.string.radio_field_name)));
        EditText nameInput = makeStyledInput(d, getString(R.string.radio_field_name_hint),
                editing != null ? editing.name : "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, EditorInfo.IME_ACTION_NEXT);
        box.addView(nameInput, new LinearLayout.LayoutParams(-1, -2));

        TextView urlHead = GlassKit.makeSectionHeading(this, getString(R.string.radio_field_url));
        LinearLayout.LayoutParams uhLp = new LinearLayout.LayoutParams(-1, -2);
        uhLp.topMargin = dp(10);
        box.addView(urlHead, uhLp);
        EditText urlInput = makeStyledInput(d, getString(R.string.radio_field_url_hint),
                editing != null ? editing.url : "https://",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, EditorInfo.IME_ACTION_DONE);
        box.addView(urlInput, new LinearLayout.LayoutParams(-1, -2));

        Dialog dialog = GlassKit.createFrostedDialog(this, box, 520, modal);
        if (dialog.getWindow() != null) {
            WindowManager.LayoutParams lp = dialog.getWindow().getAttributes();
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = dp(38);
            dialog.getWindow().setAttributes(lp);
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                            | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        trackDialog(dialog);

        Runnable submit = () -> {
            String n = nameInput.getText().toString().trim();
            String u = urlInput.getText().toString().trim();
            if (n.isEmpty() || !RadioStore.isAllowedStreamUrl(u)) {
                Toast.makeText(this, R.string.radio_invalid_input, Toast.LENGTH_LONG).show();
                return;
            }
            if (editing == null) {
                store.add(n, u);
            } else {
                store.update(editing.id, n, u);
            }
            GlassKit.dismissFrostedDialog(dialog);
            Toast.makeText(this, R.string.radio_saved_toast, Toast.LENGTH_SHORT).show();
            rebuildStationList(true);
        };

        urlInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit.run();
                return true;
            }
            return false;
        });

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END);
        footer.setPadding(0, dp(16), 0, 0);
        footer.setClipChildren(false);
        footer.setClipToPadding(false);

        TextView cancelBtn = GlassKit.makePillButton(this, getString(R.string.radio_cancel), 0);
        cancelBtn.setOnClickListener(v -> GlassKit.dismissFrostedDialog(dialog));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, dp(38));
        cLp.setMarginEnd(dp(10));
        footer.addView(cancelBtn, cLp);

        TextView saveBtn = GlassKit.makePillButton(this, getString(R.string.radio_save), ACCENT_ROSE);
        saveBtn.setOnClickListener(v -> submit.run());
        footer.addView(saveBtn, new LinearLayout.LayoutParams(-2, dp(38)));
        box.addView(footer, new LinearLayout.LayoutParams(-1, -2));

        GlassKit.setDialogDismissHook(dialog, () -> {
            if (activeDialog == dialog) activeDialog = null;
            if (!isFinishing() && !isDestroyed()) ensurePanelFocus();
        });
        GlassKit.applyAdaptiveContentTheme(box);
        dialog.show();
        nameInput.requestFocus();
    }

    private void showQrManagerDialog() {
        stopQrServer();
        RadioQrServer srv = new RadioQrServer(this, store, new RadioQrServer.Callbacks() {
            @Override
            public void onStationsUpdated() {
                main.post(() -> {
                    if (!isFinishing() && !isDestroyed()) rebuildStationList(false);
                });
            }

            @Override
            public void onPlayRequested(RadioStore.Station station) {
                main.post(() -> RadioService.playStation(RadioActivity.this, station));
            }
        });

        String url;
        try {
            url = srv.start();
        } catch (Exception e) {
            srv.stop();
            Toast.makeText(this, R.string.radio_qr_failed, Toast.LENGTH_LONG).show();
            return;
        }
        if (url == null) {
            srv.stop();
            Toast.makeText(this, R.string.radio_qr_no_wifi, Toast.LENGTH_LONG).show();
            return;
        }
        qrServer = srv;

        float d = modal.density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        GlassKit.applyPanelSurface(box, d, 24f, true, false, 0x381828);
        box.setPadding(dp(24), dp(18), dp(24), dp(18));
        box.setClipChildren(false);
        box.setClipToPadding(false);

        TextView title = GlassKit.makeTitle(this, getString(R.string.radio_qr_title));
        title.setTextSize(20f);
        title.setGravity(Gravity.CENTER);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView hint = GlassKit.makeSubtitle(this, getString(R.string.radio_qr_hint));
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-1, -2);
        hLp.topMargin = dp(6);
        hLp.bottomMargin = dp(14);
        box.addView(hint, hLp);

        Bitmap qrBmp = QrBitmap.renderBitmap(url, dp(210));
        ImageView qrImg = new ImageView(this);
        qrImg.setImageBitmap(qrBmp);
        qrImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qrImg.setPadding(dp(10), dp(10), dp(10), dp(10));
        android.graphics.drawable.GradientDrawable qrBg = new android.graphics.drawable.GradientDrawable();
        qrBg.setColor(Color.WHITE);
        qrBg.setCornerRadius(GlassKit.effectiveRadiusPx(dp(14)));
        qrImg.setBackground(qrBg);
        GlassKit.markPreserveImage(qrImg);
        box.addView(qrImg, new LinearLayout.LayoutParams(dp(220), dp(220)));

        TextView urlTv = new TextView(this);
        urlTv.setText(url);
        urlTv.setTextColor(GlassKit.adaptiveAccentTextColor(ACCENT_SKY));
        GlassKit.markPreserveTextColor(urlTv);
        urlTv.setTextSize(13f);
        urlTv.setGravity(Gravity.CENTER);
        urlTv.setSingleLine(true);
        urlTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(-1, -2);
        uLp.topMargin = dp(12);
        uLp.bottomMargin = dp(14);
        box.addView(urlTv, uLp);

        Dialog dialog = GlassKit.createFrostedDialog(this, box, 520, modal);
        GlassKit.setDialogDismissHook(dialog, () -> {
            stopQrServer();
            if (activeDialog == dialog) activeDialog = null;
            if (!isFinishing() && !isDestroyed()) {
                rebuildStationList(false);
                ensurePanelFocus();
            }
        });
        trackDialog(dialog);

        TextView closeBtn = GlassKit.makePillButton(this, getString(R.string.radio_close), ACCENT_ROSE);
        closeBtn.setOnClickListener(v -> GlassKit.dismissFrostedDialog(dialog));
        box.addView(closeBtn, new LinearLayout.LayoutParams(-2, dp(38)));

        GlassKit.applyAdaptiveContentTheme(box);
        dialog.show();
        closeBtn.requestFocus();
    }

    private void showSearchDialog() {
        float d = modal.density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GlassKit.applyPanelSurface(box, d, 24f, true, false, 0x163858);
        box.setPadding(dp(12), dp(18), dp(12), dp(16));
        box.setClipChildren(false);
        box.setClipToPadding(false);

        TextView title = GlassKit.makeTitle(this, getString(R.string.radio_search_title));
        title.setTextSize(20f);
        title.setPadding(dp(14), 0, dp(14), dp(10));
        box.addView(title);

        LinearLayout searchBar = new LinearLayout(this);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setClipChildren(false);
        searchBar.setClipToPadding(false);

        EditText queryInput = makeStyledInput(d, getString(R.string.radio_search_hint), "",
                InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_SEARCH);
        LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(0, -2, 1f);
        qLp.setMarginEnd(dp(10));
        searchBar.addView(queryInput, qLp);

        TextView goBtn = GlassKit.makePillButton(this, getString(R.string.radio_search_go), ACCENT_SKY);
        searchBar.addView(goBtn, new LinearLayout.LayoutParams(-2, dp(42)));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(-1, -2);
        sbLp.leftMargin = dp(10);
        sbLp.rightMargin = dp(10);
        box.addView(searchBar, sbLp);

        TextView statusTv = GlassKit.makeSubtitle(this, getString(R.string.radio_search_prompt));
        statusTv.setPadding(dp(14), dp(10), dp(14), dp(6));
        box.addView(statusTv, new LinearLayout.LayoutParams(-1, -2));

        ScrollView resScroll = new ScrollView(this);
        resScroll.setVerticalScrollBarEnabled(false);
        resScroll.setVerticalFadingEdgeEnabled(true);
        resScroll.setFadingEdgeLength(dp(14));
        resScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        resScroll.setFocusable(false);
        resScroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        GlassKit.clipScrollContainers(resScroll);

        LinearLayout resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        resultsBox.setClipChildren(false);
        resultsBox.setClipToPadding(false);
        resultsBox.setPadding(dp(10), dp(6), dp(10), dp(8));
        resScroll.addView(resultsBox, new FrameLayout.LayoutParams(-1, -2));
        box.addView(resScroll, new LinearLayout.LayoutParams(-1, dp(240)));

        Dialog dialog = GlassKit.createFrostedDialog(this, box, 640, modal);
        if (dialog.getWindow() != null) {
            WindowManager.LayoutParams lp = dialog.getWindow().getAttributes();
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = dp(24);
            dialog.getWindow().setAttributes(lp);
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                            | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        trackDialog(dialog);

        Runnable runSearch = () -> {
            String q = queryInput.getText().toString().trim();
            if (q.isEmpty()) return;
            final int mySeq = ++searchSeq;
            statusTv.setText(R.string.radio_search_loading);
            resultsBox.removeAllViews();
            searchExec.execute(() -> {
                List<RadioBrowserClient.SearchResult> found = null;
                try {
                    found = RadioBrowserClient.search(q);
                } catch (Exception ignored) {
                }
                final List<RadioBrowserClient.SearchResult> res = found;
                main.post(() -> {
                    if (!dialog.isShowing() || mySeq != searchSeq || isFinishing() || isDestroyed()) return;
                    resultsBox.removeAllViews();
                    if (res == null) {
                        statusTv.setText(R.string.radio_search_error);
                        return;
                    }
                    if (res.isEmpty()) {
                        statusTv.setText(R.string.radio_search_empty);
                        return;
                    }
                    statusTv.setText(getString(R.string.radio_stations_count, res.size()));
                    View firstRow = null;
                    for (int i = 0; i < res.size(); i++) {
                        final RadioBrowserClient.SearchResult r = res.get(i);
                        LinearLayout row = new LinearLayout(this);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setPadding(dp(12), dp(8), dp(12), dp(8));
                        row.setBackground(GlassKit.makeStaticCardBg(d, 12f));
                        row.setClipChildren(false);
                        row.setClipToPadding(false);

                        LinearLayout info = new LinearLayout(this);
                        info.setOrientation(LinearLayout.VERTICAL);
                        TextView nm = new TextView(this);
                        nm.setText(r.name);
                        nm.setTextColor(Color.WHITE);
                        nm.setTextSize(14.5f);
                        nm.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                        nm.setSingleLine(true);
                        nm.setEllipsize(TextUtils.TruncateAt.END);
                        info.addView(nm);

                        String meta = r.metaLine();
                        TextView mt = new TextView(this);
                        mt.setText(meta.isEmpty() ? r.streamUrl : meta);
                        mt.setTextColor(0x99FFFFFF);
                        mt.setTextSize(12f);
                        mt.setSingleLine(true);
                        mt.setEllipsize(TextUtils.TruncateAt.END);
                        info.addView(mt);
                        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

                        TextView previewBtn = GlassKit.makePillButton(this, getString(R.string.radio_search_preview), 0);
                        previewBtn.setTextSize(12.5f);
                        android.graphics.drawable.Drawable playIc = getDrawable(R.drawable.ic_media_play);
                        if (playIc != null) {
                            playIc = playIc.mutate();
                            playIc.setTint(GlassKit.adaptivePrimaryTextColor());
                            playIc.setBounds(0, 0, dp(13), dp(13));
                            previewBtn.setCompoundDrawablesRelative(playIc, null, null, null);
                            previewBtn.setCompoundDrawablePadding(dp(5));
                        }
                        previewBtn.setOnClickListener(v -> {
                            GlassKit.pulseClick(v, 1.05f);
                            RadioService.playRaw(this, "", r.name, r.streamUrl);
                        });
                        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-2, dp(34));
                        pLp.setMarginStart(dp(8));
                        row.addView(previewBtn, pLp);

                        boolean alreadySaved = store.containsUrl(r.streamUrl);
                        TextView addBtn = GlassKit.makePillButton(this,
                                getString(alreadySaved ? R.string.radio_search_added : R.string.radio_search_add),
                                alreadySaved ? ACCENT_GREEN : ACCENT_ROSE);
                        addBtn.setTextSize(12.5f);
                        addBtn.setOnClickListener(v -> {
                            GlassKit.pulseClick(v, 1.05f);
                            if (!store.containsUrl(r.streamUrl)) {
                                store.add(r.name, r.streamUrl);
                                addBtn.setText(R.string.radio_search_added);
                                Toast.makeText(this, R.string.radio_saved_toast, Toast.LENGTH_SHORT).show();
                                rebuildStationList(false);
                            }
                        });
                        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-2, dp(34));
                        aLp.setMarginStart(dp(6));
                        row.addView(addBtn, aLp);

                        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                        if (i > 0) rLp.topMargin = dp(6);
                        resultsBox.addView(row, rLp);
                        if (firstRow == null) firstRow = addBtn;
                    }
                    GlassKit.applyAdaptiveContentTheme(resultsBox);
                    if (firstRow != null) firstRow.requestFocus();
                });
            });
        };

        goBtn.setOnClickListener(v -> runSearch.run());
        queryInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                runSearch.run();
                return true;
            }
            return false;
        });

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END);
        footer.setPadding(0, dp(10), 0, 0);
        TextView closeBtn = GlassKit.makePillButton(this, getString(R.string.radio_close), 0);
        closeBtn.setOnClickListener(v -> GlassKit.dismissFrostedDialog(dialog));
        footer.addView(closeBtn, new LinearLayout.LayoutParams(-2, dp(36)));
        box.addView(footer, new LinearLayout.LayoutParams(-1, -2));

        GlassKit.setDialogDismissHook(dialog, () -> {
            if (activeDialog == dialog) activeDialog = null;
            if (!isFinishing() && !isDestroyed()) ensurePanelFocus();
        });
        GlassKit.applyAdaptiveContentTheme(box);
        dialog.show();
        queryInput.requestFocus();
    }

    private EditText makeStyledInput(float d, String hint, String initial, int inputType, int imeOptions) {
        EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setHint(hint);
        if (initial != null && !initial.isEmpty()) {
            et.setText(initial);
            et.setSelection(initial.length());
        }
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(0x88FFFFFF);
        et.setTextSize(15.5f);
        et.setPadding(dp(14), dp(10), dp(14), dp(10));
        et.setBackground(GlassKit.makeInputBg(d, false));
        et.setInputType(inputType);
        et.setImeOptions(imeOptions);
        et.setOnFocusChangeListener((v, focused) -> et.setBackground(GlassKit.makeInputBg(d, focused)));
        GlassKit.configureFocus(et, 1.0f, 0f, 14f, ACCENT_SKY);
        return et;
    }

    private void trackDialog(Dialog d) {
        dismissActiveDialog();
        activeDialog = d;
    }

    private void dismissActiveDialog() {
        Dialog d = activeDialog;
        activeDialog = null;
        if (d != null && d.isShowing()) {
            try { d.dismiss(); } catch (Exception ignored) { }
        }
    }

    private void stopQrServer() {
        RadioQrServer s = qrServer;
        qrServer = null;
        if (s != null) s.stop();
    }

    private int dp(int v) {
        return GlassKit.dp(this, v);
    }
}
