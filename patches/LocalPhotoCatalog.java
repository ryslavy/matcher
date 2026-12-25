package com.gathin.tvhome;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.MediaStore;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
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
 * Discovers and rotates local, QR-uploaded, and USB flash drive image wallpapers
 * (.jpg, .jpeg, .png, .webp) for Home and Ambient Screensaver.
 *
 * <p>Always scans zero-permission Matcher wallpaper folders ({@code wallpapers/} &amp; {@code wallpaper.jpg}),
 * and also scans internal storage + mounted USB flash drives via {@link MediaStore.Images.Media} and
 * {@link StorageManager} once {@code READ_MEDIA_IMAGES} (API 33+) or {@code READ_EXTERNAL_STORAGE} (API &le; 32)
 * is granted.
 */
final class LocalPhotoCatalog {

    /** Sentinel stored in {@link Config#WALLPAPER_CHOICE_KEY} when Local / USB photo wallpapers are active. */
    static final String CHOICE_LOCAL_PHOTO = "__local_photo__";
    static final String PREFIX_DIR = "dir:";
    static final String PREFIX_URI = "uri:";
    private static final int MAX_DIRECT_SCAN_FILES = 250;
    private static final long MIN_IMAGE_BYTES = 4096L;

    static final class PhotoEntry {
        final String uri;
        final String title;
        final String folderKey;
        final String folderLabel;
        final boolean isContentUri;
        final boolean isRemovable;
        final long stamp;

        PhotoEntry(String uri, String title, String folderKey, String folderLabel,
                   boolean isContentUri, boolean isRemovable, long stamp) {
            this.uri = uri;
            this.title = title;
            this.folderKey = folderKey;
            this.folderLabel = folderLabel;
            this.isContentUri = isContentUri;
            this.isRemovable = isRemovable;
            this.stamp = stamp;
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

    private LocalPhotoCatalog() { }

    static boolean isChoiceLocalPhoto(@Nullable String choice) {
        return CHOICE_LOCAL_PHOTO.equals(choice);
    }

    /** Pure-JVM check for supported static image wallpaper extensions. */
    static boolean isSupportedImageName(@Nullable String name) {
        if (name == null) return false;
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.startsWith(".")) return false;
        String lower = trimmed.toLowerCase(Locale.ROOT);
        return lower.endsWith(".jpg")
                || lower.endsWith(".jpeg")
                || lower.endsWith(".png")
                || lower.endsWith(".webp");
    }

    static String displayTitleForFileName(@Nullable String name) {
        return LocalVideoCatalog.displayTitleForFileName(name);
    }

