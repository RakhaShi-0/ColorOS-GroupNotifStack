package me.rk.gnstack;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;
import java.lang.reflect.Method;

/**
 * Lightweight 0-GC live config using Settings.Global (1.5s cache) with safe defaults,
 * so toggles & geometry controls in the UI apply immediately without restarting SystemUI.
 */
public final class StackConfig {
    public static final String KEY_ENABLED = "gnstack_enabled";
    public static final String KEY_MORPH = "gnstack_collapse_morph";
    public static final String KEY_LOCKSCREEN = "gnstack_lockscreen";
    public static final String KEY_CHILD_BLUR = "gnstack_child_blur";
    public static final String KEY_MAX_LAYERS = "gnstack_max_layers";            // 1..3
    public static final String KEY_PARENT_HEIGHT_DP = "gnstack_parent_height_dp"; // 62..76
    public static final String KEY_STACK_DEPTH = "gnstack_stack_depth";          // 0=Compact, 1=Normal, 2=Deep
    public static final String KEY_VEIL = "gnstack_veil_pct";                    // 0..200 (%)
    public static final String KEY_BLUR_ALPHA = "gnstack_blur_alpha_pct";        // 40..100 (%)
    public static final String KEY_HOOK_HEALTH = "gnstack_hook_health";          // -1=unknown, 0=OK, >0=failures

    private static volatile boolean sEnabled = true;
    private static volatile boolean sMorph = true;
    private static volatile boolean sLockscreen = true;
    private static volatile boolean sChildBlur = true;
    private static volatile int sMaxLayers = 3;
    private static volatile int sParentHeightDp = 64;
    private static volatile int sStackDepth = 1;
    private static volatile float sVeil = 1.0f;
    private static volatile float sBlurAlpha = 1.0f;
    private static volatile long sLastSyncMs = 0L;
    private static volatile ContentResolver sResolver = null;
    private static volatile int sReportedFailures = -1;
    private static volatile boolean sHealthWritten = false;

    public static ContentResolver getResolver() {
        if (sResolver != null) return sResolver;
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method curApp = at.getMethod("currentApplication");
            Object app = curApp.invoke(null);
            if (app instanceof Context) {
                sResolver = ((Context) app).getContentResolver();
            }
        } catch (Throwable ignored) {}
        return sResolver;
    }

    private static void syncIfNeeded() {
        long now = System.nanoTime() / 1_000_000L;
        if (now - sLastSyncMs < 1500L) return;
        sLastSyncMs = now;
        try {
            ContentResolver cr = getResolver();
            if (cr == null) return;
            if (!sHealthWritten && sReportedFailures >= 0) {
                try {
                    Method putInt = Settings.Global.class.getMethod("putInt", ContentResolver.class, String.class, int.class);
                    putInt.invoke(null, cr, KEY_HOOK_HEALTH, sReportedFailures);
                    sHealthWritten = true;
                } catch (Throwable ignored) {}
            }
            sEnabled = Settings.Global.getInt(cr, KEY_ENABLED, 1) != 0;
            sMorph = Settings.Global.getInt(cr, KEY_MORPH, 1) != 0;
            sLockscreen = Settings.Global.getInt(cr, KEY_LOCKSCREEN, 1) != 0;
            sChildBlur = Settings.Global.getInt(cr, KEY_CHILD_BLUR, 1) != 0;
            sMaxLayers = Math.max(1, Math.min(3, Settings.Global.getInt(cr, KEY_MAX_LAYERS, 3)));
            sParentHeightDp = Math.max(62, Math.min(76, Settings.Global.getInt(cr, KEY_PARENT_HEIGHT_DP, 64)));
            sStackDepth = Math.max(0, Math.min(2, Settings.Global.getInt(cr, KEY_STACK_DEPTH, 1)));
            sVeil = Math.max(0, Math.min(200, Settings.Global.getInt(cr, KEY_VEIL, 100))) / 100f;
            sBlurAlpha = Math.max(40, Math.min(100, Settings.Global.getInt(cr, KEY_BLUR_ALPHA, 100))) / 100f;
        } catch (Throwable ignored) {}
    }

    public static boolean isEnabled() { syncIfNeeded(); return sEnabled; }
    public static boolean isMorphEnabled() { syncIfNeeded(); return sEnabled; }
    public static boolean isLockscreenEnabled() { syncIfNeeded(); return sLockscreen; }
    public static boolean isChildBlurEnabled() { syncIfNeeded(); return sChildBlur; }
    public static int getMaxLayers() { syncIfNeeded(); return sMaxLayers; }
    public static int getParentHeightDp() { syncIfNeeded(); return sParentHeightDp; }
    public static int getStackDepth() { syncIfNeeded(); return sStackDepth; }
    public static float getVeilScale() { syncIfNeeded(); return sVeil; }
    public static float getBlurAlphaScale() { syncIfNeeded(); return sBlurAlpha; }

    public static void reportHookHealth(int failures) {
        sReportedFailures = failures;
        sHealthWritten = false;
        try {
            ContentResolver cr = getResolver();
            if (cr == null) return;
            Method putInt = Settings.Global.class.getMethod("putInt", ContentResolver.class, String.class, int.class);
            putInt.invoke(null, cr, KEY_HOOK_HEALTH, failures);
            sHealthWritten = true;
        } catch (Throwable ignored) {}
    }

    public static void setInt(Context ctx, String key, int value) {
        try {
            Method putInt = Settings.Global.class.getMethod("putInt", ContentResolver.class, String.class, int.class);
            putInt.invoke(null, ctx.getContentResolver(), key, value);
        } catch (Throwable ignored) {
            try {
                Runtime.getRuntime().exec(new String[]{"su", "-c", "settings put global " + key + " " + value});
            } catch (Throwable ignored2) {}
        }
        sLastSyncMs = 0L;
    }

    public static int getInt(Context ctx, String key, int defVal) {
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), key, defVal);
        } catch (Throwable ignored) {
            return defVal;
        }
    }

    public static void resetDefaults(Context ctx) {
        setInt(ctx, KEY_ENABLED, 1);
        setInt(ctx, KEY_LOCKSCREEN, 1);
        setInt(ctx, KEY_CHILD_BLUR, 1);
        setInt(ctx, KEY_MAX_LAYERS, 3);
        setInt(ctx, KEY_PARENT_HEIGHT_DP, 64);
        setInt(ctx, KEY_STACK_DEPTH, 1);
        setInt(ctx, KEY_VEIL, 100);
        setInt(ctx, KEY_BLUR_ALPHA, 100);
    }
}
