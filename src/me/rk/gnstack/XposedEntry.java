package me.rk.gnstack;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * LSPosed entry point for GNStack (me.rk.gnstack).
 */
public class XposedEntry implements IXposedHookLoadPackage {
    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null) return;
        if ("me.rk.gnstack".equals(lpparam.packageName)) {
            try {
                XposedHelpers.findAndHookMethod(
                    "me.rk.gnstack.MainActivity",
                    lpparam.classLoader,
                    "isModuleActive",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            param.setResult(Boolean.TRUE);
                        }
                    });
            } catch (Throwable ignored) {}
            return;
        }
        if ("com.android.systemui".equals(lpparam.packageName)) {
            new NotifGroupStackHook().handleLoadPackage(lpparam);
        }
    }
}