    static String requiredImagePermission() {
        return Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    static boolean hasImagePermission(Context ctx) {
        return ctx.checkSelfPermission(requiredImagePermission()) == PackageManager.PERMISSION_GRANTED;
    }

    @Nullable
    static File appWallpapersDir(Context ctx) {
        File base = Config.dir(ctx);
        if (base == null) return null;
        return new File(base, "wallpapers");
    }

    /** Lists uploaded/bundled gallery images in {@code Config.dir/wallpapers/}, newest modified first. */
    static List<File> listAppGalleryFiles(Context ctx) {
        File dir = appWallpapersDir(ctx);
        if (dir == null || !dir.isDirectory()) return Collections.emptyList();
        File[] list = dir.listFiles();
        if (list == null || list.length == 0) return Collections.emptyList();
        List<File> out = new ArrayList<>();
        for (File f : list) {
            if (f != null && f.isFile() && f.length() > 0 && isSupportedImageName(f.getName())) {
                out.add(f);
            }
        }
        out.sort((a, b) -> {
            int cmp = Long.compare(b.lastModified(), a.lastModified());
            return cmp != 0 ? cmp : a.getName().compareToIgnoreCase(b.getName());
        });
        return out;
    }

    /** Opens an {@link InputStream} for either a {@code content://} URI or a filesystem path. */
    @Nullable
    static InputStream openStream(Context ctx, @Nullable String uriOrPath) throws IOException {
        if (uriOrPath == null || uriOrPath.trim().isEmpty()) return null;
        if (uriOrPath.startsWith("content://")) {
            return ctx.getContentResolver().openInputStream(Uri.parse(uriOrPath));
        }
        File f = new File(uriOrPath);
        if (!f.isFile() || !f.canRead()) return null;
        return new FileInputStream(f);
    }

    /** Scans all accessible local, QR-uploaded, and USB image wallpapers. */
    static List<PhotoEntry> scanAllPhotos(Context ctx) {
        Context app = ctx.getApplicationContext();
        List<PhotoEntry> out = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();

        // 1. Zero-permission Matcher wallpaper gallery (QR uploads + theme wallpapers/ + secondary external dirs)
        File primaryGallery = appWallpapersDir(app);
        if (primaryGallery != null) {
            if (!primaryGallery.exists()) //noinspection ResultOfMethodCallIgnored
                primaryGallery.mkdirs();
            scanDirectoryTree(primaryGallery, "Matcher / wallpapers", false, 0, out, seenKeys);
        }
        File baseDir = Config.dir(app);
        if (baseDir != null) {
            File single = new File(baseDir, Config.WALLPAPER_NAME);
            if (single.isFile() && single.canRead() && single.length() >= MIN_IMAGE_BYTES) {
                String abs = single.getAbsolutePath();
                if (seenKeys.add(dedupSignature(abs, single.getName(), single.length()))) {
                    out.add(new PhotoEntry(
                            abs,
                            displayTitleForFileName(single.getName()),
                            baseDir.getAbsolutePath(),
                            "Matcher / wallpaper",
                            false,
                            false,
                            fileStamp(single)));
                }
            }
        }
        try {
            File[] extDirs = app.getExternalFilesDirs("wallpapers");
            if (extDirs != null) {
                for (int i = 0; i < extDirs.length; i++) {
                    File d = extDirs[i];
                    if (d == null || !d.isDirectory()) continue;
                    boolean removable = i > 0;
                    String label = removable ? "USB / Matcher wallpapers" : "Matcher / wallpapers";
                    scanDirectoryTree(d, label, removable, 0, out, seenKeys);
                }
            }
        } catch (RuntimeException ignored) {
        }

        if (hasImagePermission(app)) {
            // 2. MediaStore Images index (scoped-storage safe across internal & mounted USB drives)
            scanMediaStore(app, out, seenKeys);

            // 3. Direct scan of mounted USB drives & public Pictures/Wallpapers/Download/DCIM directories
            scanMountedVolumes(app, out, seenKeys);
        }

        out.sort(Comparator.comparing(e -> e.title.toLowerCase(Locale.ROOT)));
        return out;
    }

    private static void scanMediaStore(Context ctx, List<PhotoEntry> out, Set<String> seenKeys) {
        String[] projection = {
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Images.Media.DATA,
                MediaStore.Images.Media.SIZE,
                MediaStore.Images.Media.DATE_MODIFIED
        };
        try (Cursor c = ctx.getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                MediaStore.Images.Media.DISPLAY_NAME + " ASC")) {
            if (c == null) return;
            int idCol = c.getColumnIndex(MediaStore.Images.Media._ID);
            int nameCol = c.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME);
            int bucketCol = c.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME);
            int dataCol = c.getColumnIndex(MediaStore.Images.Media.DATA);
            int sizeCol = c.getColumnIndex(MediaStore.Images.Media.SIZE);
            int modCol = c.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED);
            while (c.moveToNext() && out.size() < MAX_DIRECT_SCAN_FILES) {
                long id = idCol >= 0 ? c.getLong(idCol) : -1L;
                String name = nameCol >= 0 ? c.getString(nameCol) : null;
                long size = sizeCol >= 0 ? c.getLong(sizeCol) : 0L;
                if (id < 0 || !isSupportedImageName(name) || (size > 0 && size < MIN_IMAGE_BYTES)) continue;
                String dataPath = dataCol >= 0 ? c.getString(dataCol) : null;
                if (isThumbnailCachePath(dataPath)) continue;
                String dedupKey = dedupSignature(dataPath, name, size);
                if (!seenKeys.add(dedupKey)) continue;

                String bucket = bucketCol >= 0 ? c.getString(bucketCol) : null;
                boolean removable = LocalVideoCatalog.isRemovablePath(dataPath);
                String folderKey = folderKeyForPath(dataPath, bucket);
                String folderLabel = formatFolderLabel(bucket, removable);
                long mod = modCol >= 0 ? c.getLong(modCol) : 0L;
                Uri contentUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                out.add(new PhotoEntry(
                        contentUri.toString(),
                        displayTitleForFileName(name),
                        folderKey,
                        folderLabel,
                        true,
                        removable,
                        (mod * 31L) ^ size));
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static void scanMountedVolumes(Context ctx, List<PhotoEntry> out, Set<String> seenKeys) {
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
                        for (String sub : Arrays.asList("Pictures", "Wallpapers", "Download", "DCIM")) {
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
                                          List<PhotoEntry> out, Set<String> seenKeys) {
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
                if ("Android".equals(name) || "LOST.DIR".equals(name)
                        || "System Volume Information".equals(name) || ".thumbnails".equalsIgnoreCase(name)) {
                    continue;
                }
                String childLabel = depth == 0 && removable ? (label + " / " + name) : name;
                scanDirectoryTree(f, childLabel, removable, depth + 1, out, seenKeys);
            } else if (f.isFile() && f.canRead() && isSupportedImageName(name) && f.length() >= MIN_IMAGE_BYTES) {
                String abs = f.getAbsolutePath();
                String dedupKey = dedupSignature(abs, name, f.length());
                if (!seenKeys.add(dedupKey)) continue;
                out.add(new PhotoEntry(
                        abs,
                        displayTitleForFileName(name),
                        dir.getAbsolutePath(),
                        label,
                        false,
                        removable,
                        fileStamp(f)));
            }
        }
    }

