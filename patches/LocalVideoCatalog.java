package com.gathin.tvhome;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.MediaStore;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Discovers and plays local &amp; USB flash drive background videos (.mp4, .mov, .mkv, .webm, .m4v)
 * for Home and Ambient Screensaver live Liquid Glass wallpaper playback.
 *
 * <p>Supports zero-permission app folders ({@code /Android/data/<pkg>/files/videos/}) plus internal
 * storage and mounted USB flash drives via {@link MediaStore.Video.Media} and {@link StorageManager}
 * once {@code READ_MEDIA_VIDEO} (API 33+) or {@code READ_EXTERNAL_STORAGE} (API &le; 32) is granted.
 */
final class LocalVideoCatalog {

    /** Sentinel value stored in {@link Config#WALLPAPER_CHOICE_KEY} when Local/USB videos are active. */
    static final String CHOICE_LOCAL_VIDEO = "__local_video__";
    static final String PREFIX_DIR = "dir:";
    static final String PREFIX_URI = "uri:";
    private static final int MAX_DIRECT_SCAN_FILES = 250;

    static final class VideoEntry {
        final String uri;
        final String title;
        final String folderKey;
        final String folderLabel;
        final boolean isContentUri;
        final boolean isRemovable;

        VideoEntry(String uri, String title, String folderKey, String folderLabel,
                   boolean isContentUri, boolean isRemovable) {
            this.uri = uri;
            this.title = title;
            this.folderKey = folderKey;
            this.folderLabel = folderLabel;
            this.isContentUri = isContentUri;
            this.isRemovable = isRemovable;
        }
    }

    static final class FolderGroup {
        final String folderKey;
        final String label;
        final boolean isRemovable;
        final int count;

        FolderGroup(String folderKey, String label, boolean isRemovable, int count) {
            this.folderKey = folderKey;
            this.label = label;
            this.isRemovable = isRemovable;
            this.count = count;
        }
    }

    private LocalVideoCatalog() { }

    static boolean isChoiceLocalVideo(@Nullable String choice) {
        return CHOICE_LOCAL_VIDEO.equals(choice);
    }

