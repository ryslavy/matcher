package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Ephemeral 5-minute LAN HTTP server bound strictly to the TV's private Wi-Fi/Ethernet IPv4
 * address with a one-time random URL path token. Lets the user scan a QR code on their phone
 * to configure remote button mappings, custom app labels & hidden apps, weather city/coordinates,
 * upload a custom wallpaper, export/import {@code config.json}, or paste API keys for TMDB,
 * Trakt, Plex, Home Assistant, Immich, and GitHub Updates without typing on a TV remote.
 */
final class QrConfigServer {

    private static final String TAG = "QrConfigServer";
    static final long TIMEOUT_MS = 5L * 60L * 1000L;
    private static final int MAX_HEAD = 8192;
    private static final int MAX_BODY = 96 * 1024;
    private static final int MAX_CONFIG_JSON = 64 * 1024;
    private static final int MAX_WALLPAPER_BYTES = 15 * 1024 * 1024;
    static final long MAX_VIDEO_BYTES = 250L * 1024L * 1024L;
    private static final long MIN_FREE_STORAGE_RESERVE = 150L * 1024L * 1024L;
    private static final long VIDEO_UPLOAD_DEADLINE_NS = 180_000_000_000L;
    private static final int MAX_REQUESTS = 160;
    private static final int MAX_CONCURRENT = 4;
    private static final long READ_DEADLINE_NS = 25_000_000_000L;

    interface Listener {
        void onSaved(String summary);
        void onClosed(boolean expired);
    }

    private final Context appCtx;
    private final ServerSocket server;
    private final String path;
    final String url;
    private final Listener listener;
    private final AtomicInteger activeConns = new AtomicInteger();
    private volatile boolean closed;

    QrConfigServer(Context ctx, InetAddress lanIp, Listener listener) throws IOException {
        this.appCtx = ctx.getApplicationContext();
        this.listener = listener;
        byte[] rnd = new byte[12];
        new SecureRandom().nextBytes(rnd);
        this.path = "/" + Base64.encodeToString(rnd, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
        this.server = new ServerSocket(0, 4, lanIp);
        this.url = "http://" + lanIp.getHostAddress() + ":" + server.getLocalPort() + path;
        Thread t = new Thread(this::serveLoop, "tvhome-qr-server");
        t.setDaemon(true);
        t.start();
    }

    void close() {
        closed = true;
        try { server.close(); } catch (IOException ignored) { }
    }

    @Nullable
    @SuppressWarnings("deprecation")
    static InetAddress findLanAddress(Context ctx) {
        try {
            ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
            if (cm == null) return null;
            Network active = cm.getActiveNetwork();
            List<Network> networks = new ArrayList<>();
            if (active != null) networks.add(active);
            for (Network n : cm.getAllNetworks()) {
                if (!n.equals(active)) networks.add(n);
            }
            for (Network n : networks) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(n);
                if (caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                    continue;
                }
                LinkProperties lp = cm.getLinkProperties(n);
                if (lp == null) continue;
                for (LinkAddress la : lp.getLinkAddresses()) {
                    InetAddress addr = la.getAddress();
                    if (addr instanceof Inet4Address && addr.isSiteLocalAddress()) {
                        return addr;
                    }
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "LAN address lookup failed", e);
        }
        return null;
    }

    private void serveLoop() {
        long until = System.nanoTime() + TIMEOUT_MS * 1_000_000L;
        boolean expired = false;
        int requests = 0;
        try {
            while (!closed) {
                long leftMs = (until - System.nanoTime()) / 1_000_000L;
                if (leftMs <= 0 || requests >= MAX_REQUESTS) {
                    expired = true;
                    break;
                }
                server.setSoTimeout((int) Math.min(leftMs, 20_000L));
                Socket sock;
                try {
                    sock = server.accept();
                } catch (SocketTimeoutException e) {
                    continue;
                }
                requests++;
                if (activeConns.incrementAndGet() > MAX_CONCURRENT) {
                    activeConns.decrementAndGet();
                    try { sock.close(); } catch (IOException ignored) { }
                    continue;
                }
                Thread t = new Thread(() -> handleClient(sock), "tvhome-qr-client");
                t.setDaemon(true);
                t.start();
            }
        } catch (IOException e) {
            if (!closed) Log.w(TAG, "QR server stopped: " + e.getMessage());
        } finally {
            close();
            listener.onClosed(expired);
        }
    }

    private void handleClient(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(15_000);
            handleRequest(s.getInputStream(), s.getOutputStream(), System.nanoTime() + READ_DEADLINE_NS);
        } catch (IOException | RuntimeException ignored) {
        } finally {
            activeConns.decrementAndGet();
        }
    }