    private static boolean isThumbnailCachePath(@Nullable String path) {
        if (path == null) return false;
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.contains("/.thumbnails/") || lower.contains("/android/data/");
    }

    private static long fileStamp(File f) {
        return (f.lastModified() * 31L) ^ f.length();
    }

    private static String dedupSignature(@Nullable String path, String name, long size) {
        if (path != null && !path.isEmpty()) {
            return "p:" + path.toLowerCase(Locale.ROOT);
        }
        return "n:" + name.toLowerCase(Locale.ROOT) + ":" + size;
    }

    private static String folderKeyForPath(@Nullable String dataPath, @Nullable String bucket) {
        if (dataPath != null && !dataPath.isEmpty()) {
            File parent = new File(dataPath).getParentFile();
            if (parent != null) return parent.getAbsolutePath();
        }
        return bucket != null && !bucket.isEmpty() ? bucket : "Pictures";
    }

    private static String formatFolderLabel(@Nullable String bucket, boolean removable) {
        String name = (bucket != null && !bucket.trim().isEmpty()) ? bucket.trim() : "Pictures";
        return removable ? ("USB: " + name) : name;
    }

    /** Groups discovered photos by folder; USB flash drive folders sort first. */
    static List<FolderGroup> groupFolders(List<PhotoEntry> photos) {
        if (photos == null || photos.isEmpty()) return Collections.emptyList();
        Map<String, List<PhotoEntry>> byFolder = new LinkedHashMap<>();
        for (PhotoEntry e : photos) {
            byFolder.computeIfAbsent(e.folderKey, k -> new ArrayList<>()).add(e);
        }
        List<FolderGroup> groups = new ArrayList<>(byFolder.size());
        for (Map.Entry<String, List<PhotoEntry>> entry : byFolder.entrySet()) {
            List<PhotoEntry> list = entry.getValue();
            PhotoEntry first = list.get(0);
            groups.add(new FolderGroup(entry.getKey(), first.folderLabel, first.isRemovable, list.size()));
        }
        groups.sort((a, b) -> {
            if (a.isRemovable != b.isRemovable) return a.isRemovable ? -1 : 1;
            return a.label.compareToIgnoreCase(b.label);
        });
        return groups;
    }

