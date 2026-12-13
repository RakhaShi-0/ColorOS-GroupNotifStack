package me.rk.gnstack;

import android.view.View;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * GNStack — Stacked Notification Group Cards
 *
 * Attached RenderNode behind-parent stacking with live native blur and smooth collapse morphing:
 * 1. ExpandableNotificationRow.getCollapsedHeight() / getIntrinsicHeight():
 *    Reserves +10dp (2 notifs) or +18dp (3+ notifs) of open space outside/below the parent card.
 * 2. NotificationBackgroundView.setActualHeight(int) + setBottom(mainBottom):
 *    Shortens BOTH oplusColorBg AND MetaBallBlurDrawable so the parent card stops cleanly at mainBottom.
 * 3. NotificationStackScrollLayout.drawChild(Canvas, View, long) [beforeHookedMethod]:
 *    Draws 1 or 2 narrower stacked cards directly onto NotificationStackScrollLayout's Canvas
 *    immediately BEFORE the parent ExpandableNotificationRow draws on top of them!
 *    - Parent card physically overlaps the top of the child cards (true 3D stacking!).
 *    - Child cards sit cleanly in the open space below the parent card (zero ExpandableOutlineView clip!).
 *    - Tracks live translationX / translationY / alpha / clipTop / clipBottom on every single frame
 *      (0-GC, zero flickering, works identically in Portrait & Landscape).
 */
public class NotifGroupStackHook {
    private static final String TAG = "GNStack";

    private static final String CLS_ROW = "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow";
    private static final String CLS_BG = "com.android.systemui.statusbar.notification.row.NotificationBackgroundView";
    private static final String CLS_NSSL = "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout";

    private static Method mIsSummary = null;
    private static Method mAreChildrenExpanded = null;
    private static Method mGetAttachedChildren = null;
    private static Method mGetActualHeight = null;
    private static Method mNotifyHeightChanged = null;
    private static final java.util.WeakHashMap<Object, Integer> sRowConfigSpec = new java.util.WeakHashMap<>();
    private static Method mGetTranslation = null;
    private static Method mGetCollapsedHeight = null;
    private static Method mGetClipTop = null;
    private static Method mGetClipBottom = null;
    private static Method mBgSetActualHeight = null;

    private static Field fBgNormal = null;
    private static Field fChildrenContainer = null;
    private static Field fPrivateLayout = null;
    private static final ThreadLocal<Boolean> sInMenuHeightUpdate = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static Field fBgActualWidth = null;
    private static Field fBgExpandAnimRunning = null;
    private static Field fBgNormalColor = null;
    private static Field fBgDrawableAlpha = null;
    private static Object sPath = null;
    private static Object sDirCw = null;
    private static Method mPathReset = null;
    private static Method mPathAddRound = null;
    private static Method mCanvasClipOutPath = null;
    private static Method mCanvasScale = null;

    // 0-GC reusable draw objects
    private static Object sFillPaint = null;
    private static Object sStrokePaint = null;
    private static Object sRectF = null;
    private static Method mPaintSetColor = null;
    private static Method mRectSet = null;
    private static Method mCanvasSave = null;
    private static Method mCanvasRestore = null;
    private static Method mCanvasClipRect = null;
    private static Method mCanvasDrawRoundRect = null;
    private static Method mViewSetBottom = null;
    private static Method mViewGetLeft = null;
    private static Method mViewGetTop = null;
    private static Method mViewGetWidth = null;
    private static Method mViewGetTx = null;
    private static Method mViewGetTy = null;
    private static Method mViewGetAlpha = null;
    private static Method mViewGetTransAlpha = null;
    private static Method mViewGetScaleX = null;
    private static Method mViewGetScaleY = null;
    private static Method mViewGetPivotX = null;
    private static Method mViewGetPivotY = null;
    private static Method mViewGetVisibility = null;

    private static Method mViewGetBottom = null;
    private static Method mViewGetRight = null;
    private static Method mViewLayout = null;
    private static Method mViewGetParent = null;
    private static Method mViewGetResources = null;
    private static Method mResGetConfig = null;
    private static Field fCfgUiMode = null;
    private static Field fCfgFontScale = null;
    private static float sFontScale = 1.0f;
    private static boolean sCachedDark = true;
    private static long sDarkCheckMs = 0L;

