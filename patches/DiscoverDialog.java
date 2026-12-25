package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Frosted Liquid Glass Discover overlay embedded inside {@link OverlayActivity} ({@code MODE_DISCOVER}):
 * surfaces Continue Watching (Android TV Watch Next + preview channels with progress bars & hold-OK hide)
 * and Unsponsored Trending Picks (TMDB / Trakt / Plex filtered to installed apps, opening in Nuvio or app)
 * while keeping the main Home screen completely minimal and clutter-free.
 */
final class DiscoverDialog {

    private static final ExecutorService IO = Executors.newFixedThreadPool(2);
    private static final ExecutorService IMG_IO = Executors.newFixedThreadPool(3);

    private final Activity activity;
    private final float density;
    private final boolean reducedMotion;
    private final Runnable onDismissed;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final FrameLayout panelStage;
    private final LinearLayout panel;
    @Nullable private FocusRingController focusRing;
    @Nullable private FrameLayout embeddedHost;
    @Nullable private Dialog qrDialog;
    @Nullable private PopupWindow actionPopup;
    private LinearLayout watchNextStrip;
    private View watchNextHeader;
    private View watchNextPermRow;
    private LinearLayout picksStrip;
    private TextView picksEmptyView;
    private final TextView[] filterTabs = new TextView[3];
    private int activeFilter; // 0 = All, 1 = Movies, 2 = TV
    private List<TrendingPicksRepository.Pick> allPicks = new ArrayList<>();
    private boolean closed;
    private boolean dismissing;

    DiscoverDialog(Activity activity, boolean reducedMotion, Runnable onDismissed) {
        this.activity = activity;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.reducedMotion = reducedMotion;
        this.onDismissed = onDismissed;

        int pad = FocusRingController.wrapInsetPx(density);
        panelStage = new FrameLayout(activity);
        panelStage.setClipChildren(false);
        panelStage.setClipToPadding(false);

        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        panel.setPadding(dp(20), dp(18), dp(20), dp(14));
        ExpressiveGlass.applyPanelSurface(panel, density, 26f, false, false);
        panel.setOnClickListener(v -> { /* consume */ });

        buildChrome();

        android.util.DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        int panelW = Math.min(dp(860), Math.max(dp(560), dm.widthPixels - dp(80)));
        int panelH = Math.min(dp(490), Math.max(dp(340), dm.heightPixels - dp(64)));
        FrameLayout.LayoutParams innerLp = new FrameLayout.LayoutParams(panelW, panelH);
        innerLp.setMargins(pad, pad, pad, pad);
        panelStage.addView(panel, innerLp);
        focusRing = FocusRingController.attach(panelStage, panel, density, !reducedMotion, reducedMotion);
    }