    /** Filters discovered photos by saved source token ("", "dir:<folderKey>", or "uri:<uri>"). */
    static List<PhotoEntry> filterPlaylist(List<PhotoEntry> all, @Nullable String sourceToken) {
        if (all == null || all.isEmpty()) return Collections.emptyList();
        String src = sourceToken == null ? "" : sourceToken.trim();
        if (src.isEmpty()) return new ArrayList<>(all);
        List<PhotoEntry> out = new ArrayList<>();
        if (src.startsWith(PREFIX_URI)) {
            String target = src.substring(PREFIX_URI.length());
            for (PhotoEntry e : all) {
                if (target.equals(e.uri)) {
                    out.add(e);
                    break;
                }
            }
            if (out.isEmpty() && !target.startsWith("content://")) {
                File f = new File(target);
                if (f.isFile() && f.canRead() && isSupportedImageName(f.getName())) {
                    String parent = f.getParent() != null ? f.getParent() : "";
                    out.add(new PhotoEntry(f.getAbsolutePath(), displayTitleForFileName(f.getName()),
                            parent, parent, false, LocalVideoCatalog.isRemovablePath(f.getAbsolutePath()),
                            fileStamp(f)));
                }
            }
        } else if (src.startsWith(PREFIX_DIR)) {
            String dirKey = src.substring(PREFIX_DIR.length());
            String prefix = dirKey.endsWith("/") ? dirKey : (dirKey + "/");
            for (PhotoEntry e : all) {
                if (dirKey.equals(e.folderKey) || e.folderKey.startsWith(prefix)) out.add(e);
            }
        }
        // Fallback cleanly to all remaining photos if a previously selected USB drive was unplugged.
        return out.isEmpty() ? new ArrayList<>(all) : out;
    }

    static List<PhotoEntry> resolvePlaylist(Context ctx) {
        List<PhotoEntry> all = scanAllPhotos(ctx);
        return filterPlaylist(all, FeaturePrefs.localPhotoSource(ctx));
    }

    @Nullable
    static PhotoEntry findByUri(List<PhotoEntry> playlist, @Nullable String uri) {
        if (playlist == null || uri == null || uri.isEmpty()) return null;
        for (PhotoEntry e : playlist) {
            if (uri.equals(e.uri)) return e;
        }
        return null;
    }

    /** Picks the next photo from a filtered playlist in sequential or shuffle order (never repeats when size >= 2). */
    @Nullable
    static PhotoEntry pickNextFromList(List<PhotoEntry> playlist, @Nullable String currentUri,
                                       String order, Random random) {
        if (playlist == null || playlist.isEmpty()) return null;
        if (playlist.size() == 1) return playlist.get(0);
        if (FeaturePrefs.LOCAL_VIDEO_ORDER_SEQUENTIAL.equalsIgnoreCase(order)) {
            int curIdx = -1;
            if (currentUri != null && !currentUri.isEmpty()) {
                for (int i = 0; i < playlist.size(); i++) {
                    if (currentUri.equals(playlist.get(i).uri)) {
                        curIdx = i;
                        break;
                    }
                }
            }
            return playlist.get((curIdx + 1) % playlist.size());
        }
        List<PhotoEntry> candidates = new ArrayList<>(playlist.size());
        for (PhotoEntry e : playlist) {
            if (currentUri == null || !currentUri.equals(e.uri)) candidates.add(e);
        }
        if (candidates.isEmpty()) candidates = playlist;
        return candidates.get(random.nextInt(candidates.size()));
    }

    /**
     * Deletes a local or writable USB/MediaStore photo entry. Returns true if removed (or already absent),
     * false if the filesystem/storage denied deletion (e.g. read-only USB drive or Android scoped-storage lock).
     */
    static boolean deletePhoto(Context ctx, @Nullable PhotoEntry entry) {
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
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            MediaStore.Images.Media.DATA + "=?",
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
