package io.github.sombra335.pocketagy;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Interactive 4-step Quickstart Tour for Pocket AGY v2.0.
 * Guides new public users through Local Desktop Hub, Wireless ADB + Glowing Overlay,
 * Swarms & Built-in Terminal, and Samsung DeX Shortcuts & Android Skills.
 */
public class QuickstartTourHelper {

    private static final String[][] STEPS = new String[][] {
        {
            "1 / 4 · Bare-Metal Native Engine",
            "Desktop Antigravity — 100% Native on Android",
            "Pocket AGY v2.2 runs Google's official Android ARM64 native binary directly on bare metal (zero Ubuntu, zero proot, zero Termux) and boots the full local Antigravity Web Hub (127.0.0.1:4400) for zero-lag streaming, artifacts, and multi-agent views.\n\n• Switch anytime between Local Hub and Cloud (antigravity.google.com) in the top bar.\n• Enter sends messages and Shift+Enter adds a new line — just like PC."
        },
        {
            "2 / 4 · Safe Touch & Glowing Control Frame",
            "Zero-PC Phone & Samsung DeX Control",
            "Pair Wireless Debugging once from your notification shade — no cable or PC needed.\n\n• Auto-suspend capture: the glowing border hides during screencap & uiautomator dumps so screenshots stay clean and UI trees never hang.\n• Smart Stop pill: sits safely in the corner, clamps to screen bounds, and auto-pauses touch during automated taps."
        },
        {
            "3 / 4 · Swarms & Built-In Command Runner",
            "Launch /teamwork Swarms & Native Commands",
            "Use the bottom thumb dock (Phone) or top bar & shortcuts (Samsung DeX) to open:\n\n• Swarms (Ctrl+M): One-tap /teamwork, /goal, /plan, /boost presets, live local conversations, and headless CLI turns.\n• Terminal (Ctrl+T): Run native agy, adb, sh, toybox, pocket-tap-text, and pocket-type directly on-device."
        },
        {
            "4 / 4 · Samsung DeX & 6 Android Skills",
            "Built for Desktop Mode & Power Users",
            "Pocket AGY ships with 6 pre-installed Android Skills (phone control, media/system, intents/files, DeX workspace, command runner, and agent swarms) plus shared storage at /sdcard/PocketAGY.\n\nDeX Keyboard Shortcuts:\n• Enter — Send · Shift+Enter — New Line\n• Ctrl+V — Smart Screenshot Paste\n• Ctrl+K — Commands · Ctrl+M — Swarms · Ctrl+T — Terminal"
        }
    };

    private final Activity activity;
    private int stepIndex = 0;

    public QuickstartTourHelper(Activity activity) {
        this.activity = activity;
    }

    public void show(final Runnable onFinish) {
        stepIndex = 0;
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(pill("#111114", "#232328", 16));
        root.setPadding(dp(20), dp(18), dp(20), dp(18));

        final TextView badgeTv = new TextView(activity);
        badgeTv.setTextColor(Color.parseColor("#A78BFA"));
        badgeTv.setTextSize(12f);
        badgeTv.setTypeface(null, Typeface.BOLD);
        root.addView(badgeTv);

        final TextView titleTv = new TextView(activity);
        titleTv.setTextColor(Color.parseColor("#ECECEF"));
        titleTv.setTextSize(19f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setPadding(0, dp(6), 0, dp(10));
        root.addView(titleTv);

        final TextView bodyTv = new TextView(activity);
        bodyTv.setTextColor(Color.parseColor("#CBD5E1"));
        bodyTv.setTextSize(13.5f);
        bodyTv.setLineSpacing(dp(4), 1.0f);
        bodyTv.setPadding(0, 0, 0, dp(18));
        root.addView(bodyTv);

        // Progress dots
        final LinearLayout dotsRow = new LinearLayout(activity);
        dotsRow.setOrientation(LinearLayout.HORIZONTAL);
        dotsRow.setGravity(Gravity.CENTER);
        dotsRow.setPadding(0, 0, 0, dp(14));
        final TextView[] dots = new TextView[STEPS.length];
        for (int i = 0; i < STEPS.length; i++) {
            dots[i] = new TextView(activity);
            dots[i].setText("●");
            dots[i].setTextSize(11f);
            dots[i].setPadding(dp(5), 0, dp(5), 0);
            dotsRow.addView(dots[i]);
        }
        root.addView(dotsRow);

        // Nav buttons
        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        final Button backBtn = new Button(activity);
        backBtn.setText("Skip");
        backBtn.setAllCaps(false);
        backBtn.setTextColor(Color.parseColor("#A1A1AA"));
        backBtn.setBackground(pill("#121218", "#26FFFFFF", 14));
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        b1Lp.rightMargin = dp(8);
        btnRow.addView(backBtn, b1Lp);

        final Button nextBtn = new Button(activity);
        nextBtn.setText("Next →");
        nextBtn.setAllCaps(false);
        nextBtn.setTextColor(Color.parseColor("#FFFFFF"));
        nextBtn.setTypeface(null, Typeface.BOLD);
        nextBtn.setBackground(pill("#8B5CF6", "#A78BFA", 14));
        btnRow.addView(nextBtn, new LinearLayout.LayoutParams(0, dp(42), 1.3f));
        root.addView(btnRow);

        final Runnable render = () -> {
            badgeTv.setText(STEPS[stepIndex][0]);
            titleTv.setText(STEPS[stepIndex][1]);
            bodyTv.setText(STEPS[stepIndex][2]);
            backBtn.setText(stepIndex == 0 ? "Skip" : "← Back");
            nextBtn.setText(stepIndex == STEPS.length - 1 ? "Get Started ✓" : "Next →");
            for (int i = 0; i < dots.length; i++) {
                dots[i].setTextColor(Color.parseColor(i == stepIndex ? "#8B5CF6" : "#334155"));
            }
        };

        backBtn.setOnClickListener(v -> {
            if (stepIndex == 0) {
                dialog.dismiss();
                if (onFinish != null) onFinish.run();
            } else {
                stepIndex--;
                render.run();
            }
        });
        nextBtn.setOnClickListener(v -> {
            if (stepIndex < STEPS.length - 1) {
                stepIndex++;
                render.run();
            } else {
                dialog.dismiss();
                if (onFinish != null) onFinish.run();
            }
        });

        render.run();
        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = activity.getResources().getDisplayMetrics().widthPixels;
            int targetW = Math.min(dp(500), Math.round(screenW * 0.92f));
            dialog.getWindow().setLayout(targetW, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
    }

    private GradientDrawable pill(String fillHex, String strokeHex, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fillHex));
        gd.setStroke(dp(1), Color.parseColor(strokeHex));
        gd.setCornerRadius(dp(radiusDp));
        return gd;
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }
}
