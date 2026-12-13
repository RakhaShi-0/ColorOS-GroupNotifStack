package me.rk.gnstack;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * Day/Night native Settings UI & Live Preview for GNStack (me.rk.gnstack).
 */
public class MainActivity extends Activity {

    private static final String VERSION_NAME = "1.1.0";
    private static final String REPO_API =
        "https://api.github.com/repos/RakhaShi-0/ColorOS-GroupNotifStack/releases/latest";
    private static final String REPO_RELEASES =
        "https://github.com/RakhaShi-0/ColorOS-GroupNotifStack/releases/latest";

    public static boolean isModuleActive() {
        return false; // Hooked to true by XposedEntry when active in LSPosed
    }

    private float mDensity = 3.0f;
    private boolean mDark = true;
    private final Map<String, Integer> mUiState = new HashMap<String, Integer>();
    private Runnable mRefreshPreview = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        try { getClass().getMethod("requestWindowFeature", int.class).invoke(this, 1); } catch (Throwable ignored) {}
        super.onCreate(savedInstanceState);
        try { Object ab = getClass().getMethod("getActionBar").invoke(this); if (ab != null) ab.getClass().getMethod("hide").invoke(ab); } catch (Throwable ignored) {}
        mDensity = getResources().getDisplayMetrics().density;
        mDark = (getResources().getConfiguration().uiMode & 0x30) == 0x20;
        final boolean dark = mDark;

        // Seed synchronous UI state map so preview NEVER lags behind async su writes
        loadUiStateFromSettings();

        // Graphite neutral ramp + 1 accent + quiet hairlines
        final int bgColor = dark ? 0xFF0D0E11 : 0xFFF4F5F8;
        final int surfaceColor = dark ? 0xFF16171C : 0xFFFFFFFF;
        final int raisedColor = dark ? 0xFF1E2028 : 0xFFECEEF3;
        final int hairlineColor = dark ? 0x16FFFFFF : 0x14000000;
        final int textPrimary = dark ? 0xFFF2F3F7 : 0xFF141519;
        final int textSecondary = dark ? 0xFF9A9CA6 : 0xFF5C5F6B;
        final int textMuted = dark ? 0xFF676A75 : 0xFF8A8D99;
        final int accent = dark ? 0xFF3B82F6 : 0xFF2563EB;

