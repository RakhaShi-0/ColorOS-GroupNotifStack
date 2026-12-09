package me.rk.gnstack;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;
import java.lang.reflect.Method;

/**
 * Lightweight 0-GC live config using Settings.Global (1.5s cache) with safe default=true,
 * so toggles in the minimalist UI apply immediately without restarting SystemUI.
 */
public final class StackConfig {
    public static final String KEY_ENABLED = "gnstack_enabled";
    public static final String KEY_MORPH = "gnstack_collapse_morph";

    private static volatile boolean sEnabled = true;
    private static volatile boolean sMorph = true;
    private static volatile long sLastSyncMs = 0L;
    private static volatile ContentResolver sResolver = null;

    private static ContentResolver getResolver() {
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
            sEnabled = Settings.Global.getInt(cr, KEY_ENABLED, 1) != 0;
            sMorph = Settings.Global.getInt(cr, KEY_MORPH, 1) != 0;
        } catch (Throwable ignored) {}
    }

    public static boolean isEnabled() {
        syncIfNeeded();
        return sEnabled;
    }

    public static boolean isMorphEnabled() {
        syncIfNeeded();
        return sEnabled && sMorph;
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
}