    private void buildChrome() {
        // Header row: title + quick QR setup & refresh pills
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), 0, dp(8), 0);
        header.setClipChildren(false);
        header.setClipToPadding(false);

        TextView title = new TextView(activity);
        title.setText(R.string.discover_title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(22f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        ExpressiveGlass.applyLuminousTitle(title, density, false);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView qrBtn = makePill(activity.getString(R.string.qr_setup_short));
        qrBtn.setOnClickListener(v -> {
            if (qrDialog != null && qrDialog.isShowing()) qrDialog.dismiss();
            qrDialog = QrSetupDialog.show(activity, () -> loadData(true), this::setPanelContentBlur);
        });
        LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(-2, dp(34));
        qrLp.rightMargin = dp(8);
        header.addView(qrBtn, qrLp);

        TextView refreshBtn = makePill(activity.getString(R.string.discover_refresh));
        refreshBtn.setOnClickListener(v -> loadData(true));
        header.addView(refreshBtn, new LinearLayout.LayoutParams(-2, dp(34)));

        panel.addView(header, new LinearLayout.LayoutParams(-1, -2));

        ScrollView bodyScroll = new ScrollView(activity);
        bodyScroll.setVerticalScrollBarEnabled(false);
        bodyScroll.setVerticalFadingEdgeEnabled(true);
        bodyScroll.setFadingEdgeLength(dp(16));
        bodyScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        FocusRingController.clipScrollContainers(bodyScroll);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        body.setPadding(0, dp(4), 0, dp(22));

        // Section 1: Continue Watching
        TextView wnLabel = makeSectionLabel(activity.getString(R.string.discover_continue_watching));
        watchNextHeader = wnLabel;
        body.addView(wnLabel);

        watchNextPermRow = buildWatchNextPermissionBanner();
        body.addView(watchNextPermRow);

        HorizontalScrollView wnScroll = new HorizontalScrollView(activity);
        wnScroll.setHorizontalScrollBarEnabled(false);
        wnScroll.setHorizontalFadingEdgeEnabled(true);
        wnScroll.setFadingEdgeLength(dp(18));
        wnScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        wnScroll.setClipChildren(false);
        wnScroll.setClipToPadding(false);
        watchNextStrip = new LinearLayout(activity);
        watchNextStrip.setOrientation(LinearLayout.HORIZONTAL);
        watchNextStrip.setClipChildren(false);
        watchNextStrip.setClipToPadding(false);
        watchNextStrip.setPadding(dp(12), dp(12), dp(16), dp(14));
        wnScroll.addView(watchNextStrip);
        body.addView(wnScroll, new LinearLayout.LayoutParams(-1, -2));

        // Section 2: Trending Picks header + filter tabs
        LinearLayout picksHead = new LinearLayout(activity);
        picksHead.setOrientation(LinearLayout.HORIZONTAL);
        picksHead.setGravity(Gravity.CENTER_VERTICAL);
        picksHead.setPadding(dp(8), 0, dp(12), 0);
        picksHead.setClipChildren(false);
        picksHead.setClipToPadding(false);
        LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(-1, -2);
        phLp.topMargin = dp(4);
        phLp.bottomMargin = dp(2);

        TextView picksLabel = makeSectionLabel(activity.getString(R.string.discover_trending));
        picksLabel.setPadding(dp(4), dp(2), dp(4), dp(2));
        picksHead.addView(picksLabel, new LinearLayout.LayoutParams(0, -2, 1f));

        String[] tabNames = {
                activity.getString(R.string.discover_tab_all),
                activity.getString(R.string.discover_tab_movies),
                activity.getString(R.string.discover_tab_shows)
        };
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView tab = makePill(tabNames[i]);
            tab.setMinWidth(dp(64));
            tab.setOnClickListener(v -> {
                activeFilter = idx;
                updateTabStyles();
                renderPicks();
            });
            filterTabs[i] = tab;
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-2, dp(34));
            if (i > 0) tLp.leftMargin = dp(6);
            picksHead.addView(tab, tLp);
        }
        body.addView(picksHead, phLp);
        updateTabStyles();

        picksEmptyView = new TextView(activity);
        picksEmptyView.setTextColor(0xB8DCE8F8);
        picksEmptyView.setTextSize(14f);
        picksEmptyView.setPadding(dp(12), dp(12), dp(12), dp(12));
        picksEmptyView.setVisibility(View.GONE);
        body.addView(picksEmptyView);

        HorizontalScrollView picksScroll = new HorizontalScrollView(activity);
        picksScroll.setHorizontalScrollBarEnabled(false);
        picksScroll.setHorizontalFadingEdgeEnabled(true);
        picksScroll.setFadingEdgeLength(dp(18));
        picksScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        picksScroll.setClipChildren(false);
        picksScroll.setClipToPadding(false);
        picksStrip = new LinearLayout(activity);
        picksStrip.setOrientation(LinearLayout.HORIZONTAL);
        picksStrip.setClipChildren(false);
        picksStrip.setClipToPadding(false);
        picksStrip.setPadding(dp(12), dp(12), dp(16), dp(18));
        picksScroll.addView(picksStrip);
        body.addView(picksScroll, new LinearLayout.LayoutParams(-1, -2));

        bodyScroll.addView(body, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        scrollLp.topMargin = dp(6);
        panel.addView(bodyScroll, scrollLp);
        ExpressiveGlass.applyAdaptiveContentTheme(panel);
    }

    private View buildWatchNextPermissionBanner() {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(ExpressiveGlass.makeAdaptiveCardBg(density, 14f, false));

        TextView msg = new TextView(activity);
        msg.setText(R.string.discover_grant_watchnext_msg);
        msg.setTextColor(0xD8EEF4FF);
        msg.setTextSize(13.5f);
        row.addView(msg, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView btn = makePill(activity.getString(R.string.discover_grant_adb_btn));
        btn.setOnClickListener(v -> {
            btn.setEnabled(false);
            Toast.makeText(activity, R.string.adb_connecting, Toast.LENGTH_SHORT).show();
            IO.execute(() -> {
                String err = null;
                try {
                    LocalAdbClient.grantTvPermissions(activity, () -> main.post(() ->
                            Toast.makeText(activity, R.string.adb_accept_prompt, Toast.LENGTH_LONG).show()));
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final String fErr = err;
                main.post(() -> {
                    btn.setEnabled(true);
                    if (fErr == null) {
                        Toast.makeText(activity, R.string.discover_grant_success, Toast.LENGTH_SHORT).show();
                        loadData(false);
                    } else {
                        Toast.makeText(activity, fErr, Toast.LENGTH_LONG).show();
                    }
                });
            });
        });
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, dp(34));
        bLp.leftMargin = dp(12);
        row.addView(btn, bLp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = dp(12);
        lp.rightMargin = dp(12);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);
        row.setVisibility(View.GONE);
        return row;
    }

    void showInOverlay(FrameLayout host, boolean smokedGlass) {
        if (closed) return;
        this.embeddedHost = host;
        ExpressiveGlass.setPanelSmoked(panel, smokedGlass);
        if (panelStage.getParent() instanceof ViewGroup) {
            ((ViewGroup) panelStage.getParent()).removeView(panelStage);
        }
        panelStage.setAlpha(0f);
        if (!reducedMotion) {
            panelStage.setScaleX(0.95f);
            panelStage.setScaleY(0.95f);
            panelStage.setTranslationY(dp(42));
        }
        host.addView(panelStage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        panelStage.post(() -> panelStage.postOnAnimation(() -> {
            if (closed || dismissing) return;
            if (activity instanceof OverlayActivity) {
                ((OverlayActivity) activity).notifyContentRevealStarted();
            }
            Motion.revealModal(panelStage, density, reducedMotion);
        }));
        loadData(false);
    }

    void setSmoked(boolean smoked) {
        ExpressiveGlass.setPanelSmoked(panel, smoked);
    }

    boolean isShowing() {
        return !closed && embeddedHost != null && panelStage.getParent() != null;
    }

    void animateClose() {
        if (closed || dismissing) return;
        dismissing = true;
        if (reducedMotion) {
            close();
            return;
        }
        Motion.dismissModal(panelStage, density, false, this::close);
    }

    private void setPanelContentBlur(boolean blurred) {
        ExpressiveGlass.animatePanelContentBlur(panel, focusRing != null ? focusRing.glassView() : null,
                density, blurred, reducedMotion);
    }

    void close() {
        if (closed) return;
        closed = true;
        dismissing = false;
        if (qrDialog != null) {
            try { if (qrDialog.isShowing()) qrDialog.dismiss(); } catch (RuntimeException ignored) { }
            qrDialog = null;
        }
        dismissActionPopup();
        ExpressiveGlass.clearPanelContentBlurImmediate(panel, focusRing != null ? focusRing.glassView() : null);
        panelStage.animate().cancel();
        if (panelStage.getParent() instanceof ViewGroup) {
            ((ViewGroup) panelStage.getParent()).removeView(panelStage);
        }
        onDismissed.run();
    }

    private void loadData(boolean forceRefresh) {
        boolean hasWnPerm = WatchNextRepository.hasPermission(activity);
        watchNextPermRow.setVisibility(FeaturePrefs.isWatchNextEnabled(activity) && !hasWnPerm
                ? View.VISIBLE : View.GONE);

        IO.execute(() -> {
            List<WatchNextRepository.Item> wnItems = WatchNextRepository.load(activity);
            List<TrendingPicksRepository.Pick> picks = TrendingPicksRepository.load(activity, forceRefresh);
            main.post(() -> {
                if (closed || activity.isFinishing() || activity.isDestroyed()) return;
                renderWatchNext(wnItems);
                allPicks = picks;
                renderPicks();
                focusFirstInteractive();
            });
        });
    }

    private void renderWatchNext(List<WatchNextRepository.Item> items) {
        watchNextStrip.removeAllViews();
        if (items.isEmpty()) {
            watchNextStrip.setVisibility(View.GONE);
            if (watchNextPermRow.getVisibility() != View.VISIBLE) {
                watchNextHeader.setVisibility(View.GONE);
            }
            return;
        }
        watchNextHeader.setVisibility(View.VISIBLE);
        watchNextStrip.setVisibility(View.VISIBLE);
        for (WatchNextRepository.Item item : items) {
            View card = buildWatchNextCard(item);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(208), dp(148));
            lp.rightMargin = dp(14);
            watchNextStrip.addView(card, lp);
        }
    }

    private View buildWatchNextCard(WatchNextRepository.Item item) {
        FrameLayout card = new FrameLayout(activity);
        card.setFocusable(true);
        card.setClickable(true);
        card.setClipToOutline(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(16f * density));
        bg.setColor(0x28182230);
        bg.setStroke(Math.max(1, dp(1)), 0x38FFFFFF);
        card.setBackground(bg);

        ImageView art = new ImageView(activity);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(art, new FrameLayout.LayoutParams(-1, -1));
        if (item.artworkUri != null) {
            loadUriAsync(item.artworkUri, art);
        }

        // Bottom dark scrim for text legibility
        View scrim = new View(activity);
        GradientDrawable sc = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xCC06090F});
        scrim.setBackground(sc);
        card.addView(scrim, new FrameLayout.LayoutParams(-1, dp(76), Gravity.BOTTOM));

        LinearLayout meta = new LinearLayout(activity);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setPadding(dp(10), 0, dp(10), dp(8));

        TextView title = new TextView(activity);
        title.setText(item.title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(13.5f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(title);

        String sub = item.episode != null ? (item.episode + " · " + item.appName) : item.appName;
        TextView subView = new TextView(activity);
        subView.setText(sub);
        subView.setTextColor(0xC0DCE6F5);
        subView.setTextSize(11.5f);
        subView.setSingleLine(true);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(subView);

        float prog = item.progress();
        if (prog > 0f) {
            FrameLayout barTrack = new FrameLayout(activity);
            GradientDrawable trackBg = new GradientDrawable();
            trackBg.setCornerRadius(2f * density);
            trackBg.setColor(0x44FFFFFF);
            barTrack.setBackground(trackBg);
            View barFill = new View(activity);
            GradientDrawable fillBg = new GradientDrawable();
            fillBg.setCornerRadius(2f * density);
            fillBg.setColor(0xFF60A5FA);
            barFill.setBackground(fillBg);
            barTrack.addView(barFill, new FrameLayout.LayoutParams(Math.max(dp(6), Math.round(dp(188) * prog)), -1));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, dp(4));
            bLp.topMargin = dp(5);
            meta.addView(barTrack, bLp);
        }

        card.addView(meta, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        Motion.attachPillFocus(card, 1.04f, 1f, density, reducedMotion);
        FocusRingController.configure(card, 1.04f, 1f, 16f, 0);
        attachFocusScrollCushion(card);

        card.setOnClickListener(v -> {
            Intent launch = WatchNextRepository.buildLaunchIntent(activity, item);
            if (launch != null) {
                try {
                    activity.startActivity(launch);
                    close();
                } catch (Exception e) {
                    Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
                }
            }
        });
        card.setOnLongClickListener(v -> {
            FeaturePrefs.hideWatchNextItem(activity, item.hideKey());
            Toast.makeText(activity, R.string.discover_hidden_toast, Toast.LENGTH_SHORT).show();
            loadData(false);
            return true;
        });
        return card;
    }

    private void renderPicks() {
        picksStrip.removeAllViews();
        List<TrendingPicksRepository.Pick> filtered = new ArrayList<>();
        for (TrendingPicksRepository.Pick p : allPicks) {
            if (activeFilter == 1 && !"movie".equals(p.kind)) continue;
            if (activeFilter == 2 && !"tv".equals(p.kind)) continue;
            filtered.add(p);
        }
        if (filtered.isEmpty()) {
            picksStrip.setVisibility(View.GONE);
            picksEmptyView.setVisibility(View.VISIBLE);
            picksEmptyView.setText(FeaturePrefs.tmdbKey(activity).isEmpty() && !PlexClient.isConfigured(activity)
                    ? R.string.discover_empty_no_key
                    : R.string.discover_empty_no_matches);
            return;
        }
        picksEmptyView.setVisibility(View.GONE);
        picksStrip.setVisibility(View.VISIBLE);
        for (TrendingPicksRepository.Pick p : filtered) {
            View card = buildPickCard(p);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(166), dp(224));
            lp.rightMargin = dp(14);
            picksStrip.addView(card, lp);
        }
    }

    private View buildPickCard(TrendingPicksRepository.Pick pick) {
        FrameLayout card = new FrameLayout(activity);
        card.setFocusable(true);
        card.setClickable(true);
        card.setClipToOutline(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(16f * density));
        bg.setColor(0x2C182230);
        bg.setStroke(Math.max(1, dp(1)), 0x38FFFFFF);
        card.setBackground(bg);

        ImageView poster = new ImageView(activity);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(poster, new FrameLayout.LayoutParams(-1, -1));
        String url = !pick.posterUrl.isEmpty() ? pick.posterUrl : pick.backdropUrl;
        if (!url.isEmpty()) {
            IO.execute(() -> {
                Bitmap bmp = TrendingPicksRepository.loadCachedBitmap(activity, url, dp(220));
                if (bmp != null) {
                    main.post(() -> {
                        if (!closed) poster.setImageBitmap(bmp);
                    });
                }
            });
        }

        // Top service badge pill
        if (!pick.serviceLabel.isEmpty()) {
            TextView badge = new TextView(activity);
            badge.setText(pick.serviceLabel);
            badge.setTextColor(Color.WHITE);
            badge.setTextSize(10.5f);
            badge.setTypeface(UiFont.family(badge.getContext(), "sans-serif-medium", R.string.font_medium));
            badge.setPadding(dp(8), dp(3), dp(8), dp(3));
            GradientDrawable bBg = new GradientDrawable();
            bBg.setCornerRadius(ExpressiveGlass.effectiveRadiusPx(10f * density));
            bBg.setColor(0xB80E1522);
            badge.setBackground(bBg);
            FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
            bLp.setMargins(dp(8), dp(8), dp(8), 0);
            card.addView(badge, bLp);
        }

        View scrim = new View(activity);
        scrim.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xDD06090F}));
        card.addView(scrim, new FrameLayout.LayoutParams(-1, dp(88), Gravity.BOTTOM));

        LinearLayout meta = new LinearLayout(activity);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setPadding(dp(10), 0, dp(10), dp(9));

        TextView title = new TextView(activity);
        title.setText(pick.title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(13.5f);
        title.setTypeface(UiFont.family(title.getContext(), "sans-serif-medium", R.string.font_medium));
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(title);

        if (!pick.subtitle.isEmpty()) {
            TextView sub = new TextView(activity);
            sub.setText(pick.subtitle);
            sub.setTextColor(0xC0DCE6F5);
            sub.setTextSize(11f);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            meta.addView(sub);
        }
        card.addView(meta, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        Motion.attachPillFocus(card, 1.045f, 1f, density, reducedMotion);
        FocusRingController.configure(card, 1.045f, 1f, 16f, 0);
        attachFocusScrollCushion(card);
        card.setOnClickListener(v -> launchPickOption(new TrendingPicksRepository.ServiceOption(
                pick.serviceLabel, pick.targetPkg, pick.deepLink)));
        card.setOnLongClickListener(v -> {
            showPickAppChooser(pick, v);
            return true;
        });
        card.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_MENU) {
                showPickAppChooser(pick, v);
                return true;
            }
            return false;
        });
        return card;
    }

    private void attachFocusScrollCushion(View card) {
        final View.OnFocusChangeListener prev = card.getOnFocusChangeListener();
        card.setOnFocusChangeListener((v, focused) -> {
            if (prev != null) prev.onFocusChange(v, focused);
            if (focused) {
                v.post(() -> {
                    if (!closed && v.isFocused() && v.getWidth() > 0 && v.getHeight() > 0) {
                        Rect r = new Rect(-dp(16), -dp(18), v.getWidth() + dp(16), v.getHeight() + dp(22));
                        v.requestRectangleOnScreen(r, false);
                    }
                });
            }
        });
    }

    private void launchPickOption(TrendingPicksRepository.ServiceOption option) {
        Intent launch = TrendingPicksRepository.buildLaunchIntent(activity, option);
        if (launch != null) {
            try {
                activity.startActivity(launch);
                close();
            } catch (Exception e) {
                Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    private void dismissActionPopup() {
        PopupWindow popup = actionPopup;
        actionPopup = null;
        if (popup != null) {
            try { if (popup.isShowing()) popup.dismiss(); } catch (RuntimeException ignored) { }
        }
        setPanelContentBlur(false);
    }

    private void showPickAppChooser(TrendingPicksRepository.Pick pick, View anchor) {
        if (closed) return;
        dismissActionPopup();
        List<TrendingPicksRepository.ServiceOption> options = TrendingPicksRepository.launchOptions(activity, pick);
        if (options.isEmpty()) {
            Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
            return;
        }
        View menuPanel = activity.getLayoutInflater().inflate(R.layout.popup_inputs, panel, false);
        ExpressiveGlass.applyPanelSurface(menuPanel, density, 20f, !ExpressiveGlass.hasActiveBackdropForSubmenu(), false);
        LinearLayout rows = menuPanel.findViewById(R.id.rows);

        // Header showing the selected title + "Open in…"
        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(dp(14), dp(8), dp(14), dp(8));

        TextView headTitle = new TextView(activity);
        headTitle.setText(pick.title);
        headTitle.setTextColor(Color.WHITE);
        headTitle.setTextSize(15f);
        headTitle.setTypeface(UiFont.family(headTitle.getContext(), "sans-serif-medium", R.string.font_medium));
        headTitle.setSingleLine(true);
        headTitle.setEllipsize(TextUtils.TruncateAt.END);
        headTitle.setIncludeFontPadding(false);
        head.addView(headTitle);

        TextView headSub = new TextView(activity);
        headSub.setText(R.string.discover_open_in);
        headSub.setTextColor(0xA6DCE6F5);
        headSub.setTextSize(12f);
        headSub.setTypeface(UiFont.family(headSub.getContext(), "sans-serif", R.string.font_regular));
        headSub.setSingleLine(true);
        headSub.setIncludeFontPadding(false);
        LinearLayout.LayoutParams hsLp = new LinearLayout.LayoutParams(-1, -2);
        hsLp.topMargin = dp(3);
        head.addView(headSub, hsLp);
        rows.addView(head, new LinearLayout.LayoutParams(-1, -2));

        int menuPad = FocusRingController.wrapInsetPx(density);
        FrameLayout ringHost = FocusRingController.wrapPopup(menuPanel, density, !reducedMotion, reducedMotion);
        final boolean[] dismissingMenu = new boolean[1];
        final PopupWindow[] menuRef = new PopupWindow[1];
        FrameLayout menuHost = new FrameLayout(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                        PopupWindow m = menuRef[0];
                        if (!dismissingMenu[0] && m != null && m.isShowing()) {
                            dismissingMenu[0] = true;
                            setPanelContentBlur(false);
                            Motion.dismissDropdown(this, density, false, menuPad, reducedMotion, m::dismiss);
                        }
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        menuHost.setClipChildren(false);
        menuHost.setClipToPadding(false);
        menuHost.addView(ringHost, new FrameLayout.LayoutParams(-1, -2));
        PointerSupport.install(menuHost);
        UiClickSound.attachFocusSound(menuHost);

        PopupWindow menu = new PopupWindow(menuHost, dp(260) + 2 * menuPad, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        menuRef[0] = menu;
        actionPopup = menu;
        menu.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        menu.setOutsideTouchable(true);
        menu.setAnimationStyle(0);
        menu.setElevation(0f);
        menu.setOnDismissListener(() -> {
            dismissingMenu[0] = false;
            Motion.cancelPanelAnim(menuHost);
            ringHost.animate().cancel();
            if (actionPopup == menu) {
                actionPopup = null;
                setPanelContentBlur(false);
            }
            if (!closed && isShowing() && anchor.isAttachedToWindow()) {
                panel.post(() -> {
                    if (!closed && isShowing() && actionPopup == null && anchor.isAttachedToWindow()) {
                        anchor.requestFocus();
                    }
                });
            }
        });

        PackageManager pm = activity.getPackageManager();
        View firstRow = null;
        int rowStartIdx = rows.getChildCount();
        for (TrendingPicksRepository.ServiceOption opt : options) {
            View row = activity.getLayoutInflater().inflate(R.layout.item_input, rows, false);
            row.setBackground(ExpressiveGlass.makeAdaptiveRowBg(density, 14f, false));
            row.setFocusable(true);
            row.setFocusableInTouchMode(true);

            ImageView iconView = row.findViewById(R.id.icon);
            Drawable appIcon = null;
            try {
                appIcon = pm.getApplicationIcon(opt.pkg);
            } catch (Exception ignored) {
            }
            if (appIcon != null) {
                iconView.setImageDrawable(appIcon);
                iconView.setImageTintList(null);
                ExpressiveGlass.markPreserveImage(iconView);
                iconView.setVisibility(View.VISIBLE);
            } else {
                iconView.setVisibility(View.GONE);
            }

            TextView titleTv = row.findViewById(R.id.title);
            titleTv.setText(opt.label);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);

            row.findViewById(R.id.dot).setVisibility(View.GONE);
            TextView statusTv = row.findViewById(R.id.status);
            if (opt.deepLink != null) {
                statusTv.setText(R.string.discover_open_direct);
                statusTv.setVisibility(View.VISIBLE);
            } else {
                statusTv.setVisibility(View.GONE);
            }

            row.setOnClickListener(v -> {
                dismissActionPopup();
                launchPickOption(opt);
            });
            Motion.attachRowFocus(row, density, reducedMotion);
            ExpressiveGlass.applyAdaptiveContentTheme(row);
            rows.addView(row);
            if (firstRow == null) firstRow = row;
        }
        ExpressiveGlass.applyAdaptiveContentTheme(head);

        // Lock vertical D-pad bounds cleanly inside the app rows
        int totalChildren = rows.getChildCount();
        for (int i = rowStartIdx; i < totalChildren; i++) {
            final int idx = i;
            rows.getChildAt(i).setOnKeyListener((v, key, event) -> event.getAction() == KeyEvent.ACTION_DOWN
                    && (key == KeyEvent.KEYCODE_DPAD_LEFT
                    || key == KeyEvent.KEYCODE_DPAD_RIGHT
                    || (key == KeyEvent.KEYCODE_DPAD_UP && idx == rowStartIdx)
                    || (key == KeyEvent.KEYCODE_DPAD_DOWN && idx == totalChildren - 1)));
        }

        int menuWidth = dp(264);
        for (int i = rowStartIdx; i < totalChildren; i++) {
            TextView tv = rows.getChildAt(i).findViewById(R.id.title);
            menuWidth = Math.max(menuWidth, (int) Math.ceil(tv.getPaint().measureText(tv.getText().toString())) + dp(124));
        }
        menuWidth = Math.min(menuWidth, Math.max(dp(220), panel.getWidth() - dp(32)));
        menu.setWidth(menuWidth + 2 * menuPad);
        menuPanel.measure(View.MeasureSpec.makeMeasureSpec(menuWidth, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);

        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int[] pLoc = new int[2];
        panel.getLocationOnScreen(pLoc);
        Rect bounds = new Rect(pLoc[0], pLoc[1], pLoc[0] + panel.getWidth(), pLoc[1] + panel.getHeight());
        int x = Math.max(bounds.left + dp(14), Math.min(loc[0] + anchor.getWidth() - dp(12), bounds.right - menuWidth - dp(14)));
        int y = Math.max(bounds.top + dp(14), Math.min(loc[1] + dp(12), bounds.bottom - menuPanel.getMeasuredHeight() - dp(14)));

        menuHost.setAlpha(0f);
        if (!reducedMotion) {
            menuHost.setPivotX(menuPad + menuWidth * 0.5f);
            menuHost.setPivotY(menuPad);
            menuHost.setScaleX(0.94f);
            menuHost.setScaleY(0.90f);
            menuHost.setTranslationY(-40f * density);
        }
        menu.showAtLocation(activity.getWindow().getDecorView(), Gravity.TOP | Gravity.START, x - menuPad, y - menuPad);
        if (firstRow != null) firstRow.requestFocus();
        menuHost.post(() -> menuHost.postOnAnimation(() -> {
            if (actionPopup != menu || !menu.isShowing()) return;
            setPanelContentBlur(true);
            Motion.revealDropdown(menuHost, density, false, menuPad, reducedMotion);
        }));
    }

    private void loadUriAsync(Uri uri, ImageView target) {
        final int maxW = dp(260);
        IMG_IO.execute(() -> {
            Bitmap bmp = null;
            try {
                if ("https".equalsIgnoreCase(uri.getScheme())) {
                    bmp = TrendingPicksRepository.loadCachedBitmap(activity, uri.toString(), maxW);
                } else {
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
                        if (in != null) BitmapFactory.decodeStream(in, null, bounds);
                    }
                    int sample = 1;
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        while (bounds.outWidth / (sample * 2) >= maxW) sample *= 2;
                    }
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = sample;
                    try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
                        if (in != null) bmp = BitmapFactory.decodeStream(in, null, opts);
                    }
                }
            } catch (Exception | OutOfMemoryError ignored) {
            }
            if (bmp != null) {
                final Bitmap ready = bmp;
                main.post(() -> {
                    if (!closed) target.setImageBitmap(ready);
                });
            }
        });
    }

    private void focusFirstInteractive() {
        if (watchNextStrip.getChildCount() > 0) {
            watchNextStrip.getChildAt(0).requestFocus();
        } else if (picksStrip.getChildCount() > 0) {
            picksStrip.getChildAt(0).requestFocus();
        } else if (filterTabs[0] != null) {
            filterTabs[0].requestFocus();
        }
    }

    private void updateTabStyles() {
        for (int i = 0; i < filterTabs.length; i++) {
            TextView tab = filterTabs[i];
            if (tab == null) continue;
            boolean sel = i == activeFilter;
            tab.setSelected(sel);
            tab.setBackground(ExpressiveGlass.makeAdaptiveChoiceBg(density, 17f, 0x60A5FA));
            tab.setPadding(dp(16), 0, dp(16), 0);
            tab.setTextColor(sel ? ExpressiveGlass.adaptivePrimaryTextColor() : ExpressiveGlass.adaptiveSecondaryTextColor());
        }
    }

    private TextView makeSectionLabel(String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(0xD8E8F0FC);
        tv.setTextSize(14f);
        tv.setTypeface(UiFont.family(tv.getContext(), "sans-serif-medium", R.string.font_medium));
        tv.setPadding(dp(12), dp(2), dp(12), dp(2));
        return tv;
    }

    private TextView makePill(String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(ExpressiveGlass.adaptivePillTextColors());
        tv.setTextSize(13f);
        tv.setTypeface(UiFont.family(tv.getContext(), "sans-serif-medium", R.string.font_medium));
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setMinHeight(dp(34));
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setBackground(ExpressiveGlass.makeAdaptiveTileBg(density, 17f, 0));
        tv.setPadding(dp(16), 0, dp(16), dp(1));
        Motion.attachPillFocus(tv, 1.04f, 1f, density, reducedMotion);
        FocusRingController.configure(tv, 1.04f, 1f, 17f, 0);
        return tv;
    }

    private int dp(int value) {
        return Math.round(value * density);
    }
}