    private static float sDensity = 3.0f;
    private static boolean sDrawReady = false;
    private static boolean sLoggedFirst = false;

    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!"com.android.systemui".equals(lpparam.packageName)) return;

        try {
            Class<?> resCls = Class.forName("android.content.res.Resources");
            Object sysRes = resCls.getMethod("getSystem").invoke(null);
            Object dm = resCls.getMethod("getDisplayMetrics").invoke(sysRes);
            float d = dm.getClass().getField("density").getFloat(dm);
            if (d > 0.5f) sDensity = d;
        } catch (Throwable ignored) {}

        initDrawReflection();

        try {
            final Class<?> rowCls = XposedHelpers.findClass(CLS_ROW, lpparam.classLoader);
            Class<?> bgCls = XposedHelpers.findClass(CLS_BG, lpparam.classLoader);
            Class<?> nsslCls = XposedHelpers.findClass(CLS_NSSL, lpparam.classLoader);

            mIsSummary = rowCls.getMethod("isSummaryWithChildren");
            mAreChildrenExpanded = rowCls.getMethod("areChildrenExpanded");
            mGetAttachedChildren = rowCls.getMethod("getAttachedChildren");
            mGetActualHeight = rowCls.getMethod("getActualHeight");
            try { mNotifyHeightChanged = rowCls.getMethod("notifyHeightChanged", boolean.class); } catch (Throwable ignored) {}
            try { mGetTranslation = rowCls.getMethod("getTranslation"); } catch (Throwable ignored) {}
            try {
                mGetClipTop = rowCls.getMethod("getClipTopAmount");
                mGetClipBottom = rowCls.getMethod("getClipBottomAmount");
            } catch (Throwable ignored) {}

            mBgSetActualHeight = bgCls.getMethod("setActualHeight", int.class);
            fBgNormal = findField(rowCls, "mBackgroundNormal");
            fBgActualWidth = findField(bgCls, "mActualWidth");
            fBgExpandAnimRunning = findField(bgCls, "mExpandAnimationRunning");
            fBgNormalColor = findField(bgCls, "mNormalColor");
            fBgDrawableAlpha = findField(bgCls, "mDrawableAlpha");

            // 1. Reserve native open space outside/below collapsed grouped notification cards
            //    and lock collapsed parent height to exact 64dp (2-line Title + Description = o),
            //    so ColorOS collapse animation lands DIRECTLY on o without ever visiting default O (~90dp)!
            XposedHelpers.findAndHookMethod(rowCls, "getCollapsedHeight", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    int layers = getRawGroupLayers(param.thisObject);
                    if (layers <= 0) return;
                    Integer orig = (Integer) param.getResult();
                    if (orig != null && orig > 0) {
                        param.setResult(getParentHeightPx() + getStackPadPx(layers));
                    }
                }
            });
            XposedHelpers.findAndHookMethod(rowCls, "getIntrinsicHeight", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    int layers = getRawGroupLayers(param.thisObject);
                    if (layers <= 0) return;
                    try {
                        Boolean expanded = (Boolean) mAreChildrenExpanded.invoke(param.thisObject);
                        if (expanded != null && expanded) return;
                    } catch (Throwable ignored) {}
                    Integer orig = (Integer) param.getResult();
                    if (orig != null && orig > 0) {
                        param.setResult(getParentHeightPx() + getStackPadPx(layers));
                    }
                }
            });

            // 2. Shorten NotificationBackgroundView (MetaBallBlurDrawable + oplusColorBg)
            //    IMMEDIATELY to exactParentH for BOTH parent and collapsing child0 (0px height delta on landing!).
            XposedHelpers.findAndHookMethod(bgCls, "setActualHeight", int.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Object bgView = param.thisObject;
                    if (!(bgView instanceof View) || mViewGetParent == null) return;
                    try {
                                                Object parent = mViewGetParent.invoke(bgView);
                        if (parent == null || !rowCls.isInstance(parent)) return;

                        int h = (Integer) param.args[0];
                        int minMainH = (int) (24f * sDensity);
                        int exactParentH = getParentHeightPx();
                        int layers = getCollapsedGroupLayers(parent);
                        if (layers > 0) {
                            int pad = getStackPadPx(layers);
                            if (h > pad + minMainH) {
                                param.args[0] = Math.min(h - pad, exactParentH);
                            }
                        } else if (h > minMainH && h != exactParentH) {
                            Object ncc = mViewGetParent.invoke(parent);
                            if (ncc != null && ncc.getClass().getSimpleName().contains("ChildrenContainer")) {
                                Object groupRow = mViewGetParent.invoke(ncc);
                                if (groupRow != null && rowCls.isInstance(groupRow) && getCollapsedGroupLayers(groupRow) > 0) {
                                    param.args[0] = exactParentH;
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object bgView = param.thisObject;
                    if (!(bgView instanceof View) || mViewGetParent == null) return;
                    try {
                        Object parent = mViewGetParent.invoke(bgView);
                        if (parent == null || !rowCls.isInstance(parent)) return;
                        int targetH = (Integer) param.args[0];
                        if (targetH <= (int) (24f * sDensity)) return;
                        int layers = getCollapsedGroupLayers(parent);
                        if (layers > 0) {
                            setBgBottom(bgView, targetH);
                        } else {
                            Object ncc = mViewGetParent.invoke(parent);
                            if (ncc != null && ncc.getClass().getSimpleName().contains("ChildrenContainer")) {
                                Object groupRow = mViewGetParent.invoke(ncc);
                                if (groupRow != null && rowCls.isInstance(groupRow) && getCollapsedGroupLayers(groupRow) > 0) {
                                    setBgBottom(bgView, targetH);
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });

            // Re-sync background bottom on layout / children change / expand
            XC_MethodHook resyncHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    syncBgBottom(param.thisObject);
                }
            };
            XposedHelpers.findAndHookMethod(rowCls, "onLayout",
                boolean.class, int.class, int.class, int.class, int.class, resyncHook);
            try {
                XposedHelpers.findAndHookMethod(rowCls, "onAttachedChildrenCountChanged", resyncHook);
            } catch (Throwable t) { hookFailed("onAttachedChildrenCountChanged", t); }
            try {
                XposedHelpers.findAndHookMethod(rowCls, "setChildrenExpanded", boolean.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        Object row = param.thisObject;
                        Boolean exp = (Boolean) param.args[0];
                        if (exp != null && !exp) {
                            if (StackConfig.isMorphEnabled()) captureCollapseMorphState(row);
                        } else {
                            sMorphStates.remove(row);
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object row = param.thisObject;
                        syncBgBottom(row);
                        Boolean exp = (Boolean) param.args[0];
                        if (exp != null && !exp && mViewPostInvalidate != null) {
                            try { mViewPostInvalidate.invoke(row); } catch (Throwable ignored) {}
                        }
                    }
                });
            } catch (Throwable t) { hookFailed("setChildrenExpanded", t); }

            // 2b. Native Swipe Menu Height Sync:
            //     Feed exactParentH (instead of mainH + pad) to NotificationMenuRow.onParentHeightUpdate()
            //     so ColorOS natively sizes, centers, and morphs the gear & trash icons for the parent card height!
            try {
                Class<?> expViewCls = XposedHelpers.findClass(
                    "com.android.systemui.statusbar.notification.row.ExpandableView", lpparam.classLoader);
                XposedHelpers.findAndHookMethod(expViewCls, "getActualHeight", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!Boolean.TRUE.equals(sInMenuHeightUpdate.get())) return;
                        if (!rowCls.isInstance(param.thisObject)) return;
                        if (!StackConfig.isEnabled()) return;
                        int layers = getCollapsedGroupLayers(param.thisObject);
                        if (layers <= 0) return;
                        int h = (Integer) param.getResult();
                        int ph = getParentHeightPx();
                        if (h > ph) param.setResult(ph);
                    }
                });
                XC_MethodHook menuHeightHook = new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        sInMenuHeightUpdate.set(Boolean.TRUE);
                    }
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        sInMenuHeightUpdate.set(Boolean.FALSE);
                    }
                };
                Class<?> menuRowCls = XposedHelpers.findClass(
                    "com.android.systemui.statusbar.notification.row.NotificationMenuRow", lpparam.classLoader);
                XposedBridge.hookAllMethods(menuRowCls, "onParentHeightUpdate", menuHeightHook);
                try {
                    Class<?> oplusMenuCls = XposedHelpers.findClass(
                        "com.oplus.systemui.statusbar.notification.row.OplusNotificationMenuRow", lpparam.classLoader);
                    XposedBridge.hookAllMethods(oplusMenuCls, "onParentHeightUpdate", menuHeightHook);
                } catch (Throwable t) { XposedBridge.log(TAG + ": Optional hook skipped [OplusNotificationMenuRow]"); }
            } catch (Throwable t) { hookFailed("NotificationMenuRow.onParentHeightUpdate (swipe menu clipping fix disabled)", t); }

            // 3. ATTACHED RENDER-NODE ARCHITECTURE:
            //    Hook ExpandableNotificationRow.dispatchDraw(Canvas) [beforeHookedMethod]!
            //    Drawing child cards INSIDE the row's own RenderNode guarantees 100% atomic attachment
            //    during Lockscreen clip, Capsule <-> Notif morph, Hover/Press scale, Bottom Stacking,
            //    and Shade Dismiss — ZERO orphan bars, ZERO lag, ZERO transform mismatch!
            Class<?> canvasCls = Class.forName("android.graphics.Canvas");
            XposedHelpers.findAndHookMethod(rowCls, "dispatchDraw",
                canvasCls, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!sDrawReady) return;
                        Object row = param.thisObject;
                        int layers = getCollapsedGroupLayers(row);
                        if (layers <= 0) return;

                        drawStackedAttached(param.args[0], (View) row, layers);
                    }
                });

            // 4. ColorOS card blur (PlatformBlurDrawable -> MetaBallBlurDrawable):
            //    Cache the parent's PlatformBlurDrawable so child cards render IDENTICAL ColorOS blur,
            //    and ALWAYS clamp parent blur bounds directly to (rowH - fullPad) when collapsed!
            try {
                Class<?> pbd = XposedHelpers.findClass("com.oplusos.systemui.common.blurability.platformblur.PlatformBlurDrawable", lpparam.classLoader);
                final Class<?> drCls = Class.forName("android.graphics.drawable.Drawable");
                final Method drGetCallback = drCls.getMethod("getCallback");
                sDrGetBounds = drCls.getMethod("getBounds");
                sDrSetBounds = drCls.getMethod("setBounds", int.class, int.class, int.class, int.class);
                sDrSetAlpha = drCls.getMethod("setAlpha", int.class);
                sDrDraw = drCls.getMethod("draw", canvasCls);
                final Class<?> rectCls = Class.forName("android.graphics.Rect");
                sRectL = rectCls.getField("left");
                sRectT = rectCls.getField("top");
                sRectR = rectCls.getField("right");
                sRectB = rectCls.getField("bottom");
                final Method vGetH = View.class.getMethod("getHeight");
                final Method vGetParent = View.class.getMethod("getParent");
                final Class<?> bgClsF = bgCls;
                XposedHelpers.findAndHookMethod(pbd, "draw", canvasCls, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(sDrawingChildBlur.get())) return;
                        try {
                            Object host = drGetCallback.invoke(param.thisObject);
                            if (host == null || !bgClsF.isInstance(host)) return;
                            sBgToPbd.put(host, param.thisObject);
                            Object parent = vGetParent.invoke(host);
                            if (parent == null || !rowCls.isInstance(parent)) return;
                            int layers = getCollapsedGroupLayers(parent);
                            int targetH = -1;
                            if (layers > 0) {
                                int rowH = (Integer) mGetActualHeight.invoke(parent);
                                int pad = getStackPadPx(layers);
                                int exactParentH = getParentHeightPx();
                                int baseH = (rowH > pad + (int) (24f * sDensity))
                                    ? (rowH - pad) : (Integer) vGetH.invoke(host);
                                targetH = Math.min(baseH, exactParentH);
                            } else {
                                // Check if this is child0 inside a collapsing group (childRow -> NotificationChildrenContainer -> groupRow)!
                                // Clamping child0's background to 64dp (o) eliminates the 90dp (O) card covering o during collapse!
                                Object ncc = vGetParent.invoke(parent);
                                if (ncc != null && ncc.getClass().getSimpleName().contains("ChildrenContainer")) {
                                    Object groupRow = vGetParent.invoke(ncc);
                                    if (groupRow != null && rowCls.isInstance(groupRow) && getCollapsedGroupLayers(groupRow) > 0) {
                                        targetH = getParentHeightPx();
                                    }
                                }
                            }
                            if (targetH > 0) {
                                Object r = sDrGetBounds.invoke(param.thisObject);
                                if (sRectB.getInt(r) != targetH) {
                                    sDrSetBounds.invoke(param.thisObject, sRectL.getInt(r), sRectT.getInt(r), sRectR.getInt(r), targetH);
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            } catch (Throwable t) {
                hookFailed("BackgroundBlurDrawable.draw (blur clamp)", t);
            }

            // 5. Show ONLY 1 notification in collapsed group parent natively via NotificationChildrenContainer!
            try {
                Class<?> nccCls = XposedHelpers.findClass(
                    "com.android.systemui.statusbar.notification.stack.NotificationChildrenContainer",
                    lpparam.classLoader);
                XposedBridge.hookAllMethods(nccCls, "getMaxAllowedVisibleChildren", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!StackConfig.isEnabled()) return;
                        if (param.args != null && param.args.length >= 1 && param.args[0] instanceof Boolean) {
                            if ((Boolean) param.args[0]) {
                                param.setResult(1);
                            }
                        } else {
                            try {
                                Object exp = XposedHelpers.getObjectField(param.thisObject, "mChildrenExpanded");
                                if (exp instanceof Boolean && !(Boolean) exp) {
                                    param.setResult(1);
                                }
                            } catch (Throwable ignored) {}
                        }
                    }
                });
                XposedBridge.log(TAG + ": Hooked NotificationChildrenContainer.getMaxAllowedVisibleChildren -> 1");
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": NCC hook failed: " + t.getMessage());
            }

            // 6. Separate Title & Description into 2 vertical lines inside collapsed group parent (HybridNotificationView)
            //    so the parent looks identical to a normal 2-line notification card!
            try {
                Class<?> hybridCls = XposedHelpers.findClass(
                    "com.android.systemui.statusbar.notification.row.HybridNotificationView",
                    lpparam.classLoader);
                final Field fTitle = findField(hybridCls, "mTitleView");
                final Field fText = findField(hybridCls, "mTextView");
                final Class<?> llCls = Class.forName("android.widget.LinearLayout");
                final Method mSetOrientation = llCls.getMethod("setOrientation", int.class);
                final Method mSetPad = View.class.getMethod("setPaddingRelative", int.class, int.class, int.class, int.class);
                final Method mGetLp = View.class.getMethod("getLayoutParams");
                final Class<?> mlpCls = Class.forName("android.view.ViewGroup$MarginLayoutParams");
                final Method mSetMarginStart = mlpCls.getMethod("setMarginStart", int.class);
                final Field fTopMargin = mlpCls.getField("topMargin");
                final Method mSetLp = View.class.getMethod("setLayoutParams", Class.forName("android.view.ViewGroup$LayoutParams"));
                final Method mSetMaxLines = Class.forName("android.widget.TextView").getMethod("setMaxLines", int.class);

                final java.util.WeakHashMap<Object, Boolean> modifiedHybrid = new java.util.WeakHashMap<>();
                XposedBridge.hookAllMethods(hybridCls, "bind", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        boolean enabled = StackConfig.isEnabled();
                        Object hv = param.thisObject;
                        if (!enabled && !modifiedHybrid.containsKey(hv)) return;
                        try {
                            Object titleV = (fTitle != null) ? fTitle.get(hv) : null;
                            Object textV = (fText != null) ? fText.get(hv) : null;
                            if (titleV instanceof View) {
                                Object p = (mViewGetParent != null) ? mViewGetParent.invoke(titleV) : View.class.getMethod("getParent").invoke(titleV);
                                if (p != null && llCls.isInstance(p)) {
                                    mSetOrientation.invoke(p, enabled ? 1 : 0);
                                }
                                mSetMaxLines.invoke(titleV, 1);
                            }
                            if (textV instanceof View) {
                                mSetMaxLines.invoke(textV, 1);
                                mSetPad.invoke(textV, 0, 0, 0, 0);
                                Object lp = mGetLp.invoke(textV);
                                if (lp != null && mlpCls.isInstance(lp)) {
                                    mSetMarginStart.invoke(lp, enabled ? 0 : (int) (4.0f * sDensity));
                                    fTopMargin.setInt(lp, enabled ? (int) (2.0f * sDensity) : 0);
                                    mSetLp.invoke(textV, lp);
                                }
                            }
                            if (enabled) modifiedHybrid.put(hv, Boolean.TRUE);
                            else modifiedHybrid.remove(hv);
                        } catch (Throwable ignored) {}
                    }
                });
                XposedBridge.log(TAG + ": Hooked HybridNotificationView.bind for 2-line Title + Description");
            } catch (Throwable t) {
                hookFailed("HybridNotificationView.bind", t);
            }

            // 6. Track Keyguard/Lockscreen state for separate Lockscreen toggle (0% draw overhead)
            try {
                Class<?> sbcCls = XposedHelpers.findClassIfExists(
                    "com.android.systemui.statusbar.StatusBarStateControllerImpl", lpparam.classLoader);
                if (sbcCls != null) {
                    XposedBridge.hookAllMethods(sbcCls, "setState", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (param.args != null && param.args.length > 0 && param.args[0] instanceof Integer) {
                                int st = (Integer) param.args[0];
                                sOnKeyguard = (st == 1 || st == 2);
                            }
                        }
                    });
                }
            } catch (Throwable t) {
                hookFailed("StatusBarStateControllerImpl.setState (optional)", t);
            }

            StackConfig.reportHookHealth(sHookFailures);
            XposedBridge.log(TAG + ": Loaded in com.android.systemui (" + sHookFailures + " hook failure(s))"
                + (sHookFailures > 0 ? " - ROM may differ from ColorOS 16, some features are disabled" : ""));
        } catch (Throwable t) {
            hookFailed("SystemUI Init", t);
            StackConfig.reportHookHealth(sHookFailures);
        }
    }

    private static boolean sLoggedGroupIds = false;

    /** Hide 2nd+ notification summary rows inside collapsed group parent so parent shows 1 notif only. */
    private static void trimGroupSummaryToOneNotif(Object rowObj) {
        if (!(rowObj instanceof View)) return;
        try {
            Boolean isSum = (Boolean) mIsSummary.invoke(rowObj);
            if (isSum == null || !isSum) return;
            Boolean expanded = (Boolean) mAreChildrenExpanded.invoke(rowObj);
            if (expanded != null && expanded) return;

            View root = (View) rowObj;
            Class<?> vgCls = Class.forName("android.view.ViewGroup");
            if (!vgCls.isInstance(root)) return;
            Method getChildCount = vgCls.getMethod("getChildCount");
            Method getChildAt = vgCls.getMethod("getChildAt", int.class);
            Method getId = View.class.getMethod("getId");
            Method setVis = View.class.getMethod("setVisibility", int.class);
            Object res = root.getClass().getMethod("getResources").invoke(root);
            Method getEntryName = res.getClass().getMethod("getResourceEntryName", int.class);

            StringBuilder dbg = sLoggedGroupIds ? null : new StringBuilder(TAG + ": GroupRow views=");
            java.util.ArrayDeque<View> q = new java.util.ArrayDeque<>();
            q.add(root);
            while (!q.isEmpty()) {
                View cur = q.poll();
                // Do not traverse into NotificationChildrenContainer (the expanded child rows)
                String cn = cur.getClass().getSimpleName();
                if (cn.contains("ChildrenContainer")) continue;

                int id = (Integer) getId.invoke(cur);
                if (id > 0) {
                    try {
                        String name = (String) getEntryName.invoke(res, id);
                        if (dbg != null && dbg.length() < 900) dbg.append(name).append(',');
                        if (name.equals("inbox_text1") || name.equals("inbox_text2") || name.equals("inbox_text3")
                                || name.equals("inbox_text4") || name.equals("inbox_text5") || name.equals("inbox_text6")
                                || name.equals("notification_group_second_line") || name.equals("notification_group_third_line")
                                || name.endsWith("_line2") || name.endsWith("_line3")
                                || name.endsWith("_item2") || name.endsWith("_item3")) {
                            setVis.invoke(cur, 8); // View.GONE
                        }
                    } catch (Throwable ignored) {}
                }
                if (vgCls.isInstance(cur)) {
                    int n = (Integer) getChildCount.invoke(cur);
                    for (int i = 0; i < n; i++) {
                        View ch = (View) getChildAt.invoke(cur, i);
                        if (ch != null) q.add(ch);
                    }
                }
            }
            if (dbg != null) {
                sLoggedGroupIds = true;
                XposedBridge.log(dbg.toString());
            }
        } catch (Throwable ignored) {}
    }

    /** layout() (not setBottom) so onSizeChanged fires and ColorOS MetaBall blur bounds follow. */
    private static void setBgBottom(Object bg, int bottom) throws Exception {
        if (mViewGetBottom == null || mViewLayout == null) return;
        int b = (Integer) mViewGetBottom.invoke(bg);
        if (b == bottom) return;
        int l = (Integer) mViewGetLeft.invoke(bg);
        int t = (Integer) mViewGetTop.invoke(bg);
        int r = (Integer) mViewGetRight.invoke(bg);
        mViewLayout.invoke(bg, l, t, r, bottom);
    }

    private static final java.util.WeakHashMap<Object, Boolean> sModifiedRows = new java.util.WeakHashMap<>();

    private static void syncBgBottom(Object row) {
        if (row == null || fBgNormal == null || mGetActualHeight == null || mViewGetBottom == null) return;
        try {
            boolean enabled = StackConfig.isEnabled();
            if (!enabled && !sModifiedRows.containsKey(row)) return;
            if (enabled) {
                trimGroupSummaryToOneNotif(row);
            }
            Object bg = fBgNormal.get(row);
            if (!(bg instanceof View)) return;
            int rowH = (Integer) mGetActualHeight.invoke(row);
            if (rowH <= 0) return;

            int layers = getCollapsedGroupLayers(row);
            if (layers > 0) {
                sModifiedRows.put(row, Boolean.TRUE);
                int pad = getStackPadPx(layers);
                int minMainH = (int) (24f * sDensity);
                if (rowH > pad + minMainH) {
                    int mainBottom = rowH - pad;
                    int bgBot = (Integer) mViewGetBottom.invoke(bg);
                    if (bgBot != mainBottom) {
                        mBgSetActualHeight.invoke(bg, rowH);
                        setBgBottom(bg, mainBottom);
                    }
                }
            } else {
                int bgBot = (Integer) mViewGetBottom.invoke(bg);
                if (bgBot != rowH) {
                    setBgBottom(bg, rowH);
                }
                if (fChildrenContainer != null && mViewSetTy != null) {
                    Object ncc = fChildrenContainer.get(row);
                    if (ncc instanceof View) {
                        mViewSetTy.invoke(ncc, 0f);
                    }
                }
                if (!enabled) sModifiedRows.remove(row);
            }
        } catch (Throwable ignored) {}
    }

    private static final class MorphState {
        long startMs;
        int layers;
        int startRowH;
        final java.lang.ref.WeakReference<?>[] childRef = new java.lang.ref.WeakReference<?>[3];
        final float[] handoffTop = new float[3];
        final float[] handoffH = new float[3];
        final float[] handoffScaleX = new float[3];
        final float[] startAlpha = new float[3];
        final boolean[] fromBottomStack = new boolean[3];
        final boolean[] handedOff = new boolean[3];
        final long[] handoffMs = new long[3];
        boolean loggedHandoff;
    }

    private static final java.util.WeakHashMap<Object, MorphState> sMorphStates = new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<Object, Object> sBgToPbd = new java.util.WeakHashMap<>();
    private static final ThreadLocal<Boolean> sDrawingChildBlur = new ThreadLocal<>();
    private static Method sDrGetBounds = null;
    private static Method sDrSetBounds = null;
    private static Method sDrSetAlpha = null;
    private static Method sDrDraw = null;
    private static Field sRectL = null, sRectT = null, sRectR = null, sRectB = null;
    private static Method mCanvasTranslate = null;
    private static Method mViewPostInvalidate = null;
    private static Method mViewGetHeight = null;
    private static Method mViewSetTy = null;
    private static Object sMorphInterpolator = null;
    private static Method mInterpGet = null;
    private static int sMorphLogCount = 0;

    private static float interpolateMorph(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        if (sMorphInterpolator != null && mInterpGet != null) {
            try {
                return (Float) mInterpGet.invoke(sMorphInterpolator, t);
            } catch (Throwable ignored) {}
        }
        float inv = 1.0f - t;
        return 1.0f - (inv * inv * inv);
    }

    /**
     * Snapshot live expanded child notification geometry (variable heights, positions,
     * and ColorOS bottom-stack scaleX/alpha/clipBottom!) right before collapse begins.
     */
    private static void captureCollapseMorphState(Object row) {
        try {
            int layers = getRawGroupLayers(row);
            if (layers <= 0) return;
            Boolean wasExpanded = (Boolean) mAreChildrenExpanded.invoke(row);
            if (wasExpanded == null || !wasExpanded) return;

            float nccY = 0f;
            if (fChildrenContainer == null) {
                fChildrenContainer = findField(row.getClass(), "mChildrenContainer");
            }
            if (fChildrenContainer != null) {
                Object ncc = fChildrenContainer.get(row);
                if (ncc instanceof View) {
                    nccY = (Integer) mViewGetTop.invoke(ncc) + (Float) mViewGetTy.invoke(ncc);
                }
            }

            List<?> children = (List<?>) mGetAttachedChildren.invoke(row);
            MorphState ms = new MorphState();
            ms.startMs = System.nanoTime() / 1_000_000L;
            ms.layers = layers;
            ms.startRowH = (Integer) mGetActualHeight.invoke(row);
            float defH = (float) getParentHeightPx();
            for (int k = 0; k < layers && k < 3; k++) {
                ms.handoffScaleX[k] = 1.0f;
                ms.startAlpha[k] = 1.0f;
                int childIdx = k + 1;
                if (children != null && children.size() > childIdx) {
                    Object ch = children.get(childIdx);
                    if (ch instanceof View) {
                        int vis = (Integer) mViewGetVisibility.invoke(ch);
                        float chA = (Float) mViewGetAlpha.invoke(ch);
                        if (mViewGetTransAlpha != null) {
                            chA *= (Float) mViewGetTransAlpha.invoke(ch);
                        }
                        float chSx = (mViewGetScaleX != null) ? (Float) mViewGetScaleX.invoke(ch) : 1.0f;
                        if (chSx < 0.4f || chSx > 1.05f) chSx = 1.0f;
                        float chTop = nccY + (Integer) mViewGetTop.invoke(ch) + (Float) mViewGetTy.invoke(ch);
                        int chH = (Integer) mGetActualHeight.invoke(ch);
                        if (chH <= 0 && mViewGetHeight != null) {
                            chH = (Integer) mViewGetHeight.invoke(ch);
                        }
                        if (chH <= 0) chH = Math.round(defH);
                        int chClipBot = (mGetClipBottom != null) ? (Integer) mGetClipBottom.invoke(ch) : 0;
                        int visH = Math.max(0, chH - chClipBot);

                        ms.childRef[k] = new java.lang.ref.WeakReference<>(ch);
                        ms.handoffTop[k] = chTop;
                        ms.handoffH[k] = (visH > 0) ? visH : chH;
                        ms.handoffScaleX[k] = chSx;
                        ms.startAlpha[k] = Math.max(0f, Math.min(1f, chA));
                        // If child was already hidden/collapsed in ColorOS's bottom-of-shade stack,
                        // do NOT spawn a full card in the bottom-stack zone (prevents flicker!).
                        if (vis != 0 || chA < 0.15f || visH < (int) (28f * sDensity)) {
                            ms.fromBottomStack[k] = true;
                        }
                    }
                }
                if (ms.handoffH[k] <= 0f) {
                    ms.handoffTop[k] = defH * (k + 1);
                    ms.handoffH[k] = defH;
                }
            }
            sMorphStates.put(row, ms);
            if (sMorphLogCount < 6) {
                sMorphLogCount++;
                XposedBridge.log(TAG + ": v6.4 collapse snap layers=" + layers
                    + " c1=(" + Math.round(ms.handoffTop[0]) + "," + Math.round(ms.handoffH[0])
                    + ",sx=" + String.format("%.2f", ms.handoffScaleX[0])
                    + ",a=" + String.format("%.2f", ms.startAlpha[0])
                    + ",bs=" + ms.fromBottomStack[0] + ")"
                    + (layers >= 2 ? " c2=(" + Math.round(ms.handoffTop[1]) + "," + Math.round(ms.handoffH[1])
                    + ",sx=" + String.format("%.2f", ms.handoffScaleX[1])
                    + ",a=" + String.format("%.2f", ms.startAlpha[1])
                    + ",bs=" + ms.fromBottomStack[1] + ")" : ""));
            }
        } catch (Throwable ignored) {}
    }

    private static Object sChildPath = null;
    private static Method mCanvasClipPath = null;

    private static void drawChildWithParentBlur(Object canvas, Object pbd,
            float cardLeft, float cardW, float inset, float top, float bottom, float radius,
            int fallbackColor, int brightVeilColor, int pbdAlpha, float effTx) throws Exception {
        float pbdLeft = cardLeft - effTx;
        float left = Math.max(pbdLeft + inset, cardLeft + inset);
        float right = Math.min(pbdLeft + cardW - inset, cardLeft + cardW - inset);
        float effR = radius;
        int h = Math.round(bottom - top);
        int origW = Math.round(cardW);
        if (right - left <= 4f || h <= 4 || origW <= 4) return;
        if (pbd != null && sDrGetBounds != null && sDrSetBounds != null && sDrDraw != null && mCanvasTranslate != null) {
            Object origR = sDrGetBounds.invoke(pbd);
            int ol = sRectL.getInt(origR), ot = sRectT.getInt(origR), or = sRectR.getInt(origR), ob = sRectB.getInt(origR);
            sDrawingChildBlur.set(Boolean.TRUE);
            mCanvasSave.invoke(canvas);
            try {
                // Clip to exact rounded rectangle so 1-layer & 2-layer bottom corners are always razor-sharp
                if (sChildPath != null && mCanvasClipPath != null) {
                    mPathReset.invoke(sChildPath);
                    mPathAddRound.invoke(sChildPath, left, top, right, bottom, effR, effR, sDirCw);
                    mCanvasClipPath.invoke(canvas, sChildPath);
                }
                mCanvasSave.invoke(canvas);
                try {
                    int origH = ob - ot;
                    int drawH = Math.max(h, (int) (48f * sDensity));
                    float scaleY = 1.0f;
                    if (origH > (int) (14f * sDensity) && h > origH) {
                        scaleY = (float) h / (float) origH;
                        drawH = origH;
                    }
                    float scaleX = (Math.abs(effTx) <= 1.0f) ? ((right - left) / cardW) : 1.0f;
                    if (Math.abs(scaleX - 1.0f) > 0.001f || Math.abs(scaleY - 1.0f) > 0.001f) {
                        mCanvasScale.invoke(canvas, scaleX, scaleY, pbdLeft + cardW * 0.5f, top);
                    }
                    mCanvasTranslate.invoke(canvas, pbdLeft, top);
                    sDrSetBounds.invoke(pbd, 0, 0, origW, drawH);
                    if (sDrSetAlpha != null) sDrSetAlpha.invoke(pbd, Math.max(0, Math.min(255, pbdAlpha)));
                    sDrDraw.invoke(pbd, canvas);
                } finally {
                    mCanvasRestore.invoke(canvas);
                }
                // Subtle translucent white veil over native blur so Child 1 is brighter than parent
                // and Child 2 is slightly brighter than Child 1 while 100% preserving native blur!
                if ((brightVeilColor >>> 24) > 0) {
                    mRectSet.invoke(sRectF, left, top, right, bottom);
                    mPaintSetColor.invoke(sFillPaint, brightVeilColor);
                    mCanvasDrawRoundRect.invoke(canvas, sRectF, radius, radius, sFillPaint);
                }
            } finally {
                mCanvasRestore.invoke(canvas);
                sDrSetBounds.invoke(pbd, ol, ot, or, ob);
                if (sDrSetAlpha != null) sDrSetAlpha.invoke(pbd, 255);
                sDrawingChildBlur.set(Boolean.FALSE);
            }
        } else {
            mRectSet.invoke(sRectF, left, top, right, bottom);
            mPaintSetColor.invoke(sFillPaint, fallbackColor);
            mCanvasDrawRoundRect.invoke(canvas, sRectF, radius, radius, sFillPaint);
            // Veil must apply with child blur OFF too
            if ((brightVeilColor >>> 24) > 0) {
                mPaintSetColor.invoke(sFillPaint, brightVeilColor);
                mCanvasDrawRoundRect.invoke(canvas, sRectF, radius, radius, sFillPaint);
            }
        }
    }

    private static void drawStackedAttached(Object canvas, View row, int layers) {
        try {
            MorphState ms = sMorphStates.get(row);

            Object bg = (fBgNormal != null) ? fBgNormal.get(row) : null;
            boolean bgReady = true;
            float bgAlpha = 1.0f;
            if (bg instanceof View) {
                int bgVis = (Integer) mViewGetVisibility.invoke(bg);
                boolean expAnim = (fBgExpandAnimRunning != null && fBgExpandAnimRunning.getBoolean(bg));
                bgAlpha *= (Float) mViewGetAlpha.invoke(bg);
                if (mViewGetTransAlpha != null) bgAlpha *= (Float) mViewGetTransAlpha.invoke(bg);
                if (fBgDrawableAlpha != null) bgAlpha *= (fBgDrawableAlpha.getInt(bg) / 255.0f);
                if (bgVis != 0 || expAnim || bgAlpha < 0.04f) {
                    bgReady = false;
                }
            }

            // Outside active collapse morph, respect bg visibility/alpha strictly.
            // During active collapse (ms != null), ColorOS keeps mBackgroundNormal hidden/alpha=0 for ~1000ms
            // while the group is already visibly collapsing — NEVER let that kill our morphing animation!
            if (ms == null && !bgReady) return;
            float alpha = bgReady ? bgAlpha : 1.0f;

            int rowH = (Integer) mGetActualHeight.invoke(row);
            int pad = getStackPadPx(layers);
            int minMainH = (int) (24f * sDensity);
            if (rowH <= pad + minMainH) return;

            int exactParentH = getParentHeightPx();
            int curSpec = (StackConfig.getParentHeightDp() << 4) | (StackConfig.getStackDepth() << 2) | StackConfig.getMaxLayers();
            if (ms == null && bgReady && mNotifyHeightChanged != null) {
                Integer prevSpec = sRowConfigSpec.get(row);
                if (prevSpec == null || prevSpec != curSpec) {
                    sRowConfigSpec.put(row, curSpec);
                    if (Math.abs(rowH - (exactParentH + pad)) > 2) {
                        try { mNotifyHeightChanged.invoke(row, false); } catch (Throwable ignored) {}
                    }
                }
            }
            int mainH = (ms == null && bgReady) ? exactParentH : Math.min(rowH - pad, exactParentH);
            int clipTop = (mGetClipTop != null) ? (Integer) mGetClipTop.invoke(row) : 0;
            int clipBot = (mGetClipBottom != null) ? (Integer) mGetClipBottom.invoke(row) : 0;
            int visibleH = rowH - clipBot;

            // Only skip when the entire row (including stacked children) is scrolled off-screen!
            // (Fixes children popping out early near the top edge in Landscape & Portrait scrolling)
            if (visibleH <= mainH + 2 || clipTop >= visibleH - 2) return;

            // Lock parent background bottom & actualHeight to exact mainH right before super.dispatchDraw draws it!
            if (bg instanceof View) {
                try {
                    if (bgReady && mBgSetActualHeight != null && (Integer) mViewGetBottom.invoke(bg) != mainH) {
                        mBgSetActualHeight.invoke(bg, mainH);
                    }
                    setBgBottom(bg, mainH);
                } catch (Throwable ignored) {}
            }
            // Only read mChildrenContainer vertical offset during active collapse morph (0 reflection overhead at rest!)
            float nccY = 0f;
            if (ms != null) {
                try {
                    if (fChildrenContainer == null) {
                        fChildrenContainer = findField(row.getClass(), "mChildrenContainer");
                    }
                    if (fChildrenContainer != null) {
                        Object ncc = fChildrenContainer.get(row);
                        if (ncc instanceof View) {
                            nccY = (Integer) mViewGetTop.invoke(ncc) + (Float) mViewGetTy.invoke(ncc);
                        }
                    }
                } catch (Throwable ignored) {}
            }

            int rowW = (Integer) mViewGetWidth.invoke(row);
            if (rowW < (int) (36f * sDensity)) return;

            // Local coordinates inside ExpandableNotificationRow (0, 0) .. (rowW, rowH)
            float bgTx = (bg instanceof View && bgReady) ? (Float) mViewGetTx.invoke(bg) : 0f;
            float bgLeft = (bg instanceof View && bgReady) ? (Integer) mViewGetLeft.invoke(bg) : 0f;
            float swipeTx = (mGetTranslation != null) ? (Float) mGetTranslation.invoke(row) : 0f;
            float privTx = 0f;
            if (Math.abs(bgTx) < 0.5f && Math.abs(swipeTx) < 0.5f && Math.abs(bgLeft) < 0.5f) {
                try {
                    if (fPrivateLayout == null) fPrivateLayout = findField(row.getClass(), "mPrivateLayout");
                    if (fPrivateLayout != null) {
                        Object pl = fPrivateLayout.get(row);
                        if (pl instanceof View) privTx = (Float) mViewGetTx.invoke(pl);
                    }
                    if (Math.abs(privTx) < 0.5f && fChildrenContainer != null) {
                        Object ncc = fChildrenContainer.get(row);
                        if (ncc instanceof View) privTx = (Float) mViewGetTx.invoke(ncc);
                    }
                } catch (Throwable ignored) {}
            }
            float effTx = (Math.abs(bgTx) > 0.5f) ? bgTx
                : (Math.abs(swipeTx) > 0.5f ? swipeTx
                : (Math.abs(bgLeft) > 0.5f ? bgLeft : privTx));
            float bgTy = (bg instanceof View && bgReady) ? (Float) mViewGetTy.invoke(bg) : 0f;
            float bgSx = (bg instanceof View && bgReady && mViewGetScaleX != null) ? (Float) mViewGetScaleX.invoke(bg) : 1.0f;
            float bgSy = (bg instanceof View && bgReady && mViewGetScaleY != null) ? (Float) mViewGetScaleY.invoke(bg) : 1.0f;
            if (bgSx < 0.1f || bgSy < 0.1f) return;

            float cardLeft = effTx;
            float cardRight = effTx + rowW;
            if (bg instanceof View) {
                int actW = (fBgActualWidth != null) ? fBgActualWidth.getInt(bg) : 0;
                if (actW > (int) (36f * sDensity) && actW <= rowW) {
                    cardLeft = effTx + (rowW - actW) * 0.5f;
                    cardRight = cardLeft + actW;
                }
            }
            float cardW = cardRight - cardLeft;
            if (cardW < 36f * sDensity) return;

            float mainBottomY = bgTy + mainH;
            float clipTopY = bgTy + clipTop;
            float clipBotY = bgTy + visibleH;

            boolean dark = isDarkTheme(row);
            float targetInset1 = Math.min(14f * sDensity, cardW * 0.044f);
            float targetInset2 = Math.min(28f * sDensity, cardW * 0.088f);
            float pr = 16.0f * sDensity;
            float r1 = 15.0f * sDensity;
            float r2 = 13.5f * sDensity;
            float[] steps = getStackStepsDp();
            float endTop1 = bgTy + steps[0] * sDensity;
            float endBot1 = mainBottomY + steps[0] * sDensity;
            float endTop2 = bgTy + steps[1] * sDensity;
            float endBot2 = mainBottomY + steps[1] * sDensity;
            float targetInset3 = Math.min(42f * sDensity, cardW * 0.132f);
            float r3 = 12.0f * sDensity;
            float endTop3 = bgTy + steps[2] * sDensity;
            float endBot3 = mainBottomY + steps[2] * sDensity;
            final float[] eTopA = { endTop1, endTop2, endTop3 };
            final float[] eBotA = { endBot1, endBot2, endBot3 };
            final float[] eInA = { targetInset1, targetInset2, targetInset3 };
            final float[] eRA = { r1, r2, r3 };

            // Compute per-layer geometry & equal-alpha cross-dissolve (ZERO double-stack blink!)
            float curTop1 = endTop1, curBot1 = endBot1, curInset1 = targetInset1, curR1 = r1, effAlpha1 = alpha;
            float curTop2 = endTop2, curBot2 = endBot2, curInset2 = targetInset2, curR2 = r2, effAlpha2 = alpha;
            float curTop3 = endTop3, curBot3 = endBot3, curInset3 = targetInset3, curR3 = r3, effAlpha3 = alpha;

            if (ms != null) {
                long nowMs = System.nanoTime() / 1_000_000L;
                long elapsed = nowMs - ms.startMs;
                boolean allFinished = true;

                // Measure live NotificationStackScrollLayout viewport height to detect ColorOS bottom-stack zone
                float shelfY = 100000f;
                float shelfFadeSpan = 300f;
                float rowTopInNssl = 0f;
                try {
                    Object parentView = (mViewGetParent != null) ? mViewGetParent.invoke(row) : null;
                    if (parentView instanceof View && mViewGetHeight != null) {
                        int nsslH = (Integer) mViewGetHeight.invoke(parentView);
                        if (nsslH > (int) (140f * sDensity)) {
                            shelfY = nsslH * 0.78f;
                            shelfFadeSpan = nsslH * 0.14f;
                            rowTopInNssl = (Integer) mViewGetTop.invoke(row) + (Float) mViewGetTy.invoke(row);
                        }
                    }
                } catch (Throwable ignored) {}

                for (int k = 0; k < layers && k < 3; k++) {
                    float endTop = eTopA[k];
                    float endBot = eBotA[k];
                    float targetInset = eInA[k];
                    float endR = eRA[k];

                    // Inspect live expanded child row for seamless handoff & equal-alpha cross-dissolve
                    float chAlpha = 0f;
                    boolean chVisible = false;
                    Object ch = (ms.childRef[k] != null) ? ms.childRef[k].get() : null;
                    if (ch instanceof View) {
                        int vis = (Integer) mViewGetVisibility.invoke(ch);
                        if (vis == 0) {
                            chAlpha = (Float) mViewGetAlpha.invoke(ch);
                            if (mViewGetTransAlpha != null) {
                                chAlpha *= (Float) mViewGetTransAlpha.invoke(ch);
                            }
                            if (chAlpha > 0.03f) {
                                chVisible = true;
                                if (!ms.handedOff[k] && !ms.fromBottomStack[k]) {
                                    float liveTop = nccY + (Integer) mViewGetTop.invoke(ch) + (Float) mViewGetTy.invoke(ch);
                                    int liveH = (Integer) mGetActualHeight.invoke(ch);
                                    if (liveH <= 0 && mViewGetHeight != null) {
                                        liveH = (Integer) mViewGetHeight.invoke(ch);
                                    }
                                    int chClipBot = (mGetClipBottom != null) ? (Integer) mGetClipBottom.invoke(ch) : 0;
                                    int visH = Math.max(0, liveH - chClipBot);
                                    // Track live position/height/scale while child is genuinely moving (ignore 0-reset on kill)
                                    if (visH >= (int) (36f * sDensity) && liveTop >= mainBottomY * 0.20f) {
                                        ms.handoffTop[k] = liveTop;
                                        ms.handoffH[k] = visH;
                                        if (mViewGetScaleX != null) {
                                            float sx = (Float) mViewGetScaleX.invoke(ch);
                                            if (sx >= 0.4f && sx <= 1.05f) ms.handoffScaleX[k] = sx;
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // If child started deep inside ColorOS's bottom-stack zone, treat as fromBottomStack
                    if (!ms.handedOff[k] && (rowTopInNssl + ms.handoffTop[k]) >= shelfY) {
                        ms.fromBottomStack[k] = true;
                    }

                    // Trigger independent morph handoff as soon as ColorOS fades/kills the child OR at 210ms
                    if (!ms.handedOff[k]) {
                        if (ms.fromBottomStack[k] || !chVisible || chAlpha <= 0.85f || elapsed >= 210L) {
                            ms.handedOff[k] = true;
                            ms.handoffMs[k] = nowMs;
                            // Clamp start card top within visible row bounds so rounded corners stay crisp
                            float maxStartTop = Math.max(endTop, clipBotY - 36f * sDensity);
                            if (ms.handoffTop[k] > maxStartTop) ms.handoffTop[k] = maxStartTop;
                            if (ms.handoffTop[k] < clipTopY) ms.handoffTop[k] = clipTopY;
                            if (!ms.loggedHandoff && sMorphLogCount <= 6) {
                                ms.loggedHandoff = true;
                                XposedBridge.log(TAG + ": v6.4 handoff k=" + k + " elapsed=" + elapsed
                                    + "ms bgReady=" + bgReady + " bs=" + ms.fromBottomStack[k]
                                    + " chAlpha=" + String.format("%.2f", chAlpha)
                                    + " top=" + Math.round(ms.handoffTop[k])
                                    + " h=" + Math.round(ms.handoffH[k])
                                    + " rowH=" + rowH + " shelfY=" + Math.round(shelfY));
                            }
                        }
                    }

                    float p;
                    float layerAlpha;
                    if (!ms.handedOff[k]) {
                        p = 0f;
                        // Simultaneous equal-alpha cross-dissolve: alpha(realChild) + alpha(morphCard) == 1.0
                        layerAlpha = alpha * Math.max(0f, 1.0f - chAlpha);
                        allFinished = false;
                    } else {
                        // Sync with ColorOS's live rowH collapse so cards ride visibly right above the rising
                        // next notification, then settle calmly into stacked slots (Child 1 = 320ms, Child 2 = 360ms).
                        float dur = (k == 0) ? 320.0f : (k == 1 ? 360.0f : 400.0f);
                        float rawT = Math.max(0f, Math.min(1f, (nowMs - ms.handoffMs[k]) / dur));
                        int colH = exactParentH + pad;
                        float heightT = 1.0f;
                        if (ms.startRowH > colH + (int) (10f * sDensity)) {
                            heightT = Math.max(0f, Math.min(1f, (float) (ms.startRowH - rowH) / (float) (ms.startRowH - colH)));
                        }
                        float blendedT = Math.min(rawT, heightT * 0.85f + rawT * 0.15f);
                        if (rawT < 1.0f || heightT < 0.99f) allFinished = false;
                        p = interpolateMorph(blendedT);
                        if (ms.fromBottomStack[k]) {
                            // Child was hidden in ColorOS bottom-stack: smoothly emerge in final stacked slot (ZERO bottom flicker!)
                            layerAlpha = alpha * p;
                        } else if (chVisible && chAlpha > 0.02f) {
                            float crossA = Math.max(0f, Math.min(1f, 1.0f - chAlpha));
                            layerAlpha = alpha * Math.max(crossA, p);
                        } else {
                            // Smoothly ramp from child's initial bottom-stacked alpha (if < 1.0) up to full alpha
                            float baseA = ms.startAlpha[k] + (1.0f - ms.startAlpha[k]) * p;
                            layerAlpha = alpha * baseA;
                        }
                    }

                    float curTop, curBot, curInset, curR;
                    if (ms.fromBottomStack[k]) {
                        // Gently slide out from behind parent into exact stacked slot
                        curTop = clipTopY + (endTop - clipTopY) * p;
                        curBot = mainBottomY + (endBot - mainBottomY) * p;
                        curInset = targetInset;
                        curR = endR;
                    } else {
                        // Morph full-width (or bottom-stack-scaled!) variable-height card -> narrow stacked child card!
                        float sTop = ms.handoffTop[k];
                        float sBot = sTop + ms.handoffH[k];
                        curTop = sTop + (endTop - sTop) * p;
                        curBot = sBot + (endBot - sBot) * p;
                        // Keep bottom rounded corners inside live clipBotY so they NEVER slice flat
                        if (curBot > clipBotY - 1.0f) {
                            curBot = Math.max(endBot, clipBotY - 1.0f);
                        }
                        float minCardH = 24.0f * sDensity;
                        if (curTop > curBot - minCardH) {
                            curTop = curBot - minCardH;
                        }
                        float startInset = (ms.handoffScaleX[k] < 0.995f)
                            ? (cardW * (1.0f - ms.handoffScaleX[k]) * 0.5f) : 0f;
                        curInset = startInset + (targetInset - startInset) * p;
                        curR = pr + (endR - pr) * p;

                        // Dynamically match ColorOS bottom-of-shade stacking curve while card passes through bottom shelf!
                        float cardAbsBot = rowTopInNssl + curBot;
                        if (cardAbsBot > shelfY && shelfFadeSpan > 10f) {
                            float overflow = Math.max(0f, Math.min(1f, (cardAbsBot - shelfY) / shelfFadeSpan));
                            curInset = Math.min(cardW * 0.14f, curInset + cardW * 0.06f * overflow);
                            layerAlpha *= (1.0f - 0.80f * overflow);
                        }
                    }

                    if (k == 0) {
                        curTop1 = curTop; curBot1 = curBot; curInset1 = curInset; curR1 = curR; effAlpha1 = layerAlpha;
                    } else if (k == 1) {
                        curTop2 = curTop; curBot2 = curBot; curInset2 = curInset; curR2 = curR; effAlpha2 = layerAlpha;
                    } else {
                        curTop3 = curTop; curBot3 = curBot; curInset3 = curInset; curR3 = curR; effAlpha3 = layerAlpha;
                    }
                }

                // Keep driving animation frames until morph finishes (even if ColorOS kills collapse early!).
                // Once allFinished, stop posting frames (0% CPU) and hold landed state until bgReady wakes up (~1020ms)!
                if (!allFinished && mViewPostInvalidate != null) {
                    mViewPostInvalidate.invoke(row);
                }
                if ((allFinished && bgReady) || elapsed > 1500L) {
                    sMorphStates.remove(row);
                }
            }

            if (effAlpha1 < 0.02f && (layers < 2 || effAlpha2 < 0.02f) && (layers < 3 || effAlpha3 < 0.02f)) return;

            Object pbd = (bg != null) ? sBgToPbd.get(bg) : null;

            // Child 1 slightly brighter than parent; Child 2 slightly brighter than Child 1 (native blur preserved!)
            float veilK = StackConfig.getVeilScale();
            int veil1 = applyAlpha(dark ? 0x16FFFFFF : 0x18FFFFFF, effAlpha1 * veilK);
            int veil2 = applyAlpha(dark ? 0x26FFFFFF : 0x28FFFFFF, effAlpha2 * veilK);
            int c1 = applyAlpha(dark ? 0xC82E2E31 : 0xD8F0F3F8, effAlpha1);
            int c2 = applyAlpha(dark ? 0xBC38383C : 0xD0F7F9FC, effAlpha2);
            int veil3 = applyAlpha(dark ? 0x34FFFFFF : 0x38FFFFFF, effAlpha3 * veilK);
            int c3 = applyAlpha(dark ? 0xB0404044 : 0xC8FAFBFE, effAlpha3);

            mCanvasSave.invoke(canvas);
            try {
                if (Math.abs(bgSx - 1.0f) > 0.001f || Math.abs(bgSy - 1.0f) > 0.001f) {
                    float px = (mViewGetPivotX != null && bg instanceof View) ? (Float) mViewGetPivotX.invoke(bg) : (rowW * 0.5f);
                    float py = (mViewGetPivotY != null && bg instanceof View) ? (Float) mViewGetPivotY.invoke(bg) : (mainH * 0.5f);
                    mCanvasScale.invoke(canvas, bgSx, bgSy, px, py);
                }
                mCanvasClipRect.invoke(canvas, cardLeft - 1.5f * sDensity, clipTopY, cardRight + 1.5f * sDensity, clipBotY);
                // Exclude the (translucent blur) parent card shape (tucked 1px up so zero seam shows!)
                // When bgReady==false (collapse handoff), match live child0 bottom so ANY parent height has 0px gap!
                float parentCutBot = mainBottomY;
                if (ms != null && !bgReady && fChildrenContainer != null) {
                    try {
                        Object ncc = fChildrenContainer.get(row);
                        if (ncc != null && mGetAttachedChildren != null) {
                            List<?> kids = (List<?>) mGetAttachedChildren.invoke(row);
                            if (kids != null && !kids.isEmpty()) {
                                Object c0 = kids.get(0);
                                if (c0 instanceof View) {
                                    float c0Bot = nccY + (Integer) mViewGetTop.invoke(c0) + (Float) mViewGetTy.invoke(c0)
                                        + (Integer) mGetActualHeight.invoke(c0);
                                    if (c0Bot > bgTy + 20f * sDensity && c0Bot < parentCutBot) {
                                        parentCutBot = c0Bot;
                                    }
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                }
                float cutTuck = !bgReady ? (Math.min(6.0f, steps[0] * 0.55f) * sDensity) : (1.0f * sDensity);
                mPathReset.invoke(sPath);
                mPathAddRound.invoke(sPath, cardLeft, bgTy, cardRight, parentCutBot - cutTuck, pr, pr, sDirCw);
                mCanvasClipOutPath.invoke(canvas, sPath);

                // Draw Layer 1 FIRST, then clipOutPath(Layer 1) before drawing Layer 2!
                // Eliminates double-blur GPU overdraw AND double-opacity overlap during morphing!
                final Object blurPbd = (pbd != null && StackConfig.isChildBlurEnabled()) ? pbd : null;
                if (effAlpha1 >= 0.02f) {
                    drawChildWithParentBlur(canvas, blurPbd, cardLeft, cardW, curInset1, curTop1, curBot1,
                        curR1, c1, veil1, Math.round(245f * effAlpha1 * StackConfig.getBlurAlphaScale()), effTx);
                }

                if (layers >= 2 && effAlpha2 >= 0.02f) {
                    if (effAlpha1 >= 0.15f && curBot1 - curTop1 > 6f) {
                        mPathReset.invoke(sPath);
                        mPathAddRound.invoke(sPath, cardLeft + curInset1, curTop1,
                            cardRight - curInset1, curBot1 - 0.5f * sDensity, curR1, curR1, sDirCw);
                        mCanvasClipOutPath.invoke(canvas, sPath);
                    }
                    drawChildWithParentBlur(canvas, blurPbd, cardLeft, cardW, curInset2, curTop2, curBot2,
                        curR2, c2, veil2, Math.round(235f * effAlpha2 * StackConfig.getBlurAlphaScale()), effTx);
                }

                if (layers >= 3 && effAlpha3 >= 0.02f) {
                    if (effAlpha2 >= 0.15f && curBot2 - curTop2 > 6f) {
                        mPathReset.invoke(sPath);
                        mPathAddRound.invoke(sPath, cardLeft + curInset2, curTop2,
                            cardRight - curInset2, curBot2 - 0.5f * sDensity, curR2, curR2, sDirCw);
                        mCanvasClipOutPath.invoke(canvas, sPath);
                    }
                    drawChildWithParentBlur(canvas, blurPbd, cardLeft, cardW, curInset3, curTop3, curBot3,
                        curR3, c3, veil3, Math.round(225f * effAlpha3 * StackConfig.getBlurAlphaScale()), effTx);
                }

                if (!sLoggedFirst) {
                    sLoggedFirst = true;
                    XposedBridge.log(TAG + ": v6.2 Attached dispatchDraw Card-to-Stack Morph ready (layers=" + layers
                        + ", parentPbd=" + (pbd != null) + ")");
                }
            } finally {
                mCanvasRestore.invoke(canvas);
            }
        } catch (Throwable ignored) {}
    }

    private static int applyAlpha(int argb, float mul) {
        int a = (argb >>> 24) & 0xFF;
        int na = Math.max(0, Math.min(255, (int) (a * mul)));
        return (na << 24) | (argb & 0x00FFFFFF);
    }

    private void initDrawReflection() {
        try {
            Class<?> paintCls = Class.forName("android.graphics.Paint");
            Class<?> styleCls = Class.forName("android.graphics.Paint$Style");
            Class<?> rectFCls = Class.forName("android.graphics.RectF");
            Class<?> canvasCls = Class.forName("android.graphics.Canvas");

            sFillPaint = paintCls.getConstructor(int.class).newInstance(1);
            sStrokePaint = paintCls.getConstructor(int.class).newInstance(1);
            Method setStyle = paintCls.getMethod("setStyle", styleCls);
            setStyle.invoke(sFillPaint, Enum.valueOf((Class<Enum>) styleCls, "FILL"));
            setStyle.invoke(sStrokePaint, Enum.valueOf((Class<Enum>) styleCls, "STROKE"));
            paintCls.getMethod("setStrokeWidth", float.class).invoke(sStrokePaint, 0.85f * sDensity);
            mPaintSetColor = paintCls.getMethod("setColor", int.class);

            sRectF = rectFCls.getConstructor().newInstance();
            mRectSet = rectFCls.getMethod("set", float.class, float.class, float.class, float.class);

            mCanvasSave = canvasCls.getMethod("save");
            mCanvasRestore = canvasCls.getMethod("restore");
            mCanvasClipRect = canvasCls.getMethod("clipRect", float.class, float.class, float.class, float.class);
            mCanvasDrawRoundRect = canvasCls.getMethod("drawRoundRect", rectFCls, float.class, float.class, paintCls);

            Class<?> pathCls = Class.forName("android.graphics.Path");
            Class<?> dirCls = Class.forName("android.graphics.Path$Direction");
            sPath = pathCls.getConstructor().newInstance();
            sChildPath = pathCls.getConstructor().newInstance();
            sDirCw = Enum.valueOf((Class<Enum>) dirCls, "CW");
            mPathReset = pathCls.getMethod("reset");
            mPathAddRound = pathCls.getMethod("addRoundRect", float.class, float.class, float.class, float.class, float.class, float.class, dirCls);
            mCanvasClipPath = canvasCls.getMethod("clipPath", pathCls);
            mCanvasClipOutPath = canvasCls.getMethod("clipOutPath", pathCls);
            mCanvasScale = canvasCls.getMethod("scale", float.class, float.class, float.class, float.class);
            mCanvasTranslate = canvasCls.getMethod("translate", float.class, float.class);
            mViewPostInvalidate = View.class.getMethod("postInvalidateOnAnimation");
            mViewSetBottom = View.class.getMethod("setBottom", int.class);
            mViewGetLeft = View.class.getMethod("getLeft");
            mViewGetTop = View.class.getMethod("getTop");
            mViewGetWidth = View.class.getMethod("getWidth");
            mViewGetTx = View.class.getMethod("getTranslationX");
            mViewGetTy = View.class.getMethod("getTranslationY");
            mViewGetAlpha = View.class.getMethod("getAlpha");
            try { mViewGetTransAlpha = View.class.getMethod("getTransitionAlpha"); } catch (Throwable ignored) {}
            try {
                mViewGetScaleX = View.class.getMethod("getScaleX");
                mViewGetScaleY = View.class.getMethod("getScaleY");
                mViewGetPivotX = View.class.getMethod("getPivotX");
                mViewGetPivotY = View.class.getMethod("getPivotY");
            } catch (Throwable ignored) {}
            mViewGetVisibility = View.class.getMethod("getVisibility");
            mViewGetHeight = View.class.getMethod("getHeight");
            mViewGetBottom = View.class.getMethod("getBottom");
            mViewGetRight = View.class.getMethod("getRight");
            mViewLayout = View.class.getMethod("layout", int.class, int.class, int.class, int.class);
            mViewGetParent = View.class.getMethod("getParent");
            mViewGetResources = View.class.getMethod("getResources");
            mViewSetTy = View.class.getMethod("setTranslationY", float.class);
            try {
                Class<?> resCls = Class.forName("android.content.res.Resources");
                mResGetConfig = resCls.getMethod("getConfiguration");
                Class<?> cfgCls = Class.forName("android.content.res.Configuration");
                fCfgUiMode = cfgCls.getField("uiMode");
                fCfgFontScale = cfgCls.getField("fontScale");
            } catch (Throwable ignored) {}
            try {
                Class<?> piCls = Class.forName("android.view.animation.PathInterpolator");
                sMorphInterpolator = piCls.getConstructor(float.class, float.class, float.class, float.class)
                    .newInstance(0.25f, 0.92f, 0.30f, 1.0f);
                mInterpGet = piCls.getMethod("getInterpolation", float.class);
            } catch (Throwable ignored) {}

            sDrawReady = true;
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": initDrawReflection error: " + t.getMessage());
        }
    }

    private static Field findField(Class<?> cls, String name) {
        Class<?> cur = cls;
        while (cur != null) {
            try {
                Field f = cur.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (Throwable ignored) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }

    // Single-entry cache: the same row is queried many times within one frame (draw + height hooks).
    private static int sHookFailures = 0;
    private static volatile boolean sOnKeyguard = false;

    private static void hookFailed(String what, Throwable t) {
        sHookFailures++;
        XposedBridge.log(TAG + ": HOOK FAILED [" + what + "]: " + t);
    }

    private static Object sLayerCacheRow = null;
    private static long sLayerCacheMs = 0L;
    private static int sLayerCacheVal = 0;

    private static int getRawGroupLayers(Object row) {
        if (row == null) return 0;
        long now = System.nanoTime() / 1_000_000L;
        if (row == sLayerCacheRow && now - sLayerCacheMs < 3L) return sLayerCacheVal;
        int v = computeRawGroupLayers(row);
        sLayerCacheRow = row; sLayerCacheMs = now; sLayerCacheVal = v;
        return v;
    }

    private static int computeRawGroupLayers(Object row) {
        if (row == null || !StackConfig.isEnabled()) return 0;
        if (sOnKeyguard && !StackConfig.isLockscreenEnabled()) return 0;
        try {
            Boolean isSum = (Boolean) mIsSummary.invoke(row);
            if (isSum == null || !isSum) return 0;
            List<?> children = (List<?>) mGetAttachedChildren.invoke(row);
            if (children == null) return 0;
            int count = children.size();
            if (count < 2) return 0;
            return Math.min(StackConfig.getMaxLayers(), (count >= 4) ? 3 : ((count >= 3) ? 2 : 1));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int getCollapsedGroupLayers(Object row) {
        int layers = getRawGroupLayers(row);
        if (layers <= 0) return 0;
        try {
            Boolean expanded = (Boolean) mAreChildrenExpanded.invoke(row);
            if (expanded != null && expanded) return 0;
        } catch (Throwable ignored) {}
        return layers;
    }

    private static int getParentHeightPx() {
        float mul = (sFontScale > 1.02f) ? Math.min(1.35f, 1.0f + (sFontScale - 1.0f) * 0.65f) : 1.0f;
        return (int) ((float) StackConfig.getParentHeightDp() * sDensity * mul + 0.5f);
    }

    private static final float[][] STACK_STEPS_DP = {
        { 8.0f, 15.0f, 21.5f },  // 0 = Compact
        { 12.0f, 21.5f, 31.0f }, // 1 = Normal
        { 16.0f, 28.5f, 40.5f }  // 2 = Deep
    };
    private static final float[][] STACK_PADS_DP = {
        { 12.0f, 19.0f, 25.5f }, // 0 = Compact
        { 16.0f, 26.0f, 36.0f }, // 1 = Normal
        { 20.0f, 33.0f, 45.0f }  // 2 = Deep
    };

    private static float[] getStackStepsDp() {
        return STACK_STEPS_DP[StackConfig.getStackDepth()];
    }

    private static int getStackPadPx(int layers) {
        float[] pads = STACK_PADS_DP[StackConfig.getStackDepth()];
        float dp = (layers >= 3) ? pads[2] : (layers >= 2 ? pads[1] : pads[0]);
        return (int) (dp * sDensity + 0.5f);
    }

    private static boolean isDarkTheme(Object view) {
        long now = System.nanoTime() / 1_000_000L;
        if (now - sDarkCheckMs < 1500L) return sCachedDark;
        sDarkCheckMs = now;
        try {
            if (mViewGetResources != null && mResGetConfig != null && fCfgUiMode != null) {
                Object res = mViewGetResources.invoke(view);
                Object cfg = mResGetConfig.invoke(res);
                int uiMode = fCfgUiMode.getInt(cfg);
                sCachedDark = (uiMode & 0x30) == 0x20;
                if (fCfgFontScale != null) {
                    float fs = fCfgFontScale.getFloat(cfg);
                    if (fs >= 0.7f && fs <= 2.5f) sFontScale = fs;
                }
                // Keep sDensity live-synced if user changes DPI / Display Size without rebooting
                Object dm = res.getClass().getMethod("getDisplayMetrics").invoke(res);
                float d = dm.getClass().getField("density").getFloat(dm);
                if (d > 0.5f) sDensity = d;
            }
        } catch (Throwable ignored) {}
        return sCachedDark;
    }
}
