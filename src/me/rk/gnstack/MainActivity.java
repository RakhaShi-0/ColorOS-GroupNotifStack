package me.rk.gnstack;

import android.app.Activity;
import android.graphics.Color;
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

/**
 * Minimalist, zero-dependency Day/Night native Settings UI for GNStack (me.rk.gnstack).
 */
public class MainActivity extends Activity {

    public static boolean isModuleActive() {
        return false; // Hooked to true by XposedEntry when active in LSPosed
    }

    private float mDensity = 3.0f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mDensity = getResources().getDisplayMetrics().density;
        boolean dark = (getResources().getConfiguration().uiMode & 0x30) == 0x20;

        int bgColor = dark ? 0xFF0E0E10 : 0xFFF4F6FA;
        int cardColor = dark ? 0xFF1B1B1F : 0xFFFFFFFF;
        int textPrimary = dark ? 0xFFF2F2F7 : 0xFF141416;
        int textSecondary = dark ? 0xFF9E9EA8 : 0xFF63636E;
        int accent = 0xFF3B82F6;

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bgColor);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(20);
        root.setPadding(p, dp(24), p, dp(32));
        scroll.addView(root);

        // Header
        TextView title = new TextView(this);
        title.setText("GNStack");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTextColor(textPrimary);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Stacked Notification Group Cards • v1.0.4");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitle.setTextColor(textSecondary);
        subtitle.setPadding(0, dp(4), 0, dp(18));
        root.addView(subtitle);

        // Status Card
        boolean active = isModuleActive();
        LinearLayout statusCard = makeCard(active ? (dark ? 0xFF12261E : 0xFFE7F7EF) : (dark ? 0xFF2B1818 : 0xFFFDECEC));
        TextView statusTv = new TextView(this);
        statusTv.setText(active
            ? "Module Active (Hooked via LSPosed)"
            : "Module Inactive — Enable in LSPosed (Scope: System UI) & Restart SystemUI");
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        statusTv.setTextColor(active ? (dark ? 0xFF6EE7B7 : 0xFF065F46) : (dark ? 0xFFFCA5A5 : 0xFF991B1B));
        statusCard.addView(statusTv);
        root.addView(statusCard);

        // Main Toggles Card
        boolean masterEnabled = StackConfig.getInt(this, StackConfig.KEY_ENABLED, 1) != 0;
        boolean morphEnabled = StackConfig.getInt(this, StackConfig.KEY_MORPH, 1) != 0;

        LinearLayout toggleCard = makeCard(cardColor);

        final Switch[] morphSwitchRef = new Switch[1];
        final View[] morphRowRef = new View[1];

        Switch masterSwitch = new Switch(this);
        masterSwitch.setChecked(masterEnabled);
        View masterRow = makeSwitchRow(
            "Enable Stacked Group Cards",
            "Show 1-notif parent with stacked blurred child layers behind it",
            masterSwitch, textPrimary, textSecondary
        );
        toggleCard.addView(masterRow);

        View divider = new View(this);
        divider.setBackgroundColor(dark ? 0x1AFFFFFF : 0x14000000);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        dlp.setMargins(0, dp(12), 0, dp(12));
        toggleCard.addView(divider, dlp);

        Switch morphSwitch = new Switch(this);
        morphSwitch.setChecked(morphEnabled);
        morphSwitch.setEnabled(masterEnabled);
        View morphRow = makeSwitchRow(
            "Collapse Morph Animation",
            "Smoothly morph expanded cards into stacked layers on collapse",
            morphSwitch, textPrimary, textSecondary
        );
        morphRow.setAlpha(masterEnabled ? 1.0f : 0.42f);
        toggleCard.addView(morphRow);

        View blurDivider = new View(this);
        blurDivider.setBackgroundColor(dark ? 0x1AFFFFFF : 0x14000000);
        LinearLayout.LayoutParams blurDivLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        blurDivLp.setMargins(0, dp(12), 0, dp(12));
        toggleCard.addView(blurDivider, blurDivLp);

        final Switch blurSwitch = new Switch(this);
        blurSwitch.setChecked(StackConfig.getInt(this, StackConfig.KEY_CHILD_BLUR, 1) != 0);
        blurSwitch.setEnabled(masterEnabled);
        final View blurRow = makeSwitchRow(
            "Child Blur",
            "Real-time blur on stacked child cards. Turn off if Notification Center feels laggy",
            blurSwitch, textPrimary, textSecondary
        );
        blurRow.setAlpha(masterEnabled ? 1.0f : 0.42f);
        toggleCard.addView(blurRow);
        blurSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
            StackConfig.setInt(this, StackConfig.KEY_CHILD_BLUR, isChecked ? 1 : 0);
        });

        toggleCard.addView(makeDivider(dark));
        toggleCard.addView(makeDivider(dark));
        toggleCard.addView(makeStepperRow("Stack Layers",
            "Stacked child layers behind the parent (1-3, 3 needs 4+ notifs)",
            StackConfig.KEY_MAX_LAYERS, 3, 1, 3, 1, "", masterEnabled, textPrimary, textSecondary, accent));
        toggleCard.addView(makeDivider(dark));
        toggleCard.addView(makeStepperRow("Veil Strength",
            "White overlay on child cards (0-200%)",
            StackConfig.KEY_VEIL, 100, 0, 200, 20, "%", masterEnabled, textPrimary, textSecondary, accent));
        toggleCard.addView(makeDivider(dark));
        toggleCard.addView(makeStepperRow("Child Blur Opacity",
            "Opacity of the blurred child cards (40-100%)",
            StackConfig.KEY_BLUR_ALPHA, 100, 40, 100, 10, "%", masterEnabled, textPrimary, textSecondary, accent));

        morphSwitchRef[0] = morphSwitch;
        morphRowRef[0] = morphRow;

        masterSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
            StackConfig.setInt(this, StackConfig.KEY_ENABLED, isChecked ? 1 : 0);
            morphSwitchRef[0].setEnabled(isChecked);
            morphRowRef[0].setAlpha(isChecked ? 1.0f : 0.42f);
            blurSwitch.setEnabled(isChecked);
            blurRow.setAlpha(isChecked ? 1.0f : 0.42f);
        });
        morphSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
            if (!masterSwitch.isChecked()) return;
            StackConfig.setInt(this, StackConfig.KEY_MORPH, isChecked ? 1 : 0);
        });

        root.addView(toggleCard);

        // Restart SystemUI Button
        Button restartBtn = new Button(this);
        restartBtn.setText("Restart SystemUI (Root)");
        restartBtn.setAllCaps(false);
        restartBtn.setTextColor(Color.WHITE);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(accent);
        btnBg.setCornerRadius(dp(14));
        restartBtn.setBackground(btnBg);
        restartBtn.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(8);
        restartBtn.setOnClickListener(v -> {
            try {
                Runtime.getRuntime().exec(new String[]{"su", "-c", "killall com.android.systemui"});
                Toast.makeText(this, "Restarting SystemUI...", Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this, "Root access required to restart SystemUI", Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(restartBtn, blp);

        // Check for Updates Button (GitHub Releases: RakhaShi-0/ColorOS-GroupNotifStack)
        final String currentVer = "1.0.4";
        final String[] downloadUrlRef = new String[1];
        Button updateBtn = new Button(this);
        updateBtn.setText("Check for Updates");
        updateBtn.setAllCaps(false);
        updateBtn.setTextColor(textPrimary);
        GradientDrawable updBg = new GradientDrawable();
        updBg.setColor(cardColor);
        updBg.setCornerRadius(dp(14));
        updateBtn.setBackground(updBg);
        updateBtn.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = dp(10);
        updateBtn.setOnClickListener(v -> {
            if (downloadUrlRef[0] != null) {
                openUrl(downloadUrlRef[0]);
                return;
            }
            updateBtn.setText("Checking GitHub...");
            new Thread(() -> {
                String latestTag = null;
                String releaseUrl = "https://github.com/RakhaShi-0/ColorOS-GroupNotifStack/releases/latest";
                String apkUrl = null;
                try {
                    java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                        new java.net.URL("https://api.github.com/repos/RakhaShi-0/ColorOS-GroupNotifStack/releases/latest").openConnection();
                    conn.setConnectTimeout(6000);
                    conn.setReadTimeout(6000);
                    conn.setRequestProperty("Accept", "application/vnd.github+json");
                    conn.setRequestProperty("User-Agent", "GNStack/" + currentVer);
                    if (conn.getResponseCode() == 200) {
                        java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream()));
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                        br.close();
                        String body = sb.toString();
                        latestTag = extractJsonString(body, "tag_name");
                        String htmlUrl = extractJsonString(body, "html_url");
                        if (htmlUrl != null && !htmlUrl.isEmpty()) releaseUrl = htmlUrl;
                        String dl = extractJsonString(body, "browser_download_url");
                        if (dl != null && dl.endsWith(".apk")) apkUrl = dl;
                    }
                    conn.disconnect();
                } catch (Throwable ignored) {}
                final String fTag = latestTag;
                final String fUrl = (apkUrl != null) ? apkUrl : releaseUrl;
                final boolean fDirect = apkUrl != null;
                Runnable uiTask = () -> {
                    if (fTag == null || fTag.isEmpty()) {
                        updateBtn.setText("Check for Updates");
                        Toast.makeText(this, "Failed to check updates (check internet)", Toast.LENGTH_SHORT).show();
                    } else {
                        String clean = fTag.startsWith("v") ? fTag.substring(1) : fTag;
                        if (isNewerVersion(clean, currentVer)) {
                            downloadUrlRef[0] = fUrl;
                            updateBtn.setText("Update available: " + fTag + (fDirect ? " (Tap to Download APK)" : " (Tap to Open)"));
                            Toast.makeText(this, "New version " + fTag + " available!", Toast.LENGTH_SHORT).show();
                        } else {
                            updateBtn.setText("Up to date (v" + currentVer + ")");
                            Toast.makeText(this, "GNStack is up to date (v" + currentVer + ")", Toast.LENGTH_SHORT).show();
                        }
                    }
                };
                try {
                    View.class.getMethod("post", Runnable.class).invoke(updateBtn, uiTask);
                } catch (Throwable ignored) {}
            }).start();
        });
        root.addView(updateBtn, ulp);

        TextView note = new TextView(this);
        note.setText("Live toggles apply immediately without restarting SystemUI.\nAuto-adapts to Screen Resolution, DPI, Portrait/Landscape, and Font Scale.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setTextColor(textSecondary);
        note.setGravity(Gravity.CENTER);
        note.setPadding(dp(8), dp(18), dp(8), 0);
        root.addView(note);

        setContentView(scroll);
    }

    private LinearLayout makeCard(int bgColor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(dp(18));
        card.setBackground(gd);
        int pad = dp(16);
        card.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);
        return card;
    }

    private LinearLayout makeSwitchRow(String title, String sub, Switch sw, int primary, int secondary) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.rightMargin = dp(12);

        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        t1.setTextColor(primary);
        t1.setTypeface(null, android.graphics.Typeface.BOLD);
        texts.addView(t1);

        TextView t2 = new TextView(this);
        t2.setText(sub);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        t2.setTextColor(secondary);
        t2.setPadding(0, dp(2), 0, 0);
        texts.addView(t2);

        row.addView(texts, tlp);
        row.addView(sw);
        return row;
    }

    private int dp(float v) {
        return Math.round(v * mDensity);
    }

    private View makeDivider(boolean dark) {
        View d = new View(this);
        d.setBackgroundColor(dark ? 0x1AFFFFFF : 0x14000000);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.setMargins(0, dp(12), 0, dp(12));
        d.setLayoutParams(lp);
        return d;
    }

    private LinearLayout makeStepperRow(String title, String sub, final String key, int def,
            final int min, final int max, final int step, final String unit,
            boolean enabled, int primary, int secondary, int accent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setAlpha(enabled ? 1.0f : 0.42f);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTextColor(primary);
        TextView st = new TextView(this);
        st.setText(sub);
        st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        st.setTextColor(secondary);
        texts.addView(t);
        texts.addView(st);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final int[] cur = { Math.max(min, Math.min(max, StackConfig.getInt(this, key, def))) };
        final TextView val = new TextView(this);
        val.setText(cur[0] + unit);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        val.setTextColor(primary);
        val.setGravity(Gravity.CENTER);

        Button minus = new Button(this);
        minus.setText("\u2212");
        minus.setAllCaps(false);
        minus.setTextColor(accent);
        final Button plus = new Button(this);
        plus.setText("+");
        plus.setAllCaps(false);
        plus.setTextColor(accent);
        View.OnClickListener l = v -> {
            int n = cur[0] + ((v == plus) ? step : -step);
            n = Math.max(min, Math.min(max, n));
            cur[0] = n;
            val.setText(n + unit);
            StackConfig.setInt(this, key, n);
        };
        minus.setOnClickListener(l);
        plus.setOnClickListener(l);
        row.addView(minus, new LinearLayout.LayoutParams(dp(44), dp(44)));
        row.addView(val, new LinearLayout.LayoutParams(dp(56), LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(44)));
        return row;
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
        int q2 = json.indexOf('"', q1 + 1);
        return (q2 > q1) ? json.substring(q1 + 1, q2) : null;
    }

    private static boolean isNewerVersion(String remote, String local) {
        String[] r = remote.split("\\.");
        String[] l = local.split("\\.");
        int n = Math.max(r.length, l.length);
        for (int i = 0; i < n; i++) {
            int rv = 0, lv = 0;
            try { if (i < r.length) rv = Integer.parseInt(r[i].replaceAll("[^0-9]", "")); } catch (Throwable ignored) {}
            try { if (i < l.length) lv = Integer.parseInt(l[i].replaceAll("[^0-9]", "")); } catch (Throwable ignored) {}
            if (rv != lv) return rv > lv;
        }
        return false;
    }
}