    /** Pure-JVM check for supported Android TV hardware-decodable video container extensions. */
    static boolean isSupportedVideoName(@Nullable String name) {
        if (name == null) return false;
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.startsWith(".")) return false;
        String lower = trimmed.toLowerCase(Locale.ROOT);
        return lower.endsWith(".mp4")
                || lower.endsWith(".mov")
                || lower.endsWith(".mkv")
                || lower.endsWith(".webm")
                || lower.endsWith(".m4v");
    }

    /** Human-friendly display title stripped of extension and underscores. */
    static String displayTitleForFileName(@Nullable String name) {
        if (name == null) return "";
        String t = name.trim();
        int slash = Math.max(t.lastIndexOf('/'), t.lastIndexOf('\\'));
        if (slash >= 0 && slash < t.length() - 1) t = t.substring(slash + 1);
        int dot = t.lastIndexOf('.');
        if (dot > 0) t = t.substring(0, dot);
        t = t.replace('_', ' ').replaceAll("\\s+", " ").trim();
        return t.isEmpty() ? name.trim() : t;
    }

    static String requiredVideoPermission() {
        return Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    static boolean hasVideoPermission(Context ctx) {
        return ctx.checkSelfPermission(requiredVideoPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    @Nullable
    static File appVideosDir(Context ctx) {
        File base = Config.dir(ctx);
        if (base == null) return null;
        return new File(base, "videos");
    }

    /** Scans all accessible local &amp; USB video files (app folder always; MediaStore + USB volumes when permitted). */
    static List<VideoEntry> scanAllVideos(Context ctx) {
        Context app = ctx.getApplicationContext();
        List<VideoEntry> out = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();

        // 1. Zero-permission app-private external video folders (internal + any secondary/USB external files dirs)
        File primaryAppDir = appVideosDir(app);
        if (primaryAppDir != null) {
            if (!primaryAppDir.exists()) primaryAppDir.mkdirs();
            scanDirectoryTree(primaryAppDir, "Matcher / videos", false, 0, out, seenKeys);
        }
        try {
            File[] extDirs = app.getExternalFilesDirs("videos");
            if (extDirs != null) {
                for (int i = 0; i < extDirs.length; i++) {
                    File d = extDirs[i];
                    if (d == null || !d.isDirectory()) continue;
                    boolean removable = i > 0;
                    String label = removable ? "USB / Matcher videos" : "Matcher / videos";
                    scanDirectoryTree(d, label, removable, 0, out, seenKeys);
                }
            }
        } catch (RuntimeException ignored) {
        }

        if (hasVideoPermission(app)) {
            // 2. MediaStore video index (handles scoped storage across internal & mounted USB drives)
            scanMediaStore(app, out, seenKeys);

            // 3. Direct scan of mounted USB & public Movies directories (catches fresh USB sticks before MediaScanner)
            scanMountedVolumes(app, out, seenKeys);
        }

        out.sort(Comparator.comparing(e -> e.title.toLowerCase(Locale.ROOT)));
        return out;
    }

    private static void scanMediaStore(Context ctx, List<VideoEntry> out, Set<String> seenKeys) {
        String[] projection = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Video.Media.DATA,
                MediaStore.Video.Media.SIZE
        };
        try (Cursor c = ctx.getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                MediaStore.Video.Media.DISPLAY_NAME + " ASC")) {
            if (c == null) return;
            int idCol = c.getColumnIndex(MediaStore.Video.Media._ID);
            int nameCol = c.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME);
            int bucketCol = c.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME);
            int dataCol = c.getColumnIndex(MediaStore.Video.Media.DATA);
            int sizeCol = c.getColumnIndex(MediaStore.Video.Media.SIZE);
            while (c.moveToNext() && out.size() < MAX_DIRECT_SCAN_FILES) {
                long id = idCol >= 0 ? c.getLong(idCol) : -1L;
                String name = nameCol >= 0 ? c.getString(nameCol) : null;
                if (id < 0 || !isSupportedVideoName(name)) continue;
                String dataPath = dataCol >= 0 ? c.getString(dataCol) : null;
                long size = sizeCol >= 0 ? c.getLong(sizeCol) : 0L;
                String dedupKey = dedupSignature(dataPath, name, size);
                if (!seenKeys.add(dedupKey)) continue;

                String bucket = bucketCol >= 0 ? c.getString(bucketCol) : null;
                boolean removable = isRemovablePath(dataPath);
                String folderKey = folderKeyForPath(dataPath, bucket);
                String folderLabel = formatFolderLabel(bucket, dataPath, removable);
                Uri contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
                out.add(new VideoEntry(
                        contentUri.toString(),
                        displayTitleForFileName(name),
                        folderKey,
                        folderLabel,
                        true,
                        removable));
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static void scanMountedVolumes(Context ctx, List<VideoEntry> out, Set<String> seenKeys) {
        try {
            StorageManager sm = ctx.getSystemService(StorageManager.class);
            if (sm != null) {
                for (StorageVolume vol : sm.getStorageVolumes()) {
                    if (vol == null || !Environment.MEDIA_MOUNTED.equals(vol.getState())) continue;
                    File root = null;
                    if (Build.VERSION.SDK_INT >= 30) {
                        root = vol.getDirectory();
                    } else if (vol.isPrimary()) {
                        root = Environment.getExternalStorageDirectory();
                    } else if (vol.getUuid() != null && !vol.getUuid().isEmpty()) {
                        root = new File("/storage/" + vol.getUuid());
                    }
                    if (root == null || !root.isDirectory() || !root.canRead()) continue;
                    boolean removable = vol.isRemovable();
                    String desc = "";
                    try {
                        desc = vol.getDescription(ctx);
                    } catch (RuntimeException ignored) {
                    }
                    if (desc == null || desc.trim().isEmpty()) {
                        desc = removable ? "USB" : "Internal";
                    }
                    if (removable) {
                        scanDirectoryTree(root, "USB: " + desc, true, 0, out, seenKeys);
                    } else {
                        for (String sub : new String[]{"Movies", "Download", "Video", "Videos"}) {
                            File subDir = new File(root, sub);
                            if (subDir.isDirectory() && subDir.canRead()) {
                                scanDirectoryTree(subDir, sub, false, 0, out, seenKeys);
                            }
                        }
                    }
                }
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static void scanDirectoryTree(File dir, String label, boolean removable, int depth,
                                          List<VideoEntry> out, Set<String> seenKeys) {
        if (dir == null || !dir.isDirectory() || !dir.canRead() || depth > 2 || out.size() >= MAX_DIRECT_SCAN_FILES) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File f : children) {
            if (out.size() >= MAX_DIRECT_SCAN_FILES) break;
            if (f == null) continue;
            String name = f.getName();
            if (name == null || name.startsWith(".")) continue;
            if (f.isDirectory()) {
                if ("Android".equals(name) || "LOST.DIR".equals(name) || "System Volume Information".equals(name)) {
                    continue;
                }
                String childLabel = depth == 0 && removable ? (label + " / " + name) : name;
                scanDirectoryTree(f, childLabel, removable, depth + 1, out, seenKeys);
            } else if (f.isFile() && f.canRead() && isSupportedVideoName(name) && f.length() > 1024L) {
                String abs = f.getAbsolutePath();
                String dedupKey = dedupSignature(abs, name, f.length());
                if (!seenKeys.add(dedupKey)) continue;
                String folderKey = dir.getAbsolutePath();
                out.add(new VideoEntry(
                        abs,
                        displayTitleForFileName(name),
                        folderKey,
                        label,
                        false,
                        removable));
            }
        }
    }

    private static String dedupSignature(@Nullable String path, String name, long size) {
        if (path != null && !path.isEmpty()) {
            return "p:" + path.toLowerCase(Locale.ROOT);
        }
        return "n:" + name.toLowerCase(Locale.ROOT) + ":" + size;
    }

    static boolean isRemovablePath(@Nullable String path) {
        if (path == null || path.isEmpty()) return false;
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.startsWith("/storage/")
                && !lower.startsWith("/storage/emulated/")
                && !lower.startsWith("/storage/self/");
    }

    private static String folderKeyForPath(@Nullable String dataPath, @Nullable String bucket) {
        if (dataPath != null && !dataPath.isEmpty()) {
            File parent = new File(dataPath).getParentFile();
            if (parent != null) return parent.getAbsolutePath();
        }
        return bucket != null && !bucket.isEmpty() ? bucket : "Videos";
    }

    private static String formatFolderLabel(@Nullable String bucket, @Nullable String dataPath, boolean removable) {
        String name = (bucket != null && !bucket.trim().isEmpty()) ? bucket.trim() : "Videos";
        if (removable && !name.toLowerCase(Locale.ROOT).startsWith("usb")) {
            return "USB: " + name;
        }
        return name;
    }

    /** Groups discovered videos into unique folders / USB drives for the TV settings browser. */
    static List<FolderGroup> groupFolders(List<VideoEntry> all) {
        Map<String, List<VideoEntry>> byFolder = new LinkedHashMap<>();
        for (VideoEntry e : all) {
            List<VideoEntry> bucket = byFolder.get(e.folderKey);
            if (bucket == null) {
                bucket = new ArrayList<>();
                byFolder.put(e.folderKey, bucket);
            }
            bucket.add(e);
        }
        List<FolderGroup> out = new ArrayList<>(byFolder.size());
        for (Map.Entry<String, List<VideoEntry>> entry : byFolder.entrySet()) {
            List<VideoEntry> items = entry.getValue();
            VideoEntry first = items.get(0);
            out.add(new FolderGroup(entry.getKey(), first.folderLabel, first.isRemovable, items.size()));
        }
        out.sort((a, b) -> {
            if (a.isRemovable != b.isRemovable) return a.isRemovable ? -1 : 1;
            return a.label.compareToIgnoreCase(b.label);
        });
        return out;
    }

    /** Pure-JVM filter selecting the active playlist based on user source choice ("", "dir:...", or "uri:..."). */
    static List<VideoEntry> filterPlaylist(List<VideoEntry> all, @Nullable String source) {
        if (all == null || all.isEmpty()) return Collections.emptyList();
        String s = source == null ? "" : source.trim();
        if (s.isEmpty()) return new ArrayList<>(all);
        if (s.startsWith(PREFIX_URI)) {
            String target = s.substring(PREFIX_URI.length()).trim();
            for (VideoEntry e : all) {
                if (e.uri.equals(target)) return Collections.singletonList(e);
            }
            return new ArrayList<>(all);
        }
        if (s.startsWith(PREFIX_DIR)) {
            String dir = s.substring(PREFIX_DIR.length()).trim();
            List<VideoEntry> matched = new ArrayList<>();
            for (VideoEntry e : all) {
                if (e.folderKey.equals(dir) || e.folderKey.startsWith(dir + "/")) {
                    matched.add(e);
                }
            }
            return matched.isEmpty() ? new ArrayList<>(all) : matched;
        }
        return new ArrayList<>(all);
    }

    /** Picks the next video clip cleanly in shuffle or sequential order without back-to-back repeats when 2+ clips exist. */
    @Nullable
    static VideoEntry pickNextFromList(List<VideoEntry> playlist, @Nullable String currentUri,
                                       String order, Random rng) {
        if (playlist == null || playlist.isEmpty()) return null;
        if (playlist.size() == 1) return playlist.get(0);
        if (FeaturePrefs.LOCAL_VIDEO_ORDER_SEQUENTIAL.equals(order)) {
            if (currentUri != null) {
                for (int i = 0; i < playlist.size(); i++) {
                    if (currentUri.equals(playlist.get(i).uri)) {
                        return playlist.get((i + 1) % playlist.size());
                    }
                }
            }
            return playlist.get(0);
        }
        // Shuffle without immediate repeat
        List<VideoEntry> candidates = new ArrayList<>(playlist.size());
        for (VideoEntry e : playlist) {
            if (currentUri == null || !currentUri.equals(e.uri)) candidates.add(e);
        }
        if (candidates.isEmpty()) candidates = playlist;
        return candidates.get(rng.nextInt(candidates.size()));
    }

    @Nullable
    static VideoEntry pickNext(Context ctx, @Nullable String currentUri, Random rng, @Nullable int[] outPlaylistSize) {
        return pickNext(ctx, currentUri, rng, outPlaylistSize, null, false);
    }

    /**
     * Resolves the active local/USB video playlist and picks the next clip.
     * When {@code allowFallbackAll} is true (explicit user "Next local video" click) and the user previously
     * pinned a single clip ({@code uri:...}) while 2+ local videos exist, advances cleanly to the next video
     * in the full library instead of restarting the exact same file.
     */
    @Nullable
    static VideoEntry pickNext(Context ctx, @Nullable String currentUri, Random rng,
                               @Nullable int[] outPlaylistSize, @Nullable int[] outTotalSize,
                               boolean allowFallbackAll) {
        List<VideoEntry> all = scanAllVideos(ctx);
        String src = FeaturePrefs.localVideoSource(ctx);
        List<VideoEntry> playlist = filterPlaylist(all, src);
        if (outPlaylistSize != null && outPlaylistSize.length > 0) {
            outPlaylistSize[0] = playlist.size();
        }
        if (outTotalSize != null && outTotalSize.length > 0) {
            outTotalSize[0] = all.size();
        }
        if (allowFallbackAll && playlist.size() <= 1 && all.size() >= 2) {
            VideoEntry next = pickNextFromList(all, currentUri, FeaturePrefs.localVideoOrder(ctx), rng);
            if (next != null && src != null && src.startsWith(PREFIX_URI)) {
                FeaturePrefs.setLocalVideoSource(ctx, PREFIX_URI + next.uri);
            }
            return next;
        }
        return pickNextFromList(playlist, currentUri, FeaturePrefs.localVideoOrder(ctx), rng);
    }

    static void setDataSource(MediaPlayer mp, Context ctx, String uriOrPath) throws IOException {
        if (uriOrPath.startsWith("content://") || uriOrPath.startsWith("file://")) {
            mp.setDataSource(ctx, Uri.parse(uriOrPath));
        } else {
            mp.setDataSource(uriOrPath);
        }
    }

    /** Lists QR-uploaded / app-folder videos in {@code Config.dir/videos/}, newest modified first. */
    static List<File> listAppVideoFiles(Context ctx) {
        File dir = appVideosDir(ctx);
        if (dir == null || !dir.isDirectory()) return Collections.emptyList();
        File[] list = dir.listFiles();
        if (list == null || list.length == 0) return Collections.emptyList();
        List<File> out = new ArrayList<>();
        for (File f : list) {
            if (f != null && f.isFile() && f.length() > 1024L && isSupportedVideoName(f.getName())) {
                out.add(f);
            }
        }
        out.sort((a, b) -> {
            int cmp = Long.compare(b.lastModified(), a.lastModified());
            return cmp != 0 ? cmp : a.getName().compareToIgnoreCase(b.getName());
        });
        return out;
    }

    /** Pure-JVM container header validation for MP4 / MOV / M4V (ISOBMFF) and MKV / WebM (EBML). */
    static boolean isValidVideoMagic(@Nullable byte[] b) {
        if (b == null || b.length < 12) return false;
        // MKV / WebM: EBML header 1A 45 DF A3
        if ((b[0] & 0xFF) == 0x1A && (b[1] & 0xFF) == 0x45
                && (b[2] & 0xFF) == 0xDF && (b[3] & 0xFF) == 0xA3) {
            return true;
        }
        // MP4 / MOV / M4V: ISO BMFF box type at offset 4 ('ftyp', 'moov', 'mdat', 'wide', 'free')
        boolean ftyp = b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p';
        boolean moov = b[4] == 'm' && b[5] == 'o' && b[6] == 'o' && b[7] == 'v';
        boolean mdat = b[4] == 'm' && b[5] == 'd' && b[6] == 'a' && b[7] == 't';
        boolean wide = b[4] == 'w' && b[5] == 'i' && b[6] == 'd' && b[7] == 'e';
        boolean free = b[4] == 'f' && b[5] == 'r' && b[6] == 'e' && b[7] == 'e';
        return ftyp || moov || mdat || wide || free;
    }

    static boolean isValidVideoFile(@Nullable File file) {
        if (file == null || !file.isFile() || file.length() < 1024L) return false;
        byte[] head = new byte[16];
        try (java.io.FileInputStream fis = new java.io.FileInputStream(file)) {
            int got = fis.read(head);
            return got >= 12 && isValidVideoMagic(head);
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Deletes a local or writable USB/MediaStore video entry. Returns true if removed (or already absent),
     * false if storage/scoped-storage denied deletion (e.g. read-only USB stick).
     */
    static boolean deleteVideo(Context ctx, @Nullable VideoEntry entry) {
        if (ctx == null || entry == null || entry.uri == null || entry.uri.trim().isEmpty()) return false;
        String target = entry.uri.trim();
        if (entry.isContentUri || target.startsWith("content://")) {
            try {
                return ctx.getContentResolver().delete(Uri.parse(target), null, null) > 0;
            } catch (RuntimeException ignored) {
                return false;
            }
        }
        try {
            File f = new File(target);
            boolean deleted = !f.exists() || f.delete();
            if (deleted) {
                try {
                    ctx.getContentResolver().delete(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            MediaStore.Video.Media.DATA + "=?",
                            new String[]{f.getAbsolutePath()});
                } catch (RuntimeException ignored) {
                }
            }
            return deleted;
        } catch (SecurityException ignored) {
            return false;
        }
    }
}
