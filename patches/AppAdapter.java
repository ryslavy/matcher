package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * App tiles. The first {@link MainActivity#COLUMNS} positions are the pinned dock (favourites, fixed order,
 * then empty slots up to a full row, see {@link DockSlots}), then the module cards the owner chose to show
 * (by label), the rest is alphabetical.
 */
public class AppAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final String AMAZON_STORE = "com.amazon.venezia";
    private static final String AMAZON_STORE_ACTION = "com.amazon.venezia.ade.FIND_LAUNCH";

    interface TileListener {
        void onTileFocused(int position, View card);

        /** Called for a D-pad direction key on a tile. Return true when handled (focus stays put). */
        boolean onTileVerticalKey(int position, int keyCode);

        void onLibraryRequested();
        void onLibraryFocused();
        /** Hold OK on a tile: the activity shows the tile menu (move, remove from Home, app info). */
        void onTileLongPress(int position, View card);
        void onLibraryUp();
        /** A tile whose launch_actions entry is "input:<id>": switch to that TV input instead of opening an app. */
        void onOpenInput(String inputId);
        /** A folder tile was clicked: open its frosted-glass overlay. */
        void onFolderClicked(Entry folder);
        /** Horizontal scroll delta (px) inside the overflow Dock carousel so GlassView tracks smoothly. */
        default void onDockCarouselScrolled(int dx) { }
        /** Tile opacity override during reorder / dock-edit mode (default 1f). */
        default float tileAlphaFor(int logicalPos) { return 1f; }
        /** Intercepts tile clicks during reorder / dock-edit mode so mouse clicks confirm instead of launching. */
        default boolean onTileClickIntercept(int logicalPos) { return false; }
    }

    static final int VIEW_TYPE_TILE = 0;
    static final int VIEW_TYPE_LIBRARY = 1;
    static final int VIEW_TYPE_DOCK_CAROUSEL = 2;
    /** Soft cap on pinned Dock apps when horizontal overflow scrolling is enabled. */
    static final int MAX_OVERFLOW_DOCK = 16;

    static final class Entry {
        static final int APP = 0, HOME_SETTINGS = 1, CARD = 2, EMPTY = 3, FOLDER = 4;

        final int kind;
        final String label;
        final ComponentName component;
        final String pkg;
        final Drawable banner;
        final Drawable icon;
        /** Text under the tile when it is focused in the grid: the label, plus the caption for a card. */
        final String name;
        /** Folder id when kind == FOLDER, else null. */
        final String folderId;
        /** Member entries when kind == FOLDER, else empty. */
        final List<Entry> folderMembers;
        /** Ambient glow colour; 0 until sampled from the banner, or the card's accent from the start. */
        int ambient;
        /** Secondary prism accent for 2+ app folders (0 for single apps). */
        int ambientSecondary;
        /** uniform_tiles card fill, top and bottom colour; null until sampled from the icon. */
        int[] backdrop;

        Entry(String label, ComponentName component, Drawable banner, Drawable icon) {
            this(APP, label, component, banner, icon, null, 0, 0, null, Collections.emptyList());
        }

        Entry(int kind, String label, ComponentName component, Drawable banner, Drawable icon, String caption, int accent) {
            this(kind, label, component, banner, icon, caption, accent, 0, null, Collections.emptyList());
        }

        Entry(int kind, String label, ComponentName component, Drawable banner, Drawable icon, String caption,
              int accent, int secondaryAccent, String folderId, List<Entry> folderMembers) {
            this.kind = kind;
            this.label = label;
            this.component = component;
            this.pkg = component.getPackageName();
            this.banner = banner;
            this.icon = icon;
            this.name = caption == null ? label : label + " \u00B7 " + caption;
            this.ambient = accent;
            this.ambientSecondary = secondaryAccent;
            this.folderId = folderId;
            this.folderMembers = folderMembers == null ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(folderMembers));
        }
    }

    static final float FOCUS_SCALE = 1.10f;
    /** Design size of a tile (dp); tiles shrink from here when the columns don't fit, see tileWidthPx. */
    static final float DESIGN_W_DP = 180f, DESIGN_H_DP = 101f;

    /**
     * Tile width for a grid of this inner width: the cell minus room for the focus zoom and the glass
     * highlight, capped at the design size so 4 columns on a 1080p TV look exactly as before.
     */
    static int tileWidthPx(int innerWidthPx, int columns, float density) {
        int design = Math.round(DESIGN_W_DP * density);
        if (innerWidthPx <= 0 || columns <= 0) return design;
        int cell = innerWidthPx / columns;
        int fit = (int) ((cell - 12 * density) / FOCUS_SCALE);
        return Math.max(Math.round(80 * density), Math.min(design, fit));
    }

    static int tileHeightPx(int tileWidthPx) {
        return Math.round(tileWidthPx * DESIGN_H_DP / DESIGN_W_DP);
    }

    /** Height of one grid item: the tile, the name label under it and the item's own padding. */
    static int itemHeightPx(int tileHeightPx, float density) {
        return itemHeightPx(tileHeightPx, true, density);
    }

    /** The same for either layout: the plain grid (dock_row false) uses the compact spacing. */
    static int itemHeightPx(int tileHeightPx, boolean dockRow, float density) {
        return itemHeightPx(tileHeightPx, dockRow, 0, density);
    }

    /** True when vertical row spacing switches to compact (plain grid or 2+ rows below dock). */
    static boolean isCompactRows(boolean dockRow, int rowsBelowDock) {
        return !dockRow || rowsBelowDock >= 2;
    }

    static float itemExtraDp(boolean dockRow, int rowsBelowDock) {
        return isCompactRows(dockRow, rowsBelowDock) ? COMPACT_ITEM_EXTRA_DP : ITEM_EXTRA_DP;
    }

    static float titleRoomDp(int rowsBelowDock) {
        if (rowsBelowDock >= 3) return 44f;
        if (rowsBelowDock == 2) return 72f;
        return TITLE_ROOM_DP;
    }

    static float bottomRoomDp(boolean dockRow, int rowsBelowDock) {
        if (!dockRow) return COMPACT_BOTTOM_ROOM_DP;
        return rowsBelowDock >= 2 ? 14f : BOTTOM_ROOM_DP;
    }

    static int itemHeightPx(int tileHeightPx, boolean dockRow, int rowsBelowDock, float density) {
        return tileHeightPx + Math.round(itemExtraDp(dockRow, rowsBelowDock) * density);
    }

    /**
     * dock_row false: 4dp padding above and below, a 4dp gap and a 20dp name label, and 16dp kept under the last
     * row. The plain grid fits more rows on the screen, and with item_app.xml's roomier spacing the tiles came
     * out small with wide gaps between them.
     */
    static final float COMPACT_ITEM_EXTRA_DP = 4 + 4 + 4 + 20;
    static final float COMPACT_BOTTOM_ROOM_DP = 16;

    /** item_app.xml: 8dp padding above and below, a 7dp gap and the 22dp name label under the tile. */
    static final float ITEM_EXTRA_DP = 45;
    /** DockDecoration's offsets above and below the dock row. */
    static final float DOCK_EXTRA_DP = 6 + 12;
    /** DockDecoration's offsets when compact multi-row mode hides dock names (6dp top + 18dp bottom). */
    static final float COMPACT_DOCK_EXTRA_DP = 6 + 18;
    /** Room kept under the last row rows_below_dock asks for (MainActivity places the dock with the same). */
    static final float BOTTOM_ROOM_DP = 30;
    /** Room kept above the dock for the dock title (48sp hero name plus its 40dp gap) when dock_title is on. */
    static final float TITLE_ROOM_DP = 104;
    /** dock_row false: room above the first row for its zoom and glass (MainActivity places the grid with it). */
    static final float TOP_ROOM_DP = 12;

    /**
     * Tile width that fits the columns across and, with rows_below_dock > 0, the dock (with its title above it,
     * if shown) plus that many rows down the grid's height; the smaller wins. With rows_below_dock = 0, or before
     * the grid has a height, only the width counts, as before. For 2-3 rows below dock, switches to compact vertical
     * spacing and scales cleanly down to the 80dp minimum so every (4-7 cols x 0-3 rows) combination fits on 1080p.
     */
    static int tileWidthPx(int innerWidthPx, int gridHeightPx, int columns, int rowsBelowDock, boolean dockTitle,
                           boolean dockRow, float density) {
        int w = tileWidthPx(innerWidthPx, columns, density);
        if (gridHeightPx <= 0 || rowsBelowDock <= 0) return w;
        float extra = itemExtraDp(dockRow, rowsBelowDock);
        float dockNameSave = (dockRow && rowsBelowDock >= 2) ? 18f : 0f; // 24dp hidden name minus 6dp extra dock gap
        float reserved = (dockRow
                ? DOCK_EXTRA_DP + bottomRoomDp(true, rowsBelowDock)
                        + (dockTitle ? titleRoomDp(rowsBelowDock) : 0f) - dockNameSave
                : TOP_ROOM_DP + COMPACT_BOTTOM_ROOM_DP) * density;
        float perItem = (gridHeightPx - reserved) / (rowsBelowDock + 1);
        float tileH = perItem - extra * density;
        int byHeight = Math.round(tileH * DESIGN_W_DP / DESIGN_H_DP);
        int floor = (dockRow && rowsBelowDock >= 2)
                ? Math.round(80 * density)
                : Math.max(Math.round(80 * density), Math.round(w * MIN_HEIGHT_FIT));
        return Math.max(floor, Math.min(w, byHeight));
    }

    /** The smallest share of the width-only tile size that fitting rows_below_dock into the height may go to. */
    static final float MIN_HEIGHT_FIT = 0.85f;

    private final Context ctx;
    private final int rowsBelowDock;
    private final boolean dockTitle;
    /** The owner's saved order (reorder button, Order): key -> rank. Empty when there is none or it no longer applies. */
    private Map<String, Integer> savedRanks = Collections.emptyMap();
    /** Dock size recorded with the saved order (Order.docked), or -1: then dock_apps says which tiles are docked. */
    private int savedDocked = -1;
    /** Reorder mode: no empty dock slots, so every position holds a tile that can move. */
    private boolean reordering;
    private final TileListener listener;
    private final int dockSize;
    /** config dock_row: false makes the dock apps the first tiles of one plain grid (names shown, no empty slots). */
    private final boolean dockRow;
    /** config single_row: tiles sit in one sideways row, each as wide as a grid column would be. */
    private final boolean singleRow;
    /** config always_show_names: the alpha of an unfocused tile's name (0 hides it). */
    private final float restNameAlpha;
    /** cinematic_home: only then does a launch record the last-opened app the shelf uses. */
    private final boolean cinematic;
    /** Dock order (config.xml dock_apps, or a theme's config.json). */
    private final List<String> favourites;
    /** Grid apps fill the dock slots dock_apps leaves free (config.xml, fill_dock). */
    private final boolean fillDock;
    /** Dock apps found at the last reload, and the empty slots after them. */
    private int docked, emptySlots;
    private boolean rtlAppGrid;
    @Nullable
    /** Payload token for in-place folder banner swaps (zero ViewHolder replacement or focus flicker). */
    private static final Object PAYLOAD_FOLDER_BANNER = new Object();

    @Nullable
    private RecyclerView attachedGrid;
    private int lastFolderBannerStyle = Integer.MIN_VALUE;
    private int lastFolderBannerSeed = Integer.MIN_VALUE;
    private boolean lastFolderBannerSharp;
    private long lastFolderBannerRefreshMs;

    private DockCarouselHolder activeDockCarousel;
    /** Never shown as tiles (res/values/config.xml, hidden_apps). */
    private final Set<String> hidden;
    /** Apps pre-seeded into the App library's "added" set (config.xml library_apps); empty by default. */
    private final Set<String> libraryPreload;
    private boolean animations;
    private boolean advancedEffects;
    private final boolean showLibrary;
    /** Packages with a leanback entry at the last reload(): their tiles launch with the leanback category. */
    private Set<String> leanbackPackages = new HashSet<>();
    private final boolean showHomeSettings;
    /** Calmer motion for weak GPUs (config.xml, reduced_motion): no overshoot, shorter fades. */
    private boolean reducedMotion;
    /** The focus zoom may overshoot (config.xml, focus_overshoot). */
    private final boolean focusOvershoot;
    /** Package to the action its tile sends instead of the start screen (config.xml, launch_actions). */
    private final Map<String, String> launchActions;
    /** Hold OK opens the activity's tile menu (config.xml, tile_menu); false opens App info, as before. */
    private final boolean tileMenu;
    /** Tile names and bundled banners that replace the app's own (config.xml, app_labels and app_banners). */
    private final Map<String, String> appLabels, appBanners;
    /** Every app tile is its icon on a card tinted from that icon, never its banner (config.xml, uniform_tiles). */
    private final boolean uniformTiles;
    /** Packages drawn from their icon and name even when they have a banner (config.xml icon_tiles). */
    private final Set<String> iconTiles;
    private final List<Entry> items = new ArrayList<>();

    AppAdapter(Context ctx, TileListener listener, int dockSize, Config cfg) {
        this.ctx = ctx;
        this.listener = listener;
        this.dockSize = dockSize;
        this.favourites = cfg.dockApps;
        this.fillDock = cfg.fillDock;
        this.hidden = new HashSet<>(cfg.hiddenApps);
        this.libraryPreload = new HashSet<>(cfg.libraryApps);
        this.animations = cfg.animations;
        this.advancedEffects = cfg.animations && cfg.advancedEffects;
        this.showHomeSettings = cfg.showHomeSettingsShortcut;
        this.showLibrary = LibraryApps.showPill(cfg.appLibrary, cfg.libraryButton, cfg.showLibraryPill);
        this.reducedMotion = cfg.reducedMotion;
        this.focusOvershoot = cfg.focusOvershoot;
        this.rowsBelowDock = cfg.rowsBelowDock;
        this.dockTitle = cfg.dockTitle;
        this.dockRow = cfg.dockRow;
        this.singleRow = cfg.singleRow;
        this.restNameAlpha = cfg.alwaysShowNames ? 0.75f : 0f;
        this.cinematic = cfg.cinematicHome;
        this.launchActions = cfg.launchActions;
        this.iconTiles = new HashSet<>(Arrays.asList(ctx.getResources().getStringArray(R.array.icon_tiles)));
        this.tileMenu = cfg.tileMenu;
        this.appLabels = cfg.appLabels;
        this.appBanners = cfg.appBanners;
        this.uniformTiles = cfg.uniformTiles;
        this.rtlAppGrid = ctx.getResources().getBoolean(R.bool.rtl_app_grid);
        // Tiles keep their identity across reload(), so a focused tile stays on its app instead of
        // its view being rebound to whatever app now sits in that slot.
        setHasStableIds(true);
    }

    /** True when the Dock holds more pinned apps than the layout's column count and scrolls horizontally. */
    boolean isOverflowDockActive() {
        return dockRow && !singleRow && docked > dockSize;
    }

    /** Total logical positions belonging to the Dock (expanded when overflowed, else {@link #dockSize}). */
    int dockSlotCount() {
        return isOverflowDockActive() ? docked : dockSize;
    }

    /** True when logical position {@code pos} belongs to the Dock row. */
    boolean isInDock(int logicalPos) {
        return dockRow && (singleRow || (logicalPos >= 0 && logicalPos < dockSlotCount()));
    }

    boolean isDockCarouselAt(int outerPos) {
        return isOverflowDockActive() && outerPos == 0;
    }

    int logicalToOuter(int logicalPos) {
        if (!isOverflowDockActive()) return logicalPos;
        if (logicalPos < docked) return 0;
        return 1 + (logicalPos - docked);
    }

    int outerToLogical(int outerPos) {
        if (!isOverflowDockActive()) return outerPos;
        if (outerPos <= 0) return 0;
        return docked + (outerPos - 1);
    }

    int libraryOuterPosition() {
        return isOverflowDockActive() ? (1 + Math.max(0, items.size() - docked)) : items.size();
    }

    @Nullable
    RecyclerView getDockRecyclerView() {
        return activeDockCarousel != null ? activeDockCarousel.dockRv : null;
    }

    void setDockIndicatorAccent(int color) {
        if (activeDockCarousel != null) activeDockCarousel.indicator.setAccentColor(color);
    }

    void notifyDockHorizontalMove(int direction, int accentColor) {
        if (activeDockCarousel != null) activeDockCarousel.indicator.onHorizontalMove(direction, accentColor);
    }

    void hideDockIndicator() {
        if (activeDockCarousel != null) activeDockCarousel.indicator.hideSmoothly();
    }

    /** Visual column [0..dockSize-1] currently occupied on screen by a docked logical position. */
    int dockVisualColumn(int logicalPos) {
        if (activeDockCarousel == null || dockSize <= 1) return Math.max(0, Math.min(dockSize - 1, logicalPos));
        return activeDockCarousel.visualColumnFor(logicalPos);
    }

    /** Logical Dock position [0..docked-1] sitting closest to visual column {@code col} when pressing Up from Row 1. */
    int dockLogicalPosForVisualColumn(int col) {
        if (activeDockCarousel == null || docked <= 0) return Math.max(0, Math.min(docked - 1, col));
        return activeDockCarousel.logicalPosForVisualColumn(col);
    }

    /**
     * Rebuilds the tiles. A shown module card stands in for every tile of its package (same component,
     * so focus follows it); hidden_apps wins over a card, and a card's package in dock_apps takes that slot.
     */
    void reload(List<Cards.Card> cards, List<ResolveInfo> leanback) {
        reload(cards, leanback, Collections.emptySet());
    }

    void reload(List<Cards.Card> cards, List<ResolveInfo> leanback, Set<String> hiddenCardPackages) {
        PackageManager pm = ctx.getPackageManager();
        // The LEANBACK query is shared with the module-card check (MainActivity); copy it before adding
        // library apps so the caller's list stays as it was.
        List<ResolveInfo> found = new ArrayList<>(leanback);
        ResolveInfo store = pm.resolveActivity(new Intent(AMAZON_STORE_ACTION).setPackage(AMAZON_STORE), 0);
        if (store != null) found.add(store);
        Set<String> tvPackages = new HashSet<>();
        for (ResolveInfo ri : found) if (ri.activityInfo != null) tvPackages.add(ri.activityInfo.packageName);
        leanbackPackages = tvPackages;
        // Copy before merging: LibraryApps.load() may return an immutable empty set (#419).
        Set<String> added = new HashSet<>(LibraryApps.load(ctx));
        added.addAll(libraryPreload);
        Set<String> removed = LibraryApps.loadRemoved(ctx);
        if (!added.isEmpty()) {
            Set<String> seen = new HashSet<>(tvPackages);
            for (ResolveInfo ri : pm.queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                if (ri.activityInfo != null && added.contains(ri.activityInfo.packageName)
                        && seen.add(ri.activityInfo.packageName)) found.add(ri);
            }
        }
        Map<String, Cards.Card> cardByPkg = new HashMap<>();
        for (Cards.Card c : cards) cardByPkg.put(c.pkg, c);
        List<Entry> fresh = new ArrayList<>();
        Set<String> userHidden = new HashSet<>(FeaturePrefs.customHiddenApps(ctx));
        // Some system apps declare two leanback entry points under one name (Sony's Timers & Clock on the
        // BRAVIA VU31), which would show as two identical tiles: keep the first per package and label.
        Set<String> seen = new HashSet<>();
        for (ResolveInfo ri : found) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(ctx.getPackageName()) || !ri.activityInfo.exported
                    || userHidden.contains(pkg)
                    || (hiddenCardPackages != null && hiddenCardPackages.contains(pkg))
                    || !LibraryApps.visible(tvPackages.contains(pkg), hidden.contains(pkg), added.contains(pkg), removed.contains(pkg))) continue;
            ComponentName component = new ComponentName(pkg, ri.activityInfo.name);
            Cards.Card card = cardByPkg.get(pkg);
            if (card != null && !card.component.equals(component)) continue;   // the card stands in for this tile
            // Same cleaner as the card prompt: an app label with a bidi override or line separator must not
            // redraw the tile name as something else (#117).
            String label = Cards.cleanLabel(
                    appLabels.containsKey(pkg) ? appLabels.get(pkg)
                            : (card != null ? card.label : String.valueOf(ri.loadLabel(pm))), pkg);
            if (!seen.add(pkg + '\n' + label)) continue;
            Drawable banner = null;
            // uniform_tiles draws the icon, so an app's banner is never loaded. A module card keeps its banner.
            if (!(uniformTiles && card == null)) {
                banner = bundledBanner(appBanners.get(pkg));
                if (banner == null) banner = iconTiles.contains(pkg) ? iconBanner(ri.loadIcon(pm)) : loadBanner(pm, ri);
            }
            // The icon is only drawn (and sampled for the glow) when there is no banner, so a tile with a
            // banner skips loading and decoding it.
            Drawable icon = banner == null ? ri.loadIcon(pm) : null;
            if (card != null) {
                fresh.add(new Entry(Entry.CARD, label, component, banner, icon, card.caption, card.accent));
            } else {
                fresh.add(new Entry(label, component, banner, icon));
            }
        }
        // Group user-configured folders: each folder replaces its member apps on the Home grid.
        List<Folders.Folder> savedFolders = Folders.load(ctx);
        if (!savedFolders.isEmpty()) {
            Map<String, Entry> byPkg = new HashMap<>();
            for (Entry e : fresh) {
                if (!byPkg.containsKey(e.pkg)) byPkg.put(e.pkg, e);
            }
            Set<String> grouped = new HashSet<>();
            List<Entry> folderEntries = new ArrayList<>();
            for (Folders.Folder f : savedFolders) {
                List<Entry> members = new ArrayList<>();
                for (String pkg : f.packages) {
                    Entry m = byPkg.get(pkg);
                    if (m != null && grouped.add(pkg)) members.add(m);
                }
                if (!members.isEmpty()) {
                    Entry first = members.get(0);
                    int accent = first.ambient != 0 ? first.ambient
                            : vividColor(first.banner != null ? first.banner : first.icon);
                    int secondaryAccent = 0;
                    if (members.size() >= 2) {
                        Entry second = members.get(1);
                        secondaryAccent = second.ambient != 0 ? second.ambient
                                : vividColor(second.banner != null ? second.banner : second.icon);
                    }
                    Drawable preview = folderBanner(members);
                    folderEntries.add(new Entry(Entry.FOLDER, f.name, Folders.componentFor(ctx, f.id),
                            preview, null, null, accent, secondaryAccent, f.id, members));
                }
            }
            if (!grouped.isEmpty()) {
                List<Entry> remaining = new ArrayList<>(fresh.size() - grouped.size() + folderEntries.size());
                for (Entry e : fresh) {
                    if (!grouped.contains(e.pkg)) remaining.add(e);
                }
                remaining.addAll(folderEntries);
                fresh = remaining;
            }
        }
        Collections.sort(fresh, (a, b) -> {
            // The owner's own order first; tiles it does not know (new installs) follow by the rule below.
            int saved = Order.compare(savedRanks, a.component.flattenToShortString(), b.component.flattenToShortString());
            if (saved != 0) return saved;
            int fa = favourites.indexOf(a.pkg), fb = favourites.indexOf(b.pkg);
            if (fa >= 0 || fb >= 0) {
                if (fa < 0) return 1;
                if (fb < 0) return -1;
                return Integer.compare(fa, fb);
            }
            // Cards come right after the configured dock apps, before the alphabetical grid.
            boolean ca = a.kind == Entry.CARD, cb = b.kind == Entry.CARD;
            if (ca != cb) return ca ? -1 : 1;
            return a.label.compareToIgnoreCase(b.label);
        });
        // Retain the optional Default-home tile until dependent tile-ordering work is merged.
        if (showHomeSettings
                && pm.resolveActivity(new Intent(Settings.ACTION_HOME_SETTINGS), 0) != null) {
            fresh.add(new Entry(Entry.HOME_SETTINGS, ctx.getString(R.string.home_settings),
                    new ComponentName(ctx, HomeSettingsActivity.class), null,
                    ctx.getDrawable(R.drawable.ic_home_settings), null, 0));
        }
        docked = 0;
        while (docked < fresh.size() && isDocked(fresh.get(docked))) docked++;
        emptySlots = dockRow && !reordering ? DockSlots.empty(docked, dockSize, fresh.size(), fillDock) : 0;
        for (int i = 0; i < emptySlots; i++) {
            fresh.add(docked + i, new Entry(Entry.EMPTY, "", new ComponentName(ctx, "empty-dock-slot-" + i),
                    null, null, null, 0));
        }
        items.clear();
        items.addAll(fresh);
        notifyDataSetChanged();
        if (activeDockCarousel != null) {
            activeDockCarousel.syncItems();
        }
    }

    /** icon_tiles: the app's icon centred on a dark banner-shaped tile, for apps whose own banner crops badly. */
    private Drawable iconBanner(Drawable icon) {
        int w = 320, h = 180, side = 104;
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bmp);
        canvas.drawColor(0xFF15202B);
        icon.setBounds((w - side) / 2, (h - side) / 2, (w + side) / 2, (h + side) / 2);
        icon.draw(canvas);
        return new android.graphics.drawable.BitmapDrawable(ctx.getResources(), bmp);
    }

    /**
     * Adaptive balanced mini-tile bounds ({left, top, width, height} per preview, up to 6) inside a w x h folder tile:
     *  - 1 app: centered hero tile
     *  - 2 apps: 2 larger side-by-side 16:9 tiles vertically centered (no empty lower half)
     *  - 3-4 apps: 2x2 balanced grid (row 2 centered when 3 apps)
     *  - 5-6 apps: 3x2 compact grid (row 2 centered when 5 apps)
     */
    static float[][] folderCellBounds(int memberCount, int w, int h) {
        int count = Math.max(0, Math.min(memberCount, 6));
        float[][] out = new float[count][4];
        if (count == 0) return out;
        if (count == 1) {
            float cw = Math.round(w * 0.54f), ch = Math.round(h * 0.54f);
            out[0] = new float[]{(w - cw) / 2f, (h - ch) / 2f, cw, ch};
            return out;
        }
        if (count == 2) {
            float cw = Math.round(w * 0.40f), ch = Math.round(h * 0.44f), gapX = Math.round(w * 0.05f);
            float totalW = 2 * cw + gapX;
            float sx = (w - totalW) / 2f;
            float sy = (h - ch) / 2f;
            out[0] = new float[]{sx, sy, cw, ch};
            out[1] = new float[]{sx + cw + gapX, sy, cw, ch};
            return out;
        }
        int cols = count <= 4 ? 2 : 3;
        float cw = count <= 4 ? Math.round(w * 0.385f) : Math.round(w * 0.268f);
        float ch = count <= 4 ? Math.round(h * 0.355f) : Math.round(h * 0.312f);
        float gapX = count <= 4 ? Math.round(w * 0.044f) : Math.round(w * 0.036f);
        float gapY = count <= 4 ? Math.round(h * 0.070f) : Math.round(h * 0.064f);
        float totalH = 2 * ch + gapY;
        float sy = (h - totalH) / 2f;
        for (int i = 0; i < count; i++) {
            int row = i / cols;
            int col = i % cols;
            int rowItems = row == 0 ? Math.min(cols, count) : (count - cols);
            float rowW = rowItems * cw + (rowItems - 1) * gapX;
            float sx = (w - rowW) / 2f;
            out[i] = new float[]{sx + col * (cw + gapX), sy + row * (ch + gapY), cw, ch};
        }
        return out;
    }

    /** Pure-JVM helper: true when style, sharp corners, or dynamic Material You seed drifted enough to redraw folder pockets. */
    static boolean shouldRefreshFolderBanners(int curStyle, int curSeed, boolean curSharp,
                                              int prevStyle, int prevSeed, boolean prevSharp,
                                              boolean allowDriftThrottle, long elapsedMs, long minIntervalMs) {
        if (curStyle != prevStyle || curSharp != prevSharp) return true;
        if (curSeed == prevSeed) return false;
        if (!allowDriftThrottle) return true;
        if (elapsedMs < minIntervalMs) return false;
        int dr = Math.abs(((curSeed >> 16) & 0xFF) - ((prevSeed >> 16) & 0xFF));
        int dg = Math.abs(((curSeed >> 8) & 0xFF) - ((prevSeed >> 8) & 0xFF));
        int db = Math.abs((curSeed & 0xFF) - (prevSeed & 0xFF));
        return (dr + dg + db) >= 24;
    }

    /** Refreshes folder banners immediately if style, wallpaper seed, or corner mode changed while Home was paused. */
    void refreshFolderBannersIfStale() {
        int curStyle = ExpressiveGlass.glassStyle();
        int curSeed = ExpressiveGlass.dynamicSeedRgb();
        boolean curSharp = ExpressiveGlass.isSharpCornersEnabled();
        if (shouldRefreshFolderBanners(curStyle, curSeed, curSharp,
                lastFolderBannerStyle, lastFolderBannerSeed, lastFolderBannerSharp, false, 0L, 0L)) {
            refreshFolderBanners();
        }
    }

    /** Throttled refresh for live video wallpapers whose dominant Material You color shifts across scenes. */
    void refreshFolderBannersIfSeedDrifted(long minIntervalMs) {
        int curStyle = ExpressiveGlass.glassStyle();
        int curSeed = ExpressiveGlass.dynamicSeedRgb();
        boolean curSharp = ExpressiveGlass.isSharpCornersEnabled();
        long now = android.os.SystemClock.uptimeMillis();
        if (shouldRefreshFolderBanners(curStyle, curSeed, curSharp,
                lastFolderBannerStyle, lastFolderBannerSeed, lastFolderBannerSharp,
                true, now - lastFolderBannerRefreshMs, minIntervalMs)) {
            refreshFolderBanners();
        }
    }

    /** Regenerates frosted folder pocket previews in-place when Glass Material style or wallpaper seed changes. */
    void refreshFolderBanners() {
        lastFolderBannerStyle = ExpressiveGlass.glassStyle();
        lastFolderBannerSeed = ExpressiveGlass.dynamicSeedRgb();
        lastFolderBannerSharp = ExpressiveGlass.isSharpCornersEnabled();
        lastFolderBannerRefreshMs = android.os.SystemClock.uptimeMillis();
        boolean overflow = isOverflowDockActive();
        boolean touchedOverflowDock = false;
        for (int i = 0, n = items.size(); i < n; i++) {
            Entry e = items.get(i);
            if (e.kind == Entry.FOLDER) {
                Drawable preview = folderBanner(e.folderMembers);
                items.set(i, new Entry(Entry.FOLDER, e.label, e.component, preview, null, null,
                        e.ambient, e.ambientSecondary, e.folderId, e.folderMembers));
                if (overflow && i < docked) {
                    touchedOverflowDock = true;
                    if (activeDockCarousel != null) {
                        RecyclerView.ViewHolder vh = activeDockCarousel.dockRv.findViewHolderForAdapterPosition(i);
                        if (vh instanceof Holder) {
                            ((Holder) vh).banner.setImageDrawable(preview);
                            ((Holder) vh).card.invalidate();
                        }
                        activeDockCarousel.innerAdapter.notifyItemChanged(i, PAYLOAD_FOLDER_BANNER);
                    }
                } else {
                    int outer = logicalToOuter(i);
                    if (attachedGrid != null) {
                        RecyclerView.ViewHolder vh = attachedGrid.findViewHolderForAdapterPosition(outer);
                        if (vh instanceof Holder) {
                            ((Holder) vh).banner.setImageDrawable(preview);
                            ((Holder) vh).card.invalidate();
                        }
                    }
                    notifyItemChanged(outer, PAYLOAD_FOLDER_BANNER);
                }
            }
        }
        if (touchedOverflowDock) {
            if (activeDockCarousel != null) {
                activeDockCarousel.dockRv.invalidate();
            } else {
                notifyItemChanged(0);
            }
        }
    }

    /** Android 17 frosted-glass folder pocket with adaptive balanced member previews and subtle recessed shadows. */
    private Drawable folderBanner(List<Entry> members) {
        lastFolderBannerStyle = ExpressiveGlass.glassStyle();
        lastFolderBannerSeed = ExpressiveGlass.dynamicSeedRgb();
        lastFolderBannerSharp = ExpressiveGlass.isSharpCornersEnabled();
        int w = 360, h = 202;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean lightGlass = ExpressiveGlass.isLightGlass();

        // Translucent recessed glass pocket so the real vibrant blurred dock shines subtly through.
        int[] pocket = ExpressiveGlass.folderPocketColors(ExpressiveGlass.dynamicSeedRgb());
        p.setShader(new LinearGradient(0, 0, 0, h, pocket, new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // Subtle physical etched-glass micro-grain matching the dock and modal panels.
        c.drawRect(0, 0, w, h, ExpressiveGlass.createNoisePaint(lightGlass ? 5 : 7));

        // Delicate top edge optical reflection lip only (never milky across the folder interior).
        p.setShader(new LinearGradient(0, 0, 0, h * 0.22f,
                lightGlass ? 0x52FFFFFF : 0x1AFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.22f, p);
        p.setShader(null);

        float[][] bounds = folderCellBounds(members.size(), w, h);
        int count = bounds.length;
        float corner = ExpressiveGlass.effectiveRadiusPx(count <= 2 ? 18f : (count <= 4 ? 14f : 12f));
        Path clip = new Path();
        RectF cellRect = new RectF();
        RectF shadowRect = new RectF();
        Paint cellShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        cellShadow.setColor(lightGlass ? 0x260F172A : 0x46000000);
        Paint cellBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
        cellBorder.setStyle(Paint.Style.STROKE);
        cellBorder.setStrokeWidth(1.5f);
        cellBorder.setColor(lightGlass ? 0x2A0F172A : 0x36FFFFFF);

        for (int i = 0; i < count; i++) {
            Entry m = members.get(i);
            float left = bounds[i][0];
            float top = bounds[i][1];
            float cellW = bounds[i][2];
            float cellH = bounds[i][3];
            cellRect.set(left, top, left + cellW, top + cellH);

            // Soft recessed elevation shadow beneath each mini app tile inside the glass pocket.
            shadowRect.set(cellRect);
            shadowRect.offset(0f, 3.5f);
            shadowRect.inset(-1f, -1f);
            float shadowCorner = corner > 0f ? corner + 1f : 0f;
            c.drawRoundRect(shadowRect, shadowCorner, shadowCorner, cellShadow);

            int save = c.save();
            clip.reset();
            clip.addRoundRect(cellRect, corner, corner, Path.Direction.CW);
            c.clipPath(clip);
            if (m.banner != null) {
                drawCenterCrop(c, m.banner, cellRect);
            } else {
                int bg = m.ambient != 0 ? m.ambient : dominantColor(m.icon);
                int topCol = mix(bg, 0xFF141822, 0.55f);
                int botCol = mix(bg, 0xFF0B0E16, 0.78f);
                p.setShader(new LinearGradient(left, top, left, top + cellH, topCol, botCol, Shader.TileMode.CLAMP));
                c.drawRect(cellRect, p);
                p.setShader(null);
                if (m.icon != null) {
                    int side = Math.round(Math.min(cellW, cellH) * 0.66f);
                    int il = Math.round(cellRect.centerX() - side / 2f);
                    int it = Math.round(cellRect.centerY() - side / 2f);
                    Drawable d = m.icon.getConstantState() != null
                            ? m.icon.getConstantState().newDrawable().mutate() : m.icon;
                    Rect saved = new Rect(d.getBounds());
                    d.setBounds(il, it, il + side, it + side);
                    d.draw(c);
                    d.setBounds(saved);
                }
            }
            c.restoreToCount(save);
            c.drawRoundRect(cellRect, corner, corner, cellBorder);
        }

        // Refined directional glass pocket bevel (crisp at rest, seamlessly embraced by GlassView on focus).
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(2.4f);
        rim.setShader(new LinearGradient(0, 0, w, h,
                lightGlass ? new int[]{0xD8FFFFFF, 0x240F172A, 0x3C0F172A}
                        : new int[]{0x5CFFFFFF, 0x1EFFFFFF, 0x36FFFFFF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        float outerCorner = ExpressiveGlass.effectiveRadiusPx(34f);
        c.drawRoundRect(new RectF(1.2f, 1.2f, w - 1.2f, h - 1.2f), outerCorner, outerCorner, rim);
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    private static void drawCenterCrop(Canvas c, Drawable live, RectF dst) {
        Drawable d = live.getConstantState() != null ? live.getConstantState().newDrawable().mutate() : live;
        Rect saved = new Rect(d.getBounds());
        int iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        if (iw > 0 && ih > 0) {
            float scale = Math.max(dst.width() / iw, dst.height() / ih);
            float dw = iw * scale, dh = ih * scale;
            int l = Math.round(dst.centerX() - dw / 2f);
            int t = Math.round(dst.centerY() - dh / 2f);
            d.setBounds(l, t, Math.round(l + dw), Math.round(t + dh));
        } else {
            d.setBounds(Math.round(dst.left), Math.round(dst.top), Math.round(dst.right), Math.round(dst.bottom));
        }
        d.draw(c);
        d.setBounds(saved);
    }

    /** A banner_* drawable bundled with the launcher, or null for none or a name that is not one. */
    private Drawable bundledBanner(String name) {
        return bundledBanner(ctx, name);
    }

    @Nullable
    static Drawable bundledBanner(Context ctx, @Nullable String name) {
        if (name == null || !name.startsWith("banner_")) return null;
        int id = ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
        return id != 0 ? ctx.getDrawable(id) : null;
    }

    private Drawable loadBanner(PackageManager pm, ResolveInfo ri) {
        return loadBanner(ctx, pm, ri);
    }

    @Nullable
    static Drawable loadBanner(Context ctx, PackageManager pm, ResolveInfo ri) {
        int id = ri.activityInfo.banner;
        if (id == 0) id = ri.activityInfo.applicationInfo.banner;
        Drawable banner = null;
        if (id != 0) {
            try {
                Resources resources = pm.getResourcesForApplication(ri.activityInfo.applicationInfo);
                // Keep at least xhdpi detail rather than downsampling artwork before the focus zoom.
                int density = Math.max(DisplayMetrics.DENSITY_XHIGH, ctx.getResources().getDisplayMetrics().densityDpi);
                banner = resources.getDrawableForDensity(id, density, null);
            } catch (PackageManager.NameNotFoundException | Resources.NotFoundException ignored) {
            }
        }
        if (banner == null) banner = ri.activityInfo.loadBanner(pm);
        // A square "banner" counts as none: the tile shows the app's icon and name instead of a blur.
        return banner != null && isBannerShaped(banner.getIntrinsicWidth(), banner.getIntrinsicHeight()) ? banner : null;
    }

    /**
     * Some apps declare a small square image as their banner (Rockchip's Media Center ships a 64 px one). Cropped
     * over a 16:9 tile it is a blur. A drawable with no intrinsic size (a colour, a shape) still fills the tile.
     */
    static boolean isBannerShaped(int width, int height) {
        return width <= 0 || height <= 0 || width >= height * 1.4f;
    }

    /** Lets go of every tile and its artwork (Home is in the background and memory is short). */
    void clear() {
        items.clear();
        docked = 0;
        emptySlots = 0;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == VIEW_TYPE_LIBRARY) {
            View row = LayoutInflater.from(ctx).inflate(R.layout.row_app_library, parent, false);
            View button = row.findViewById(R.id.btnLibrary);
            button.setOnClickListener(v -> listener.onLibraryRequested());
            button.setOnFocusChangeListener((v, focused) -> { if (focused) listener.onLibraryFocused(); });
            button.setOnKeyListener((v, key, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (key == KeyEvent.KEYCODE_DPAD_UP) listener.onLibraryUp();
                return key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                        || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
            });
            return new RecyclerView.ViewHolder(row) { };
        }
        if (viewType == VIEW_TYPE_DOCK_CAROUSEL) {
            DockCarouselHolder holder = new DockCarouselHolder(this, parent);
            activeDockCarousel = holder;
            return holder;
        }
        int width = parent.getWidth() > 0 ? parent.getWidth() : parent.getMeasuredWidth();
        int inner = width - parent.getPaddingLeft() - parent.getPaddingRight();
        return createTileHolder(parent, inner, parent.getHeight(), singleRow, false);
    }

    private Holder createTileHolder(ViewGroup parent, int innerWidth, int gridHeight,
                                    boolean fixedCellWidth, boolean inDockCarousel) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_app, parent, false);
        float density = parent.getResources().getDisplayMetrics().density;
        int w = tileWidthPx(innerWidth, gridHeight, dockSize, rowsBelowDock, dockTitle, dockRow, density);
        int h = tileHeightPx(w);
        View card = v.findViewById(R.id.card);
        ViewGroup.LayoutParams cardLp = card.getLayoutParams();
        cardLp.width = w;
        cardLp.height = h;
        card.setLayoutParams(cardLp);
        View name = v.findViewById(R.id.name);
        ViewGroup.MarginLayoutParams nameLp = (ViewGroup.MarginLayoutParams) name.getLayoutParams();
        boolean compact = isCompactRows(dockRow, rowsBelowDock);
        nameLp.width = w;
        nameLp.topMargin = h + Math.round((compact ? 4 : 7) * density);
        if (compact) {
            // Compact spacing (COMPACT_ITEM_EXTRA_DP): 4dp item padding and a 20dp name instead of 8dp and 22dp.
            nameLp.height = Math.round(20 * density);
            int pad = Math.round(4 * density);
            v.setPadding(v.getPaddingLeft(), pad, v.getPaddingRight(), pad);
        }
        name.setLayoutParams(nameLp);
        // A sideways row or dock carousel gives each item one exact grid column's width.
        if (fixedCellWidth && innerWidth > 0 && dockSize > 0) {
            v.getLayoutParams().width = innerWidth / dockSize;
        }
        if (uniformTiles) {
            // tvOS-style tile: a large centred mark, no caption inside the card.
            View icon = v.findViewById(R.id.icon);
            FrameLayout.LayoutParams iconLp = (FrameLayout.LayoutParams) icon.getLayoutParams();
            iconLp.width = iconLp.height = Math.round(h * ICON_SHARE);
            iconLp.bottomMargin = 0;
            icon.setLayoutParams(iconLp);
        } else if (h < Math.round(DESIGN_H_DP * density)) {
            // Shrunk tiles (e.g. 5 or 6 columns): scale icon and bottom margin proportionally with tile height so the label does not overlap the icon.
            View icon = v.findViewById(R.id.icon);
            FrameLayout.LayoutParams iconLp = (FrameLayout.LayoutParams) icon.getLayoutParams();
            float scale = (float) h / (DESIGN_H_DP * density);
            iconLp.width = iconLp.height = Math.round(48f * density * scale);
            iconLp.bottomMargin = Math.round(14f * density * scale);
            icon.setLayoutParams(iconLp);
            View label = v.findViewById(R.id.label);
            label.setPadding(label.getPaddingLeft(), label.getPaddingTop(), label.getPaddingRight(), Math.round(4f * density));
        }
        Holder holder = new Holder(this, v, listener, dockSize, restNameAlpha, focusOvershoot);
        holder.inDockCarousel = inDockCarousel;
        return holder;
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        if (holder instanceof Holder) {
            recycleTileHolder((Holder) holder);
        } else if (holder instanceof DockCarouselHolder && activeDockCarousel == holder) {
            activeDockCarousel = null;
        }
        super.onViewRecycled(holder);
    }

    private void recycleTileHolder(Holder h) {
        h.cancelTiltSprings();
        if (activeSwayCard == h.card) stopAllFocusMotion();
        h.card.animate().cancel();
        h.banner.animate().cancel();
        h.name.animate().cancel();
        h.card.setRotationX(0f);
        h.card.setRotationY(0f);
        if (h.sheen != null) h.sheen.reset();
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        attachedGrid = recyclerView;
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        if (attachedGrid == recyclerView) attachedGrid = null;
        super.onDetachedFromRecyclerView(recyclerView);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int outerPos, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_FOLDER_BANNER) && holder instanceof Holder) {
            int pos = outerToLogical(outerPos);
            if (pos >= 0 && pos < items.size()) {
                Entry e = items.get(pos);
                if (e.kind == Entry.FOLDER && e.banner != null) {
                    Holder h = (Holder) holder;
                    h.banner.setImageDrawable(e.banner);
                    h.card.invalidate();
                    return;
                }
            }
        }
        super.onBindViewHolder(holder, outerPos, payloads);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int outerPos) {
        if (isLibraryAt(outerPos)) return;
        if (holder instanceof DockCarouselHolder) {
            DockCarouselHolder ch = (DockCarouselHolder) holder;
            activeDockCarousel = ch;
            ch.syncItems();
            return;
        }
        bindTileHolder((Holder) holder, outerToLogical(outerPos));
    }

    @SuppressWarnings("deprecation")
    private void bindTileHolder(Holder h, int position) {
        h.syncSheen();
        Entry e = items.get(position);
        h.card.animate().cancel();
        h.banner.animate().cancel();
        h.name.animate().cancel();
        boolean hideDockNameGone = dockRow && !singleRow && rowsBelowDock >= 2 && restNameAlpha == 0f;
        if (e.kind == Entry.EMPTY) {
            // A free dock slot keeps its place in the row and the band, but shows nothing and takes no focus.
            if (h.sheen != null) h.sheen.reset();
            h.card.setVisibility(View.INVISIBLE);
            h.card.setFocusable(false);
            h.name.setVisibility(hideDockNameGone ? View.GONE : View.INVISIBLE);
            h.banner.setImageDrawable(null);
            h.icon.setImageDrawable(null);
            h.card.setOnClickListener(null);
            h.card.setOnLongClickListener(null);
            return;
        }
        h.card.setVisibility(View.VISIBLE);
        h.card.setFocusable(true);
        PointerSupport.attachInteractive(h.card);
        h.name.setText(e.name);
        // The dock has no labels, unless always_show_names asks for them (DockDecoration then makes room in the band).
        // In a single row every tile is the dock's kind: the big title above names it.
        boolean dockKind = isInDock(position);
        boolean isFolder = e.kind == Entry.FOLDER;
        h.name.setVisibility(dockKind && restNameAlpha == 0f
                ? (hideDockNameGone ? View.GONE : View.INVISIBLE) : View.VISIBLE);
        h.inDock = dockKind;
        h.isFolder = isFolder;
        boolean focused = h.card.isFocused();   // a rebind after reload() can hit the focused tile
        float idleAlpha = isFolder && !dockKind ? Math.max(restNameAlpha, 0.85f) : restNameAlpha;
        h.name.setAlpha(focused ? 1f : idleAlpha);
        h.name.setTranslationY(focused ? ctx.getResources().getDisplayMetrics().density * 4f
                : isFolder && !dockKind ? 0f : -ctx.getResources().getDisplayMetrics().density * 6f);
        h.card.setScaleX(focused && animations ? focusScale() : 1f);
        h.card.setScaleY(focused && animations ? focusScale() : 1f);
        h.card.setRotationX(0f);
        h.card.setRotationY(0f);
        if (h.sheen != null) {
            if (focused && advancedEffects) h.sheen.onFocusChanged(true, false, 1);
            else h.sheen.reset();
        }
        h.card.setTranslationY(focused && advancedEffects && !dockKind ? -4f * ctx.getResources().getDisplayMetrics().density : 0f);
        h.card.setTranslationZ(focused && advancedEffects ? 8f * ctx.getResources().getDisplayMetrics().density : 0f);
        h.banner.setScaleX(focused && advancedEffects && !reducedMotion && !isFolder ? 1.035f : 1f);
        h.banner.setScaleY(focused && advancedEffects && !reducedMotion && !isFolder ? 1.035f : 1f);
        // A fully opaque banner (or translucent frosted folder banner) draws its own surface; keep cardBackground
        // under transparent app banners and icon tiles.
        h.card.setBackground(isFolder || (e.banner != null && e.banner.getOpacity() == PixelFormat.OPAQUE) ? null : h.cardBackground);
        if (uniformTiles && e.banner == null) {
            if (e.backdrop == null) e.backdrop = backdrop(e.icon, ambientColorAt(position));
            h.card.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, e.backdrop));
        }
        if (e.banner != null) {
            h.icon.setImageDrawable(null);
            h.banner.setImageDrawable(e.banner);
            h.banner.setVisibility(View.VISIBLE);
            h.icon.setVisibility(View.GONE);
            h.label.setVisibility(View.GONE);
        } else {
            h.banner.setImageDrawable(null);
            h.banner.setVisibility(View.GONE);
            h.icon.setImageDrawable(e.icon);
            h.icon.setVisibility(View.VISIBLE);
            h.label.setText(e.label);
            h.label.setVisibility(uniformTiles ? View.GONE : View.VISIBLE);
        }
        h.itemView.setAlpha(listener.tileAlphaFor(position));
        h.card.setOnClickListener(v -> {
            int clickedPos = h.logicalPosition();
            if (clickedPos != RecyclerView.NO_POSITION && listener.onTileClickIntercept(clickedPos)) {
                return;
            }
            if (e.kind == Entry.FOLDER) {
                // Skip pulseClick when opening a folder: animating a child inside Home's blurred root
                // forces Mali/Skia to re-compute a full 1080p RenderEffect blur on every reveal frame.
                listener.onFolderClicked(e);
            } else {
                if (animations && !reducedMotion) Motion.pulseClick(v, focusScale(), false);
                launch(e);
            }
        });
        h.card.setOnLongClickListener(v -> {
            if (tileMenu || e.kind == Entry.FOLDER) {
                int pos = h.logicalPosition();
                if (pos != RecyclerView.NO_POSITION) listener.onTileLongPress(pos, v);
                return true;
            }
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + e.pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                ctx.startActivity(i);
            } catch (ActivityNotFoundException ignored) {
            }
            return true;
        });
    }

    /** Opens the tile's activity by explicit component, with no extras: a card can name nothing else. */
    @SuppressWarnings("deprecation")
    void launch(Entry e) {
        if (e.kind == Entry.HOME_SETTINGS) {
            ctx.startActivity(new Intent(ctx, HomeSettingsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        Intent i = new Intent(Intent.ACTION_MAIN)
                .setComponent(e.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        // TV apps launch with the same leanback intent as from the stock launcher or the remote, so an app
        // already running resumes instead of restarting; only phone apps added from the library use plain MAIN.
        if (leanbackPackages.contains(e.pkg)) i.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        String action = launchActions.get(e.pkg);
        if (action == null && AMAZON_STORE.equals(e.pkg)) action = AMAZON_STORE_ACTION;
        String inputId = LaunchActions.inputId(action);
        if (inputId != null) {
            listener.onOpenInput(inputId);
            return;
        }
        if (action != null) {
            // NEW_TASK only: with RESET_TASK_IF_NEEDED, Android just brings a running task of the app to the front
            // ("Activity not started"), so the screen never opens while the app is up, e.g. MagentaTV's boot-time task.
            Intent byAction = LaunchActions.intent(e.pkg, action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (ctx.getPackageManager().resolveActivity(byAction, 0) != null) i = byAction;
        }
        boolean glassAddon = MainActivity.isGlassAddon(e.pkg);
        if (glassAddon) {
            final Intent addonIntent = i;
            MainActivity.captureLiveHomeBackdropThen(() -> {
                try {
                    MainActivity.setAddonModalOpen(true);
                    MainActivity.attachAddonBackdropExtras(addonIntent, true);
                    ctx.startActivity(addonIntent);
                    RecentApps.recordLaunch(ctx, e.pkg);
                    if (cinematic) LastOpened.record(ctx, e.pkg);
                    if (ctx instanceof Activity) {
                        ((Activity) ctx).overridePendingTransition(0, 0);
                    }
                } catch (Exception ex) {
                    MainActivity.setAddonModalOpen(false);
                    Toast.makeText(ctx, ctx.getString(R.string.cant_open, e.label), Toast.LENGTH_SHORT).show();
                }
            });
            return;
        }
        try {
            MainActivity.prepareForAppLaunch();
            ctx.startActivity(i);
            RecentApps.recordLaunch(ctx, e.pkg);
            if (cinematic) LastOpened.record(ctx, e.pkg);
            if (advancedEffects && !reducedMotion && ctx instanceof Activity) {
                ((Activity) ctx).overridePendingTransition(R.anim.app_open_enter, R.anim.app_open_exit);
            }
        } catch (Exception ex) {
            Toast.makeText(ctx, ctx.getString(R.string.cant_open, e.label), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public int getItemCount() {
        int base = isOverflowDockActive() ? (1 + Math.max(0, items.size() - docked)) : items.size();
        return base + (showLibrary ? 1 : 0);
    }

    int appCount() { return items.size(); }

    boolean isLibraryAt(int outerPos) { return showLibrary && outerPos == libraryOuterPosition(); }

    @Override
    public int getItemViewType(int outerPos) {
        if (isDockCarouselAt(outerPos)) return VIEW_TYPE_DOCK_CAROUSEL;
        return isLibraryAt(outerPos) ? VIEW_TYPE_LIBRARY : VIEW_TYPE_TILE;
    }

    boolean containsPackage(String pkg) {
        for (Entry entry : items) {
            if (entry.pkg.equals(pkg)) return true;
            if (entry.kind == Entry.FOLDER) {
                for (Entry m : entry.folderMembers) if (m.pkg.equals(pkg)) return true;
            }
        }
        return false;
    }

    boolean isFolderAt(int position) {
        return position >= 0 && position < items.size() && items.get(position).kind == Entry.FOLDER;
    }

    Entry folderAt(int position) {
        return isFolderAt(position) ? items.get(position) : null;
    }

    Entry folderById(String folderId) {
        if (folderId == null) return null;
        for (Entry e : items) {
            if (e.kind == Entry.FOLDER && folderId.equals(e.folderId)) return e;
        }
        return null;
    }

    /** Top-level apps and cards currently on Home outside any folder (for adding into a folder). */
    List<Entry> topLevelAppEntries() {
        List<Entry> out = new ArrayList<>();
        for (Entry e : items) {
            if (e.kind == Entry.APP || e.kind == Entry.CARD) out.add(e);
        }
        return out;
    }

    @Override
    public long getItemId(int outerPos) {
        if (isDockCarouselAt(outerPos)) return Long.MIN_VALUE + 1L;
        if (isLibraryAt(outerPos)) return Long.MIN_VALUE;
        int logical = outerToLogical(outerPos);
        if (logical < 0 || logical >= items.size()) return RecyclerView.NO_ID;
        return items.get(logical).component.flattenToShortString().hashCode();
    }

    /** Uses this saved order and dock size from the next reload() (Order.ranks, Order.docked). */
    void setSavedOrder(Map<String, Integer> ranks, int docked) {
        savedRanks = ranks;
        savedDocked = docked;
    }

    /**
     * A tile in the dock: one of the first savedDocked tiles of the saved order when one was recorded, so an app
     * the owner moved into the dock stays there (#499); else a dock_apps entry.
     */
    private boolean isDocked(Entry e) {
        if (savedDocked < 0) return favourites.contains(e.pkg);
        Integer rank = savedRanks.get(e.component.flattenToShortString());
        return rank != null && rank < savedDocked;
    }

    /** Reorder mode on or off; takes effect at the next reload() (empty dock slots are left out while on). */
    void setReordering(boolean on) {
        reordering = on;
    }

    boolean hasEmptySlots() {
        return emptySlots > 0;
    }

    /** Tiles that can be moved: everything but the "Default home" tile, which always stays last. */
    int movableCount() {
        int n = items.size();
        return n > 0 && items.get(n - 1).kind == Entry.HOME_SETTINGS ? n - 1 : n;
    }

    /** Keys of the movable tiles in their current order, for Order (empty dock slots are not tiles). */
    List<String> movableKeys() {
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < movableCount(); i++) {
            Entry e = items.get(i);
            if (e.kind != Entry.EMPTY) keys.add(e.component.flattenToShortString());
        }
        return keys;
    }

    /** Moves one tile; the others shift by one. Handles both flat grid rows and horizontal overflow Dock seamlessly. */
    void move(int from, int to) {
        if (from == to || from < 0 || to < 0 || from >= movableCount() || to >= movableCount()) return;
        items.add(to, items.remove(from));
        if (isOverflowDockActive()) {
            boolean fromDock = from < docked;
            boolean toDock = to < docked;
            if (fromDock && toDock) {
                if (activeDockCarousel != null) {
                    activeDockCarousel.innerAdapter.notifyItemMoved(from, to);
                }
            } else if (!fromDock && !toDock) {
                notifyItemMoved(logicalToOuter(from), logicalToOuter(to));
            } else {
                // Tile crossed the Dock <-> Grid boundary across two RecyclerViews with stable IDs.
                if (activeDockCarousel != null) {
                    activeDockCarousel.innerAdapter.notifyDataSetChanged();
                }
                notifyDataSetChanged();
            }
            return;
        }
        notifyItemMoved(from, to);
        // The dock row hides names by position: rebind the tiles whose side of the dock edge changed.
        if (from < dockSize || to < dockSize) {
            int lo = Math.min(from, to), hi = Math.max(from, to);
            notifyItemRangeChanged(lo, hi - lo + 1);
        }
    }

    /** Swaps two movable tiles cleanly whether the Dock is a flat grid row or an overflow horizontal carousel. */
    void swap(int a, int b) {
        int n = movableCount();
        if (a == b || a < 0 || b < 0 || a >= n || b >= n) return;
        Collections.swap(items, a, b);
        if (isOverflowDockActive()) {
            if (activeDockCarousel != null) {
                activeDockCarousel.innerAdapter.notifyDataSetChanged();
            }
            notifyDataSetChanged();
            return;
        }
        notifyDataSetChanged();
    }

    /** Stable key for the app at a position (its component), or null. */
    String keyAt(int position) {
        return position >= 0 && position < items.size() ? items.get(position).component.flattenToShortString() : null;
    }

    /** Position of the app with this key, or -1 when it is gone. */
    int positionOf(String key) {
        if (key == null) return -1;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).component.flattenToShortString().equals(key)) return i;
        }
        return -1;
    }

    /** Dock slots that hold an app: all pinned dock apps (exceeding dockSize when overflowed), else dockSize. */
    int dockFilled() {
        if (emptySlots > 0) return docked;
        return Math.min(items.size(), Math.max(dockSize, docked));
    }

    /** A position focus can land on: an empty dock slot gives the last dock app. */
    int focusablePosition(int position) {
        return DockSlots.focusable(position, docked, emptySlots);
    }

    String labelAt(int position) {
        return position >= 0 && position < items.size() ? items.get(position).label : "";
    }

    String packageAt(int position) {
        return position >= 0 && position < items.size() ? items.get(position).pkg : null;
    }

    /** The tile's artwork, its banner or else its icon, for the cinematic shelf's backdrop (HeroArt). */
    Drawable artworkAt(int position) {
        if (position < 0 || position >= items.size()) return null;
        Entry e = items.get(position);
        return e.banner != null ? e.banner : e.icon;
    }

    float focusScale() {
        return !animations ? 1f : advancedEffects ? 1.12f : 1.10f;
    }

    /** A vivid colour sampled from the app's banner (or icon), cached per entry; a card's accent when it set one. */
    int ambientColorAt(int position) {
        if (position < 0 || position >= items.size()) return 0xFF444444;
        Entry e = items.get(position);
        if (e.ambient == 0) {
            e.ambient = uniformTiles && e.banner == null ? dominantColor(e.icon) : vividColor(e.banner != null ? e.banner : e.icon);
        }
        return e.ambient;
    }

    /** Secondary prism accent for folders with 2+ member apps (0 for single-app tiles). */
    int secondaryAccentAt(int position) {
        if (position < 0 || position >= items.size()) return 0;
        return items.get(position).ambientSecondary;
    }

    /** Share of the tile height the icon takes in uniform_tiles mode (onCreateViewHolder). */
    private static final float ICON_SHARE = 0.62f;

    /**
     * The colour covering most of an icon, for a card that should read as that app: a small saturated badge
     * (a red "new" corner on a blue icon) must not win, as it can with {@link #vividColor}. Grey if none.
     */
    private static int dominantColor(Drawable live) {
        if (live == null) return 0xFF6E6E73;
        Drawable d = live.getConstantState() != null ? live.getConstantState().newDrawable().mutate() : live;
        Rect saved = new Rect(d.getBounds());
        int n = 24;
        Bitmap bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, n, n);
        d.draw(new Canvas(bmp));
        d.setBounds(saved);
        float[] weight = new float[12];
        float[][] sum = new float[12][3];
        float[] hsv = new float[3];
        float totalWeight = 0;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int p = bmp.getPixel(x, y);
                if (Color.alpha(p) < 128) continue;
                Color.colorToHSV(p, hsv);
                if (hsv[1] < 0.3f || hsv[2] < 0.25f) continue;   // white, grey and black carry no hue
                int bin = (int) (hsv[0] / 30f) % 12;
                float w = hsv[1] * hsv[2];
                weight[bin] += w;
                totalWeight += w;
                sum[bin][0] += Color.red(p) * w;
                sum[bin][1] += Color.green(p) * w;
                sum[bin][2] += Color.blue(p) * w;
            }
        }
        bmp.recycle();
        if (totalWeight < n * n * 0.03f) return 0xFF6E6E73;   // a monochrome icon, like a grey gear
        int best = 0;
        for (int i = 1; i < 12; i++) if (weight[i] > weight[best]) best = i;
        if (weight[best] < n * n * 0.03f) {
            // Multicolored icon without a single dominant hue: pick its most vivid colour
            return vividColor(live);
        }
        float w = weight[best];
        return Color.rgb((int) (sum[best][0] / w), (int) (sum[best][1] / w), (int) (sum[best][2] / w));
    }

    /**
     * The uniform tile's fill. Where the icon sits on a flat colour of its own (a white or coloured rounded
     * square), the card takes that colour, so the mark reads as filling the tile as on tvOS. Otherwise a
     * gradient of the icon's main colour, deepened so the mark stands out. The card clips the corners.
     */
    private static int[] backdrop(Drawable live, int fallback) {
        int[] plate = iconPlate(live);
        if (plate != null) return plate;
        float[] hsv = new float[3];
        Color.colorToHSV(fallback, hsv);
        // Yellow darkened turns olive: lean it to amber instead.
        if (hsv[0] > 42f && hsv[0] < 70f && hsv[1] > 0.3f) hsv[0] = 36f;
        hsv[2] = Math.min(hsv[2], 0.62f);
        int top = Color.HSVToColor(hsv);
        hsv[2] *= 0.6f;
        return new int[]{top, Color.HSVToColor(hsv)};
    }

    /**
     * The plate an icon's artwork sits on (a flat or vertically graded rounded square), carried out to the
     * card's top and bottom edges so the mark reads as filling the tile; null when the icon has no
     * opaque plate (a bare mark on transparency).
     */
    private static int[] iconPlate(Drawable live) {
        if (live == null) return null;
        Drawable d = live.getConstantState() != null ? live.getConstantState().newDrawable().mutate() : live;
        Rect saved = new Rect(d.getBounds());
        int n = 48;
        Bitmap bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, n, n);
        d.draw(new Canvas(bmp));
        d.setBounds(saved);
        // Just inside a rounded square's corners; one side may go a step further in, past a corner badge.
        // An icon padded on both sides is a small plate in the middle, which no fill would meet.
        int topRow = 7, bottomRow = n - 8;
        int a = plateColor(bmp, topRow, n), b = plateColor(bmp, bottomRow, n);
        if (a == 0) {
            for (int r : new int[]{5, 6, 4, 10}) {
                int c = plateColor(bmp, r, n);
                if (c != 0) { a = c; topRow = r; break; }
            }
        }
        if (b == 0) {
            for (int r : new int[]{n - 6, n - 7, n - 5, n - 11}) {
                int c = plateColor(bmp, r, n);
                if (c != 0) { b = c; bottomRow = r; break; }
            }
        }
        bmp.recycle();
        if (a == 0 || b == 0) return null;
        // The sampled rows sit at these heights of the tile; extend the line through them to its edges. A row
        // taken further in sits on artwork-side plate, so its slope is less certain: cap how far it reaches.
        float margin = (1f - ICON_SHARE) / 2f;
        float yA = margin + ICON_SHARE * topRow / n, yB = margin + ICON_SHARE * bottomRow / n;
        float t0 = -yA / (yB - yA), t1 = (1f - yA) / (yB - yA);
        if (topRow != 7 || bottomRow != n - 8) {
            t0 = Math.max(-0.35f, t0);
            t1 = Math.min(1.35f, t1);
        }
        return new int[]{mix(a, b, t0), mix(a, b, t1)};
    }

    /** {@link #plateColor(int[])} of row y, between the same insets as the row's distance from the edge. */
    private static int plateColor(Bitmap bmp, int y, int n) {
        int inset = Math.min(y, n - 1 - y);
        int[] row = new int[n - 2 * inset];
        bmp.getPixels(row, 0, row.length, inset, y, row.length, 1);
        return plateColor(row);
    }

    /** The colour most of a row shares, ignoring artwork that crosses it; 0 if the row is not mostly plate. */
    private static int plateColor(int[] row) {
        int[] r = new int[row.length], g = new int[row.length], b = new int[row.length];
        int opaque = 0;
        for (int p : row) {
            if (Color.alpha(p) < 240) continue;
            r[opaque] = Color.red(p);
            g[opaque] = Color.green(p);
            b[opaque] = Color.blue(p);
            opaque++;
        }
        if (opaque < row.length * 0.9f) return 0;
        int mr = median(r, opaque), mg = median(g, opaque), mb = median(b, opaque);
        long sr = 0, sg = 0, sb = 0;
        int close = 0;
        for (int i = 0; i < opaque; i++) {
            if (Math.abs(r[i] - mr) + Math.abs(g[i] - mg) + Math.abs(b[i] - mb) >= 48) continue;
            sr += r[i];
            sg += g[i];
            sb += b[i];
            close++;
        }
        if (close < row.length * 0.7f) return 0;
        return Color.rgb((int) (sr / close), (int) (sg / close), (int) (sb / close));
    }

    private static int median(int[] values, int count) {
        int[] sorted = Arrays.copyOf(values, count);
        Arrays.sort(sorted);
        return sorted[count / 2];
    }

    /** a + (b - a) * t per channel, clamped; t outside 0..1 extrapolates. */
    private static int mix(int a, int b, float t) {
        return Color.rgb(clamp(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                clamp(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                clamp(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private static int clamp(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }

    /** Vividness score for one pixel: saturation x brightness, in [0, 1]. Package-private for VividColorTest. */
    static float vividScore(int argb) {
        int pr = (argb >> 16) & 0xFF, pg = (argb >> 8) & 0xFF, pb = argb & 0xFF;
        int max = Math.max(pr, Math.max(pg, pb));
        int min = Math.min(pr, Math.min(pg, pb));
        float sat = max == 0 ? 0f : (max - min) / (float) max;
        float val = max / 255f;
        return sat * Math.min(1f, val * 1.4f);
    }

    static int vividColor(Drawable live) {
        if (live == null) return 0xFF444444;
        // Draw a private copy: changing the bounds of the drawable an ImageView shows would blank the tile.
        Drawable d = live.getConstantState() != null ? live.getConstantState().newDrawable().mutate() : live;
        Rect saved = new Rect(d.getBounds());
        int n = 32;
        Bitmap bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        d.setBounds(0, 0, n, n);
        d.draw(c);
        d.setBounds(saved);
        int[] px = new int[n * n];
        bmp.getPixels(px, 0, n, 0, 0, n, n);
        bmp.recycle();
        float[] hsv = new float[3];
        int best = 0xFF444444;
        float bestScore = -1f;
        long r = 0, g = 0, b = 0;
        for (int p : px) {
            int pr = (p >> 16) & 0xFF, pg = (p >> 8) & 0xFF, pb = p & 0xFF;
            r += pr;
            g += pg;
            b += pb;
            float score = vividScore(p);   // saturated and not too dark
            if (score > bestScore) {
                bestScore = score;
                best = p;
            }
        }
        if (bestScore < 0.25f) {   // nearly monochrome banner (e.g. white): use its average, lifted
            int avg = Color.rgb((int) (r / (n * n)), (int) (g / (n * n)), (int) (b / (n * n)));
            Color.colorToHSV(avg, hsv);
            hsv[2] = Math.max(hsv[2], 0.55f);
            return Color.HSVToColor(hsv);
        }
        Color.colorToHSV(best, hsv);
        hsv[1] = Math.min(1f, hsv[1] * 1.1f);
        hsv[2] = Math.max(0.5f, hsv[2]);
        return Color.HSVToColor(hsv);
    }

    /** Corner radius for a tile of this width: 16dp at the design width, proportionally less when smaller (0 when Sharp Corners is ON). */
    static float cornerRadius(int tileWidthPx, float density) {
        if (ExpressiveGlass.isSharpCornersEnabled()) return 0f;
        return 16f * density * Math.min(1f, tileWidthPx / (DESIGN_W_DP * density));
    }

    private static int lastNavDirX = 0;
    private static int lastNavDirY = 0;
    private static Handler swayHandler;
    private static ValueAnimator activeSwayAnim;
    private static View activeSwayCard;
    private static TileSheenDrawable activeSwaySheen;
    private static Runnable pendingSwayStart;

    private static Handler swayHandler() {
        if (swayHandler == null) swayHandler = new Handler(Looper.getMainLooper());
        return swayHandler;
    }

    /** Records the latest D-pad navigation vector so the newly focused tile tilts naturally in 3D. */
    static void noteNavKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:  lastNavDirX = -1; lastNavDirY = 0; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: lastNavDirX = 1;  lastNavDirY = 0; break;
            case KeyEvent.KEYCODE_DPAD_UP:    lastNavDirX = 0;  lastNavDirY = -1; break;
            case KeyEvent.KEYCODE_DPAD_DOWN:  lastNavDirX = 0;  lastNavDirY = 1; break;
            default: break;
        }
    }

    /** Immediately halts the active tvOS 3D focus sway (called on unfocus, pause, or app launch). */
    static void stopAllFocusMotion() {
        stopAllFocusMotion(null);
    }

    private static void stopAllFocusMotion(View skipResetCard) {
        if (pendingSwayStart != null) {
            if (swayHandler != null) swayHandler.removeCallbacks(pendingSwayStart);
            pendingSwayStart = null;
        }
        if (activeSwayAnim != null) {
            activeSwayAnim.cancel();
            activeSwayAnim = null;
        }
        if (activeSwayCard != null) {
            View c = activeSwayCard;
            activeSwayCard = null;
            if (activeSwaySheen != null) {
                activeSwaySheen.setTiltGlint(0f, 0f);
                activeSwaySheen = null;
            }
            if (c != skipResetCard && (c.getRotationX() != 0f || c.getRotationY() != 0f)) {
                c.animate().rotationX(0f).rotationY(0f).setDuration(140L)
                        .setInterpolator(Motion.easeOutExpo()).start();
            }
        }
    }

    private static void scheduleFocusSway(View card, TileSheenDrawable sheen) {
        stopAllFocusMotion(card);
        Runnable start = () -> {
            pendingSwayStart = null;
            if (!card.isFocused() || !card.isAttachedToWindow()) return;
            activeSwayCard = card;
            activeSwaySheen = sheen;
            ValueAnimator sway = ValueAnimator.ofFloat(0f, (float) (2.0 * Math.PI));
            sway.setDuration(4200L);
            sway.setRepeatCount(ValueAnimator.INFINITE);
            sway.setInterpolator(new LinearInterpolator());
            sway.addUpdateListener(va -> {
                if (!card.isFocused() || !card.isAttachedToWindow()) {
                    stopAllFocusMotion();
                    return;
                }
                float t = (float) va.getAnimatedValue();
                float rx = (float) (-3.4 * Math.cos(t));
                float ry = (float) (5.2 * Math.sin(t));
                card.setRotationX(rx);
                card.setRotationY(ry);
                if (sheen != null) sheen.setTiltGlint(-ry / 6.5f, -rx / 5.5f);
            });
            activeSwayAnim = sway;
            sway.start();
        };
        pendingSwayStart = start;
        swayHandler().postDelayed(start, 360L);
    }

    /** Updates motion/animation flags live across all attached & pooled tiles without rebuilding the RecyclerView. */
    void updateMotionConfig(boolean animations, boolean advancedEffects, boolean reducedMotion,
                            RecyclerView grid) {
        this.animations = animations;
        this.advancedEffects = animations && advancedEffects;
        this.reducedMotion = reducedMotion;
        if (!this.animations || !this.advancedEffects || this.reducedMotion) stopAllFocusMotion();
        if (activeDockCarousel != null) {
            activeDockCarousel.indicator.setReducedMotion(this.reducedMotion || !this.animations);
        }
        if (grid == null) return;
        grid.getRecycledViewPool().clear();
        float density = ctx.getResources().getDisplayMetrics().density;
        for (int i = 0, n = grid.getChildCount(); i < n; i++) {
            RecyclerView.ViewHolder vh = grid.getChildViewHolder(grid.getChildAt(i));
            if (vh instanceof Holder) {
                refreshHolderMotion((Holder) vh, density);
            } else if (vh instanceof DockCarouselHolder) {
                RecyclerView drv = ((DockCarouselHolder) vh).dockRv;
                drv.getRecycledViewPool().clear();
                for (int j = 0, m = drv.getChildCount(); j < m; j++) {
                    RecyclerView.ViewHolder cvh = drv.getChildViewHolder(drv.getChildAt(j));
                    if (cvh instanceof Holder) refreshHolderMotion((Holder) cvh, density);
                }
            }
        }
    }

    private void refreshHolderMotion(Holder h, float density) {
        h.syncSheen();
        h.cancelTiltSprings();
        h.card.animate().cancel();
        h.banner.animate().cancel();
        h.name.animate().cancel();
        boolean focused = h.card.isFocused();
        if (!this.animations) {
            h.card.setScaleX(1f);
            h.card.setScaleY(1f);
            h.card.setRotationX(0f);
            h.card.setRotationY(0f);
            h.card.setTranslationY(0f);
            h.card.setTranslationZ(0f);
            if (h.sheen != null) h.sheen.reset();
            h.banner.setScaleX(1f);
            h.banner.setScaleY(1f);
            h.name.setTranslationY(0f);
        } else if (focused) {
            float s = focusScale();
            h.card.setScaleX(s);
            h.card.setScaleY(s);
            h.card.setTranslationY(this.advancedEffects && !h.inDock ? -4f * density : 0f);
            h.card.setTranslationZ(this.advancedEffects ? 8f * density : 0f);
            h.banner.setScaleX(this.advancedEffects && !this.reducedMotion && !h.isFolder ? 1.035f : 1f);
            h.banner.setScaleY(this.advancedEffects && !this.reducedMotion && !h.isFolder ? 1.035f : 1f);
        }
    }

    /** Clips horizontally inside the Dock band while leaving vertical space unclipped for 1.12x focus zoom & 3D tilt. */
    private static final class HorizontalClipFrameLayout extends FrameLayout {
        private final float vertPadPx;

        HorizontalClipFrameLayout(Context ctx) {
            super(ctx);
            this.vertPadPx = 220f * ctx.getResources().getDisplayMetrics().density;
            setClipChildren(false);
            setClipToPadding(false);
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            int save = canvas.save();
            canvas.clipRect(0f, -vertPadPx, getWidth(), getHeight() + vertPadPx);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
        }
    }

    /** Full-span horizontal Dock carousel rendered at outer position 0 when pinned Dock apps exceed {@link #dockSize}. */
    static final class DockCarouselHolder extends RecyclerView.ViewHolder {
        final AppAdapter owner;
        final RecyclerView dockRv;
        final RecyclerView.Adapter<Holder> innerAdapter;
        final DockOverflowIndicatorView indicator;
        final int cardWidthPx;
        final int cardHeightPx;
        final int cellWidthPx;
        final int cardTopPx;
        private final float density;

        DockCarouselHolder(AppAdapter owner, ViewGroup outerParent) {
            super(createRoot(outerParent));
            this.owner = owner;
            this.density = outerParent.getResources().getDisplayMetrics().density;
            int parentW = outerParent.getWidth() > 0 ? outerParent.getWidth() : outerParent.getMeasuredWidth();
            int innerW = Math.max(1, parentW - outerParent.getPaddingLeft() - outerParent.getPaddingRight());
            int parentH = outerParent.getHeight();
            this.cardWidthPx = tileWidthPx(innerW, parentH, owner.dockSize, owner.rowsBelowDock,
                    owner.dockTitle, owner.dockRow, density);
            this.cardHeightPx = tileHeightPx(this.cardWidthPx);
            this.cellWidthPx = owner.dockSize > 0 ? Math.max(this.cardWidthPx, innerW / owner.dockSize) : this.cardWidthPx;
            boolean compact = isCompactRows(owner.dockRow, owner.rowsBelowDock);
            this.cardTopPx = Math.round((compact ? 4f : 8f) * density);

            FrameLayout rootFrame = (FrameLayout) itemView;
            HorizontalClipFrameLayout clipHost = new HorizontalClipFrameLayout(outerParent.getContext());
            dockRv = new RecyclerView(outerParent.getContext());
            dockRv.setClipChildren(false);
            dockRv.setClipToPadding(false);
            dockRv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            dockRv.setItemAnimator(null);
            dockRv.setFocusable(false);
            dockRv.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            dockRv.setLayoutManager(new LinearLayoutManager(outerParent.getContext(), RecyclerView.HORIZONTAL, false) {
                @Override
                protected boolean isLayoutRTL() {
                    return owner.rtlAppGrid;
                }

                @Override
                protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state, @NonNull int[] extraLayoutSpace) {
                    // Keep 2 offscreen Dock tiles laid out on both left and right edges so rapid Left/Right
                    // navigation ALWAYS focuses a live ViewHolder (full 3D tilt + wobbly GlassView spring + smooth glide).
                    int extra = Math.max(1, cellWidthPx) * 2;
                    extraLayoutSpace[0] = extra;
                    extraLayoutSpace[1] = extra;
                }

                @Override
                public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child,
                                                             @NonNull Rect rect, boolean immediate,
                                                             boolean focusedChildVisible) {
                    int left = child.getLeft();
                    int right = child.getRight();
                    int dx = 0;
                    if (left < 0) dx = left;
                    else if (right > getWidth()) dx = right - getWidth();
                    if (dx == 0) return false;
                    if (immediate || owner.reducedMotion || !owner.animations) parent.scrollBy(dx, 0);
                    else parent.smoothScrollBy(dx, 0, Motion.easeOutExpo(), 230);
                    return true;
                }
            });

            innerAdapter = new RecyclerView.Adapter<Holder>() {
                @NonNull
                @Override
                public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                    return owner.createTileHolder(parent, innerW, parentH, true, true);
                }

                @Override
                public void onBindViewHolder(@NonNull Holder holder, int position, @NonNull List<Object> payloads) {
                    if (!payloads.isEmpty() && payloads.contains(PAYLOAD_FOLDER_BANNER)
                            && position >= 0 && position < owner.docked && position < owner.items.size()) {
                        Entry e = owner.items.get(position);
                        if (e.kind == Entry.FOLDER && e.banner != null) {
                            holder.banner.setImageDrawable(e.banner);
                            holder.card.invalidate();
                            return;
                        }
                    }
                    super.onBindViewHolder(holder, position, payloads);
                }

                @Override
                public void onBindViewHolder(@NonNull Holder holder, int position) {
                    if (position >= 0 && position < owner.docked && position < owner.items.size()) {
                        owner.bindTileHolder(holder, position);
                    }
                }

                @Override
                public void onViewRecycled(@NonNull Holder holder) {
                    owner.recycleTileHolder(holder);
                }

                @Override
                public int getItemCount() {
                    return owner.isOverflowDockActive() ? Math.min(owner.docked, owner.items.size()) : 0;
                }

                @Override
                public long getItemId(int position) {
                    if (position < 0 || position >= owner.items.size()) return RecyclerView.NO_ID;
                    return owner.items.get(position).component.flattenToShortString().hashCode();
                }
            };
            innerAdapter.setHasStableIds(true);
            dockRv.setAdapter(innerAdapter);
            dockRv.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
                @Override
                public void onChildViewAttachedToWindow(@NonNull View v) {
                    v.setAlpha(owner.listener.tileAlphaFor(dockRv.getChildAdapterPosition(v)));
                }

                @Override
                public void onChildViewDetachedFromWindow(@NonNull View v) {
                }
            });
            PointerSupport.install(dockRv);

            int bottomExtra = Math.round((owner.restNameAlpha > 0f ? 10f : 6f) * density);
            FrameLayout.LayoutParams rvLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rvLp.bottomMargin = bottomExtra;
            clipHost.addView(dockRv, rvLp);
            rootFrame.addView(clipHost, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            indicator = new DockOverflowIndicatorView(outerParent.getContext());
            indicator.setRtl(owner.rtlAppGrid);
            indicator.setReducedMotion(owner.reducedMotion || !owner.animations);
            indicator.setChevronClickListener(dir -> {
                int step = Math.max(1, cellWidthPx);
                int scrollDir = owner.rtlAppGrid ? -dir : dir;
                if (owner.reducedMotion || !owner.animations) {
                    dockRv.scrollBy(scrollDir * step, 0);
                } else {
                    dockRv.smoothScrollBy(scrollDir * step, 0, Motion.easeOutExpo(), 240);
                }
            });
            rootFrame.addView(indicator, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            dockRv.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                    syncScrollIndicator(dx);
                    if (dx != 0 && owner.listener != null) {
                        owner.listener.onDockCarouselScrolled(dx);
                    }
                }
            });
            dockRv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> syncScrollIndicator(0));
        }

        private static FrameLayout createRoot(ViewGroup outerParent) {
            FrameLayout fl = new FrameLayout(outerParent.getContext());
            fl.setClipChildren(false);
            fl.setClipToPadding(false);
            fl.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return fl;
        }

        void syncItems() {
            innerAdapter.notifyDataSetChanged();
            dockRv.post(() -> syncScrollIndicator(0));
        }

        void syncIndicatorGeometry(float dockLeft, float dockRight, float cardTop, float cardBot, float barCenterY) {
            indicator.setGeometry(dockLeft, dockRight, cardTop, cardBot, barCenterY);
        }

        void syncScrollIndicator(int dx) {
            int offset = dockRv.computeHorizontalScrollOffset();
            int range = dockRv.computeHorizontalScrollRange();
            int extent = dockRv.computeHorizontalScrollExtent();
            indicator.updateScroll(offset, range, extent, dx);
        }

        int visualColumnFor(int logicalPos) {
            RecyclerView.ViewHolder vh = dockRv.findViewHolderForAdapterPosition(logicalPos);
            int w = dockRv.getWidth();
            if (vh != null && w > 0 && owner.dockSize > 0) {
                float cx = (vh.itemView.getLeft() + vh.itemView.getRight()) * 0.5f;
                float frac = Math.max(0f, Math.min(0.999f, cx / (float) w));
                int col = (int) (frac * owner.dockSize);
                if (owner.rtlAppGrid) col = owner.dockSize - 1 - col;
                return Math.max(0, Math.min(owner.dockSize - 1, col));
            }
            return Math.max(0, Math.min(owner.dockSize - 1, logicalPos % Math.max(1, owner.dockSize)));
        }

        int logicalPosForVisualColumn(int col) {
            int w = dockRv.getWidth();
            int count = innerAdapter.getItemCount();
            if (count <= 0) return 0;
            if (w <= 0 || owner.dockSize <= 0) return Math.max(0, Math.min(count - 1, col));
            int visCol = owner.rtlAppGrid ? (owner.dockSize - 1 - col) : col;
            float targetX = (visCol + 0.5f) * (w / (float) owner.dockSize);
            int bestPos = 0;
            float bestDist = Float.MAX_VALUE;
            for (int i = 0; i < dockRv.getChildCount(); i++) {
                View child = dockRv.getChildAt(i);
                int pos = dockRv.getChildAdapterPosition(child);
                if (pos < 0 || pos >= count) continue;
                float cx = (child.getLeft() + child.getRight()) * 0.5f;
                float dist = Math.abs(cx - targetX);
                if (dist < bestDist) {
                    bestDist = dist;
                    bestPos = pos;
                }
            }
            return bestPos;
        }
    }

    static final class Holder extends RecyclerView.ViewHolder {
        private static int lastFocusedPos = -1;
        final AppAdapter owner;
        final View card;
        /** item_app.xml's tile_bg: the dark card behind an icon tile, or behind a banner that has transparent parts. */
        final Drawable cardBackground;
        TileSheenDrawable sheen;
        final ImageView banner;
        final ImageView icon;
        final TextView label;
        final TextView name;
        final int columns;
        /** Alpha of the name while the tile is not focused (always_show_names). */
        final float restNameAlpha;
        final boolean overshoot;
        /** A dock tile: it grows in place without advanced_effects' lift, which reads as off-centre in the band (#2135). */
        boolean inDock;
        /** True when this holder lives inside the inner horizontal overflow Dock RecyclerView. */
        boolean inDockCarousel;
        /** A folder tile in the grid keeps its name softly visible at rest. */
        boolean isFolder;

        int logicalPosition() {
            int raw = getBindingAdapterPosition();
            if (raw == RecyclerView.NO_POSITION) return RecyclerView.NO_POSITION;
            return inDockCarousel ? raw : owner.outerToLogical(raw);
        }
        private SpringAnimation tiltSpringX;
        private SpringAnimation tiltSpringY;

        void syncSheen() {
            if (owner.advancedEffects && sheen == null) {
                sheen = new TileSheenDrawable();
                card.setForeground(sheen);
            } else if (!owner.advancedEffects && sheen != null) {
                sheen.reset();
            }
        }

        void cancelTiltSprings() {
            if (tiltSpringX != null) tiltSpringX.cancel();
            if (tiltSpringY != null) tiltSpringY.cancel();
        }

        Holder(AppAdapter owner, View v, TileListener listener, int columns,
               float restNameAlpha, boolean overshoot) {
            super(v);
            this.owner = owner;
            this.columns = Math.max(1, columns);
            card = v.findViewById(R.id.card);
            // Solid dark card surface clipped exclusively by card's ViewOutlineProvider (cornerRadius),
            // avoiding tile_bg.xml's hardcoded 16dp corners that looked overly rounded at 6-7 columns
            // and stayed rounded when Sharp Corners (0dp) was enabled.
            cardBackground = new android.graphics.drawable.ColorDrawable(0xFF1C1C1E);
            sheen = owner.advancedEffects ? new TileSheenDrawable() : null;
            banner = v.findViewById(R.id.banner);
            icon = v.findViewById(R.id.icon);
            label = v.findViewById(R.id.label);
            name = v.findViewById(R.id.name);
            this.restNameAlpha = restNameAlpha;
            this.overshoot = overshoot;

            final float density = v.getResources().getDisplayMetrics().density;
            card.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    // 16dp at the design width, scaled down with the tile so small tiles keep the same shape.
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRadius(view.getWidth(), density));
                }
            });
            card.setClipToOutline(true);
            ExpressiveGlass.disableOutlineShadow(card);
            card.setCameraDistance(2400f * density);
            if (sheen != null) card.setForeground(sheen);

            card.setOnKeyListener((view, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                noteNavKey(keyCode);
                if (keyCode != KeyEvent.KEYCODE_DPAD_UP && keyCode != KeyEvent.KEYCODE_DPAD_DOWN
                        && keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
                int pos = logicalPosition();
                return listener != null && pos != RecyclerView.NO_POSITION && listener.onTileVerticalKey(pos, keyCode);
            });

            card.setOnFocusChangeListener((view, focused) -> {
                final boolean animations = owner.animations;
                final boolean advancedEffects = owner.advancedEffects;
                final boolean reducedMotion = owner.reducedMotion;
                syncSheen();
                cancelTiltSprings();
                if (!focused && activeSwayCard == view) stopAllFocusMotion();
                view.animate().cancel();
                banner.animate().cancel();
                name.animate().cancel();
                float scale = !animations ? 1f : advancedEffects ? 1.12f : 1.10f;
                float s = focused ? scale : 1f;
                float idleAlpha = isFolder && !inDock ? Math.max(restNameAlpha, 0.85f) : restNameAlpha;
                float idleNameY = isFolder && !inDock ? 0f : -density * 6f;
                if (!animations) {
                    view.setScaleX(1f);
                    view.setScaleY(1f);
                    view.setRotationX(0f);
                    view.setRotationY(0f);
                    view.setTranslationY(0f);
                    view.setTranslationZ(0f);
                    if (sheen != null) sheen.reset();
                    banner.setScaleX(1f);
                    banner.setScaleY(1f);
                    name.setAlpha(focused ? 1f : idleAlpha);
                    name.setTranslationY(0f);
                } else if (reducedMotion) {
                    view.setRotationX(0f);
                    view.setRotationY(0f);
                    if (sheen != null) sheen.onFocusChanged(focused, false, 1);
                    view.animate().scaleX(s).scaleY(s)
                            .translationY(focused && advancedEffects && !inDock ? -4f * density : 0f)
                            .translationZ(focused && advancedEffects ? 8f * density : 0f)
                            .setDuration(focused ? Motion.REDUCED_MS : 60)
                            .setInterpolator(Motion.smoothDecel())
                            .start();
                    name.setAlpha(focused ? 1f : idleAlpha);
                    name.setTranslationY(focused ? density * 4f : 0f);
                } else {
                    int posNow = logicalPosition();
                    int dCol = (lastFocusedPos >= 0 && posNow >= 0) ? (posNow % this.columns) - (lastFocusedPos % this.columns) : 1;
                    int dir = lastNavDirX != 0 ? lastNavDirX : (dCol < 0 ? -1 : 1);
                    if (focused && advancedEffects) {
                        if (sheen != null) sheen.onFocusChanged(true, true, dir);
                        // tvOS directional 3D spring tilt in navigation direction + subtle elliptical focus sway.
                        int dx = lastNavDirX != 0 ? lastNavDirX : (dCol == 0 ? 0 : (dCol < 0 ? -1 : 1));
                        int dy = lastNavDirY;
                        if (dx != 0 || dy != 0) {
                            view.setRotationY(dx * 12.5f);
                            view.setRotationX(-dy * 11.5f);
                            if (tiltSpringY == null) {
                                tiltSpringY = new SpringAnimation(view, DynamicAnimation.ROTATION_Y, 0f);
                                tiltSpringY.getSpring().setDampingRatio(0.30f).setStiffness(175f);
                                tiltSpringY.addUpdateListener((a, val, vel) -> {
                                    if (sheen != null) sheen.setTiltGlint(-val / 11f, -view.getRotationX() / 11f);
                                });
                            }
                            if (tiltSpringX == null) {
                                tiltSpringX = new SpringAnimation(view, DynamicAnimation.ROTATION_X, 0f);
                                tiltSpringX.getSpring().setDampingRatio(0.30f).setStiffness(175f);
                                tiltSpringX.addUpdateListener((a, val, vel) -> {
                                    if (sheen != null) sheen.setTiltGlint(-view.getRotationY() / 11f, -val / 11f);
                                });
                            }
                            tiltSpringY.animateToFinalPosition(0f);
                            tiltSpringX.animateToFinalPosition(0f);
                        }
                        scheduleFocusSway(view, sheen);
                    } else {
                        if (sheen != null) sheen.onFocusChanged(false, true, dir);
                        view.animate().rotationX(0f).rotationY(0f);
                    }
                    view.animate().setStartDelay(0L).scaleX(s).scaleY(s)
                            .translationY(focused && advancedEffects && !inDock ? -4f * density : 0f)
                            .translationZ(focused && advancedEffects ? 8f * density : 0f)
                            .setDuration(focused ? 230L : 165L)
                            .setInterpolator(!focused ? Motion.easeOutExpo()
                                    : (!overshoot ? Motion.easeOutExpo()
                                    : (advancedEffects ? Motion.tileFocus() : Motion.tileFocusPlain())))
                            .start();
                    if (advancedEffects && !isFolder) {
                        banner.animate().scaleX(focused ? 1.035f : 1f).scaleY(focused ? 1.035f : 1f)
                                .setDuration(focused ? 260L : 175L)
                                .setInterpolator(Motion.easeOutExpo())
                                .start();
                    } else {
                        banner.setScaleX(1f);
                        banner.setScaleY(1f);
                    }
                    name.animate().alpha(focused ? 1f : idleAlpha)
                            .translationY(focused ? density * 4f : idleNameY)
                            .setDuration(focused ? 220L : 160L)
                            .setInterpolator(Motion.easeOutExpo())
                            .start();
                }
                int pos = logicalPosition();
                if (focused && pos != RecyclerView.NO_POSITION) {
                    lastFocusedPos = pos;
                    if (listener != null) listener.onTileFocused(pos, view);
                }
            });
        }
    }
}
