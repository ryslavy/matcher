package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Single-file JSON snapshot backup &amp; restore for the entire Matcher launcher configuration:
 * {@code config.json}, {@link FeaturePrefs}, on-TV {@code launcher_settings}, Home folders
 * ({@code folders.txt}), custom Home tile order ({@code order.txt}), App Library order,
 * and Control Center tile order. Strips private API keys &amp; tokens by default unless
 * explicitly opted in by the user.
 */
final class BackupManager {

    private static final String TAG = "BackupManager";
    static final String SCHEMA = "matcher-backup";
    static final int SCHEMA_VERSION = 1;
    static final int MAX_BACKUP_BYTES = 256 * 1024;

    private static final Set<String> SECRET_FEATURE_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            FeaturePrefs.KEY_TMDB_KEY,
            FeaturePrefs.KEY_WATCHMODE_KEY,
            FeaturePrefs.KEY_TRAKT_CLIENT_ID,
            FeaturePrefs.KEY_TRAKT_ACCESS_TOKEN,
            FeaturePrefs.KEY_TRAKT_REFRESH_TOKEN,
            FeaturePrefs.KEY_TRAKT_EXPIRES_AT,
            FeaturePrefs.KEY_PLEX_TOKEN,
            FeaturePrefs.KEY_HA_TOKEN,
            FeaturePrefs.KEY_IMMICH_KEY
    )));

    private static final Set<String> EPHEMERAL_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            FeaturePrefs.KEY_REVISION,
            FeaturePrefs.KEY_JUST_UPDATED_VER,
            FeaturePrefs.KEY_UPDATER_AVAIL_TAG,
            FeaturePrefs.KEY_UPDATER_LAUNCHER_AVAIL,
            FeaturePrefs.KEY_UPDATER_ADDON_AVAIL_COUNT,
            FeaturePrefs.KEY_UPDATER_LAST_CHECK_MS,
            FeaturePrefs.KEY_LAST_STOCK_LAUNCHER,
            FeaturePrefs.KEY_LAST_SCREENSAVER,
            FeaturePrefs.KEY_WEATHER_ADDON_CITY,
            FeaturePrefs.KEY_WEATHER_ADDON_LAT,
            FeaturePrefs.KEY_WEATHER_ADDON_LON,
            FeaturePrefs.KEY_CUSTOM_FONT_NAME,
            FeaturePrefs.KEY_LOCAL_PHOTO_SOURCE,
            FeaturePrefs.KEY_LOCAL_VIDEO_SOURCE,
            FeaturePrefs.KEY_DOCK_OVERFLOW_HINT_SHOWN,
            Config.SETTINGS_REVISION_KEY
    )));

    private BackupManager() { }

    static boolean isSecretFeatureKey(@Nullable String key) {
        return key != null && SECRET_FEATURE_KEYS.contains(key);
    }

    static boolean isEphemeralKey(@Nullable String key) {
        return key != null && EPHEMERAL_KEYS.contains(key);
    }

    /** Pure-JVM filter removing ephemeral counters and (by default) private API keys/tokens. */
    static Map<String, Object> filterPrefsForExport(@Nullable Map<String, ?> all, boolean includeSecrets) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (all == null) return out;
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (k == null || v == null || isEphemeralKey(k)) continue;
            if (!includeSecrets && isSecretFeatureKey(k)) continue;
            out.put(k, v);
        }
        return out;
    }

    /** Pure-JVM typed serializer for SharedPreferences entries (preserves String/Boolean/Int/Long/Float/StringSet). */
    static JSONObject serializePrefsMap(@Nullable Map<String, ?> map) throws JSONException {
        JSONObject out = new JSONObject();
        if (map == null) return out;
        for (Map.Entry<String, ?> e : map.entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (k == null || v == null) continue;
            JSONObject entry = new JSONObject();
            if (v instanceof Boolean) {
                entry.put("t", "b");
                entry.put("v", v);
            } else if (v instanceof Integer) {
                entry.put("t", "i");
                entry.put("v", ((Integer) v).intValue());
            } else if (v instanceof Long) {
                entry.put("t", "l");
                entry.put("v", ((Long) v).longValue());
            } else if (v instanceof Float) {
                entry.put("t", "f");
                entry.put("v", ((Float) v).doubleValue());
            } else if (v instanceof String) {
                entry.put("t", "s");
                entry.put("v", v);
            } else if (v instanceof Set<?>) {
                entry.put("t", "set");
                JSONArray arr = new JSONArray();
                for (Object item : (Set<?>) v) {
                    if (item != null) arr.put(String.valueOf(item));
                }
                entry.put("v", arr);
            } else {
                continue;
            }
            out.put(k, entry);
        }
        return out;
    }

    /** Pure-JVM typed deserializer matching {@link #serializePrefsMap(Map)}. */
    static Map<String, Object> deserializePrefsMap(@Nullable JSONObject obj) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (obj == null) return out;
        Iterator<String> it = obj.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (k == null || k.isEmpty() || isEphemeralKey(k)) continue;
            JSONObject entry = obj.optJSONObject(k);
            if (entry == null) continue;
            String t = entry.optString("t", "");
            switch (t) {
                case "b":
                    out.put(k, entry.optBoolean("v", false));
                    break;
                case "i":
                    out.put(k, entry.optInt("v", 0));
                    break;
                case "l":
                    out.put(k, entry.optLong("v", 0L));
                    break;
                case "f":
                    out.put(k, (float) entry.optDouble("v", 0.0));
                    break;
                case "s":
                    out.put(k, entry.optString("v", ""));
                    break;
                case "set": {
                    JSONArray arr = entry.optJSONArray("v");
                    Set<String> set = new HashSet<>();
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            String s = arr.optString(i, null);
                            if (s != null) set.add(s);
                        }
                    }
                    out.put(k, set);
                    break;
                }
                default:
                    break;
            }
        }
        return out;
    }

    /** Pure-JVM header check before applying any imported snapshot. Returns null when valid. */
    @Nullable
    static String validateSnapshotHeader(@Nullable JSONObject root) {
        if (root == null) return "Empty backup JSON.";
        return validateSchemaVersion(root.optString("schema", ""), root.optInt("version", -1));
    }

    /** Pure-JVM validator usable in host unit tests without Android org.json stubs. */
    @Nullable
    static String validateSchemaVersion(@Nullable String schema, int version) {
        if (!SCHEMA.equals(schema)) {
            return "Not a Matcher backup file (expected schema '" + SCHEMA + "').";
        }
        if (version != SCHEMA_VERSION) {
            return "Unsupported backup version: " + version;
        }
        return null;
    }

    static byte[] exportSnapshot(Context ctx, boolean includeSecrets) throws IOException {
        Context app = ctx.getApplicationContext();
        try {
            JSONObject root = new JSONObject();
            root.put("schema", SCHEMA);
            root.put("version", SCHEMA_VERSION);
            root.put("appVersion", SelfUpdater.installedVersionName(app));
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
            root.put("createdAt", fmt.format(new Date()));
            root.put("includesSecrets", includeSecrets);

            // 1. External config.json (if present)
            File cfgDir = Config.dir(app);
            File cfgFile = cfgDir != null ? new File(cfgDir, Config.FILE_NAME) : null;
            if (cfgFile != null && cfgFile.isFile() && cfgFile.length() > 0 && cfgFile.length() <= 64 * 1024) {
                String rawCfg = readUtf8File(cfgFile);
                if (rawCfg != null && !rawCfg.trim().isEmpty()) {
                    try {
                        root.put("configJson", new JSONObject(rawCfg));
                    } catch (JSONException ignored) {
                    }
                }
            }

            // 2. FeaturePrefs (secrets stripped unless opted in)
            Map<String, Object> feat = filterPrefsForExport(FeaturePrefs.prefs(app).getAll(), includeSecrets);
            root.put("featurePrefs", serializePrefsMap(feat));

            // 3. On-TV launcher_settings (columns, rows, dock opacity, wallpaper choice, clock format, etc.)
            SharedPreferences launcherPrefs = app.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
            root.put("launcherSettings", serializePrefsMap(filterPrefsForExport(launcherPrefs.getAll(), true)));

            // 4. Home folders (folders.txt — always emit key so clean snapshots reset target folders)
            List<Folders.Folder> folders = Folders.load(app);
            root.put("foldersTxt", folders.isEmpty() ? "" : Folders.encode(folders));

            // 5. Custom Home tile order (order.txt — always emit key so clean snapshots reset target order)
            Order order = Order.load(Order.file(app));
            root.put("orderTxt", order != null ? Order.encode(order) : "");

            // 6. App Library order
            String libOrder = app.getSharedPreferences(AppLibraryDialog.ORDER_PREFS, Context.MODE_PRIVATE)
                    .getString(AppLibraryDialog.ORDER_KEY, "");
            root.put("libraryOrder", libOrder != null ? libOrder : "");

            // 7. Control Center tile order
            String ccOrder = app.getSharedPreferences(QuickSettingsActivity.PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(QuickSettingsActivity.KEY_TILE_ORDER, "");
            root.put("quickSettingsOrder", ccOrder != null ? ccOrder : "");

            // 8. Explicit Home additions & removals (controls which apps appear on Home vs App Library only)
            Set<String> libAdded = LibraryApps.load(app);
            Set<String> libRemoved = LibraryApps.loadRemoved(app);
            root.put("libraryAppsTxt", LibraryApps.encode(libAdded));
            root.put("libraryRemovedTxt", LibraryApps.encode(libRemoved));

            return (root.toString(2) + "\n").getBytes(StandardCharsets.UTF_8);
        } catch (JSONException e) {
            throw new IOException("Failed to build backup JSON: " + e.getMessage());
        }
    }

    /**
     * Validates and applies a Matcher full backup snapshot. Preserves existing secret tokens on TV
     * when importing a secret-free snapshot. Returns a human-readable summary on success.
     */
    static String importSnapshot(Context ctx, String rawJson) throws IOException {
        Context app = ctx.getApplicationContext();
        JSONObject root;
        try {
            root = new JSONObject(rawJson);
        } catch (JSONException e) {
            throw new IOException("Invalid JSON: " + e.getMessage());
        }
        String headerErr = validateSnapshotHeader(root);
        if (headerErr != null) throw new IOException(headerErr);

        boolean includesSecrets = root.optBoolean("includesSecrets", false);
        Map<String, Object> featEntries = deserializePrefsMap(root.optJSONObject("featurePrefs"));
        // Validate any LAN/HTTPS server URLs before writing anything.
        for (String urlKey : new String[]{FeaturePrefs.KEY_HA_URL, FeaturePrefs.KEY_IMMICH_URL, FeaturePrefs.KEY_PLEX_URL}) {
            Object val = featEntries.get(urlKey);
            if (val instanceof String) {
                String u = ((String) val).trim();
                if (!u.isEmpty() && !FeaturePrefs.isAllowedServerUrl(u)) {
                    throw new IOException("Blocked unsafe URL in backup for " + urlKey);
                }
            }
        }

        List<String> parts = new ArrayList<>();

        // 1. config.json
        JSONObject cfgObj = root.optJSONObject("configJson");
        if (cfgObj != null) {
            File dir = Config.dir(app);
            if (dir != null && (dir.exists() || dir.mkdirs())) {
                try {
                    writeAtomicUtf8(new File(dir, Config.FILE_NAME), cfgObj.toString(2) + "\n");
                } catch (JSONException e) {
                    throw new IOException("Failed to serialize config.json: " + e.getMessage());
                }
                parts.add("config.json");
            }
        }

        // 2. FeaturePrefs (preserve local secrets if the backup intentionally excluded secrets)
        if (root.has("featurePrefs")) {
            SharedPreferences fp = FeaturePrefs.prefs(app);
            Map<String, Object> preservedSecrets = new LinkedHashMap<>();
            if (!includesSecrets) {
                for (Map.Entry<String, ?> e : fp.getAll().entrySet()) {
                    if (isSecretFeatureKey(e.getKey()) && e.getValue() != null) {
                        preservedSecrets.put(e.getKey(), e.getValue());
                    }
                }
            }
            SharedPreferences.Editor ed = fp.edit().clear();
            applyMapToEditor(ed, featEntries);
            if (!includesSecrets) {
                applyMapToEditor(ed, preservedSecrets);
            }
            ed.apply();
            parts.add(featEntries.size() + " feature prefs");
        }

        // 3. On-TV launcher_settings (stamp current theme signature AFTER writing config.json so
        // Config.syncThemeChoices() never mistakes the restored file timestamp for a fresh theme push
        // and wipes columns=7 / rows / wallpaper / dock_opacity / clock_format!)
        String currentThemeSig = Config.currentThemeSignature(app);
        Map<String, Object> launcherEntries = deserializePrefsMap(root.optJSONObject("launcherSettings"));
        if (!launcherEntries.isEmpty()) {
            SharedPreferences lp = app.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = lp.edit().clear();
            applyMapToEditor(ed, launcherEntries);
            ed.putString(Config.THEME_SIGNATURE_KEY, currentThemeSig);
            ed.putLong(Config.SETTINGS_REVISION_KEY, System.currentTimeMillis());
            ed.commit();
            parts.add(launcherEntries.size() + " layout prefs");
        } else {
            SharedPreferences lp = app.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
            lp.edit()
                    .putString(Config.THEME_SIGNATURE_KEY, currentThemeSig)
                    .putLong(Config.SETTINGS_REVISION_KEY,
                            lp.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L)
                    .commit();
        }
        Config.invalidateCache();

        // 4. Folders
        if (root.has("foldersTxt")) {
            String foldersTxt = root.optString("foldersTxt", "");
            List<Folders.Folder> decoded = Folders.decode(foldersTxt);
            Folders.save(app, decoded);
            if (!decoded.isEmpty()) parts.add(decoded.size() + " folders");
        }

        // 5. Explicit Home vs App Library visibility (library_apps.txt & library_home_removed.txt)
        if (root.has("libraryAppsTxt") || root.has("libraryRemovedTxt")) {
            Set<String> added = Collections.emptySet();
            Set<String> removed = Collections.emptySet();
            try {
                added = LibraryApps.decode(root.optString("libraryAppsTxt", ""));
            } catch (IllegalArgumentException ignored) {
            }
            try {
                removed = LibraryApps.decode(root.optString("libraryRemovedTxt", ""));
            } catch (IllegalArgumentException ignored) {
            }
            LibraryApps.replaceAll(app, added, removed);
            parts.add("Home apps");
        }

        // 6. Home tile order (re-bind dock key to active restored Config so tile positions always apply!)
        if (root.has("orderTxt")) {
            String orderTxt = root.optString("orderTxt", "");
            if (orderTxt.trim().isEmpty()) {
                File orderFile = Order.file(app);
                if (orderFile.exists()) //noinspection ResultOfMethodCallIgnored
                    orderFile.delete();
            } else {
                Order decoded = Order.decode(orderTxt);
                if (decoded != null) {
                    Config restoredCfg = Config.load(app);
                    Order rebound = new Order(Order.dockKey(restoredCfg.dockApps), decoded.keys, decoded.docked);
                    Order.save(Order.file(app), rebound);
                    parts.add("tile order");
                }
            }
        }

        // 7. App Library order
        if (root.has("libraryOrder")) {
            String libOrder = root.optString("libraryOrder", "");
            app.getSharedPreferences(AppLibraryDialog.ORDER_PREFS, Context.MODE_PRIVATE)
                    .edit().putString(AppLibraryDialog.ORDER_KEY, libOrder).apply();
            parts.add("library order");
        }

        // 8. Control Center tile order
        if (root.has("quickSettingsOrder")) {
            String ccOrder = root.optString("quickSettingsOrder", "");
            app.getSharedPreferences(QuickSettingsActivity.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString(QuickSettingsActivity.KEY_TILE_ORDER, ccOrder).apply();
            parts.add("Control Center");
        }

        FeaturePrefs.bumpRevision(app);
        Config.invalidateCache();
        Config resyncedCfg = Config.load(app);
        boolean safeMode = CrashWatchdog.isSafeModeActive(app);
        ExpressiveGlass.setGlassStyle(FeaturePrefs.resolveGlassStyle(app));
        ExpressiveGlass.setGlassOpacity(resyncedCfg.dockOpacity);
        ExpressiveGlass.setGlassFrostedFillEnabled(FeaturePrefs.isGlassFrostedFillEnabled(app));
        ExpressiveGlass.setSharpCornersEnabled(FeaturePrefs.isSharpCornersEnabled(app));
        ExpressiveGlass.setHomeLiquidOpticsEnabled(!safeMode && FeaturePrefs.isHomeLiquidOpticsEnabled(app));
        ExpressiveGlass.setHomeBackdropBlurEnabled(!safeMode && FeaturePrefs.isHomeBackdropBlurEnabled(app));
        ExpressiveGlass.setNestedMenuBlurEnabled(!safeMode && FeaturePrefs.isNestedMenuBlurEnabled(app));
        ExpressiveGlass.setLiveMotionRefractionEnabled(
                !safeMode && resyncedCfg.animations && !resyncedCfg.reducedMotion
                        && FeaturePrefs.isLiveMotionRefractionEnabled(app));
        ExpressiveGlass.setRefractResolutionTier(safeMode ? 0 : FeaturePrefs.refractResolutionTier(app));
        ExpressiveGlass.setRefractHomeHz(FeaturePrefs.refractHomeHz(app));
        ExpressiveGlass.setRefractModalHz(FeaturePrefs.refractModalHz(app));
        ExpressiveGlass.setRefractBehindHz(FeaturePrefs.refractBehindHz(app));
        ExpressiveGlass.setRefractBasicHz(FeaturePrefs.refractBasicHz(app));
        Motion.setWindowAnimationStyle(FeaturePrefs.resolveWindowAnimationStyle(app));
        UiClickSound.refreshEnabled(app);
        HomeKeyService.reloadRemoteKeys();
        ImmichSyncManager.scheduleIfEnabled(app);
        SelfUpdater.scheduleWeeklyIfEnabled(app);
        MainActivity.requestGracefulReload(app, true);

        if (parts.isEmpty()) return "Backup restored.";
        StringBuilder sb = new StringBuilder("Backup restored: ");
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void applyMapToEditor(SharedPreferences.Editor ed, Map<String, Object> entries) {
        for (Map.Entry<String, Object> e : entries.entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (k == null || v == null) continue;
            if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
            else if (v instanceof Integer) ed.putInt(k, (Integer) v);
            else if (v instanceof Long) ed.putLong(k, (Long) v);
            else if (v instanceof Float) ed.putFloat(k, (Float) v);
            else if (v instanceof String) ed.putString(k, (String) v);
            else if (v instanceof Set<?>) ed.putStringSet(k, new HashSet<>((Set<String>) v));
        }
    }

    @Nullable
    private static String readUtf8File(File f) {
        try (FileInputStream fis = new FileInputStream(f)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toString("UTF-8");
        } catch (IOException e) {
            Log.w(TAG, "Unable to read " + f.getName(), e);
            return null;
        }
    }

    private static void writeAtomicUtf8(File dst, String content) throws IOException {
        File tmp = new File(dst.getPath() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.getFD().sync();
        }
        if (dst.exists()) //noinspection ResultOfMethodCallIgnored
            dst.delete();
        if (!tmp.renameTo(dst)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("Could not write " + dst.getName());
        }
    }
}