        try {
            Object win = getClass().getMethod("getWindow").invoke(this);
            if (win != null) {
                win.getClass().getMethod("setStatusBarColor", int.class).invoke(win, bgColor);
                win.getClass().getMethod("setNavigationBarColor", int.class).invoke(win, bgColor);
                if (!dark) {
                    View dv = (View) win.getClass().getMethod("getDecorView").invoke(win);
                    if (dv != null) View.class.getMethod("setSystemUiVisibility", int.class).invoke(dv, 0x2010);
                }
            }
        } catch (Throwable ignored) {}

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bgColor);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(20);
        int topInset = getSystemBarHeight("status_bar_height", dp(32));
        int botInset = getSystemBarHeight("navigation_bar_height", dp(24));
        root.setPadding(padH, topInset + dp(16), padH, botInset + dp(24));
        scroll.addView(root);

        // Header row: Title + version inline, quiet right-aligned hook status (no bordered pill)
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(0x50); // Gravity.BOTTOM

        TextView title = new TextView(this);
        title.setText("GNStack");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTextColor(textPrimary);
        setMediumTypeface(title);
        nameRow.addView(title);

        TextView verTv = new TextView(this);
        verTv.setText("v" + VERSION_NAME);
        setMonoTypeface(verTv);
        verTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        verTv.setTextColor(textMuted);
        verTv.setPadding(dp(8), 0, 0, dp(2));
        nameRow.addView(verTv);
        titleCol.addView(nameRow);

        TextView subtitle = new TextView(this);
        subtitle.setText("Stacked notification cards");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitle.setTextColor(textSecondary);
        subtitle.setPadding(0, dp(2), 0, 0);
        titleCol.addView(subtitle);
        headerRow.addView(titleCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // Quiet status indicator: 6dp dot + plain text, no pill container
        boolean active = isModuleActive();
        int hookHealth = StackConfig.getInt(this, StackConfig.KEY_HOOK_HEALTH, -1);
        int dotColor;
        String statusText;
        if (!active) {
            dotColor = dark ? 0xFFEF4444 : 0xFFDC2626;
            statusText = "Inactive";
        } else if (hookHealth > 0) {
            dotColor = dark ? 0xFFF59E0B : 0xFFD97706;
            statusText = hookHealth + " hook warn";
        } else if (hookHealth == 0) {
            dotColor = dark ? 0xFF22C55E : 0xFF16A34A;
            statusText = "Hooks OK";
        } else {
            dotColor = textMuted;
            statusText = "Pending";
        }

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);

        View dot = new View(this);
        GradientDrawable dotGd = new GradientDrawable();
        dotGd.setColor(dotColor);
        dotGd.setCornerRadius(dp(3));
        dot.setBackground(dotGd);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(6), dp(6));
        dotLp.rightMargin = dp(6);
        statusRow.addView(dot, dotLp);

        TextView statusTv = new TextView(this);
        statusTv.setText(statusText);
        setMonoTypeface(statusTv);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusTv.setTextColor(textSecondary);
        statusRow.addView(statusTv);
        headerRow.addView(statusRow);
        root.addView(headerRow);

        if (!active) {
            TextView hintTv = new TextView(this);
            hintTv.setText("Enable GNStack in LSPosed (System UI) and restart SystemUI");
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            hintTv.setTextColor(dark ? 0xFFFCA5A5 : 0xFFB91C1C);
            hintTv.setPadding(0, dp(8), 0, 0);
            root.addView(hintTv);
        }

        // ==================== Live Preview Card (kept untouched inside) ====================
        LinearLayout previewCard = makeCard(surfaceColor, hairlineColor, dp(20));
        previewCard.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pcLp.topMargin = dp(16);

        final View[] previewLayers = new View[5]; // [0]=parent, [1..3]=child1..3, [4]=wallpaperBackdropLayer
        View stageWrapper = buildPreviewStage(previewLayers, dark, hairlineColor, textPrimary, textSecondary, textMuted, accent);
        previewCard.addView(stageWrapper, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(156)));

        TextView previewCap = new TextView(this);
        previewCap.setText("Live stack preview");
        previewCap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        previewCap.setTextColor(textMuted);
        previewCap.setGravity(Gravity.CENTER);
        previewCap.setPadding(0, dp(8), 0, dp(2));
        previewCard.addView(previewCap);

        root.addView(previewCard, pcLp);
        mRefreshPreview = () -> updatePreviewStage(previewLayers, dark);

        // ==================== Section 1: Behavior ====================
        root.addView(makeSectionLabel("Behavior", textSecondary));
        LinearLayout behaviorCard = makeCard(surfaceColor, hairlineColor, dp(16));

        boolean masterEnabled = getUi(StackConfig.KEY_ENABLED) != 0;
        final Switch[] depSwitches = new Switch[2];
        final View[] depRows = new View[2];
        final View[] geoCardRef = new View[1];

        final Switch masterSwitch = new Switch(this);
        masterSwitch.setChecked(masterEnabled);
        behaviorCard.addView(makeSwitchRow(
            "Enable stacked group cards",
            "Collapse grouped notifications into stacked cards",
            masterSwitch, textPrimary, textSecondary
        ));

        behaviorCard.addView(makeDivider(hairlineColor));
        final Switch lsSwitch = new Switch(this);
        lsSwitch.setChecked(getUi(StackConfig.KEY_LOCKSCREEN) != 0);
        lsSwitch.setEnabled(masterEnabled);
        View lsRow = makeSwitchRow(
            "Show on lockscreen",
            "Apply stacked cards on lockscreen notifications",
            lsSwitch, textPrimary, textSecondary
        );
        lsRow.setAlpha(masterEnabled ? 1.0f : 0.42f);
        behaviorCard.addView(lsRow);

        root.addView(behaviorCard);

        // ==================== Section 2: Geometry & appearance ====================
        root.addView(makeSectionLabel("Geometry & appearance", textSecondary));
        LinearLayout geoCard = makeCard(surfaceColor, hairlineColor, dp(16));
        geoCardRef[0] = geoCard;
        geoCard.setAlpha(masterEnabled ? 1.0f : 0.42f);

        final Switch blurSwitch = new Switch(this);
        blurSwitch.setChecked(getUi(StackConfig.KEY_CHILD_BLUR) != 0);
        blurSwitch.setEnabled(masterEnabled);
        View blurRow = makeSwitchRow(
            "Child blur",
            "Live blur on stacked child layers",
            blurSwitch, textPrimary, textSecondary
        );
        geoCard.addView(blurRow);

        depSwitches[0] = lsSwitch;    depRows[0] = lsRow;
        depSwitches[1] = blurSwitch;  depRows[1] = blurRow;

        final Runnable[] stepperRefreshers = new Runnable[5];

        geoCard.addView(makeDivider(hairlineColor));
        stepperRefreshers[0] = addStepperRow(geoCard, "Stack layers",
            "Visible child layers (3 needs 4+ notifications)",
            StackConfig.KEY_MAX_LAYERS, 1, 3, 1, null,
            raisedColor, hairlineColor, textPrimary, textSecondary);

        geoCard.addView(makeDivider(hairlineColor));
        stepperRefreshers[1] = addStepperRow(geoCard, "Parent height",
            "Collapsed parent card height",
            StackConfig.KEY_PARENT_HEIGHT_DP, 62, 76, 2, new String[]{" dp"},
            raisedColor, hairlineColor, textPrimary, textSecondary);

        geoCard.addView(makeDivider(hairlineColor));
        stepperRefreshers[2] = addStepperRow(geoCard, "Stack depth",
            "Vertical spacing between child layers",
            StackConfig.KEY_STACK_DEPTH, 0, 2, 1, new String[]{"Compact", "Normal", "Deep"},
            raisedColor, hairlineColor, textPrimary, textSecondary);

        geoCard.addView(makeDivider(hairlineColor));
        stepperRefreshers[3] = addStepperRow(geoCard, "Veil strength",
            "Surface highlight on child cards",
            StackConfig.KEY_VEIL, 0, 200, 20, new String[]{"%"},
            raisedColor, hairlineColor, textPrimary, textSecondary);

        geoCard.addView(makeDivider(hairlineColor));
        stepperRefreshers[4] = addStepperRow(geoCard, "Child blur opacity",
            "Opacity of blurred child layers",
            StackConfig.KEY_BLUR_ALPHA, 40, 100, 10, new String[]{"%"},
            raisedColor, hairlineColor, textPrimary, textSecondary);

        root.addView(geoCard);

        masterSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
            setUiAndPersist(StackConfig.KEY_ENABLED, isChecked ? 1 : 0);
            tintSwitch(masterSwitch, dark);
            for (int i = 0; i < depSwitches.length; i++) {
                depSwitches[i].setEnabled(isChecked);
                depRows[i].setAlpha(isChecked ? 1.0f : 0.42f);
            }
            geoCardRef[0].setAlpha(isChecked ? 1.0f : 0.42f);
            mRefreshPreview.run();
        });
        lsSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
            if (!masterSwitch.isChecked()) return;
            setUiAndPersist(StackConfig.KEY_LOCKSCREEN, isChecked ? 1 : 0);
            tintSwitch(lsSwitch, dark);
        });
        blurSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
            if (!masterSwitch.isChecked()) return;
            setUiAndPersist(StackConfig.KEY_CHILD_BLUR, isChecked ? 1 : 0);
            tintSwitch(blurSwitch, dark);
            mRefreshPreview.run();
        });

        // ==================== Actions ====================
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        arlp.topMargin = dp(16);

        Button restartBtn = makeSecondaryButton("Restart SystemUI", surfaceColor, hairlineColor, textPrimary);
        restartBtn.setOnClickListener(v -> {
            try {
                Runtime.getRuntime().exec(new String[]{"su", "-c", "killall com.android.systemui"});
                Toast.makeText(this, "Restarting SystemUI", Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this, "Root access required", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rbLp.rightMargin = dp(4);
        actionRow.addView(restartBtn, rbLp);

        final Button updateBtn = makeSecondaryButton("Check updates", surfaceColor, hairlineColor, textPrimary);
        updateBtn.setOnClickListener(v -> checkForUpdates(updateBtn));
        LinearLayout.LayoutParams ubLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ubLp.leftMargin = dp(4);
        actionRow.addView(updateBtn, ubLp);
        root.addView(actionRow, arlp);

        LinearLayout footerRow = new LinearLayout(this);
        footerRow.setOrientation(LinearLayout.HORIZONTAL);
        footerRow.setGravity(Gravity.CENTER_VERTICAL);
        footerRow.setPadding(dp(4), dp(16), dp(4), 0);

        TextView note = new TextView(this);
        note.setText("Changes apply live");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setTextColor(textMuted);
        footerRow.addView(note, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView resetLink = new TextView(this);
        resetLink.setText("Reset defaults");
        setMediumTypeface(resetLink);
        resetLink.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        resetLink.setTextColor(textSecondary);
        resetLink.setPadding(dp(8), dp(4), dp(4), dp(4));
        resetLink.setOnClickListener(v -> {
            StackConfig.resetDefaults(this);
            mUiState.put(StackConfig.KEY_ENABLED, 1);
            mUiState.put(StackConfig.KEY_LOCKSCREEN, 1);
            mUiState.put(StackConfig.KEY_CHILD_BLUR, 1);
            mUiState.put(StackConfig.KEY_MAX_LAYERS, 3);
            mUiState.put(StackConfig.KEY_PARENT_HEIGHT_DP, 64);
            mUiState.put(StackConfig.KEY_STACK_DEPTH, 1);
            mUiState.put(StackConfig.KEY_VEIL, 100);
            mUiState.put(StackConfig.KEY_BLUR_ALPHA, 100);
            masterSwitch.setChecked(true);
            lsSwitch.setChecked(true);
            blurSwitch.setChecked(true);
            tintSwitch(masterSwitch, dark);
            tintSwitch(lsSwitch, dark);
            tintSwitch(blurSwitch, dark);
            for (Runnable r : stepperRefreshers) {
                if (r != null) r.run();
            }
            mRefreshPreview.run();
            Toast.makeText(this, "Settings reset to defaults", Toast.LENGTH_SHORT).show();
        });
        footerRow.addView(resetLink);
        root.addView(footerRow);

        setContentView(scroll);
        mRefreshPreview.run();
    }

    private void loadUiStateFromSettings() {
        mUiState.put(StackConfig.KEY_ENABLED, StackConfig.getInt(this, StackConfig.KEY_ENABLED, 1));
        mUiState.put(StackConfig.KEY_LOCKSCREEN, StackConfig.getInt(this, StackConfig.KEY_LOCKSCREEN, 1));
        mUiState.put(StackConfig.KEY_CHILD_BLUR, StackConfig.getInt(this, StackConfig.KEY_CHILD_BLUR, 1));
        mUiState.put(StackConfig.KEY_MAX_LAYERS, Math.max(1, Math.min(3, StackConfig.getInt(this, StackConfig.KEY_MAX_LAYERS, 3))));
        mUiState.put(StackConfig.KEY_PARENT_HEIGHT_DP, Math.max(62, Math.min(76, StackConfig.getInt(this, StackConfig.KEY_PARENT_HEIGHT_DP, 64))));
        mUiState.put(StackConfig.KEY_STACK_DEPTH, Math.max(0, Math.min(2, StackConfig.getInt(this, StackConfig.KEY_STACK_DEPTH, 1))));
        mUiState.put(StackConfig.KEY_VEIL, Math.max(0, Math.min(200, StackConfig.getInt(this, StackConfig.KEY_VEIL, 100))));
        mUiState.put(StackConfig.KEY_BLUR_ALPHA, Math.max(40, Math.min(100, StackConfig.getInt(this, StackConfig.KEY_BLUR_ALPHA, 100))));
    }

    private int getUi(String key) {
        Integer v = mUiState.get(key);
        return (v != null) ? v : 0;
    }

    private void setUiAndPersist(String key, int val) {
        mUiState.put(key, val);
        StackConfig.setInt(this, key, val);
    }

    // ==================== Live Preview Stage with Simulated Wallpaper ====================

    private View buildPreviewStage(View[] outLayers, boolean dark, int hairlineColor,
            int primary, int secondary, int muted, int accent) {
        try {
            Class<?> ctxCls = Class.forName("android.content.Context");
            Class<?> flCls = Class.forName("android.widget.FrameLayout");
            Class<?> flpCls = Class.forName("android.widget.FrameLayout$LayoutParams");
            Class<?> lpBase = Class.forName("android.view.ViewGroup$LayoutParams");
            View outer = (View) flCls.getConstructor(ctxCls).newInstance(this);
            Method addView = flCls.getMethod("addView", View.class, lpBase);

            GradientDrawable outerBg = new GradientDrawable();
            outerBg.setColor(dark ? 0xFF101217 : 0xFFE6E9F0);
            outerBg.setCornerRadius(dp(12));
            setStroke(outerBg, Math.max(1, dp(1) / 3), hairlineColor);
            outer.setBackground(outerBg);
            try { Class.forName("android.view.ViewGroup").getMethod("setClipChildren", boolean.class).invoke(outer, true); } catch (Throwable ignored) {}
            try { View.class.getMethod("setClipToOutline", boolean.class).invoke(outer, true); } catch (Throwable ignored) {}

            // Card container inside wallpaper frame
            View cardBox = (View) flCls.getConstructor(ctxCls).newInstance(this);
            cardBox.setPadding(dp(14), dp(14), dp(14), dp(14));
            addView.invoke(outer, cardBox, flpCls.getConstructor(int.class, int.class).newInstance(-1, -1));

            // Child layers 3 -> 2 -> 1 (drawn bottom to top)
            for (int k = 3; k >= 1; k--) {
                View childCard = new View(this);
                Object lp = flpCls.getConstructor(int.class, int.class, int.class)
                    .newInstance(-1, dp(64), 0x31);
                addView.invoke(cardBox, childCard, lp);
                outLayers[k] = childCard;
            }

            // Realistic Parent Notification Card
            LinearLayout parentCard = new LinearLayout(this);
            parentCard.setOrientation(LinearLayout.HORIZONTAL);
            parentCard.setGravity(Gravity.CENTER_VERTICAL);
            parentCard.setPadding(dp(14), dp(8), dp(14), dp(8));
            GradientDrawable pBg = new GradientDrawable();
            pBg.setColor(dark ? 0xEE1F232C : 0xF2FFFFFF);
            pBg.setCornerRadius(dp(14));
            setStroke(pBg, Math.max(1, dp(1) / 3), dark ? 0x24FFFFFF : 0x18000000);
            parentCard.setBackground(pBg);

            View iconBox = new View(this);
            GradientDrawable iconBg = new GradientDrawable();
            iconBg.setColor(accent);
            iconBg.setCornerRadius(dp(9));
            iconBox.setBackground(iconBg);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(30), dp(30));
            iconLp.rightMargin = dp(12);
            parentCard.addView(iconBox, iconLp);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            TextView pTitle = new TextView(this);
            pTitle.setText("Messages \u2022 2m");
            pTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            pTitle.setTypeface(null, Typeface.BOLD);
            pTitle.setTextColor(primary);
            TextView pSub = new TextView(this);
            pSub.setText("3 new messages in this group");
            pSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            pSub.setTextColor(secondary);
            textCol.addView(pTitle);
            textCol.addView(pSub);
            parentCard.addView(textCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView badge = new TextView(this);
            badge.setText("3");
            setMonoTypeface(badge);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            badge.setTextColor(muted);
            badge.setPadding(dp(8), 0, 0, 0);
            parentCard.addView(badge);

            Object pLp = flpCls.getConstructor(int.class, int.class, int.class)
                .newInstance(-1, dp(64), 0x31);
            addView.invoke(cardBox, parentCard, pLp);
            outLayers[0] = parentCard;
            return outer;
        } catch (Throwable t) {
            return new View(this);
        }
    }

    private void updatePreviewStage(View[] layers, boolean dark) {
        if (layers[0] == null) return;
        boolean enabled = getUi(StackConfig.KEY_ENABLED) != 0;
        boolean blur = getUi(StackConfig.KEY_CHILD_BLUR) != 0;
        int maxLayers = getUi(StackConfig.KEY_MAX_LAYERS);
        int parentDp = getUi(StackConfig.KEY_PARENT_HEIGHT_DP);
        int depth = getUi(StackConfig.KEY_STACK_DEPTH);
        float veilScale = getUi(StackConfig.KEY_VEIL) / 100f;
        float blurAlpha = getUi(StackConfig.KEY_BLUR_ALPHA) / 100f;

        int[] steps = (depth == 0) ? new int[]{8, 15, 21}
            : (depth == 2) ? new int[]{16, 28, 40}
            : new int[]{12, 21, 31};

        setCardHeightAndMargin(layers[0], dp(parentDp), 0, 0);

        for (int k = 1; k <= 3; k++) {
            View child = layers[k];
            if (child == null) continue;
            boolean show = enabled && k <= maxLayers;
            setVis(child, show);
            if (!show) continue;

            int inset = dp(k * 12);
            int topOff = dp(steps[k - 1]);
            setCardHeightAndMargin(child, dp(parentDp), inset, topOff);

            int baseColor = dark
                ? (k == 1 ? 0xFF2B313D : (k == 2 ? 0xFF343B4A : 0xFF3D4557))
                : (k == 1 ? 0xFFF2F5FA : (k == 2 ? 0xFFE8EDF6 : 0xFFDDE4F0));
            int veilBase = Math.min(255, Math.round((18 + k * 14) * veilScale));
            int rgb = blendOverlay(baseColor, Color.WHITE, veilBase);
            int cardAlpha = blur ? Math.round((0.52f + 0.36f * blurAlpha) * 255f) : 242;
            int finalColor = (Math.max(40, Math.min(255, cardAlpha)) << 24) | (rgb & 0x00FFFFFF);

            GradientDrawable gd = new GradientDrawable();
            gd.setColor(rgb);
            gd.setCornerRadius(dp(Math.max(8, 15 - k)));
            setStroke(gd, Math.max(1, dp(1) / 3), dark ? 0x18FFFFFF : 0x14000000);
            child.setBackground(gd);
            child.setAlpha(blur ? (0.80f + 0.20f * blurAlpha) : 0.94f);
        }
    }

    private static void applyViewBlur(View wallLayer, float radiusPx) {
        try {
            Class<?> reCls = Class.forName("android.graphics.RenderEffect");
            Method setRe = View.class.getMethod("setRenderEffect", reCls);
            if (radiusPx <= 0.5f) {
                setRe.invoke(wallLayer, (Object) null);
            } else {
                Class<?> tileCls = Class.forName("android.graphics.Shader$TileMode");
                Object clamp = Enum.valueOf((Class<Enum>) tileCls, "CLAMP");
                Object eff = reCls.getMethod("createBlurEffect", float.class, float.class, tileCls)
                    .invoke(null, radiusPx, radiusPx, clamp);
                setRe.invoke(wallLayer, eff);
            }
        } catch (Throwable ignored) {}
    }

    private void setCardHeightAndMargin(View v, int hPx, int sideMarginPx, int topMarginPx) {
        try {
            Object lp = v.getClass().getMethod("getLayoutParams").invoke(v);
            if (lp == null) return;
            lp.getClass().getField("height").setInt(lp, hPx);
            lp.getClass().getField("leftMargin").setInt(lp, sideMarginPx);
            lp.getClass().getField("rightMargin").setInt(lp, sideMarginPx);
            lp.getClass().getField("topMargin").setInt(lp, topMarginPx);
            v.getClass().getMethod("setLayoutParams", Class.forName("android.view.ViewGroup$LayoutParams")).invoke(v, lp);
        } catch (Throwable ignored) {}
    }

    private static int blendOverlay(int base, int top, int topAlpha) {
        float a = Math.max(0f, Math.min(1f, topAlpha / 255f));
        int r = Math.round(((base >> 16) & 0xFF) * (1f - a) + ((top >> 16) & 0xFF) * a);
        int g = Math.round(((base >> 8) & 0xFF) * (1f - a) + ((top >> 8) & 0xFF) * a);
        int b = Math.round((base & 0xFF) * (1f - a) + (top & 0xFF) * a);
        return (0xFF << 24) | (r << 16) | (g << 8) | b;
    }

    private static GradientDrawable makeGradient(int[] colors) {
        try {
            Class<?> oriCls = Class.forName("android.graphics.drawable.GradientDrawable$Orientation");
            Object topBot = Enum.valueOf((Class<Enum>) oriCls, "TOP_BOTTOM");
            return (GradientDrawable) GradientDrawable.class.getConstructor(oriCls, int[].class).newInstance(topBot, colors);
        } catch (Throwable ignored) {
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(colors[1]);
            return gd;
        }
    }

    private static void setStroke(GradientDrawable gd, int w, int color) {
        try {
            GradientDrawable.class.getMethod("setStroke", int.class, int.class).invoke(gd, w, color);
        } catch (Throwable ignored) {}
    }

    private static void setVis(View v, boolean visible) {
        try {
            View.class.getMethod("setVisibility", int.class).invoke(v, visible ? 0 : 8);
        } catch (Throwable ignored) {}
    }

    private static void setMonoTypeface(TextView tv) {
        try {
            Object mono = Typeface.class.getField("MONOSPACE").get(null);
            if (mono instanceof Typeface) tv.setTypeface((Typeface) mono, 0);
        } catch (Throwable ignored) {}
    }

    private static void setMediumTypeface(TextView tv) {
        try {
            Object med = Typeface.class.getMethod("create", String.class, int.class)
                .invoke(null, "sans-serif-medium", 0);
            if (med instanceof Typeface) tv.setTypeface((Typeface) med, 0);
        } catch (Throwable ignored) {}
    }

    private static void stripButtonShadow(Button b) {
        try {
            Class<?> slaCls = Class.forName("android.animation.StateListAnimator");
            View.class.getMethod("setStateListAnimator", slaCls).invoke(b, (Object) null);
        } catch (Throwable ignored) {}
        try { View.class.getMethod("setElevation", float.class).invoke(b, 0f); } catch (Throwable ignored) {}
        try {
            TextView.class.getMethod("setMinWidth", int.class).invoke(b, 0);
            TextView.class.getMethod("setMinHeight", int.class).invoke(b, 0);
            View.class.getMethod("setMinimumWidth", int.class).invoke(b, 0);
            View.class.getMethod("setMinimumHeight", int.class).invoke(b, 0);
        } catch (Throwable ignored) {}
    }

    // ==================== Update Checker + What's New Dialog ====================

    private void checkForUpdates(final Button updateBtn) {
        updateBtn.setText("Checking...");
        new Thread(() -> {
            String latestTag = null;
            String releaseBody = "";
            String releaseUrl = REPO_RELEASES;
            String apkUrl = null;
            try {
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                    new java.net.URL(REPO_API).openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "GNStack/" + VERSION_NAME);
                if (conn.getResponseCode() == 200) {
                    java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    String json = sb.toString();
                    latestTag = extractJsonString(json, "tag_name");
                    String body = extractJsonString(json, "body");
                    if (body != null) releaseBody = body.replace("\\r\\n", "\n").replace("\\n", "\n");
                    String htmlUrl = extractJsonString(json, "html_url");
                    if (htmlUrl != null && !htmlUrl.isEmpty()) releaseUrl = htmlUrl;
                    String dl = extractJsonString(json, "browser_download_url");
                    if (dl != null && dl.endsWith(".apk")) apkUrl = dl;
                }
                conn.disconnect();
            } catch (Throwable ignored) {}
            final String fTag = latestTag;
            final String fNotes = releaseBody;
            final String fUrl = (apkUrl != null) ? apkUrl : releaseUrl;
            Runnable uiTask = () -> {
                updateBtn.setText("Check updates");
                if (fTag == null || fTag.isEmpty()) {
                    Toast.makeText(this, "Unable to reach GitHub", Toast.LENGTH_SHORT).show();
                    return;
                }
                String clean = fTag.startsWith("v") ? fTag.substring(1) : fTag;
                boolean newer = isNewerVersion(clean, VERSION_NAME);
                showChangelogDialog(
                    fTag,
                    newer,
                    fNotes.isEmpty() ? "No release notes provided" : fNotes,
                    newer ? fUrl : null
                );
            };
            try { View.class.getMethod("post", Runnable.class).invoke(updateBtn, uiTask); } catch (Throwable ignored) {}
        }).start();
    }

    private void showChangelogDialog(String remoteTag, boolean newer, String message, final String downloadUrl) {
        try {
            final boolean dark = mDark;
            final int surfaceColor = dark ? 0xFF16171C : 0xFFFFFFFF;
            final int raisedColor = dark ? 0xFF1E2028 : 0xFFECEEF3;
            final int hairlineColor = dark ? 0x16FFFFFF : 0x14000000;
            final int textPrimary = dark ? 0xFFF2F3F7 : 0xFF141519;
            final int textSecondary = dark ? 0xFF9A9CA6 : 0xFF5C5F6B;
            final int textMuted = dark ? 0xFF676A75 : 0xFF8A8D99;
            final int accent = dark ? 0xFF3B82F6 : 0xFF2563EB;

            Class<?> dlgCls = Class.forName("android.app.Dialog");
            final Object dlg = dlgCls.getConstructor(Class.forName("android.content.Context")).newInstance(this);
            dlgCls.getMethod("requestWindowFeature", int.class).invoke(dlg, 1);

            LinearLayout card = makeCard(surfaceColor, hairlineColor, dp(20));
            card.setPadding(dp(20), dp(20), dp(20), dp(20));

            // Header: title + quiet mono version tag
            LinearLayout hdr = new LinearLayout(this);
            hdr.setOrientation(LinearLayout.HORIZONTAL);
            hdr.setGravity(Gravity.CENTER_VERTICAL);

            TextView titleTv = new TextView(this);
            titleTv.setText(newer ? "Update available" : "Up to date");
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            setMediumTypeface(titleTv);
            titleTv.setTextColor(textPrimary);
            hdr.addView(titleTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView tagTv = new TextView(this);
            tagTv.setText(newer ? ("v" + VERSION_NAME + " \u2192 " + remoteTag) : remoteTag);
            setMonoTypeface(tagTv);
            tagTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tagTv.setTextColor(newer ? accent : textMuted);
            hdr.addView(tagTv);
            card.addView(hdr);

            card.addView(makeDivider(hairlineColor));

            // Scrollable formatted release notes
            ScrollView sv = new ScrollView(this);
            LinearLayout notesCol = new LinearLayout(this);
            notesCol.setOrientation(LinearLayout.VERTICAL);
            String[] lines = message.split("\n");
            boolean firstLine = true;
            for (String raw : lines) {
                String line = raw.trim().replace("**", "").replace("`", "");
                if (line.isEmpty()) continue;
                if (line.startsWith("#")) {
                    while (line.startsWith("#")) line = line.substring(1).trim();
                    TextView hTv = new TextView(this);
                    hTv.setText(line);
                    hTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    setMediumTypeface(hTv);
                    hTv.setTextColor(textPrimary);
                    hTv.setPadding(0, firstLine ? 0 : dp(10), 0, dp(4));
                    notesCol.addView(hTv);
                } else if (line.startsWith("- ") || line.startsWith("* ")) {
                    LinearLayout bRow = new LinearLayout(this);
                    bRow.setOrientation(LinearLayout.HORIZONTAL);
                    bRow.setPadding(0, dp(2), 0, dp(2));
                    TextView bul = new TextView(this);
                    bul.setText("\u2022");
                    bul.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    bul.setTextColor(textMuted);
                    bul.setPadding(0, 0, dp(8), 0);
                    TextView item = new TextView(this);
                    item.setText(line.substring(2).trim());
                    item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    item.setTextColor(textSecondary);
                    bRow.addView(bul);
                    bRow.addView(item, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    notesCol.addView(bRow);
                } else {
                    TextView pTv = new TextView(this);
                    pTv.setText(line);
                    pTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    pTv.setTextColor(textSecondary);
                    pTv.setPadding(0, dp(2), 0, dp(2));
                    notesCol.addView(pTv);
                }
                firstLine = false;
            }
            sv.addView(notesCol);
            int screenH = dp(800);
            int screenW = dp(360);
            try {
                Object dm = getResources().getDisplayMetrics();
                screenH = dm.getClass().getField("heightPixels").getInt(dm);
                screenW = dm.getClass().getField("widthPixels").getInt(dm);
            } catch (Throwable ignored) {}
            int maxNotesH = Math.min(dp(260), screenH / 3);
            card.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxNotesH));

            // Footer buttons
            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            brLp.topMargin = dp(16);

            final Method dismissM = dlgCls.getMethod("dismiss");
            if (downloadUrl != null) {
                Button closeBtn = makeSecondaryButton("Close", raisedColor, hairlineColor, textSecondary);
                closeBtn.setOnClickListener(v -> { try { dismissM.invoke(dlg); } catch (Throwable ignored) {} });
                LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                cbLp.rightMargin = dp(4);
                btnRow.addView(closeBtn, cbLp);

                Button dlBtn = new Button(this);
                dlBtn.setText("Download APK");
                dlBtn.setAllCaps(false);
                dlBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                setMediumTypeface(dlBtn);
                dlBtn.setTextColor(dark ? 0xFF141519 : Color.WHITE);
                GradientDrawable dlBg = new GradientDrawable();
                dlBg.setColor(dark ? 0xFFF2F3F7 : 0xFF141519);
                dlBg.setCornerRadius(dp(10));
                dlBtn.setBackground(dlBg);
                dlBtn.setPadding(dp(14), dp(10), dp(14), dp(10));
                stripButtonShadow(dlBtn);
                dlBtn.setOnClickListener(v -> {
                    try { dismissM.invoke(dlg); } catch (Throwable ignored) {}
                    openUrl(downloadUrl);
                });
                LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                dbLp.leftMargin = dp(4);
                btnRow.addView(dlBtn, dbLp);
            } else {
                Button okBtn = makeSecondaryButton("Close", raisedColor, hairlineColor, textPrimary);
                okBtn.setOnClickListener(v -> { try { dismissM.invoke(dlg); } catch (Throwable ignored) {} });
                btnRow.addView(okBtn, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            card.addView(btnRow, brLp);

            dlgCls.getMethod("setContentView", View.class).invoke(dlg, card);
            Object win = dlgCls.getMethod("getWindow").invoke(dlg);
            if (win != null) {
                Class<?> cdCls = Class.forName("android.graphics.drawable.ColorDrawable");
                Object trans = cdCls.getConstructor(int.class).newInstance(0);
                win.getClass().getMethod("setBackgroundDrawable", Class.forName("android.graphics.drawable.Drawable"))
                    .invoke(win, trans);
                int w = Math.round(screenW * 0.90f);
                win.getClass().getMethod("setLayout", int.class, int.class)
                    .invoke(win, w, LinearLayout.LayoutParams.WRAP_CONTENT);
            }
            dlgCls.getMethod("show").invoke(dlg);
        } catch (Throwable t) {
            if (downloadUrl != null) openUrl(downloadUrl);
            else Toast.makeText(this, "Latest: " + remoteTag, Toast.LENGTH_SHORT).show();
        }
    }

    // ==================== UI Helpers (4dp grid, nested radii, tabular-nums) ====================

    private static void tintSwitch(Switch sw, boolean dark) {
        try {
            boolean on = sw.isChecked();
            int thumbColor = on ? (dark ? 0xFFF2F3F7 : 0xFFFFFFFF) : (dark ? 0xFF9A9CA6 : 0xFF6B7280);
            int trackColor = on ? (dark ? 0xFF3B82F6 : 0xFF2563EB) : (dark ? 0xFF2A2D36 : 0xFFD1D5DB);
            Object thumb = sw.getClass().getMethod("getThumbDrawable").invoke(sw);
            Object track = sw.getClass().getMethod("getTrackDrawable").invoke(sw);
            Class<?> drCls = Class.forName("android.graphics.drawable.Drawable");
            if (thumb != null) drCls.getMethod("setTint", int.class).invoke(thumb, thumbColor);
            if (track != null) drCls.getMethod("setTint", int.class).invoke(track, trackColor);
        } catch (Throwable ignored) {}
    }

    private TextView makeSectionLabel(String text, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        setMediumTypeface(tv);
        tv.setTextColor(color);
        tv.setPadding(dp(4), dp(16), dp(4), dp(8));
        return tv;
    }

    private LinearLayout makeCard(int bgColor, int strokeColor, int radiusPx) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(radiusPx);
        setStroke(gd, Math.max(1, dp(1) / 3), strokeColor);
        card.setBackground(gd);
        int pad = dp(16);
        card.setPadding(pad, pad, pad, pad);
        return card;
    }

    private View makeDivider(int color) {
        View d = new View(this);
        d.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 3));
        lp.setMargins(0, dp(12), 0, dp(12));
        d.setLayoutParams(lp);
        return d;
    }

    private LinearLayout makeSwitchRow(String title, String sub, Switch sw, int primary, int secondary) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setTextColor(primary);
        TextView st = new TextView(this);
        st.setText(sub);
        st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        st.setTextColor(secondary);
        st.setPadding(0, dp(2), dp(12), 0);
        texts.addView(t);
        texts.addView(st);

        tintSwitch(sw, mDark);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(sw);
        return row;
    }

    private Runnable addStepperRow(LinearLayout parent, String title, String sub, final String key,
            final int min, final int max, final int step, final String[] labels,
            int btnBgColor, int hairlineColor, int primary, int secondary) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setTextColor(primary);
        TextView st = new TextView(this);
        st.setText(sub);
        st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        st.setTextColor(secondary);
        st.setPadding(0, dp(2), dp(12), 0);
        texts.addView(t);
        texts.addView(st);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final TextView val = new TextView(this);
        setMonoTypeface(val);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        val.setTextColor(primary);
        val.setGravity(Gravity.CENTER);

        final Runnable updateText = () -> {
            int c = Math.max(min, Math.min(max, getUi(key)));
            if (labels != null && labels.length > 1 && c >= 0 && c < labels.length) {
                val.setText(labels[c]);
            } else {
                String unit = (labels != null && labels.length == 1) ? labels[0] : "";
                val.setText(c + unit);
            }
        };
        updateText.run();

        // Unified segmented stepper control (no noisy 10-square borders)
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable segBg = new GradientDrawable();
        segBg.setColor(btnBgColor);
        segBg.setCornerRadius(dp(10));
        setStroke(segBg, Math.max(1, dp(1) / 3), hairlineColor);
        seg.setBackground(segBg);

        final Button minus = makeStepButton("\u2212", secondary);
        final Button plus = makeStepButton("+", secondary);
        View.OnClickListener l = v -> {
            if (getUi(StackConfig.KEY_ENABLED) == 0) return;
            int cur = getUi(key);
            int n = Math.max(min, Math.min(max, cur + ((v == plus) ? step : -step)));
            if (n == cur) return;
            setUiAndPersist(key, n);
            updateText.run();
            if (mRefreshPreview != null) mRefreshPreview.run();
        };
        minus.setOnClickListener(l);
        plus.setOnClickListener(l);

        int strokeW = Math.max(1, dp(1) / 3);
        View sep1 = new View(this);
        sep1.setBackgroundColor(hairlineColor);
        View sep2 = new View(this);
        sep2.setBackgroundColor(hairlineColor);

        seg.addView(minus, new LinearLayout.LayoutParams(dp(32), dp(32)));
        seg.addView(sep1, new LinearLayout.LayoutParams(strokeW, dp(16)));
        seg.addView(val, new LinearLayout.LayoutParams(dp(56), dp(32)));
        seg.addView(sep2, new LinearLayout.LayoutParams(strokeW, dp(16)));
        seg.addView(plus, new LinearLayout.LayoutParams(dp(32), dp(32)));
        row.addView(seg);
        parent.addView(row);

        return updateText;
    }

    private Button makeStepButton(String text, int textColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(textColor);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(null);
        stripButtonShadow(b);
        return b;
    }

    private Button makeSecondaryButton(String text, int bgColor, int strokeColor, int textColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        setMediumTypeface(b);
        b.setTextColor(textColor);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(dp(10));
        setStroke(gd, Math.max(1, dp(1) / 3), strokeColor);
        b.setBackground(gd);
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        stripButtonShadow(b);
        return b;
    }

    private void openUrl(String url) {
        try {
            Class<?> uriCls = Class.forName("android.net.Uri");
            Object uri = uriCls.getMethod("parse", String.class).invoke(null, url);
            Class<?> intentCls = Class.forName("android.content.Intent");
            Object intent = intentCls.getConstructor(String.class, uriCls)
                .newInstance("android.intent.action.VIEW", uri);
            Activity.class.getMethod("startActivity", intentCls).invoke(this, intent);
        } catch (Throwable t) {
            Toast.makeText(this, url, Toast.LENGTH_SHORT).show();
        }
    }

    private static String extractJsonString(String json, String key) {
        String needle = "\"" + key + "\"";
        int idx = json.indexOf(needle);
        if (idx < 0) return null;
        int colon = json.indexOf(':', idx + needle.length());
        if (colon < 0) return null;
        int q1 = json.indexOf('"', colon + 1);
        if (q1 < 0) return null;
        int i = q1 + 1;
        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == '\\') { i += 2; continue; }
            if (c == '"') return json.substring(q1 + 1, i);
            i++;
        }
        return null;
    }

    private static boolean isNewerVersion(String remote, String local) {
        try {
            String[] r = remote.split("\\.");
            String[] l = local.split("\\.");
            int n = Math.max(r.length, l.length);
            for (int i = 0; i < n; i++) {
                int rv = (i < r.length) ? Integer.parseInt(r[i].replaceAll("[^0-9]", "")) : 0;
                int lv = (i < l.length) ? Integer.parseInt(l[i].replaceAll("[^0-9]", "")) : 0;
                if (rv != lv) return rv > lv;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private int getSystemBarHeight(String name, int fallback) {
        try {
            Object res = getResources();
            int id = (Integer) res.getClass().getMethod("getIdentifier", String.class, String.class, String.class)
                .invoke(res, name, "dimen", "android");
            if (id > 0) {
                int h = (Integer) res.getClass().getMethod("getDimensionPixelSize", int.class).invoke(res, id);
                if (h > 0) return h;
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    private int dp(int v) {
        return Math.round(v * mDensity);
    }
}