    private void handleRequest(InputStream in, OutputStream out, long deadline) throws IOException {
        String head = readHead(in, deadline);
        if (head == null) return;
        int crlf = head.indexOf("\r\n");
        String[] reqLine = (crlf > 0 ? head.substring(0, crlf) : head).split(" ");
        String method = reqLine.length > 0 ? reqLine[0] : "";
        String rawTarget = reqLine.length > 1 ? reqLine[1] : "";
        String target = rawTarget;
        String query = "";
        int q = rawTarget.indexOf('?');
        if (q >= 0) {
            target = rawTarget.substring(0, q);
            query = rawTarget.substring(q + 1);
        }

        // Route 1: Download current config.json
        if ((path + "/config.json").equals(target) && "GET".equals(method)) {
            byte[] json = readConfigJsonBytes();
            respondDownload(out, "200 OK", "application/json; charset=utf-8", "config.json", json);
            return;
        }
        // Route 1b: Download full single-file backup snapshot (strips API secrets by default unless ?secrets=1)
        if ((path + "/backup.json").equals(target) && "GET".equals(method)) {
            boolean includeSecrets = "1".equals(parseForm(query).get("secrets"));
            try {
                byte[] snap = BackupManager.exportSnapshot(appCtx, includeSecrets);
                respondDownload(out, "200 OK", "application/json; charset=utf-8", "matcher-backup.json", snap);
            } catch (IOException e) {
                respond(out, "500 Internal Server Error", "text/plain; charset=utf-8",
                        ("Backup failed: " + e.getMessage()).getBytes(StandardCharsets.UTF_8));
            }
            return;
        }
        // Route 1c: Restore full single-file backup snapshot
        if ((path + "/backup.json").equals(target) && "POST".equals(method)) {
            handleFullBackupUpload(in, out, head, deadline);
            return;
        }
        // Route 1d: View or download System Diagnostics & Last Crash Log
        if ((path + "/diagnostics").equals(target) && "GET".equals(method)) {
            byte[] report = SystemDiagnostics.formatPlainTextReport(appCtx).getBytes(StandardCharsets.UTF_8);
            if ("1".equals(parseForm(query).get("download"))) {
                respondDownload(out, "200 OK", "text/plain; charset=utf-8", "matcher-diagnostics.txt", report);
            } else {
                respond(out, "200 OK", "text/plain; charset=utf-8", report);
            }
            return;
        }
        // Route 1e: Live connection test for HA / Immich / Plex / TMDB
        if ((path + "/test-connection").equals(target) && "POST".equals(method)) {
            handleTestConnection(in, out, head, deadline);
            return;
        }
        // Route 2: Upload single wallpaper image directly from phone gallery
        if ((path + "/wallpaper").equals(target) && "POST".equals(method)) {
            handleWallpaperUpload(in, out, head, Math.max(deadline, System.nanoTime() + 60_000_000_000L));
            return;
        }
        // Route 2a: Upload one or more images into Matcher's photo wallpaper gallery (wallpapers/)
        if ((path + "/wallpaper-gallery").equals(target) && "POST".equals(method)) {
            handleGalleryPhotoUpload(in, out, head, Math.max(deadline, System.nanoTime() + 60_000_000_000L));
            return;
        }
        // Route 2a-select: Activate a gallery photo or rotate the entire gallery live on TV
        if ((path + "/wallpaper-select").equals(target) && "POST".equals(method)) {
            handleGalleryPhotoSelect(in, out, head, deadline);
            return;
        }
        // Route 2a-delete: Delete an uploaded gallery photo to reclaim TV storage
        if ((path + "/wallpaper-delete").equals(target) && "POST".equals(method)) {
            handleGalleryPhotoDelete(in, out, head, deadline);
            return;
        }
        // Route 2b: Fetch a fresh 1920x1080 random photo from picsum.photos
        if ((path + "/wallpaper-picsum").equals(target) && "POST".equals(method)) {
            handlePicsumWallpaper(out);
            return;
        }
        // Route 2v: Stream background video (.mp4/.mov/.mkv/.webm/.m4v, max 250 MB) directly to disk
        if ((path + "/video").equals(target) && "POST".equals(method)) {
            handleVideoUpload(in, out, head, Math.max(deadline, System.nanoTime() + VIDEO_UPLOAD_DEADLINE_NS));
            return;
        }
        // Route 2v-select: Play a specific uploaded video or all local videos live on TV
        if ((path + "/video-select").equals(target) && "POST".equals(method)) {
            handleVideoSelect(in, out, head, deadline);
            return;
        }
        // Route 2v-delete: Delete an uploaded video to reclaim TV storage
        if ((path + "/video-delete").equals(target) && "POST".equals(method)) {
            handleVideoDelete(in, out, head, deadline);
            return;
        }
        // Route 2c: Upload custom UI font (.ttf / .otf — BYOF, streamed directly to disk)
        if ((path + "/font").equals(target) && "POST".equals(method)) {
            handleFontUpload(in, out, head, Math.max(deadline, System.nanoTime() + 90_000_000_000L));
            return;
        }
        // Route 2d: Delete uploaded custom UI font
        if ((path + "/font-delete").equals(target) && "POST".equals(method)) {
            handleFontDelete(out);
            return;
        }
        // Route 2e: Switch active UI font live (theme default / outfit / inter / manrope / system / custom)
        if ((path + "/font-select").equals(target) && "POST".equals(method)) {
            handleFontSelect(in, out, head, deadline);
            return;
        }
        // Route 3: Import raw config.json body
        if ((path + "/config.json").equals(target) && "POST".equals(method)) {
            handleConfigJsonUpload(in, out, head, deadline);
            return;
        }
        // Route 4: Main form page
        if (!path.equals(target)) {
            respond(out, "404 Not Found", "text/plain; charset=utf-8", "Not found".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if ("GET".equals(method) || "HEAD".equals(method)) {
            byte[] html = "HEAD".equals(method) ? new byte[0] : renderFormHtml();
            respond(out, "200 OK", "text/html; charset=utf-8", html);
            return;
        }
        if (!"POST".equals(method)) {
            respond(out, "405 Method Not Allowed", "text/plain; charset=utf-8", new byte[0]);
            return;
        }
        byte[] body = readBody(in, contentLength(head), MAX_BODY, deadline);
        if (body == null) {
            respond(out, "413 Payload Too Large", "text/plain; charset=utf-8", new byte[0]);
            return;
        }
        Map<String, String> fields = parseForm(new String(body, StandardCharsets.UTF_8));
        String error = applyFields(fields);
        if (error != null) {
            respond(out, "400 Bad Request", "text/html; charset=utf-8", renderResultHtml(false, error));
            return;
        }
        String summary = buildSavedSummary(fields);
        respond(out, "200 OK", "text/html; charset=utf-8", renderResultHtml(true, summary));
        listener.onSaved(summary);
    }

    private void handleWallpaperUpload(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        int len = contentLength(head);
        if (len <= 0 || len > MAX_WALLPAPER_BYTES) {
            respond(out, "413 Payload Too Large", "text/plain; charset=utf-8",
                    "Image must be between 1 B and 15 MB.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        File dir = Config.dir(appCtx);
        if (dir == null || (!dir.exists() && !dir.mkdirs())) {
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8",
                    "External storage unavailable.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        long usable = dir.getUsableSpace();
        if (usable > 0 && usable - len < MIN_FREE_STORAGE_RESERVE) {
            respond(out, "507 Insufficient Storage", "text/plain; charset=utf-8",
                    "Not enough free storage on TV (keeps 150 MB reserve).".getBytes(StandardCharsets.UTF_8));
            return;
        }
        File dst = new File(dir, Config.WALLPAPER_NAME);
        File tmp = new File(dir, Config.WALLPAPER_NAME + ".tmp");
        boolean streamed = streamBodyToFile(in, tmp, len, MAX_WALLPAPER_BYTES, deadline);
        if (!streamed) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Upload interrupted or timed out.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        byte[] magic = new byte[16];
        int magicRead = 0;
        try (FileInputStream fis = new FileInputStream(tmp)) {
            magicRead = fis.read(magic);
        }
        if (magicRead < 12 || !isValidImageMagic(magic)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Unsupported image format (use JPG, PNG, or WebP).".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (dst.exists()) //noinspection ResultOfMethodCallIgnored
            dst.delete();
        if (!tmp.renameTo(dst)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8",
                    "Could not save wallpaper.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        // Clear any explicit "none" / collection override so the uploaded wallpaper shows immediately on Home.
        SharedPreferences choices = appCtx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        choices.edit()
                .remove(Config.WALLPAPER_CHOICE_KEY)
                .putLong(Config.SETTINGS_REVISION_KEY, choices.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L)
                .apply();
        Config.invalidateCache();
        FeaturePrefs.bumpRevision(appCtx);
        MainActivity.requestGracefulReload(appCtx, false);
        String msg = "Wallpaper updated (" + (dst.length() / 1024) + " KB)";
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void handlePicsumWallpaper(OutputStream out) throws IOException {
        File fetched = PicsumWallpapers.fetchFreshBlocking(appCtx);
        if (fetched == null || !fetched.isFile()) {
            respond(out, "502 Bad Gateway", "text/plain; charset=utf-8",
                    "Could not fetch photo from picsum.photos (check TV internet connection).".getBytes(StandardCharsets.UTF_8));
            return;
        }
        SharedPreferences choices = appCtx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        choices.edit()
                .putString(Config.WALLPAPER_CHOICE_KEY, PicsumWallpapers.CHOICE_PICSUM)
                .putLong(Config.SETTINGS_REVISION_KEY, choices.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L)
                .apply();
        Config.invalidateCache();
        FeaturePrefs.bumpRevision(appCtx);
        MainActivity.requestGracefulReload(appCtx, false);
        String msg = "Random Picsum.photos wallpaper applied (" + (fetched.length() / 1024) + " KB)";
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void handleGalleryPhotoUpload(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        long len = contentLengthLong(head);
        if (len <= 0 || len > MAX_WALLPAPER_BYTES) {
            respond(out, "413 Payload Too Large", "text/plain; charset=utf-8",
                    "Image must be between 1 B and 15 MB.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        File dir = LocalPhotoCatalog.appWallpapersDir(appCtx);
        if (dir == null || (!dir.exists() && !dir.mkdirs())) {
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8",
                    "External storage unavailable.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (dir.getUsableSpace() < len + MIN_FREE_STORAGE_RESERVE) {
            respond(out, "507 Insufficient Storage", "text/plain; charset=utf-8",
                    "Not enough free storage on TV (keeping 150 MB safety reserve).".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String rawName = decodeHeaderFilename(head, "X-Media-Filename");
        String safeName = sanitizeMediaFilename(rawName, "photo-" + (System.currentTimeMillis() / 1000L), ".jpg", true);
        File dst = uniqueFileInDir(dir, safeName);
        File tmp = new File(dir, "." + dst.getName() + ".tmp");
        boolean streamed = streamBodyToFileLong(in, tmp, len, MAX_WALLPAPER_BYTES, deadline);
        if (!streamed) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Upload interrupted or timed out.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (!isValidImageFile(tmp)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Unsupported image format (use JPG, PNG, or WebP).".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (!tmp.renameTo(dst)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8",
                    "Could not save photo.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String applyMode = headerValue(head, "X-Apply-Mode");
        if ("gallery".equalsIgnoreCase(applyMode)) {
            activateLocalPhotoSource(LocalPhotoCatalog.PREFIX_DIR + dir.getAbsolutePath());
        } else if ("single".equalsIgnoreCase(applyMode)) {
            activateLocalPhotoSource(LocalPhotoCatalog.PREFIX_URI + dst.getAbsolutePath());
        }
        String msg = "Saved photo: " + dst.getName() + " (" + formatBytes(len) + ")";
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void handleGalleryPhotoSelect(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        byte[] body = readBody(in, contentLength(head), 4096, deadline);
        if (body == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8", "Invalid request.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String name = val(parseForm(new String(body, StandardCharsets.UTF_8)), "name");
        File dir = LocalPhotoCatalog.appWallpapersDir(appCtx);
        if ("__gallery__".equals(name)) {
            if (dir == null || LocalPhotoCatalog.listAppGalleryFiles(appCtx).isEmpty()) {
                respond(out, "404 Not Found", "text/plain; charset=utf-8", "No uploaded gallery photos found.".getBytes(StandardCharsets.UTF_8));
                return;
            }
            activateLocalPhotoSource(LocalPhotoCatalog.PREFIX_DIR + dir.getAbsolutePath());
            String msg = "Rotating uploaded photo gallery on TV";
            respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
            listener.onSaved(msg);
            return;
        }
        if (!isSafeStoredName(name) || dir == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8", "Invalid filename.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        File target = new File(dir, name);
        if (!target.isFile()) {
            respond(out, "404 Not Found", "text/plain; charset=utf-8", "Photo not found.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        activateLocalPhotoSource(LocalPhotoCatalog.PREFIX_URI + target.getAbsolutePath());
        String msg = "Applied photo: " + target.getName();
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void handleGalleryPhotoDelete(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        byte[] body = readBody(in, contentLength(head), 4096, deadline);
        if (body == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8", "Invalid request.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String name = val(parseForm(new String(body, StandardCharsets.UTF_8)), "name");
        File dir = LocalPhotoCatalog.appWallpapersDir(appCtx);
        if (!isSafeStoredName(name) || dir == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8", "Invalid filename.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        File target = new File(dir, name);
        if (!target.isFile()) {
            respond(out, "404 Not Found", "text/plain; charset=utf-8", "Photo already removed.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String abs = target.getAbsolutePath();
        if (!target.delete()) {
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8", "Could not delete photo.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if ((LocalPhotoCatalog.PREFIX_URI + abs).equals(FeaturePrefs.localPhotoSource(appCtx))) {
            FeaturePrefs.setLocalPhotoSource(appCtx, "");
        }
        Config.invalidateCache();
        MainActivity.applyLiveWallpaperChoice();
        String msg = "Deleted photo: " + name;
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void activateLocalPhotoSource(String sourceToken) {
        FeaturePrefs.setLocalPhotoSource(appCtx, sourceToken);
        SharedPreferences choices = appCtx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        choices.edit()
                .putString(Config.WALLPAPER_CHOICE_KEY, LocalPhotoCatalog.CHOICE_LOCAL_PHOTO)
                .putLong(Config.SETTINGS_REVISION_KEY, choices.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L)
                .apply();
        Config.invalidateCache();
        MainActivity.applyLiveWallpaperChoice();
    }

    private void handleVideoUpload(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        long len = contentLengthLong(head);
        if (len <= 0 || len > MAX_VIDEO_BYTES) {
            respond(out, "413 Payload Too Large", "text/plain; charset=utf-8",
                    "Video must be between 1 KB and 250 MB.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        File dir = LocalVideoCatalog.appVideosDir(appCtx);
        if (dir == null || (!dir.exists() && !dir.mkdirs())) {
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8",
                    "External storage unavailable.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (dir.getUsableSpace() < len + MIN_FREE_STORAGE_RESERVE) {
            respond(out, "507 Insufficient Storage", "text/plain; charset=utf-8",
                    ("Not enough free storage on TV (free: " + formatBytes(dir.getUsableSpace())
                            + ", keeping 150 MB safety reserve).").getBytes(StandardCharsets.UTF_8));
            return;
        }
        String rawName = decodeHeaderFilename(head, "X-Media-Filename");
        String safeName = sanitizeMediaFilename(rawName, "video-" + (System.currentTimeMillis() / 1000L), ".mp4", false);
        File dst = uniqueFileInDir(dir, safeName);
        File tmp = new File(dir, "." + dst.getName() + ".tmp");
        boolean streamed = streamBodyToFileLong(in, tmp, len, MAX_VIDEO_BYTES, deadline);
        if (!streamed) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Video upload interrupted or timed out.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (!LocalVideoCatalog.isValidVideoFile(tmp)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Unsupported video format (use MP4, MOV, MKV, WebM, or M4V).".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (!tmp.renameTo(dst)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8",
                    "Could not save video file.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String applyMode = headerValue(head, "X-Apply-Mode");
        if ("all".equalsIgnoreCase(applyMode)) {
            activateLocalVideoSource("");
        } else if (!"none".equalsIgnoreCase(applyMode)) {
            activateLocalVideoSource(LocalVideoCatalog.PREFIX_URI + dst.getAbsolutePath());
        }
        String msg = "Video uploaded & playing: " + dst.getName() + " (" + formatBytes(len) + ")";
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void handleVideoSelect(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        byte[] body = readBody(in, contentLength(head), 4096, deadline);
        if (body == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8", "Invalid request.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String name = val(parseForm(new String(body, StandardCharsets.UTF_8)), "name");
        File dir = LocalVideoCatalog.appVideosDir(appCtx);
        if ("__all__".equals(name)) {
            activateLocalVideoSource("");
            String msg = "Playing all local & USB videos on TV";
            respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
            listener.onSaved(msg);
            return;
        }
        if (!isSafeStoredName(name) || dir == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8", "Invalid filename.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        File target = new File(dir, name);
        if (!target.isFile()) {
            respond(out, "404 Not Found", "text/plain; charset=utf-8", "Video not found.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        activateLocalVideoSource(LocalVideoCatalog.PREFIX_URI + target.getAbsolutePath());
        String msg = "Playing video: " + target.getName();
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void handleVideoDelete(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        byte[] body = readBody(in, contentLength(head), 4096, deadline);
        if (body == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8", "Invalid request.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String name = val(parseForm(new String(body, StandardCharsets.UTF_8)), "name");
        File dir = LocalVideoCatalog.appVideosDir(appCtx);
        if (!isSafeStoredName(name) || dir == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8", "Invalid filename.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        File target = new File(dir, name);
        if (!target.isFile()) {
            respond(out, "404 Not Found", "text/plain; charset=utf-8", "Video already removed.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String abs = target.getAbsolutePath();
        if (!target.delete()) {
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8", "Could not delete video.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if ((LocalVideoCatalog.PREFIX_URI + abs).equals(FeaturePrefs.localVideoSource(appCtx))) {
            FeaturePrefs.setLocalVideoSource(appCtx, "");
        }
        Config.invalidateCache();
        MainActivity.applyLiveWallpaperChoice();
        MainActivity.refreshHomeAerialQuality();
        String msg = "Deleted video: " + name;
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void activateLocalVideoSource(String sourceToken) {
        if (!FeaturePrefs.localVideoAppliesToHome(FeaturePrefs.localVideoTarget(appCtx))) {
            FeaturePrefs.setLocalVideoTarget(appCtx, FeaturePrefs.LOCAL_VIDEO_TARGET_BOTH);
        }
        FeaturePrefs.setLocalVideoSource(appCtx, sourceToken);
        SharedPreferences choices = appCtx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        choices.edit()
                .putString(Config.WALLPAPER_CHOICE_KEY, LocalVideoCatalog.CHOICE_LOCAL_VIDEO)
                .putLong(Config.SETTINGS_REVISION_KEY, choices.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L)
                .apply();
        Config.invalidateCache();
        MainActivity.applyLiveWallpaperChoice();
        MainActivity.refreshHomeAerialQuality();
    }

    private void handleFontUpload(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        int len = contentLength(head);
        if (len <= 0 || len > UiFont.MAX_CUSTOM_FONT_BYTES) {
            respond(out, "413 Payload Too Large", "text/plain; charset=utf-8",
                    "Font file must be between 1 B and 35 MB.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        File dir = Config.dir(appCtx);
        if (dir == null || (!dir.exists() && !dir.mkdirs())) {
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8",
                    "External storage unavailable.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        long usable = dir.getUsableSpace();
        if (usable > 0 && usable - len < MIN_FREE_STORAGE_RESERVE) {
            respond(out, "507 Insufficient Storage", "text/plain; charset=utf-8",
                    "Not enough free storage on TV (keeps 150 MB reserve).".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String rawName = headerValue(head, "X-Font-Filename");
        try {
            if (!rawName.isEmpty()) rawName = URLDecoder.decode(rawName, "UTF-8");
        } catch (Exception ignored) {
        }
        String displayName = UiFont.sanitizeFontFilename(rawName);
        File tmp = new File(dir, UiFont.CUSTOM_FONT_FILE + ".tmp");
        boolean streamed = streamBodyToFile(in, tmp, len, UiFont.MAX_CUSTOM_FONT_BYTES, deadline);
        if (!streamed) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Upload interrupted or timed out.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (!UiFont.isValidFontFile(tmp)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Unsupported font format (use a valid .ttf or .otf file).".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (!UiFont.testLoadCustomFile(tmp)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Android could not parse this font file.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        File dst = new File(dir, UiFont.CUSTOM_FONT_FILE);
        File oldOtf = new File(dir, "custom-font.otf");
        if (oldOtf.exists()) //noinspection ResultOfMethodCallIgnored
            oldOtf.delete();
        if (dst.exists()) //noinspection ResultOfMethodCallIgnored
            dst.delete();
        if (!tmp.renameTo(dst)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8",
                    "Could not save font file.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        boolean isVariable = UiFont.hasVariableAxisTable(dst);
        UiFont.invalidateCustomCache();
        FeaturePrefs.setCustomFontName(appCtx, displayName);
        FeaturePrefs.setUiFontOverride(appCtx, UiFont.CUSTOM);
        Config.invalidateCache();
        UiFont.remember(Config.load(appCtx).uiFont);
        MainActivity.requestGracefulReload(appCtx, false);
        LauncherSettingsActivity.refreshFontIfOpen();
        String sizeLabel = len >= 1024 * 1024
                ? String.format(Locale.US, "%.1f MB", len / (1024f * 1024f))
                : ((len / 1024) + " KB");
        String msg = "Custom font applied: " + displayName + " (" + sizeLabel
                + (isVariable ? ", variable" : ", static") + ")";
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void handleFontDelete(OutputStream out) throws IOException {
        File dir = Config.dir(appCtx);
        if (dir != null && dir.isDirectory()) {
            for (String candidate : UiFont.CUSTOM_FONT_CANDIDATES) {
                File f = new File(dir, candidate);
                if (f.isFile()) //noinspection ResultOfMethodCallIgnored
                    f.delete();
            }
        }
        UiFont.invalidateCustomCache();
        FeaturePrefs.setCustomFontName(appCtx, "");
        if (UiFont.CUSTOM.equals(FeaturePrefs.uiFontOverride(appCtx))) {
            FeaturePrefs.setUiFontOverride(appCtx, "");
        }
        Config.invalidateCache();
        UiFont.remember(Config.load(appCtx).uiFont);
        MainActivity.requestGracefulReload(appCtx, false);
        LauncherSettingsActivity.refreshFontIfOpen();
        String msg = "Custom font removed.";
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void handleFontSelect(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        byte[] body = readBody(in, contentLength(head), 4096, deadline);
        if (body == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Missing font choice.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        Map<String, String> f = parseForm(new String(body, StandardCharsets.UTF_8));
        String choice = val(f, "font");
        String clean = UiFont.choiceOrEmpty(choice);
        if (UiFont.CUSTOM.equals(clean) && !UiFont.hasCustomFont(appCtx)) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Upload a .ttf or .otf custom font file first.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        FeaturePrefs.setUiFontOverride(appCtx, clean);
        Config.invalidateCache();
        String effective = Config.load(appCtx).uiFont;
        UiFont.remember(effective);
        MainActivity.requestGracefulReload(appCtx, false);
        LauncherSettingsActivity.refreshFontIfOpen();
        String msg = clean.isEmpty() ? ("UI font reset to theme default (" + effective + ")")
                : ("UI font switched to " + effective);
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void handleConfigJsonUpload(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        int len = contentLength(head);
        if (len <= 0 || len > MAX_CONFIG_JSON) {
            respond(out, "413 Payload Too Large", "text/plain; charset=utf-8",
                    "config.json must be <= 64 KB.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        byte[] raw = readBody(in, len, MAX_CONFIG_JSON, deadline);
        if (raw == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Empty config.json.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String text = new String(raw, StandardCharsets.UTF_8).trim();
        if (!isValidJsonObjectSyntax(text)) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Invalid JSON object.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        try {
            new JSONObject(text);
        } catch (Exception e) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    ("Invalid JSON: " + e.getMessage()).getBytes(StandardCharsets.UTF_8));
            return;
        }
        File dir = Config.dir(appCtx);
        if (dir == null || (!dir.exists() && !dir.mkdirs())) {
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8",
                    "External storage unavailable.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        File dst = new File(dir, Config.FILE_NAME);
        File tmp = new File(dir, Config.FILE_NAME + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(text.getBytes(StandardCharsets.UTF_8));
            fos.getFD().sync();
        }
        if (dst.exists()) //noinspection ResultOfMethodCallIgnored
            dst.delete();
        if (!tmp.renameTo(dst)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            respond(out, "500 Internal Server Error", "text/plain; charset=utf-8",
                    "Could not write config.json.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        SharedPreferences choices = appCtx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        choices.edit()
                .putLong(Config.SETTINGS_REVISION_KEY, choices.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L)
                .apply();
        Config.invalidateCache();
        HomeKeyService.reloadRemoteKeys();
        MainActivity.requestGracefulReload(appCtx, true);
        String msg = "config.json imported (" + text.length() + " B)";
        respond(out, "200 OK", "text/plain; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
        listener.onSaved(msg);
    }

    private void handleFullBackupUpload(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        int len = contentLength(head);
        if (len <= 0 || len > BackupManager.MAX_BACKUP_BYTES) {
            respond(out, "413 Payload Too Large", "text/plain; charset=utf-8",
                    "Backup file must be <= 256 KB.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        byte[] raw = readBody(in, len, BackupManager.MAX_BACKUP_BYTES, deadline);
        if (raw == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Empty backup payload.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String text = new String(raw, StandardCharsets.UTF_8).trim();
        if (!isValidJsonObjectSyntax(text)) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Invalid JSON backup object.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        try {
            String summary = BackupManager.importSnapshot(appCtx, text);
            respond(out, "200 OK", "text/plain; charset=utf-8", summary.getBytes(StandardCharsets.UTF_8));
            listener.onSaved(summary);
        } catch (IOException e) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    ("Restore failed: " + e.getMessage()).getBytes(StandardCharsets.UTF_8));
        }
    }

    private void handleTestConnection(InputStream in, OutputStream out, String head, long deadline) throws IOException {
        byte[] body = readBody(in, contentLength(head), 16 * 1024, deadline);
        if (body == null) {
            respond(out, "400 Bad Request", "text/plain; charset=utf-8",
                    "Missing request body.".getBytes(StandardCharsets.UTF_8));
            return;
        }
        Map<String, String> f = parseForm(new String(body, StandardCharsets.UTF_8));
        String service = val(f, "service").toLowerCase(Locale.ROOT);
        String url = val(f, "url");
        String token = val(f, "token");
        String result = testServiceConnection(service, url, token);
        boolean ok = result.startsWith("OK");
        respond(out, ok ? "200 OK" : "400 Bad Request", "text/plain; charset=utf-8",
                result.getBytes(StandardCharsets.UTF_8));
    }

    private String testServiceConnection(String service, String rawUrl, String rawToken) {
        switch (service) {
            case "ha": {
                String savedUrl = FeaturePrefs.homeAssistantUrl(appCtx);
                String url = rawUrl.isEmpty() ? savedUrl : rawUrl;
                boolean canReuseToken = rawUrl.isEmpty() || sameOrigin(rawUrl, savedUrl);
                String tok = rawToken.isEmpty()
                        ? (canReuseToken ? FeaturePrefs.homeAssistantToken(appCtx) : "")
                        : rawToken;
                if (url.isEmpty()) return "Enter Home Assistant URL first.";
                if (!FeaturePrefs.isAllowedServerUrl(url)) return "Invalid URL (HTTPS or private LAN HTTP only).";
                if (tok.isEmpty()) return "Enter Long-Lived Access Token first.";
                String endpoint = stripTrailingSlash(url) + "/api/";
                return probeHttp(endpoint, "Authorization", "Bearer " + tok, "Home Assistant");
            }
            case "immich": {
                String savedUrl = FeaturePrefs.immichUrl(appCtx);
                String url = rawUrl.isEmpty() ? savedUrl : rawUrl;
                boolean canReuseToken = rawUrl.isEmpty() || sameOrigin(rawUrl, savedUrl);
                String key = rawToken.isEmpty()
                        ? (canReuseToken ? FeaturePrefs.immichKey(appCtx) : "")
                        : rawToken;
                if (url.isEmpty()) return "Enter Immich URL first.";
                if (!FeaturePrefs.isAllowedServerUrl(url)) return "Invalid URL (HTTPS or private LAN HTTP only).";
                if (key.isEmpty()) return "Enter Immich API key first.";
                String endpoint = stripTrailingSlash(url) + "/api/albums";
                return probeHttp(endpoint, "x-api-key", key, "Immich");
            }
            case "plex": {
                String savedUrl = FeaturePrefs.plexUrl(appCtx);
                String url = rawUrl.isEmpty() ? savedUrl : rawUrl;
                boolean canReuseToken = rawUrl.isEmpty() || sameOrigin(rawUrl, savedUrl);
                String tok = rawToken.isEmpty()
                        ? (canReuseToken ? FeaturePrefs.plexToken(appCtx) : "")
                        : rawToken;
                if (url.isEmpty()) return "Enter Plex URL first.";
                if (!FeaturePrefs.isAllowedServerUrl(url)) return "Invalid URL (HTTPS or private LAN HTTP only).";
                String endpoint = stripTrailingSlash(url) + (tok.isEmpty() ? "/identity" : "/library/sections");
                return probeHttp(endpoint, tok.isEmpty() ? null : "X-Plex-Token", tok.isEmpty() ? null : tok, "Plex");
            }
            case "tmdb": {
                String key = rawToken.isEmpty() ? FeaturePrefs.tmdbKey(appCtx) : rawToken;
                if (key.isEmpty()) return "Enter TMDB API key first.";
                boolean isBearer = key.length() > 40 && key.contains(".");
                String endpoint = isBearer
                        ? "https://api.themoviedb.org/3/configuration"
                        : ("https://api.themoviedb.org/3/configuration?api_key=" + key);
                return probeHttp(endpoint, isBearer ? "Authorization" : null,
                        isBearer ? ("Bearer " + key) : null, "TMDB");
            }
            default:
                return "Unknown service.";
        }
    }

    static boolean sameOrigin(@Nullable String a, @Nullable String b) {
        if (a == null || b == null || a.trim().isEmpty() || b.trim().isEmpty()) return false;
        try {
            java.net.URI ua = java.net.URI.create(a.trim());
            java.net.URI ub = java.net.URI.create(b.trim());
            String sa = ua.getScheme();
            String sb = ub.getScheme();
            String ha = ua.getHost();
            String hb = ub.getHost();
            if (sa == null || sb == null || ha == null || hb == null) return false;
            if (!sa.equalsIgnoreCase(sb) || !ha.equalsIgnoreCase(hb)) return false;
            int pa = ua.getPort() != -1 ? ua.getPort() : ("https".equalsIgnoreCase(sa) ? 443 : 80);
            int pb = ub.getPort() != -1 ? ub.getPort() : ("https".equalsIgnoreCase(sb) ? 443 : 80);
            return pa == pb;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static String probeHttp(String endpoint, @Nullable String headerName,
                                    @Nullable String headerVal, String label) {
        java.net.HttpURLConnection conn = null;
        try {
            conn = (java.net.HttpURLConnection) new java.net.URL(endpoint).openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(6000);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Accept", "application/json");
            if (headerName != null && headerVal != null) {
                conn.setRequestProperty(headerName, headerVal);
            }
            int code = conn.getResponseCode();
            if (code >= 200 && code < 300) {
                return "OK \u2014 " + label + " reachable (HTTP " + code + ")";
            }
            if (code >= 300 && code < 400) {
                return "HTTP " + code + " \u2014 Redirect not followed for security (" + label + ")";
            }
            if (code == 401 || code == 403) {
                return "HTTP " + code + " \u2014 Check API key / token for " + label;
            }
            return "HTTP " + code + " from " + label;
        } catch (Exception e) {
            return label + " unreachable: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String stripTrailingSlash(String s) {
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private byte[] readConfigJsonBytes() {
        File dir = Config.dir(appCtx);
        File f = dir != null ? new File(dir, Config.FILE_NAME) : null;
        if (f != null && f.isFile() && f.length() > 0 && f.length() <= MAX_CONFIG_JSON) {
            try (FileInputStream fis = new FileInputStream(f)) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
                return bos.toByteArray();
            } catch (IOException ignored) {
            }
        }
        return "{}\n".getBytes(StandardCharsets.UTF_8);
    }

    @Nullable
    private String applyFields(Map<String, String> f) {
        String haUrl = val(f, "ha_url");
        if (!haUrl.isEmpty() && !FeaturePrefs.isAllowedServerUrl(haUrl)) {
            return "Invalid Home Assistant URL (HTTPS or private LAN HTTP only).";
        }
        String immichUrl = val(f, "immich_url");
        if (!immichUrl.isEmpty() && !FeaturePrefs.isAllowedServerUrl(immichUrl)) {
            return "Invalid Immich URL (HTTPS or private LAN HTTP only).";
        }
        String plexUrl = val(f, "plex_url");
        if (!plexUrl.isEmpty() && !FeaturePrefs.isAllowedServerUrl(plexUrl)) {
            return "Invalid Plex URL (HTTPS or private LAN HTTP only).";
        }
        String wLat = val(f, "weather_lat");
        String wLon = val(f, "weather_lon");
        if ((!wLat.isEmpty() || !wLon.isEmpty())
                && (!FeaturePrefs.isValidCoordinate(wLat, -90.0, 90.0)
                || !FeaturePrefs.isValidCoordinate(wLon, -180.0, 180.0))) {
            return "Invalid latitude (-90..90) or longitude (-180..180).";
        }

        boolean remoteChanged = false;
        String delKey = val(f, "rm_delete_key");
        if (!delKey.isEmpty()) {
            FeaturePrefs.removeCustomRemoteMapping(appCtx, delKey);
            remoteChanged = true;
        }
        String rk = val(f, "rm_key");
        if (!rk.isEmpty()) {
            String rLabel = val(f, "rm_label");
            String rTap = val(f, "rm_tap");
            String rDbl = val(f, "rm_double");
            String rHold = val(f, "rm_hold");
            FeaturePrefs.RemoteMapping m = new FeaturePrefs.RemoteMapping(rk, rLabel, rTap, rDbl, rHold);
            if (m.isEmpty()) FeaturePrefs.removeCustomRemoteMapping(appCtx, rk);
            else FeaturePrefs.putCustomRemoteMapping(appCtx, m);
            remoteChanged = true;
        }
        if (remoteChanged) {
            HomeKeyService.reloadRemoteKeys();
        }

        if (f.containsKey("weather_city") || f.containsKey("weather_lat") || f.containsKey("weather_lon")) {
            String wCity = val(f, "weather_city");
            if (!wCity.isEmpty() || !wLat.isEmpty() || !wLon.isEmpty()) {
                FeaturePrefs.setWeatherLocation(appCtx, wCity, wLat, wLon);
                AmbientWeather.clearCache(appCtx);
            }
        }
        if ("1".equals(val(f, "apply_app_overrides"))) {
            FeaturePrefs.saveCustomAppLabels(appCtx, parseAppLabelsText(f.get("app_labels_text")));
            FeaturePrefs.saveCustomHiddenApps(appCtx, parseHiddenAppsText(f.get("hidden_apps_text")));
            SharedPreferences choices = appCtx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
            choices.edit().putLong(Config.SETTINGS_REVISION_KEY,
                    choices.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L).apply();
            Config.invalidateCache();
            MainActivity.requestGracefulReload(appCtx, true);
        }

        if (f.containsKey("tmdb_key")) {
            String v = val(f, "tmdb_key");
            if (!v.isEmpty()) FeaturePrefs.setTmdbKey(appCtx, v);
        }
        if (f.containsKey("tmdb_region")) {
            String v = val(f, "tmdb_region");
            if (!v.isEmpty()) FeaturePrefs.setTmdbRegion(appCtx, v);
        }
        if (f.containsKey("watchmode_key")) {
            String v = val(f, "watchmode_key");
            if (!v.isEmpty()) FeaturePrefs.setWatchmodeKey(appCtx, v);
        }
        if (f.containsKey("trakt_client_id")) {
            String v = val(f, "trakt_client_id");
            if (!v.isEmpty()) FeaturePrefs.setTraktClientId(appCtx, v);
        }
        if (!plexUrl.isEmpty()) FeaturePrefs.setPlexUrl(appCtx, plexUrl);
        if (f.containsKey("plex_token")) {
            String v = val(f, "plex_token");
            if (!v.isEmpty()) FeaturePrefs.setPlexToken(appCtx, v);
        }
        if (!haUrl.isEmpty()) {
            FeaturePrefs.setHomeAssistantUrl(appCtx, haUrl);
            FeaturePrefs.setHomeAssistantEnabled(appCtx, true);
        }
        if (f.containsKey("ha_token")) {
            String v = val(f, "ha_token");
            if (!v.isEmpty()) FeaturePrefs.setHomeAssistantToken(appCtx, v);
        }
        if (f.containsKey("ha_entities")) {
            String v = val(f, "ha_entities");
            if (!v.isEmpty()) FeaturePrefs.setHomeAssistantEntities(appCtx, v);
        }
        if (!immichUrl.isEmpty()) {
            FeaturePrefs.setImmichUrl(appCtx, immichUrl);
            FeaturePrefs.setImmichEnabled(appCtx, true);
        }
        if (f.containsKey("immich_key")) {
            String v = val(f, "immich_key");
            if (!v.isEmpty()) FeaturePrefs.setImmichKey(appCtx, v);
        }
        if (f.containsKey("updater_repo")) {
            String v = val(f, "updater_repo");
            if (!v.isEmpty() && v.contains("/")) FeaturePrefs.setUpdaterRepo(appCtx, v);
        }
        return null;
    }

    private String buildSavedSummary(Map<String, String> f) {
        List<String> updated = new ArrayList<>();
        if (!val(f, "rm_key").isEmpty() || !val(f, "rm_delete_key").isEmpty()) updated.add("Remote keys");
        if (!val(f, "weather_city").isEmpty() || !val(f, "weather_lat").isEmpty()) updated.add("Weather");
        if ("1".equals(val(f, "apply_app_overrides"))) updated.add("Apps & Labels");
        if (!val(f, "tmdb_key").isEmpty()) updated.add("TMDB");
        if (!val(f, "watchmode_key").isEmpty()) updated.add("Watchmode");
        if (!val(f, "trakt_client_id").isEmpty()) updated.add("Trakt");
        if (!val(f, "plex_url").isEmpty() || !val(f, "plex_token").isEmpty()) updated.add("Plex");
        if (!val(f, "ha_url").isEmpty() || !val(f, "ha_token").isEmpty() || !val(f, "ha_entities").isEmpty()) {
            updated.add("Home Assistant");
        }
        if (!val(f, "immich_url").isEmpty() || !val(f, "immich_key").isEmpty()) updated.add("Immich");
        if (!val(f, "updater_repo").isEmpty()) updated.add("GitHub Updates");
        if (updated.isEmpty()) return "Saved.";
        StringBuilder sb = new StringBuilder("Saved: ");
        for (int i = 0; i < updated.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(updated.get(i));
        }
        return sb.toString();
    }

    private byte[] renderFormHtml() {
        String haUrl = esc(FeaturePrefs.homeAssistantUrl(appCtx));
        String haEnt = esc(FeaturePrefs.homeAssistantEntities(appCtx));
        String immichUrl = esc(FeaturePrefs.immichUrl(appCtx));
        String plexUrl = esc(FeaturePrefs.plexUrl(appCtx));
        String region = esc(FeaturePrefs.tmdbRegion(appCtx));
        String repo = esc(FeaturePrefs.updaterRepo(appCtx));
        String wCity = esc(FeaturePrefs.weatherCity(appCtx));
        String wLat = esc(FeaturePrefs.weatherLatitude(appCtx));
        String wLon = esc(FeaturePrefs.weatherLongitude(appCtx));

        String tmdbHint = FeaturePrefs.tmdbKey(appCtx).isEmpty() ? "TMDB API key (v3 or Read Token)" : "Saved — leave blank to keep";
        String wmHint = FeaturePrefs.watchmodeKey(appCtx).isEmpty() ? "Watchmode API key (optional)" : "Saved — leave blank to keep";
        String traktHint = FeaturePrefs.traktClientId(appCtx).isEmpty() ? "Trakt Client ID (optional)" : "Saved — leave blank to keep";
        String haTokHint = FeaturePrefs.homeAssistantToken(appCtx).isEmpty() ? "Long-Lived Access Token" : "Saved — leave blank to keep";
        String immichHint = FeaturePrefs.immichKey(appCtx).isEmpty() ? "Immich API key" : "Saved — leave blank to keep";
        String plexTokHint = FeaturePrefs.plexToken(appCtx).isEmpty() ? "X-Plex-Token (optional)" : "Saved — leave blank to keep";

        // Build target dropdown options from live installed apps + Matcher actions
        StringBuilder targetOpts = new StringBuilder();
        targetOpts.append("<option value=''>— None —</option>");
        targetOpts.append("<optgroup label='Matcher &amp; TV Actions'>");
        for (RemoteMapperDialog.TargetOption o : RemoteMapperDialog.builtInActions(appCtx)) {
            targetOpts.append("<option value='").append(esc(o.target)).append("'>")
                    .append(esc(o.label)).append("</option>");
        }
        targetOpts.append("</optgroup><optgroup label='Installed Apps'>");
        List<RemoteMapperDialog.TargetOption> installed = RemoteMapperDialog.listInstalledApps(appCtx);
        StringBuilder appCatalogHint = new StringBuilder();
        for (RemoteMapperDialog.TargetOption o : installed) {
            targetOpts.append("<option value='").append(esc(o.target)).append("'>")
                    .append(esc(o.label)).append(" (").append(esc(o.target)).append(")</option>");
            appCatalogHint.append("<option value='").append(esc(o.target)).append("'>")
                    .append(esc(o.label)).append(" — ").append(esc(o.target)).append("</option>");
        }
        targetOpts.append("</optgroup>");

        StringBuilder currentKeysHtml = new StringBuilder();
        List<FeaturePrefs.RemoteMapping> currentMaps = FeaturePrefs.customRemoteMappings(appCtx);
        if (!currentMaps.isEmpty()) {
            currentKeysHtml.append("<div class='note' style='margin-bottom:8px'>Current custom buttons:</div>");
            for (FeaturePrefs.RemoteMapping m : currentMaps) {
                currentKeysHtml.append("<div class='chip'><b>").append(esc(m.label.isEmpty() ? m.keyToken : m.label))
                        .append("</b> (<code>").append(esc(m.keyToken)).append("</code>) — ");
                if (!m.tap.isEmpty()) currentKeysHtml.append("Tap: ").append(esc(m.tap)).append(" ");
                if (!m.dbl.isEmpty()) currentKeysHtml.append("2×: ").append(esc(m.dbl)).append(" ");
                if (!m.hold.isEmpty()) currentKeysHtml.append("Hold: ").append(esc(m.hold));
                currentKeysHtml.append("</div>");
            }
        }

        StringBuilder labelsText = new StringBuilder();
        for (Map.Entry<String, String> e : FeaturePrefs.customAppLabels(appCtx).entrySet()) {
            if (labelsText.length() > 0) labelsText.append('\n');
            labelsText.append(e.getKey()).append('=').append(e.getValue());
        }
        StringBuilder hiddenText = new StringBuilder();
        for (String pkg : FeaturePrefs.customHiddenApps(appCtx)) {
            if (hiddenText.length() > 0) hiddenText.append('\n');
            hiddenText.append(pkg);
        }

        String activeFont = Config.load(appCtx).uiFont;
        String overrideFont = FeaturePrefs.uiFontOverride(appCtx);
        File customFontFile = UiFont.customFontFile(appCtx);
        String customFontInfo;
        if (customFontFile != null) {
            String cname = FeaturePrefs.customFontName(appCtx);
            if (cname.isEmpty()) cname = customFontFile.getName();
            long sz = customFontFile.length();
            String szStr = sz >= 1024L * 1024L
                    ? String.format(Locale.US, "%.1f MB", sz / (1024f * 1024f))
                    : ((sz / 1024L) + " KB");
            customFontInfo = "Installed: " + esc(cname) + " (" + szStr
                    + (UiFont.hasVariableAxisTable(customFontFile) ? ", variable" : ", static") + ")";
        } else {
            customFontInfo = "No custom font uploaded yet.";
        }

        File baseDir = Config.dir(appCtx);
        String freeStorageStr = (baseDir != null && baseDir.exists())
                ? formatBytes(baseDir.getUsableSpace()) : "unknown";
        List<File> galleryPhotos = LocalPhotoCatalog.listAppGalleryFiles(appCtx);
        StringBuilder galleryHtml = new StringBuilder();
        if (!galleryPhotos.isEmpty()) {
            galleryHtml.append("<div class='note' style='margin:10px 0 6px'>Uploaded photo gallery (").append(galleryPhotos.size()).append("):</div>");
            for (File f : galleryPhotos) {
                String fn = esc(f.getName());
                String jsName = jsEsc(f.getName());
                galleryHtml.append("<div class='mitem'><span><b>").append(fn).append("</b> <small>(")
                        .append(formatBytes(f.length())).append(")</small></span><span class='macts'>")
                        .append("<button type='button' class='sm' onclick=\"selectPhoto('").append(jsName).append("')\">Use</button>")
                        .append("<button type='button' class='sm del' onclick=\"deletePhoto('").append(jsName).append("')\">Delete</button>")
                        .append("</span></div>");
            }
        }
        List<File> uploadedVideos = LocalVideoCatalog.listAppVideoFiles(appCtx);
        StringBuilder videosHtml = new StringBuilder();
        if (!uploadedVideos.isEmpty()) {
            videosHtml.append("<div class='note' style='margin:10px 0 6px'>Uploaded background videos (").append(uploadedVideos.size()).append("):</div>");
            for (File f : uploadedVideos) {
                String fn = esc(f.getName());
                String jsName = jsEsc(f.getName());
                videosHtml.append("<div class='mitem'><span><b>").append(fn).append("</b> <small>(")
                        .append(formatBytes(f.length())).append(")</small></span><span class='macts'>")
                        .append("<button type='button' class='sm' onclick=\"selectVideo('").append(jsName).append("')\">Play</button>")
                        .append("<button type='button' class='sm del' onclick=\"deleteVideo('").append(jsName).append("')\">Delete</button>")
                        .append("</span></div>");
            }
        }

        StringBuilder html = new StringBuilder(10240);
        html.append("<!doctype html><html lang='en'><head><meta charset='utf-8'>")
                .append("<meta name='viewport' content='width=device-width,initial-scale=1'>")
                .append("<title>Matcher — TV Phone Setup</title>")
                .append("<style>")
                .append("body{font-family:-apple-system,BlinkMacSystemFont,Segoe UI,Roboto,sans-serif;background:#0e1218;color:#eef3fa;margin:0;padding:18px;}")
                .append(".wrap{max-width:600px;margin:0 auto;}")
                .append("h1{font-size:20px;margin:0 0 6px;font-weight:700;}")
                .append(".sub{font-size:13px;color:#9eb0c8;margin:0 0 16px;}")
                .append(".card{background:rgba(255,255,255,0.06);border:1px solid rgba(255,255,255,0.14);border-radius:16px;padding:14px 16px;margin-bottom:14px;}")
                .append("h2{font-size:13px;text-transform:uppercase;letter-spacing:.06em;color:#8ab4f8;margin:0 0 10px;}")
                .append("label{display:block;font-size:13px;color:#cfd9e6;margin:8px 0 4px;}")
                .append("input,select,textarea{width:100%;box-sizing:border-box;padding:10px 12px;border-radius:10px;border:1px solid rgba(255,255,255,0.18);background:rgba(0,0,0,0.38);color:#fff;font-size:14px;}")
                .append("textarea{min-height:74px;font-family:monospace;font-size:12.5px;}")
                .append("button,.btn{display:block;width:100%;box-sizing:border-box;text-align:center;text-decoration:none;padding:13px;border-radius:14px;border:0;background:#3b82f6;color:#fff;font-size:15px;font-weight:600;margin-top:8px;cursor:pointer;}")
                .append(".btn2{background:rgba(255,255,255,0.12);border:1px solid rgba(255,255,255,0.2);}")
                .append(".row2{display:grid;grid-template-columns:1fr 1fr;gap:8px;}")
                .append(".note{font-size:12px;color:#8ea0b8;margin-top:6px;}")
                .append(".chip{font-size:12px;background:rgba(56,189,248,0.12);border:1px solid rgba(56,189,248,0.28);border-radius:10px;padding:7px 10px;margin-bottom:6px;}")
                .append(".mitem{display:flex;align-items:center;justify-content:space-between;gap:8px;font-size:12.5px;background:rgba(255,255,255,0.05);border:1px solid rgba(255,255,255,0.12);border-radius:10px;padding:7px 10px;margin-bottom:6px;}")
                .append(".mitem small{color:#9eb0c8;}")
                .append(".macts{display:flex;gap:6px;flex-shrink:0;}")
                .append(".sm{display:inline-block;width:auto;margin:0;padding:5px 10px;font-size:12px;border-radius:8px;background:rgba(59,130,246,0.26);border:1px solid rgba(96,165,250,0.35);color:#fff;cursor:pointer;}")
                .append(".sm.del{background:rgba(239,68,68,0.22);border-color:rgba(248,113,113,0.35);}")
                .append("</style></head><body><div class='wrap'>")
                .append("<h1>Matcher — Configure TV from Phone</h1>")
                .append("<p class='sub'>Only changed fields are applied. Secrets left blank stay untouched.</p>")

                .append("<form method='POST'>")
                .append("<div class='card'><h2>Remote Buttons (Tap / Double / Hold)</h2>")
                .append(currentKeysHtml)
                .append("<label>Button token (e.g. scan:240 or KEYCODE_BUTTON_6)</label>")
                .append("<input name='rm_key' placeholder='scan:240 or KEYCODE_BUTTON_6'>")
                .append("<label>Label (optional)</label><input name='rm_label' placeholder='Netflix button'>")
                .append("<label>Tap action</label><select name='rm_tap'>").append(targetOpts).append("</select>")
                .append("<label>Double-tap action</label><select name='rm_double'>").append(targetOpts).append("</select>")
                .append("<label>Hold (0.5 s) action</label><select name='rm_hold'>").append(targetOpts).append("</select>")
                .append("<label>Remove custom button token (optional)</label><input name='rm_delete_key' placeholder='scan:240'>")
                .append("<div class='note'>Tip: Use Launcher Settings &rarr; Remote buttons &rarr; Learn button on TV to auto-detect any button&apos;s scancode.</div>")
                .append("</div>")

                .append("<div class='card'><h2>Weather &amp; Sunrise/Sunset Location</h2>")
                .append("<label>City name</label><input name='weather_city' value='").append(wCity).append("' placeholder='Prague'>")
                .append("<div class='row2'><div><label>Latitude</label><input name='weather_lat' value='").append(wLat).append("' placeholder='50.0755'></div>")
                .append("<div><label>Longitude</label><input name='weather_lon' value='").append(wLon).append("' placeholder='14.4378'></div></div>")
                .append("</div>")

                .append("<div class='card'><h2>Custom App Labels &amp; Hidden Apps</h2>")
                .append("<label>Quick package lookup</label><select id='pkgPick'>")
                .append("<option value=''>— Pick installed app —</option>").append(appCatalogHint).append("</select>")
                .append("<div class='row2' style='margin-top:6px'>")
                .append("<button type='button' class='btn2' onclick=\"var s=document.getElementById('pkgPick').value;if(s){var t=document.getElementById('lblBox');t.value+=(t.value&&!t.value.endsWith('\\n')?'\\n':'')+s+'=';document.getElementById('applyAppOv').checked=true;t.focus();}\">+ Add to Rename</button>")
                .append("<button type='button' class='btn2' onclick=\"var s=document.getElementById('pkgPick').value;if(s){var t=document.getElementById('hidBox');t.value+=(t.value&&!t.value.endsWith('\\n')?'\\n':'')+s;document.getElementById('applyAppOv').checked=true;t.focus();}\">+ Add to Hidden</button>")
                .append("</div>")
                .append("<label>Custom labels (one per line: package=Name)</label>")
                .append("<textarea id='lblBox' name='app_labels_text' oninput=\"document.getElementById('applyAppOv').checked=true\">").append(esc(labelsText.toString())).append("</textarea>")
                .append("<label>Hidden apps (one package per line)</label>")
                .append("<textarea id='hidBox' name='hidden_apps_text' oninput=\"document.getElementById('applyAppOv').checked=true\">").append(esc(hiddenText.toString())).append("</textarea>")
                .append("<label style='display:flex;align-items:center;gap:8px;margin-top:8px'><input id='applyAppOv' type='checkbox' name='apply_app_overrides' value='1' style='width:auto'> Apply label &amp; hidden-app edits above</label>")
                .append("</div>")

                .append("<div class='card'><h2>Discover &amp; Streaming (TMDB / Trakt / Plex)</h2>")
                .append("<label>TMDB API key</label><input id='tmdbKeyIn' name='tmdb_key' type='password' autocomplete='off' placeholder='").append(tmdbHint).append("'>")
                .append("<button type='button' class='btn2' onclick=\"testSvc('tmdb','','tmdbKeyIn','tmdbSt')\">Test TMDB Key</button><div id='tmdbSt' class='note'></div>")
                .append("<label>Region (ISO-2, e.g. CZ, PL, DE, US)</label><input name='tmdb_region' value='").append(region).append("' maxlength='4'>")
                .append("<label>Watchmode API key</label><input name='watchmode_key' type='password' autocomplete='off' placeholder='").append(wmHint).append("'>")
                .append("<label>Trakt Client ID</label><input name='trakt_client_id' autocomplete='off' placeholder='").append(traktHint).append("'>")
                .append("<label>Plex Server URL</label><input id='plexUrlIn' name='plex_url' value='").append(plexUrl).append("' placeholder='http://192.168.1.x:32400'>")
                .append("<label>Plex Token</label><input id='plexTokIn' name='plex_token' type='password' autocomplete='off' placeholder='").append(plexTokHint).append("'>")
                .append("<button type='button' class='btn2' onclick=\"testSvc('plex','plexUrlIn','plexTokIn','plexSt')\">Test Plex Connection</button><div id='plexSt' class='note'></div>")
                .append("</div>")

                .append("<div class='card'><h2>Home Assistant (Control Center)</h2>")
                .append("<label>Server URL</label><input id='haUrlIn' name='ha_url' value='").append(haUrl).append("' placeholder='http://homeassistant.local:8123'>")
                .append("<label>Long-Lived Access Token</label><input id='haTokIn' name='ha_token' type='password' autocomplete='off' placeholder='").append(haTokHint).append("'>")
                .append("<button type='button' class='btn2' onclick=\"testSvc('ha','haUrlIn','haTokIn','haSt')\">Test Home Assistant Connection</button><div id='haSt' class='note'></div>")
                .append("<label>Entities (max 8, comma-separated)</label><input name='ha_entities' value='").append(haEnt).append("' placeholder='light.living, switch.tv, scene.movie, camera.door'>")
                .append("</div>")

                .append("<div class='card'><h2>Immich Photos &amp; GitHub Updates</h2>")
                .append("<label>Immich URL</label><input id='immUrlIn' name='immich_url' value='").append(immichUrl).append("' placeholder='http://192.168.1.x:2283'>")
                .append("<label>Immich API key</label><input id='immKeyIn' name='immich_key' type='password' autocomplete='off' placeholder='").append(immichHint).append("'>")
                .append("<button type='button' class='btn2' onclick=\"testSvc('immich','immUrlIn','immKeyIn','immSt')\">Test Immich Connection</button><div id='immSt' class='note'></div>")
                .append("<label>GitHub Releases repo (owner/repo)</label><input name='updater_repo' value='").append(repo).append("' placeholder='ryslavy/matcher'>")
                .append("</div>")

                .append("<button type='submit'>Send Settings to TV</button>")
                .append("</form>")

                .append("<div class='card' style='margin-top:14px'><h2>Full Backup, Restore &amp; Diagnostics</h2>")
                .append("<div class='note' style='margin-top:0;margin-bottom:8px'>Includes config.json, Liquid Glass &amp; feature settings, Home folders, tile order, library order, remote keys, and Control Center order.</div>")
                .append("<label style='display:flex;align-items:center;gap:8px;margin-bottom:8px'><input id='bkSecrets' type='checkbox' style='width:auto'> Include API keys &amp; tokens (leave unchecked before sharing)</label>")
                .append("<button type='button' class='btn2' onclick='downloadBackup()'>Download Full Backup (.json)</button>")
                .append("<label style='margin-top:10px'>Restore Full Backup (.json)</label>")
                .append("<input id='bkFile' type='file' accept='.json,application/json'>")
                .append("<button type='button' class='btn2' onclick='uploadBackup()'>Restore Backup to TV</button>")
                .append("<div id='bkSt' class='note'></div>")
                .append("<hr style='border:0;border-top:1px solid rgba(255,255,255,0.12);margin:14px 0'>")
                .append("<div class='row2'>")
                .append("<a class='btn btn2' target='_blank' href='").append(esc(path)).append("/diagnostics'>View Diagnostics &amp; Crash Log</a>")
                .append("<a class='btn btn2' href='").append(esc(path)).append("/diagnostics?download=1'>Download Report (.txt)</a>")
                .append("</div>")
                .append("</div>")

                .append("<div class='card'><h2>UI Font &amp; Custom Font (.ttf / .otf)</h2>")
                .append("<div class='chip'>Active font: <b>").append(esc(activeFont)).append("</b> &mdash; ").append(customFontInfo).append("</div>")
                .append("<label>Choose UI font</label><select id='fontSel'>")
                .append("<option value=''").append(overrideFont.isEmpty() ? " selected" : "").append(">Follow theme default</option>")
                .append("<option value='outfit'").append(UiFont.OUTFIT.equals(overrideFont) ? " selected" : "").append(">Outfit (built-in default)</option>")
                .append("<option value='inter'").append(UiFont.INTER.equals(overrideFont) ? " selected" : "").append(">Inter (built-in crisp display/UI sans)</option>")
                .append("<option value='manrope'").append(UiFont.MANROPE.equals(overrideFont) ? " selected" : "").append(">Manrope (built-in soft geometric sans)</option>")
                .append("<option value='system'").append(UiFont.SYSTEM.equals(overrideFont) ? " selected" : "").append(">System (Android TV default)</option>")
                .append("<option value='custom'").append(UiFont.CUSTOM.equals(overrideFont) ? " selected" : "").append(">Custom uploaded font (.ttf / .otf)</option>")
                .append("</select>")
                .append("<button type='button' class='btn2' onclick='applyFontChoice()'>Apply Font on TV</button>")
                .append("<hr style='border:0;border-top:1px solid rgba(255,255,255,0.12);margin:14px 0'>")
                .append("<label>Upload your own font (.ttf or .otf, max 35 MB; streamed safely to disk, variable fonts get full thin/light/regular/medium weights)</label>")
                .append("<input id='fontFile' type='file' accept='.ttf,.otf,font/ttf,font/otf,application/x-font-ttf,application/x-font-opentype'>")
                .append("<div class='row2' style='margin-top:6px'>")
                .append("<button type='button' class='btn2' onclick='uploadFont()'>Upload &amp; Apply Font</button>")
                .append("<button type='button' class='btn2' onclick='deleteFont()'>Remove Custom Font</button>")
                .append("</div>")
                .append("<div id='fontSt' class='note'></div>")
                .append("</div>")

                .append("<div class='card'><h2>Wallpapers, Video Backgrounds &amp; config.json</h2>")
                .append("<div class='chip'>Free storage on TV: <b>").append(esc(freeStorageStr)).append("</b> (150 MB safety reserve enforced)</div>")
                .append("<label>Upload photo wallpapers (JPG / PNG / WebP, max 15 MB each — select 1 or multiple)</label>")
                .append("<input id='wpFile' type='file' multiple accept='image/jpeg,image/png,image/webp'>")
                .append("<div class='row2' style='margin-top:6px'>")
                .append("<button type='button' class='btn2' onclick='uploadPhotos()'>Upload Photo(s) &amp; Apply</button>")
                .append("<button type='button' class='btn2' onclick='usePicsum()'>Random Web Photo (Picsum)</button>")
                .append("</div>")
                .append(galleryPhotos.size() >= 2
                        ? "<button type='button' class='btn2' onclick=\"selectPhoto('__gallery__')\">Rotate All Uploaded Photos</button>"
                        : "")
                .append(galleryHtml)
                .append("<div id='wpSt' class='note'></div>")
                .append("<hr style='border:0;border-top:1px solid rgba(255,255,255,0.12);margin:14px 0'>")
                .append("<label>Upload background video (MP4 / MOV / MKV / WebM / M4V, max 250 MB — streamed directly to TV disk)</label>")
                .append("<input id='vidFile' type='file' accept='.mp4,.mov,.mkv,.webm,.m4v,video/mp4,video/quicktime,video/x-matroska,video/webm'>")
                .append("<div class='row2' style='margin-top:6px'>")
                .append("<button type='button' class='btn2' onclick='uploadVideo()'>Upload Video &amp; Play</button>")
                .append("<button type='button' class='btn2' onclick=\"selectVideo('__all__')\">Play All Local / USB Videos</button>")
                .append("</div>")
                .append(videosHtml)
                .append("<div id='vidSt' class='note'></div>")
                .append("<hr style='border:0;border-top:1px solid rgba(255,255,255,0.12);margin:14px 0'>")
                .append("<a class='btn btn2' href='").append(esc(path)).append("/config.json'>Download current config.json</a>")
                .append("<label style='margin-top:10px'>Import config.json (paste JSON or pick file)</label>")
                .append("<input id='cfgFile' type='file' accept='.json,application/json' onchange='loadCfgFile(this)'>")
                .append("<textarea id='cfgTxt' placeholder='{\"dock_glass\": true, ...}' style='margin-top:6px'></textarea>")
                .append("<button type='button' class='btn2' onclick='uploadCfg()'>Import config.json to TV</button>")
                .append("<div id='cfgSt' class='note'></div>")
                .append("</div>")

                .append("<script>")
                .append("async function testSvc(svc,uId,tId,stId){const st=document.getElementById(stId);st.style.color='#9eb0c8';st.textContent='Testing…';const body=new URLSearchParams({service:svc,url:uId?document.getElementById(uId).value:'',token:tId?document.getElementById(tId).value:''});try{const r=await fetch('").append(esc(path)).append("/test-connection',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:body.toString()});const txt=await r.text();st.style.color=r.ok?'#4ade80':'#f87171';st.textContent=txt;}catch(e){st.style.color='#f87171';st.textContent='Connection test failed.';}}")
                .append("function downloadBackup(){const sec=document.getElementById('bkSecrets').checked?'1':'0';window.location.href='").append(esc(path)).append("/backup.json?secrets='+sec;}")
                .append("async function uploadBackup(){const f=document.getElementById('bkFile').files[0];const st=document.getElementById('bkSt');if(!f){st.textContent='Choose a matcher-backup.json file first.';return;}st.style.color='#9eb0c8';st.textContent='Restoring…';const txt=await f.text();const r=await fetch('").append(esc(path)).append("/backup.json',{method:'POST',headers:{'Content-Type':'application/json'},body:txt});st.style.color=r.ok?'#4ade80':'#f87171';st.textContent=await r.text();}")
                .append("async function applyFontChoice(){const st=document.getElementById('fontSt');const v=document.getElementById('fontSel').value;st.style.color='#9eb0c8';st.textContent='Applying font…';const body=new URLSearchParams({font:v});const r=await fetch('").append(esc(path)).append("/font-select',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:body.toString()});st.style.color=r.ok?'#4ade80':'#f87171';st.textContent=await r.text();}")
                .append("async function uploadFont(){const f=document.getElementById('fontFile').files[0];const st=document.getElementById('fontSt');if(!f){st.textContent='Choose a .ttf or .otf font file first.';return;}st.style.color='#9eb0c8';st.textContent='Uploading font…';const r=await fetch('").append(esc(path)).append("/font',{method:'POST',headers:{'X-Font-Filename':encodeURIComponent(f.name)},body:f});st.style.color=r.ok?'#4ade80':'#f87171';st.textContent=await r.text();if(r.ok)document.getElementById('fontSel').value='custom';}")
                .append("async function deleteFont(){const st=document.getElementById('fontSt');st.style.color='#9eb0c8';st.textContent='Removing custom font…';const r=await fetch('").append(esc(path)).append("/font-delete',{method:'POST'});st.style.color=r.ok?'#4ade80':'#f87171';st.textContent=await r.text();}")
                .append("function xhrUpload(url,file,headers,st,label){return new Promise((res,rej)=>{const x=new XMLHttpRequest();x.open('POST',url);for(const k in headers)x.setRequestHeader(k,headers[k]);x.upload.onprogress=e=>{if(e.lengthComputable)st.textContent=label+' '+Math.round(e.loaded*100/e.total)+'%';};x.onload=()=>res({ok:x.status>=200&&x.status<300,text:x.responseText});x.onerror=()=>rej(new Error('Network error'));x.send(file);});}")
                .append("async function uploadPhotos(){const files=document.getElementById('wpFile').files;const st=document.getElementById('wpSt');if(!files||!files.length){st.textContent='Choose one or more images first.';return;}st.style.color='#9eb0c8';let okCount=0;for(let i=0;i<files.length;i++){const f=files[i];const mode=(i===files.length-1)?(files.length>1?'gallery':'single'):'';try{const r=await xhrUpload('").append(esc(path)).append("/wallpaper-gallery',f,{'X-Media-Filename':encodeURIComponent(f.name),'X-Apply-Mode':mode},st,'Uploading photo '+(i+1)+'/'+files.length+'…');if(!r.ok){st.style.color='#f87171';st.textContent=r.text;return;}okCount++;}catch(e){st.style.color='#f87171';st.textContent='Upload failed.';return;}}st.style.color='#4ade80';st.textContent='Uploaded '+okCount+' photo(s) & applied on TV.';setTimeout(()=>location.reload(),700);}")
                .append("async function selectPhoto(name){const st=document.getElementById('wpSt');st.style.color='#9eb0c8';st.textContent='Applying…';const r=await fetch('").append(esc(path)).append("/wallpaper-select',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams({name}).toString()});st.style.color=r.ok?'#4ade80':'#f87171';st.textContent=await r.text();}")
                .append("async function deletePhoto(name){const st=document.getElementById('wpSt');st.style.color='#9eb0c8';st.textContent='Deleting…';const r=await fetch('").append(esc(path)).append("/wallpaper-delete',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams({name}).toString()});st.style.color=r.ok?'#4ade80':'#f87171';st.textContent=await r.text();if(r.ok)setTimeout(()=>location.reload(),500);}")
                .append("async function uploadVideo(){const f=document.getElementById('vidFile').files[0];const st=document.getElementById('vidSt');if(!f){st.textContent='Choose a video file first.';return;}st.style.color='#9eb0c8';try{const r=await xhrUpload('").append(esc(path)).append("/video',f,{'X-Media-Filename':encodeURIComponent(f.name),'X-Apply-Mode':'single'},st,'Uploading video…');st.style.color=r.ok?'#4ade80':'#f87171';st.textContent=r.text;if(r.ok)setTimeout(()=>location.reload(),800);}catch(e){st.style.color='#f87171';st.textContent='Video upload failed.';}}")
                .append("async function selectVideo(name){const st=document.getElementById('vidSt');st.style.color='#9eb0c8';st.textContent='Applying…';const r=await fetch('").append(esc(path)).append("/video-select',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams({name}).toString()});st.style.color=r.ok?'#4ade80':'#f87171';st.textContent=await r.text();}")
                .append("async function deleteVideo(name){const st=document.getElementById('vidSt');st.style.color='#9eb0c8';st.textContent='Deleting…';const r=await fetch('").append(esc(path)).append("/video-delete',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams({name}).toString()});st.style.color=r.ok?'#4ade80':'#f87171';st.textContent=await r.text();if(r.ok)setTimeout(()=>location.reload(),500);}")
                .append("async function usePicsum(){const st=document.getElementById('wpSt');st.style.color='#9eb0c8';st.textContent='Fetching 1920x1080 photo from picsum.photos…';const r=await fetch('").append(esc(path)).append("/wallpaper-picsum',{method:'POST'});st.style.color=r.ok?'#4ade80':'#f87171';st.textContent=await r.text();}")
                .append("function loadCfgFile(inp){const f=inp.files[0];if(!f)return;const fr=new FileReader();fr.onload=()=>document.getElementById('cfgTxt').value=fr.result;fr.readAsText(f);}")
                .append("async function uploadCfg(){const t=document.getElementById('cfgTxt').value.trim();const st=document.getElementById('cfgSt');if(!t){st.textContent='Paste or choose config.json first.';return;}st.textContent='Importing…';const r=await fetch('").append(esc(path)).append("/config.json',{method:'POST',headers:{'Content-Type':'application/json'},body:t});st.textContent=await r.text();}")
                .append("</script></div></body></html>");
        return html.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] renderResultHtml(boolean ok, String message) {
        String color = ok ? "#4ade80" : "#f87171";
        String title = ok ? "Sent to TV \u2713" : "Error";
        String html = "<!doctype html><html lang='en'><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>" + title + "</title>"
                + "<style>body{font-family:-apple-system,sans-serif;background:#0e1218;color:#eef3fa;padding:32px 20px;text-align:center;}"
                + "h1{color:" + color + ";font-size:22px;}p{color:#c4d2e4;font-size:15px;}</style></head>"
                + "<body><h1>" + title + "</h1><p>" + esc(message) + "</p>"
                + "<p style='font-size:13px;color:#8fa2bc'>You can close this page or go back to make more edits.</p></body></html>";
        return html.getBytes(StandardCharsets.UTF_8);
    }

    /** Pure-JVM parser for "pkg=Custom Label" lines from the Phone QR web form. */
    static Map<String, String> parseAppLabelsText(@Nullable String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null || raw.trim().isEmpty()) return out;
        for (String line : raw.split("\\r?\\n")) {
            String s = line.trim();
            if (s.isEmpty() || s.startsWith("#")) continue;
            int sep = s.indexOf('=');
            if (sep <= 0) sep = s.indexOf(':');
            if (sep <= 0) continue;
            String pkg = s.substring(0, sep).trim();
            String label = s.substring(sep + 1).trim();
            if (!pkg.isEmpty() && !label.isEmpty() && pkg.contains(".")) {
                out.put(pkg, label);
            }
        }
        return out;
    }

    /** Pure-JVM parser for newline/comma-separated hidden package names from the Phone QR web form. */
    static List<String> parseHiddenAppsText(@Nullable String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return out;
        for (String token : raw.split("[\\r\\n,]+")) {
            String pkg = token.trim();
            if (!pkg.isEmpty() && pkg.contains(".") && !out.contains(pkg)) {
                out.add(pkg);
            }
        }
        return out;
    }

    /** Pure-JVM magic-byte check for JPEG, PNG, or WebP wallpaper uploads. */
    static boolean isValidImageMagic(@Nullable byte[] b) {
        if (b == null || b.length < 12) return false;
        // JPEG: FF D8 FF
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return true;
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) return true;
        // WebP: RIFF....WEBP
        return b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    static boolean isValidImageFile(@Nullable File file) {
        if (file == null || !file.isFile() || file.length() < 12L) return false;
        byte[] head = new byte[12];
        try (java.io.FileInputStream fis = new java.io.FileInputStream(file)) {
            int got = fis.read(head);
            return got >= 12 && isValidImageMagic(head);
        } catch (IOException e) {
            return false;
        }
    }

    /** Pure-JVM safe media filename sanitizer (no traversal, normalized extension, bounded length). */
    static String sanitizeMediaFilename(@Nullable String raw, String fallbackBase, String fallbackExt, boolean isImage) {
        String s = raw == null ? "" : raw.trim();
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0) s = s.substring(slash + 1);
        String ext = "";
        int dot = s.lastIndexOf('.');
        String stem = s;
        if (dot > 0 && dot < s.length() - 1) {
            String candidateExt = s.substring(dot).toLowerCase(Locale.US);
            boolean validExt = isImage
                    ? LocalPhotoCatalog.isSupportedImageName("a" + candidateExt)
                    : LocalVideoCatalog.isSupportedVideoName("a" + candidateExt);
            if (validExt) {
                ext = candidateExt;
                stem = s.substring(0, dot);
            }
        }
        if (ext.isEmpty()) {
            ext = fallbackExt;
            if (dot > 0) stem = s.substring(0, dot);
        }
        stem = stem.replaceAll("[^A-Za-z0-9._ -]+", "_").replaceAll("\\s+", " ").trim();
        while (stem.contains("..")) stem = stem.replace("..", ".");
        while (stem.startsWith(".")) stem = stem.substring(1).trim();
        while (stem.endsWith(".")) stem = stem.substring(0, stem.length() - 1).trim();
        if (stem.length() > 56) stem = stem.substring(0, 56).trim();
        if (stem.isEmpty()) stem = fallbackBase;
        return stem + ext;
    }

    /** Rejects any path traversal or hidden dotfile name on delete/select routes. */
    static boolean isSafeStoredName(@Nullable String name) {
        if (name == null) return false;
        String s = name.trim();
        if (s.isEmpty() || s.startsWith(".") || s.contains("/") || s.contains("\\") || s.contains("..")) {
            return false;
        }
        return s.length() <= 128;
    }

    private static String decodeHeaderFilename(String head, String headerName) {
        String raw = headerValue(head, headerName);
        if (raw.isEmpty()) return "";
        try {
            return URLDecoder.decode(raw, "UTF-8");
        } catch (Exception ignored) {
            return raw;
        }
    }

    private static File uniqueFileInDir(File dir, String fileName) {
        File f = new File(dir, fileName);
        if (!f.exists()) return f;
        int dot = fileName.lastIndexOf('.');
        String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
        String ext = dot > 0 ? fileName.substring(dot) : "";
        for (int i = 2; i <= 999; i++) {
            File cand = new File(dir, stem + "-" + i + ext);
            if (!cand.exists()) return cand;
        }
        return new File(dir, stem + "-" + System.currentTimeMillis() + ext);
    }

    private static String formatBytes(long bytes) {
        if (bytes >= 1024L * 1024L * 1024L) {
            return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        }
        return Math.max(1L, bytes / 1024L) + " KB";
    }

    private static String jsEsc(String s) {
        if (s == null) return "";
        return esc(s.replace("\\", "\\\\").replace("'", "\\'"));
    }

    /** Quick structural guard before invoking Android's JSONObject parser. */
    static boolean isValidJsonObjectSyntax(@Nullable String text) {
        if (text == null) return false;
        String s = text.trim();
        return s.length() >= 2 && s.startsWith("{") && s.endsWith("}");
    }

    static Map<String, String> parseForm(String body) {
        Map<String, String> map = new HashMap<>();
        if (body == null || body.isEmpty()) return map;
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            try {
                String k = URLDecoder.decode(pair.substring(0, eq), "UTF-8").trim();
                String v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8").trim();
                map.put(k, v);
            } catch (Exception ignored) {
            }
        }
        return map;
    }

    @Nullable
    private static byte[] readBody(InputStream in, int len, int maxBytes, long deadline) throws IOException {
        if (len < 0 || len > maxBytes) return null;
        byte[] body = new byte[len];
        for (int n = 0; n < len; ) {
            int got = in.read(body, n, len - n);
            if (got < 0 || System.nanoTime() > deadline) throw new IOException("Truncated body");
            n += got;
        }
        return body;
    }

    /** Streams a large upload directly to disk with a fixed 16 KB buffer to avoid big heap allocations on 2 GB TVs. */
    private static boolean streamBodyToFile(InputStream in, File dst, int len, int maxBytes, long deadline) {
        return streamBodyToFileLong(in, dst, len, maxBytes, deadline);
    }

    private static boolean streamBodyToFileLong(InputStream in, File dst, long len, long maxBytes, long deadline) {
        if (len <= 0L || len > maxBytes) return false;
        byte[] buf = new byte[16 * 1024];
        try (FileOutputStream fos = new FileOutputStream(dst)) {
            long remaining = len;
            while (remaining > 0L) {
                if (System.nanoTime() > deadline) return false;
                int want = (int) Math.min(buf.length, remaining);
                int got = in.read(buf, 0, want);
                if (got < 0) return false;
                fos.write(buf, 0, got);
                remaining -= got;
            }
            fos.getFD().sync();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static String val(Map<String, String> map, String key) {
        String v = map.get(key);
        return v == null ? "" : v.trim();
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    @Nullable
    private static String readHead(InputStream in, long deadline) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int matched = 0;
        int b;
        while (matched < 4 && (b = in.read()) >= 0) {
            if (head.size() >= MAX_HEAD || System.nanoTime() > deadline) return null;
            head.write(b);
            if ((b == '\r' && (matched == 0 || matched == 2))
                    || (b == '\n' && (matched == 1 || matched == 3))) {
                matched++;
            } else {
                matched = (b == '\r') ? 1 : 0;
            }
        }
        return matched == 4 ? head.toString("ISO-8859-1") : null;
    }

    private static int contentLength(String head) {
        long v = contentLengthLong(head);
        if (v < 0L || v > Integer.MAX_VALUE) return -1;
        return (int) v;
    }

    private static long contentLengthLong(String head) {
        String v = headerValue(head, "content-length");
        if (v.isEmpty()) return 0L;
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException ignored) {
            return -1L;
        }
    }

    private static String headerValue(String head, String name) {
        for (String line : head.split("\r\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(name)) {
                return line.substring(colon + 1).trim();
            }
        }
        return "";
    }

    private static void respond(OutputStream out, String status, String contentType, byte[] body) throws IOException {
        String headers = "HTTP/1.1 " + status + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.US_ASCII));
        if (body.length > 0) out.write(body);
        out.flush();
    }

    private static void respondDownload(OutputStream out, String status, String contentType,
                                        String filename, byte[] body) throws IOException {
        String headers = "HTTP/1.1 " + status + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Disposition: attachment; filename=\"" + filename + "\"\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.US_ASCII));
        if (body.length > 0) out.write(body);
        out.flush();
    }
}
