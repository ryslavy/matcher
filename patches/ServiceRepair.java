package com.gathin.tvhome;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.provider.Settings;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Android takes an app's accessibility services off the enabled list when the app is force-stopped (Settings, a
 * cleaner app, or am force-stop), and on Android 14 an in-place APK/OTA update can leave {@code HomeKeyService}
 * simultaneously in {@code Bound services} AND {@code Crashed services} inside {@code AccessibilityManagerService}.
 * That half-crashed state stalls {@code KeyEventDispatcher} for its full 500 ms timeout on every remote key press,
 * causing delayed input followed by synthetic key-repeat bursts (jumping 4–5+ tiles per single click).
 *
 * <p>This helper performs a clean post-update OFF ({@code accessibility_enabled=0}) &rarr; settle &rarr; ON
 * ({@code accessibility_enabled=1}) teardown that clears {@code mCrashedServices} and recreates
 * {@code AccessibilityInputFilter} cleanly, tracked per {@link PackageInfo#lastUpdateTime} so both OTA updates
 * and ADB installs heal automatically.</p>
 */
final class ServiceRepair {
    private static final String PREFS = "accessibility_helpers";
    private static final String EXTERNAL_PREFS = "accessibility_external_helpers";
    private static final String KEY_LAST_REBOUND_UPDATE_TIME = "last_rebound_update_time";
    private static final ComponentName SLEEP_TIMER_SERVICE =
            new ComponentName("io.github.luyzfernando08.sleeptimer",
                    "io.github.luyzfernando08.sleeptimer.SleepService");
    private static final AtomicBoolean REPAIR_IN_FLIGHT = new AtomicBoolean(false);

    private ServiceRepair() {
    }

    static void connected(Context context, Class<?> service) {
        prefs(context).edit().putBoolean(service.getName(), true).apply();
    }

    static void disconnected(Context context, Class<?> service) {
        if (REPAIR_IN_FLIGHT.get()) return;
        prefs(context).edit().remove(service.getName()).apply();
    }

    static void restore(Context context) {
        restoreInternal(context, false, null);
    }

    /**
     * Always runs the clean OFF &rarr; ON Accessibility teardown after an in-place APK / OTA upgrade
     * ({@code MY_PACKAGE_REPLACED}) or self-healed key-filter lag detection so Android 14 clears
     * {@code Crashed services} and resets {@code KeyEventDispatcher} latency to 0 ms.
     */
    static void forceRebindAfterUpdate(Context context) {
        restoreInternal(context, true, null);
    }

    static void forceRebindAfterUpdate(Context context, @Nullable BroadcastReceiver.PendingResult pendingResult) {
        restoreInternal(context, true, pendingResult);
    }

    private static long ownLastUpdateTime(Context context) {
        try {
            PackageInfo pi = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return pi != null ? pi.lastUpdateTime : 0L;
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            return 0L;
        }
    }

    private static void finishPending(@Nullable BroadcastReceiver.PendingResult pendingResult) {
        if (pendingResult != null) {
            try {
                pendingResult.finish();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void restoreInternal(Context context, boolean forceCycle,
                                        @Nullable BroadcastReceiver.PendingResult pendingResult) {
        if (context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                != PackageManager.PERMISSION_GRANTED) {
            finishPending(pendingResult);
            return;
        }
        try {
            final Context app = context.getApplicationContext();
            final ContentResolver cr = app.getContentResolver();
            final long currentUpdateTime = ownLastUpdateTime(app);
            final SharedPreferences ext = app.getSharedPreferences(EXTERNAL_PREFS, Context.MODE_PRIVATE);
            final long lastReboundTime = ext.getLong(KEY_LAST_REBOUND_UPDATE_TIME, 0L);
            final boolean upgradedSinceLastBind = currentUpdateTime > 0L && currentUpdateTime != lastReboundTime;
            final boolean needsCycle = forceCycle || upgradedSinceLastBind;

            String initialList = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            List<ComponentName> enabled = parseEnabled(initialList);
            List<ComponentName> recorded = collectRecorded(app, ext, enabled);
            if (recorded.isEmpty()) {
                finishPending(pendingResult);
                return;
            }
            boolean missing = false;
            for (ComponentName name : recorded) {
                if (!enabled.contains(name)) {
                    missing = true;
                    break;
                }
            }
            // Hisense songshan's standby kill leaves the list naming the helper and only drops the switch to 0, with
            // the helper marked crashed (#3404): a confirmed 0 needs the same cycle.
            if (!needsCycle && !missing && Settings.Secure.getInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, -1) != 0) {
                finishPending(pendingResult);
                return;
            }
            if (!REPAIR_IN_FLIGHT.compareAndSet(false, true)) {
                finishPending(pendingResult);
                return;
            }
            final long settleDelayMs = needsCycle ? 1200L : 0L;
            final long offPauseMs = 950L;
            new Thread(() -> {
                try {
                    // Let Android 14 finish PACKAGE_ADDED / AccessibilityManagerService package-replace
                    // housekeeping before cycling OFF -> ON so mCrashedServices cannot be re-populated.
                    if (settleDelayMs > 0L) Thread.sleep(settleDelayMs);

                    // Re-read the live list AFTER settling so concurrent installs never cause a stale mismatch.
                    String liveList = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                    List<ComponentName> liveEnabled = parseEnabled(liveList);
                    List<ComponentName> liveRecorded = collectRecorded(app, ext, liveEnabled);
                    if (liveRecorded.isEmpty()) return;

                    StringBuilder others = new StringBuilder();
                    for (ComponentName name : liveEnabled) {
                        if (liveRecorded.contains(name)) continue;
                        if (others.length() > 0) others.append(':');
                        others.append(name.flattenToShortString());
                    }
                    StringBuilder updated = new StringBuilder(others);
                    for (ComponentName name : liveRecorded) {
                        if (updated.length() > 0) updated.append(':');
                        updated.append(name.flattenToShortString());
                    }
                    final String without = others.toString();
                    final String with = updated.toString();

                    // Step 1: Tear down cleanly (accessibility_enabled=0 when empty forces full InputFilter reset
                    // and wipes mCrashedServices on Android 14).
                    if (!replaceList(cr, liveList, without)) return;
                    if (without.isEmpty()) {
                        Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 0);
                    }
                    Thread.sleep(offPauseMs);

                    // Step 2: Re-read current list after pause and merge our recorded services cleanly so
                    // concurrent system/add-on changes never leave accessibility_enabled stuck at 0.
                    String afterPause = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                    List<ComponentName> currentAfter = parseEnabled(afterPause);
                    StringBuilder merged = new StringBuilder();
                    for (ComponentName name : currentAfter) {
                        if (merged.length() > 0) merged.append(':');
                        merged.append(name.flattenToShortString());
                    }
                    for (ComponentName name : liveRecorded) {
                        if (currentAfter.contains(name)) continue;
                        if (merged.length() > 0) merged.append(':');
                        merged.append(name.flattenToShortString());
                    }
                    if (merged.length() > 0) {
                        Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, merged.toString());
                        Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
                    }

                    if (currentUpdateTime > 0L) {
                        ext.edit().putLong(KEY_LAST_REBOUND_UPDATE_TIME, currentUpdateTime).apply();
                    }
                } catch (RuntimeException | InterruptedException ignored) {
                    // The setting is the system's; a refusal leaves the helper off, as before.
                } finally {
                    REPAIR_IN_FLIGHT.set(false);
                    finishPending(pendingResult);
                }
            }, "ServiceRepair").start();
        } catch (RuntimeException ignored) {
            finishPending(pendingResult);
        }
    }

    private static List<ComponentName> parseEnabled(@Nullable String list) {
        List<ComponentName> out = new ArrayList<>();
        if (list != null) {
            for (String entry : list.split(":")) {
                ComponentName name = ComponentName.unflattenFromString(entry);
                if (name != null) out.add(name);
            }
        }
        return out;
    }

    private static List<ComponentName> collectRecorded(Context app, SharedPreferences ext,
                                                       List<ComponentName> enabled) {
        List<ComponentName> recorded = new ArrayList<>();
        for (String service : prefs(app).getAll().keySet()) {
            ComponentName cn = new ComponentName(app.getPackageName(), service);
            if (!recorded.contains(cn)) recorded.add(cn);
        }
        // On Android 14, an in-place APK upgrade calls onUnbind() right before killing the old process
        // (which removes our service from prefs), even though enabled_accessibility_services still lists
        // our own package's service. Preserve any enabled service from our own package so OTA bounce-rebind
        // always brings HomeKeyService back cleanly!
        String ownPkg = app.getPackageName();
        for (ComponentName cn : enabled) {
            if (ownPkg.equals(cn.getPackageName()) && !recorded.contains(cn)) {
                recorded.add(cn);
                prefs(app).edit().putBoolean(cn.getClassName(), true).apply();
            }
        }
        // Also guard Sleep Timer's SleepService once observed enabled so an accidental force-stop
        // never leaves Sleep Timer disabled in Accessibility settings.
        String sleepKey = SLEEP_TIMER_SERVICE.flattenToShortString();
        if (enabled.contains(SLEEP_TIMER_SERVICE)) {
            if (!ext.getBoolean(sleepKey, false)) {
                ext.edit().putBoolean(sleepKey, true).apply();
            }
            if (!recorded.contains(SLEEP_TIMER_SERVICE)) recorded.add(SLEEP_TIMER_SERVICE);
        } else if (ext.getBoolean(sleepKey, false)) {
            try {
                app.getPackageManager().getServiceInfo(SLEEP_TIMER_SERVICE, 0);
                if (!recorded.contains(SLEEP_TIMER_SERVICE)) recorded.add(SLEEP_TIMER_SERVICE);
            } catch (PackageManager.NameNotFoundException ignored) {
                ext.edit().remove(sleepKey).apply();
            }
        }
        return recorded;
    }

    /** Writes the enabled list only while it still reads {@code expected}; an absent list counts as empty. */
    private static boolean replaceList(ContentResolver cr, String expected, String updated) {
        String now = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return Objects.equals(now == null ? "" : now, expected == null ? "" : expected)
                && Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, updated);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
