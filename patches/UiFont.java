package com.gathin.tvhome;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Typeface;
import android.os.Build;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.InflateException;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The typeface behind one of the font_* strings in res/values/fonts.xml, for views built in code. The string
 * points at a bundled font, or, in locales Outfit can't draw (values-vi), names a system family (#833).
 *
 * <p>A theme or Launcher Settings can swap the UI font ("font" in config.json, ui_font in config.xml, or
 * FeaturePrefs override): "outfit" (the default), "inter" (bundled variable Inter with optical sizing,
 * SIL OFL 1.1), "manrope" (bundled, SIL OFL 1.1), "system" (the TV's own sans-serif), or "custom"
 * (Bring Your Own Font — any user-supplied .ttf/.otf in the theme folder or uploaded via Phone QR Setup).
 * Every font_* role keeps its weight. Views built in code follow through {@link #get} and {@link #family};
 * layout XML through {@link #install}, a LayoutInflater factory that is only installed while a non-default
 * font is chosen, so the default look and its inflation cost stay exactly as they were.
 */
final class UiFont {

    static final String OUTFIT = "outfit";
    static final String INTER = "inter";
    static final String MANROPE = "manrope";
    static final String SYSTEM = "system";
    static final String CUSTOM = "custom";

    static final String CUSTOM_FONT_FILE = "custom-font.ttf";
    static final String[] CUSTOM_FONT_CANDIDATES = {
            CUSTOM_FONT_FILE, "custom-font.otf", "font.ttf", "font.otf"
    };
    static final int MAX_CUSTOM_FONT_BYTES = 35 * 1024 * 1024;

    private static final int SFNT_HEADER_READ_LIMIT = 12 + 512 * 16;

    /** The active UI font, refreshed whenever Config builds a new configuration; null before the first load. */
    private static volatile String current;

    private static final Object CUSTOM_LOCK = new Object();
    private static String cachedCustomStamp = "";
    private static boolean cachedCustomIsVariable;
    private static boolean cachedCustomHasOpsz;
    private static final Map<String, Typeface> CUSTOM_CACHE = new HashMap<>();

    private UiFont() {}

    /** A known font name, or outfit (the default) for anything else, so a typo never breaks Home. */
    static String choice(@Nullable String value) {
        String c = choiceOrEmpty(value);
        return c.isEmpty() ? OUTFIT : c;
    }

    /** A known font name, or empty string when unset/unknown (used for optional FeaturePrefs overrides). */
    static String choiceOrEmpty(@Nullable String value) {
        if (value == null) return "";
        String v = value.trim().toLowerCase(Locale.US);
        switch (v) {
            case OUTFIT:
                return OUTFIT;
            case INTER:
                return INTER;
            case MANROPE:
                return MANROPE;
            case SYSTEM:
                return SYSTEM;
            case CUSTOM:
                return CUSTOM;
            default:
                return "";
        }
    }

    /** Target CSS/OpenType weight for each font_* role. */
    static int weightForRole(@Nullable String role) {
        if (role == null) return 400;
        switch (role) {
            case "font_body":
            case "font_extralight":
                return 200;
            case "font_light":
                return 300;
            case "font_medium":
                return 500;
            default:
                return 400;
        }
    }

    /** The system family standing in for a font_* role under "system", matched by the role's weight. */
    static String systemFamily(@Nullable String role) {
        if (role == null) return "sans-serif";
        switch (role) {
            case "font_body":       // Outfit's default instance, weight 100
            case "font_extralight":
                return "sans-serif-thin";
            case "font_light":
                return "sans-serif-light";
            case "font_medium":
                return "sans-serif-medium";
            default:
                return "sans-serif";
        }
    }

    /** The font_* role a bundled Outfit font resource stands for, or null for any other font. */
    @Nullable
    static String roleOfOutfit(@Nullable String fontEntryName) {
        if (fontEntryName == null) return null;
        switch (fontEntryName) {
            case "outfit":
                return "font_body";
            case "outfit_extralight":
                return "font_extralight";
            case "outfit_light":
                return "font_light";
            case "outfit_regular":
                return "font_regular";
            case "outfit_medium":
                return "font_medium";
            default:
                return null;
        }
    }

    /** Pure-JVM validation of TrueType (.ttf) or OpenType CFF (.otf) SFNT magic & table directory bounds. */
    static boolean isValidFontMagic(@Nullable byte[] b) {
        return isValidFontHeader(b, b == null ? 0 : b.length);
    }

    /** Validates SFNT magic & table directory bounds by reading only the file header (zero full-file heap load). */
    static boolean isValidFontFile(@Nullable File file) {
        if (file == null || !file.isFile() || file.length() < 12L) return false;
        int toRead = (int) Math.min(file.length(), SFNT_HEADER_READ_LIMIT);
        byte[] buf = new byte[toRead];
        try (FileInputStream fis = new FileInputStream(file)) {
            int off = 0;
            while (off < toRead) {
                int got = fis.read(buf, off, toRead - off);
                if (got < 0) break;
                off += got;
            }
            return isValidFontHeader(buf, off);
        } catch (IOException e) {
            return false;
        }
    }

    /** Builds OpenType variation settings string for a role, adding optical sizing (opsz) when the font declares it. */
    static String variationSettingsForRole(@Nullable String role, boolean hasOpsz) {
        int weight = weightForRole(role);
        if (!hasOpsz) return "'wght' " + weight;
        int opsz;
        if ("font_body".equals(role) || "font_extralight".equals(role)) opsz = 32;
        else if ("font_light".equals(role)) opsz = 28;
        else opsz = 17;
        return "'wght' " + weight + ", 'opsz' " + opsz;
    }

    /** Detects whether a variable font's fvar table declares the optical-size ('opsz') axis. */
    static boolean hasOpticalSizeAxis(@Nullable File file) {
        if (file == null || !file.isFile() || file.length() < 32L) return false;
        int toRead = (int) Math.min(file.length(), SFNT_HEADER_READ_LIMIT);
        byte[] buf = new byte[toRead];
        try (FileInputStream fis = new FileInputStream(file)) {
            int off = 0;
            while (off < toRead) {
                int got = fis.read(buf, off, toRead - off);
                if (got < 0) break;
                off += got;
            }
            if (!isValidFontHeader(buf, off)) return false;
            int numTables = ((buf[4] & 0xFF) << 8) | (buf[5] & 0xFF);
            long fvarOff = -1L;
            long fvarLen = 0L;
            for (int i = 0; i < numTables; i++) {
                int o = 12 + i * 16;
                if (buf[o] == 'f' && buf[o + 1] == 'v' && buf[o + 2] == 'a' && buf[o + 3] == 'r') {
                    fvarOff = ((buf[o + 8] & 0xFFL) << 24) | ((buf[o + 9] & 0xFFL) << 16)
                            | ((buf[o + 10] & 0xFFL) << 8) | (buf[o + 11] & 0xFFL);
                    fvarLen = ((buf[o + 12] & 0xFFL) << 24) | ((buf[o + 13] & 0xFFL) << 16)
                            | ((buf[o + 14] & 0xFFL) << 8) | (buf[o + 15] & 0xFFL);
                    break;
                }
            }
            if (fvarOff < 12L || fvarLen < 16L || fvarOff + 16L > file.length()) return false;
            int readLen = (int) Math.min(fvarLen, 1024L);
            byte[] fvar = new byte[readLen];
            try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(file, "r")) {
                raf.seek(fvarOff);
                raf.readFully(fvar);
            }
            int axesOff = ((fvar[4] & 0xFF) << 8) | (fvar[5] & 0xFF);
            int axisCount = ((fvar[8] & 0xFF) << 8) | (fvar[9] & 0xFF);
            int axisSize = ((fvar[10] & 0xFF) << 8) | (fvar[11] & 0xFF);
            if (axisSize < 16 || axisCount <= 0 || axisCount > 32) return false;
            for (int i = 0; i < axisCount; i++) {
                int ao = axesOff + i * axisSize;
                if (ao + 4 > fvar.length) break;
                if (fvar[ao] == 'o' && fvar[ao + 1] == 'p' && fvar[ao + 2] == 's' && fvar[ao + 3] == 'z') {
                    return true;
                }
            }
            return false;
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean isValidFontHeader(@Nullable byte[] b, int len) {
        if (b == null || len < 12 || len > b.length) return false;
        boolean ttf = (b[0] == 0x00 && b[1] == 0x01 && b[2] == 0x00 && b[3] == 0x00)
                || (b[0] == 't' && b[1] == 'r' && b[2] == 'u' && b[3] == 'e')
                || (b[0] == 't' && b[1] == 'y' && b[2] == 'p' && b[3] == '1');
        boolean otf = (b[0] == 'O' && b[1] == 'T' && b[2] == 'T' && b[3] == 'O');
        if (!ttf && !otf) return false;
        int numTables = ((b[4] & 0xFF) << 8) | (b[5] & 0xFF);
        return numTables >= 1 && numTables <= 512 && (12 + numTables * 16) <= len;
    }

    /** Pure-JVM detector for OpenType variable fonts (presence of the {@code fvar} table in the SFNT directory). */
    static boolean hasVariableAxisTable(@Nullable byte[] b) {
        return hasVariableAxisTableInHeader(b, b == null ? 0 : b.length);
    }

    private static boolean hasVariableAxisTableInHeader(@Nullable byte[] b, int len) {
        if (!isValidFontHeader(b, len)) return false;
        int numTables = ((b[4] & 0xFF) << 8) | (b[5] & 0xFF);
        for (int i = 0; i < numTables; i++) {
            int off = 12 + i * 16;
            if (b[off] == 'f' && b[off + 1] == 'v' && b[off + 2] == 'a' && b[off + 3] == 'r') {
                return true;
            }
        }
        return false;
    }

    static boolean hasVariableAxisTable(@Nullable File file) {
        if (file == null || !file.isFile()) return false;
        int toRead = (int) Math.min(file.length(), SFNT_HEADER_READ_LIMIT);
        if (toRead < 12) return false;
        byte[] buf = new byte[toRead];
        try (FileInputStream fis = new FileInputStream(file)) {
            int off = 0;
            while (off < toRead) {
                int got = fis.read(buf, off, toRead - off);
                if (got < 0) break;
                off += got;
            }
            return hasVariableAxisTableInHeader(buf, off);
        } catch (IOException e) {
            return false;
        }
    }

    /** Cleans a user-supplied filename for display in Settings and QR Phone Setup. */
    static String sanitizeFontFilename(@Nullable String raw) {
        if (raw == null) return CUSTOM_FONT_FILE;
        String s = raw.trim();
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0) s = s.substring(slash + 1);
        StringBuilder sb = new StringBuilder(Math.min(48, s.length()));
        for (int i = 0; i < s.length() && sb.length() < 48; i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '-' || c == '_' || c == ' ') {
                sb.append(c);
            }
        }
        String clean = sb.toString().trim();
        return clean.isEmpty() ? CUSTOM_FONT_FILE : clean;
    }

    @Nullable
    static File customFontFile(Context context) {
        return customFontFileInDir(Config.dir(context));
    }

    @Nullable
    static File customFontFileInDir(@Nullable File dir) {
        if (dir == null || !dir.isDirectory()) return null;
        for (String name : CUSTOM_FONT_CANDIDATES) {
            File f = new File(dir, name);
            if (f.isFile() && f.canRead() && f.length() >= 128L) {
                return f;
            }
        }
        return null;
    }

    static boolean hasCustomFont(Context context) {
        return customFontFile(context) != null;
    }

    /** Non-zero fingerprint when a custom font file exists, changing whenever it is replaced or deleted. */
    static long customFontStamp(@Nullable File dir) {
        File f = customFontFileInDir(dir);
        if (f == null) return 0L;
        long stamp = f.lastModified() ^ (f.length() * 131071L) ^ (((long) f.getName().hashCode()) << 32);
        return stamp == 0L ? 1L : stamp;
    }

    static void invalidateCustomCache() {
        synchronized (CUSTOM_LOCK) {
            cachedCustomStamp = "";
            cachedCustomIsVariable = false;
            cachedCustomHasOpsz = false;
            CUSTOM_CACHE.clear();
        }
    }

    /** Verifies Android's native Typeface loader can decode a staged font file before committing it. */
    static boolean testLoadCustomFile(@Nullable File file) {
        if (file == null || !file.isFile()) return false;
        try {
            return new Typeface.Builder(file).build() != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Called by Config for every configuration it builds. */
    static void remember(String choice) {
        current = choice(choice);
    }

    static String current(Context context) {
        String c = current;
        if (c == null) {
            Config.load(context); // remembers the active font
            c = current;
        }
        return c == null ? OUTFIT : c;
    }

    static Typeface get(Context context, int fontString) {
        Resources res = context.getResources();
        TypedValue value = new TypedValue();
        res.getValue(fontString, value, true);
        String name = String.valueOf(value.string);
        String choice = current(context);
        if (!name.startsWith("res/") && !INTER.equals(choice) && !CUSTOM.equals(choice)) {
            return Typeface.create(name, Typeface.NORMAL); // locale fallback (e.g. values-vi for Outfit/Manrope)
        }
        Typeface themed = themed(context, choice, res.getResourceEntryName(fontString));
        if (themed != null) return themed;
        if (!name.startsWith("res/")) return Typeface.create(name, Typeface.NORMAL);
        return res.getFont(value.resourceId);
    }

    /**
     * Returns the typeface for an explicit font choice without changing the active global font
     * (used to render live typographic previews inside the UI Font picker).
     */
    static Typeface preview(Context context, String fontChoice, int fontString) {
        Resources res = context.getResources();
        String role = res.getResourceEntryName(fontString);
        String normalized = choice(fontChoice);
        if (!OUTFIT.equals(normalized)) {
            Typeface tf = themed(context, normalized, role);
            if (tf != null) return tf;
        }
        TypedValue value = new TypedValue();
        res.getValue(fontString, value, true);
        String name = String.valueOf(value.string);
        if (!name.startsWith("res/")) return Typeface.create(name, Typeface.NORMAL);
        return res.getFont(value.resourceId);
    }

    /**
     * For views that name a system family themselves ("sans-serif-medium"): that family under the default font,
     * or the chosen UI font for the given font_* role once a non-default font is picked.
     */
    static Typeface family(Context context, String family, int fontString) {
        if (OUTFIT.equals(current(context))) return Typeface.create(family, Typeface.NORMAL);
        return get(context, fontString);
    }

    /**
     * Live-updates TextViews in an open sheet (such as Launcher Settings) when the user switches UI font,
     * avoiding a jarring Activity teardown while preserving focus and glass blur.
     */
    static void reapplyTree(Context context, @Nullable View root) {
        if (context == null || root == null) return;
        if (Boolean.TRUE.equals(root.getTag(R.id.ui_font_preview_locked))) return;
        if (root instanceof TextView) {
            TextView tv = (TextView) root;
            int roleRes = resolveRoleStringRes(tv);
            tv.setTypeface(get(context, roleRes));
            return;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                reapplyTree(context, vg.getChildAt(i));
            }
        }
    }

    private static int resolveRoleStringRes(TextView tv) {
        Object tag = tv.getTag(R.id.ui_font_role);
        if (tag instanceof String) {
            switch ((String) tag) {
                case "font_body":
                    return R.string.font_body;
                case "font_extralight":
                    return R.string.font_extralight;
                case "font_light":
                    return R.string.font_light;
                case "font_regular":
                    return R.string.font_regular;
                case "font_medium":
                    return R.string.font_medium;
                default:
                    break;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface tf = tv.getTypeface();
            if (tf != null) {
                int w = tf.getWeight();
                if (w <= 250) return R.string.font_extralight;
                if (w <= 350) return R.string.font_light;
                if (w >= 450) return R.string.font_medium;
                return R.string.font_regular;
            }
        }
        return R.string.font_medium;
    }

    @Nullable
    private static Typeface themed(Context context, String role) {
        return themed(context, current(context), role);
    }

    @Nullable
    private static Typeface themed(Context context, String choice, @Nullable String role) {
        if (role == null || OUTFIT.equals(choice)) return null;
        if (SYSTEM.equals(choice)) return Typeface.create(systemFamily(role), Typeface.NORMAL);
        if (CUSTOM.equals(choice)) return loadCustom(context, role);
        int id = INTER.equals(choice) ? inter(role) : manrope(role);
        return id == 0 ? null : context.getResources().getFont(id);
    }

    @Nullable
    private static Typeface loadCustom(Context context, String role) {
        File file = customFontFile(context);
        if (file == null) return null;
        String stamp = file.getAbsolutePath() + "|" + file.lastModified() + "|" + file.length();
        boolean isVar;
        boolean hasOpsz;
        synchronized (CUSTOM_LOCK) {
            if (!stamp.equals(cachedCustomStamp)) {
                CUSTOM_CACHE.clear();
                cachedCustomStamp = stamp;
                cachedCustomIsVariable = hasVariableAxisTable(file);
                cachedCustomHasOpsz = cachedCustomIsVariable && hasOpticalSizeAxis(file);
            } else {
                Typeface hit = CUSTOM_CACHE.get(role);
                if (hit != null) return hit;
            }
            isVar = cachedCustomIsVariable;
            hasOpsz = cachedCustomHasOpsz;
        }
        int weight = weightForRole(role);
        Typeface built = null;
        try {
            if (isVar) {
                built = new Typeface.Builder(file)
                        .setFontVariationSettings(variationSettingsForRole(role, hasOpsz))
                        .build();
                if (built == null && hasOpsz) {
                    built = new Typeface.Builder(file)
                            .setFontVariationSettings(variationSettingsForRole(role, false))
                            .build();
                }
            }
            if (built == null) {
                Typeface base = new Typeface.Builder(file).build();
                if (base != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    built = Typeface.create(base, weight, false);
                } else {
                    built = base;
                }
            }
        } catch (RuntimeException ignored) {
            built = null;
        }
        if (built != null) {
            synchronized (CUSTOM_LOCK) {
                if (stamp.equals(cachedCustomStamp)) {
                    CUSTOM_CACHE.put(role, built);
                }
            }
        }
        return built;
    }

    private static int inter(String role) {
        switch (role) {
            case "font_body":
            case "font_extralight":
                return R.font.inter_extralight;
            case "font_light":
                return R.font.inter_light;
            case "font_regular":
                return R.font.inter_regular;
            case "font_medium":
                return R.font.inter_medium;
            default:
                return 0;
        }
    }

    private static int manrope(String role) {
        switch (role) {
            case "font_body":       // Manrope's lightest weight is 200, the nearest to Outfit's 100
            case "font_extralight":
                return R.font.manrope_extralight;
            case "font_light":
                return R.font.manrope_light;
            case "font_regular":
                return R.font.manrope_regular;
            case "font_medium":
                return R.font.manrope_medium;
            default:
                return 0;
        }
    }

    /**
     * Lets layout XML follow the active UI font: each inflated view whose android:fontFamily (set directly or by its
     * style) is one of the Outfit roles gets the chosen font for that role. Installs nothing under the default
     * font. Works on Android 9+ (uses 4-arg createView on API 29+, 3-arg fallback on API 28).
     */
    static void install(LayoutInflater inflater, Context context) {
        if (inflater == null) return;
        if (OUTFIT.equals(current(context))) return;
        try {
            inflater.setFactory2(new Factory(inflater));
        } catch (IllegalStateException alreadySet) {
            // Another factory owns this inflater; its views keep the font from their XML.
        }
    }

    private static final class Factory implements LayoutInflater.Factory2 {
        /** The packages PhoneLayoutInflater tries for an unqualified tag. */
        private static final String[] PREFIXES = {"android.widget.", "android.view.", "android.webkit."};
        private static final int[] FONT_ATTR = {android.R.attr.fontFamily};

        private final LayoutInflater inflater;

        Factory(LayoutInflater inflater) {
            this.inflater = inflater;
        }

        @Override
        public View onCreateView(View parent, String name, Context context, AttributeSet attrs) {
            String role = roleOf(context, attrs);
            if (role == null) return null;
            Typeface face = themed(context, role);
            if (face == null) return null;
            View view = create(name, context, attrs);
            if (view instanceof TextView) {
                view.setTag(R.id.ui_font_role, role);
                ((TextView) view).setTypeface(face);
            }
            return view; // null lets the inflater create the view the normal way
        }

        @Override
        public View onCreateView(String name, Context context, AttributeSet attrs) {
            return onCreateView(null, name, context, attrs);
        }

        /** The Outfit role behind the view's fontFamily; null when it has none or names anything else. */
        private static String roleOf(Context context, AttributeSet attrs) {
            TypedArray a = context.obtainStyledAttributes(attrs, FONT_ATTR);
            try {
                TypedValue v = a.peekValue(0);
                if (v == null) return null;
                if (v.resourceId != 0) {
                    Resources res = context.getResources();
                    if ("font".equals(res.getResourceTypeName(v.resourceId))) {
                        return roleOfOutfit(res.getResourceEntryName(v.resourceId));
                    }
                }
                // Locales like values-vi alias @string/font_* to system family names ("sans-serif-light", etc.).
                // When INTER or CUSTOM is active, map those back to the matching semantic role so XML follows UiFont.
                if (v.string != null) {
                    String choice = current(context);
                    if (INTER.equals(choice) || CUSTOM.equals(choice)) {
                        switch (v.string.toString()) {
                            case "sans-serif-thin": return "font_extralight";
                            case "sans-serif-light": return "font_light";
                            case "sans-serif-medium": return "font_medium";
                            case "sans-serif": return "font_regular";
                            default: return null;
                        }
                    }
                }
                return null;
            } catch (Resources.NotFoundException e) {
                return null;
            } finally {
                a.recycle();
            }
        }

        private View create(String name, Context context, AttributeSet attrs) {
            if (name.indexOf('.') >= 0) return tryCreate(name, null, context, attrs);
            for (String prefix : PREFIXES) {
                View view = tryCreate(name, prefix, context, attrs);
                if (view != null) return view;
            }
            return null;
        }

        private View tryCreate(String name, String prefix, Context context, AttributeSet attrs) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    return inflater.createView(context, name, prefix, attrs);
                }
                return inflater.createView(name, prefix, attrs);
            } catch (ClassNotFoundException | InflateException e) {
                return null;
            }
        }
    }
}
