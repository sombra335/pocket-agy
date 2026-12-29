package io.github.sombra335.pocketagy;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Renders a per-display glowing control border (Phone OR Samsung DeX—never both at once)
 * with spinning alternating color/lighter-color perimeter segments:
 * - ACTING: Vivid primary color + lighter-shade segments spinning around the screen.
 * - THINKING: Calm amber/gold + lighter-amber segments spinning gently while thinking/idle.
 * - CAPTURE BLINK: Crisp pure-white flash after taking screenshots or reading the UI tree.
 *
 * v2.0 Touch & DeX Fixes:
 * - Per-display DPI scaling so Samsung DeX borders & pills are razor-sharp (never 3x oversized).
 * - Suspend-before-capture hides overlay & pauses animators during screencap/uiautomator so
 *   uiautomator never hangs on waitForIdle() and screenshots stay 100% unobstructed.
 * - Touch-passthrough pause during automated ADB taps/swipes so the agent never taps its own
 *   Stop button or gets blocked by the floating pill.
 * - Safe corner anchor (TOP|END) + display-bounds clamping + touch-slop drag vs click handling.
 */
public class ControlOverlayManager {

    public enum OverlayState {
        ACTING,
        THINKING
    }

    public interface StopCallback {
        void onStopRequested();
    }

    public interface ApprovalCallback {
        void onDecision(String decision); // "allow_once" | "allow_session" | "deny"
    }

    private static final int DEFAULT_ACTING_COLOR = Color.parseColor("#8B5CF6");
    private static final int DEFAULT_THINKING_COLOR = Color.parseColor("#F59E0B");
    private static final int CAPTURE_BLINK_COLOR = Color.WHITE;
    private static final int CAPTURE_BLINK_GLOW = Color.WHITE;

    private final Context ctx;
    private final DisplayManager displayManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final StopCallback stopCallback;

    private WindowManager approvalWindowManager;
    private View approvalView;
    private Runnable approvalTimeoutRunnable;

    private WindowManager borderWindowManager;
    private BorderFrameView borderView;
    private int attachedDisplayId = -1;
    private float borderDensity = 1f;

    private WindowManager pillWindowManager;
    private LinearLayout pillView;
    private WindowManager.LayoutParams pillLp;
    private GradientDrawable pillBgDrawable;
    private TextView pillDotView;
    private TextView pillLabelView;
    private int pillDisplayId = -1;
    private float pillDensity = 1f;
    private int pillDisplayWidth = 1080;
    private int pillDisplayHeight = 2400;

    private ValueAnimator pulseAnimator;
    private ValueAnimator spinAnimator;
    private ValueAnimator blinkAnimator;

    private int actingColor = DEFAULT_ACTING_COLOR;
    private int thinkingColor = DEFAULT_THINKING_COLOR;
    private int strokeDp = 5;
    private boolean showPill = true;
    private String spinDirection = "auto"; // "auto" | "cw" | "ccw"
    private boolean alwaysOnMode = false;
    private boolean showing = false;
    private boolean suspendedForCapture = false;
    private boolean wasShowingBeforeSuspend = false;
    private boolean pillTouchPaused = false;
    private int targetDisplayId = Display.DEFAULT_DISPLAY;
    private OverlayState currentState = OverlayState.THINKING;
    private String currentLabel = "Thinking…";

    private float pulseAlpha = 1.0f;
    private float spinPhase = 0.0f;
    private float blinkIntensity = 0.0f;
    private boolean captureOnlyMode = false;

    private final Runnable autoHideRunnable = () -> {
        if (!alwaysOnMode) {
            hideImmediate();
        }
    };

    private final Runnable transitionToThinkingRunnable = () -> {
        if (showing && currentState == OverlayState.ACTING) {
            currentState = OverlayState.THINKING;
            currentLabel = "Thinking…";
            updatePillAppearance();
            invalidateBorder();
        }
    };

    private final Runnable restorePillTouchRunnable = this::restorePillTouchImmediate;

    private final Runnable resumeSafetyRunnable = () -> {
        if (suspendedForCapture) {
            resumeFromSuspendImmediate();
        }
    };

    public ControlOverlayManager(Context ctx, StopCallback stopCallback) {
        this.ctx = ctx.getApplicationContext();
        this.displayManager = (DisplayManager) this.ctx.getSystemService(Context.DISPLAY_SERVICE);
        this.stopCallback = stopCallback;
    }

    public boolean isShowing() {
        return showing;
    }

    public int getTargetDisplayId() {
        return targetDisplayId;
    }

    public void updateStyle(int actingColor, int thicknessDp, boolean showFloatingPill, String spinDir, boolean alwaysOn) {
        mainHandler.post(() -> {
            this.actingColor = actingColor;
            this.strokeDp = Math.max(2, Math.min(10, thicknessDp));
            this.showPill = showFloatingPill;
            this.spinDirection = (spinDir != null) ? spinDir : "auto";
            this.alwaysOnMode = alwaysOn;
            invalidateBorder();
            if (showing) {
                if (this.showPill && pillView == null) {
                    attachPill(targetDisplayId);
                } else if (!this.showPill && pillView != null) {
                    detachPill();
                } else {
                    updatePillAppearance();
                }
            }
        });
    }

    public void show(final String label, final long autoHideMs) {
        showState(OverlayState.ACTING, label, Display.DEFAULT_DISPLAY, autoHideMs);
    }

    public void showState(final OverlayState state, final String label, final int displayId, final long autoHideMs) {
        mainHandler.post(() -> {
            if (!Settings.canDrawOverlays(ctx)) {
                return;
            }
            mainHandler.removeCallbacks(autoHideRunnable);
            mainHandler.removeCallbacks(transitionToThinkingRunnable);
            mainHandler.removeCallbacks(resumeSafetyRunnable);
            suspendedForCapture = false;

            int resolvedDisplay = resolveTargetDisplayId(displayId);
            boolean displayChanged = (resolvedDisplay != attachedDisplayId);

            this.targetDisplayId = resolvedDisplay;
            this.currentState = (state != null) ? state : OverlayState.THINKING;
            this.currentLabel = cleanLabel(label, this.currentState == OverlayState.ACTING ? "Controlling screen" : "Thinking…");

            if (borderView == null || displayChanged) {
                detachBorder();
                attachBorder(resolvedDisplay);
            } else {
                borderView.setVisibility(View.VISIBLE);
                invalidateBorder();
            }

            if (showPill) {
                if (pillView == null || pillDisplayId != resolvedDisplay) {
                    detachPill();
                    attachPill(resolvedDisplay);
                } else {
                    pillView.setVisibility(View.VISIBLE);
                }
                updatePillAppearance();
            } else if (pillView != null) {
                detachPill();
            }

            startAnimators();
            showing = (borderView != null);

            if (this.currentState == OverlayState.ACTING) {
                mainHandler.postDelayed(transitionToThinkingRunnable, 2600L);
            }
            if (autoHideMs > 0 && !alwaysOnMode) {
                mainHandler.postDelayed(autoHideRunnable, autoHideMs);
            }
        });
    }

    /**
     * Temporarily hides border + pill and pauses 60fps ValueAnimators before screencap or
     * uiautomator dump so captures are unobstructed and uiautomator never blocks on waitForIdle().
     */
    public void suspendForCapture(final long safetyTimeoutMs) {
        mainHandler.post(() -> {
            mainHandler.removeCallbacks(resumeSafetyRunnable);
            if (!suspendedForCapture) {
                wasShowingBeforeSuspend = showing;
            }
            suspendedForCapture = true;
            stopAnimators();
            if (borderView != null) {
                borderView.setVisibility(View.INVISIBLE);
            }
            if (pillView != null) {
                pillView.setVisibility(View.INVISIBLE);
            }
            long timeout = Math.max(800L, Math.min(10000L, safetyTimeoutMs));
            mainHandler.postDelayed(resumeSafetyRunnable, timeout);
        });
    }

    private void resumeFromSuspendImmediate() {
        mainHandler.removeCallbacks(resumeSafetyRunnable);
        suspendedForCapture = false;
        if (wasShowingBeforeSuspend || alwaysOnMode) {
            if (borderView != null) borderView.setVisibility(View.VISIBLE);
            if (pillView != null && showPill) pillView.setVisibility(View.VISIBLE);
            startAnimators();
            invalidateBorder();
        }
    }

    /**
     * Temporarily makes the floating Stop pill touch-transparent while ADB executes an automated
     * tap or swipe so the agent never accidentally taps its own Stop button.
     */
    public void pausePillTouch(final long durationMs) {
        mainHandler.post(() -> {
            if (pillView == null || pillLp == null || pillWindowManager == null) return;
            mainHandler.removeCallbacks(restorePillTouchRunnable);
            if (!pillTouchPaused) {
                pillTouchPaused = true;
                pillLp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                pillView.setAlpha(0.45f);
                try {
                    pillWindowManager.updateViewLayout(pillView, pillLp);
                } catch (Exception ignored) {}
            }
            long dur = Math.max(250L, Math.min(2500L, durationMs));
            mainHandler.postDelayed(restorePillTouchRunnable, dur);
        });
    }

    private void restorePillTouchImmediate() {
        mainHandler.removeCallbacks(restorePillTouchRunnable);
        if (!pillTouchPaused) return;
        pillTouchPaused = false;
        if (pillView != null && pillLp != null && pillWindowManager != null) {
            pillLp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            pillView.setAlpha(1.0f);
            try {
                pillWindowManager.updateViewLayout(pillView, pillLp);
            } catch (Exception ignored) {}
        }
    }

    public void showCaptureFlash(final String label, final int displayId) {
        mainHandler.post(() -> {
            if (!Settings.canDrawOverlays(ctx)) {
                return;
            }
            mainHandler.removeCallbacks(resumeSafetyRunnable);
            final boolean wasShowing = suspendedForCapture ? wasShowingBeforeSuspend : showing;
            suspendedForCapture = false;
            captureOnlyMode = (!wasShowing && !alwaysOnMode);
            blinkIntensity = 1.0f;

            int resolvedDisplay = resolveTargetDisplayId(displayId);
            if (!wasShowing || borderView == null || resolvedDisplay != attachedDisplayId) {
                targetDisplayId = resolvedDisplay;
                detachBorder();
                attachBorder(resolvedDisplay);
                if (showPill) {
                    detachPill();
                    attachPill(resolvedDisplay);
                }
                showing = (borderView != null);
            } else {
                if (borderView != null) borderView.setVisibility(View.VISIBLE);
                if (pillView != null && showPill) pillView.setVisibility(View.VISIBLE);
            }
            startAnimators();

            final String previousLabel = currentLabel;
            currentLabel = cleanLabel(label, "Capturing screen");
            updatePillAppearance();
            triggerBlinkAnimation(() -> {
                if (wasShowing || alwaysOnMode) {
                    captureOnlyMode = false;
                    blinkIntensity = 0f;
                    currentLabel = previousLabel;
                    updatePillAppearance();
                    invalidateBorder();
                } else {
                    hideImmediate();
                }
            });
        });
    }

    /**
     * Runs a smooth 6-second showcase animation (Acting -> Pure White Capture Flash -> Thinking)
     * ideal for testing DeX scaling or recording public launch demos / Instagram Reels.
     */
    public void showDemoShowcase(final int displayId) {
        mainHandler.post(() -> {
            if (!Settings.canDrawOverlays(ctx)) return;
            showState(OverlayState.ACTING, "Swarm · Operating UI", displayId, 6500L);
            mainHandler.postDelayed(() -> {
                if (showing) showCaptureFlash("Reading UI Tree", displayId);
            }, 2200L);
            mainHandler.postDelayed(() -> {
                if (showing) showState(OverlayState.THINKING, "Swarm · Planning next step", displayId, 2800L);
            }, 4100L);
        });
    }

    /**
     * Displays a sleek matte-obsidian MCP-style floating approval card asking the user
     * whether Pocket AGY may perform the requested phone/DeX control action.
     * Auto-denies after 30 seconds for safety.
     */
    public void showControlApprovalPrompt(
            final String actionLabel,
            final String commandPreview,
            final int displayId,
            final ApprovalCallback callback) {
        mainHandler.post(() -> {
            dismissControlApprovalImmediate();
            if (!Settings.canDrawOverlays(ctx)) {
                if (callback != null) callback.onDecision("no_overlay");
                return;
            }
            int resolvedDisplay = resolveTargetDisplayId(displayId);
            Context targetCtx = contextForDisplay(resolvedDisplay);
            WindowManager wm = (WindowManager) targetCtx.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) {
                if (callback != null) callback.onDecision("deny");
                return;
            }
            float d = densityFor(targetCtx);
            DisplayMetrics dm = targetCtx.getResources().getDisplayMetrics();

            final boolean[] decided = new boolean[] { false };
            final java.util.function.Consumer<String> finish = decision -> {
                if (decided[0]) return;
                decided[0] = true;
                dismissControlApprovalImmediate();
                if (callback != null) callback.onDecision(decision);
            };

            LinearLayout card = new LinearLayout(targetCtx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dpScaled(d, 16), dpScaled(d, 14), dpScaled(d, 16), dpScaled(d, 14));
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(Color.argb(248, 17, 17, 20));
            cardBg.setStroke(dpScaled(d, 1), Color.parseColor("#3B3B48"));
            cardBg.setCornerRadius(dpScaled(d, 16));
            card.setBackground(cardBg);

            // Header row
            LinearLayout hdr = new LinearLayout(targetCtx);
            hdr.setOrientation(LinearLayout.HORIZONTAL);
            hdr.setGravity(Gravity.CENTER_VERTICAL);

            TextView badge = new TextView(targetCtx);
            badge.setText("● GUARD");
            badge.setTextColor(Color.parseColor("#FBBF24"));
            badge.setTextSize(10.5f);
            badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            badge.setPadding(dpScaled(d, 8), dpScaled(d, 3), dpScaled(d, 8), dpScaled(d, 3));
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(Color.parseColor("#241C0E"));
            badgeBg.setStroke(dpScaled(d, 1), Color.parseColor("#785214"));
            badgeBg.setCornerRadius(dpScaled(d, 99));
            badge.setBackground(badgeBg);
            hdr.addView(badge);

            TextView actionPill = new TextView(targetCtx);
            actionPill.setText(cleanLabel(actionLabel, "Control device"));
            actionPill.setTextColor(Color.parseColor("#C4B5FD"));
            actionPill.setTextSize(11f);
            actionPill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            apLp.leftMargin = dpScaled(d, 8);
            hdr.addView(actionPill, apLp);
            card.addView(hdr);

            TextView title = new TextView(targetCtx);
            title.setText("Allow Pocket AGY to control your device?");
            title.setTextColor(Color.parseColor("#ECECEF"));
            title.setTextSize(14.5f);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            title.setPadding(0, dpScaled(d, 10), 0, dpScaled(d, 6));
            card.addView(title);

            TextView cmdTv = new TextView(targetCtx);
            String preview = commandPreview != null ? commandPreview.trim() : "";
            if (preview.length() > 160) preview = preview.substring(0, 157) + "…";
            cmdTv.setText(preview.isEmpty() ? "adb device control action" : preview);
            cmdTv.setTextColor(Color.parseColor("#A1A1AA"));
            cmdTv.setTextSize(11.5f);
            cmdTv.setTypeface(Typeface.MONOSPACE);
            cmdTv.setMaxLines(3);
            cmdTv.setPadding(dpScaled(d, 10), dpScaled(d, 8), dpScaled(d, 10), dpScaled(d, 8));
            GradientDrawable cmdBg = new GradientDrawable();
            cmdBg.setColor(Color.parseColor("#0B0B0D"));
            cmdBg.setStroke(dpScaled(d, 1), Color.parseColor("#232328"));
            cmdBg.setCornerRadius(dpScaled(d, 10));
            cmdTv.setBackground(cmdBg);
            card.addView(cmdTv);

            LinearLayout btnRow = new LinearLayout(targetCtx);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            brLp.topMargin = dpScaled(d, 12);
            btnRow.setLayoutParams(brLp);

            TextView denyBtn = makeApprovalBtn(targetCtx, d, "Deny", "#2A1517", "#EF4444", "#FCA5A5");
            denyBtn.setOnClickListener(v -> finish.accept("deny"));
            LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, dpScaled(d, 38), 0.9f);
            b1.rightMargin = dpScaled(d, 6);
            btnRow.addView(denyBtn, b1);

            TextView onceBtn = makeApprovalBtn(targetCtx, d, "Allow Once", "#1E1E24", "#343440", "#ECECEF");
            onceBtn.setOnClickListener(v -> finish.accept("allow_once"));
            LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, dpScaled(d, 38), 1.15f);
            b2.rightMargin = dpScaled(d, 6);
            btnRow.addView(onceBtn, b2);

            TextView sessBtn = makeApprovalBtn(targetCtx, d, "Allow 5m", "#8B5CF6", "#A78BFA", "#FFFFFF");
            sessBtn.setOnClickListener(v -> finish.accept("allow_session"));
            LinearLayout.LayoutParams b3 = new LinearLayout.LayoutParams(0, dpScaled(d, 38), 1.05f);
            btnRow.addView(sessBtn, b3);
            card.addView(btnRow);

            int cardWidth = Math.min(dpScaled(d, 380), Math.round(dm.widthPixels * 0.92f));
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                cardWidth,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            );
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = dpScaled(d, 56);
            lp.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;

            try {
                card.setAlpha(0f);
                wm.addView(card, lp);
                approvalWindowManager = wm;
                approvalView = card;
                card.animate().alpha(1f).setDuration(160L).start();
                approvalTimeoutRunnable = () -> finish.accept("deny");
                mainHandler.postDelayed(approvalTimeoutRunnable, 30_000L);
            } catch (Exception ignored) {
                finish.accept("deny");
            }
        });
    }

    private TextView makeApprovalBtn(Context c, float d, String label, String fillHex, String strokeHex, String fgHex) {
        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextColor(Color.parseColor(fgHex));
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(fillHex));
        bg.setStroke(dpScaled(d, 1), Color.parseColor(strokeHex));
        bg.setCornerRadius(dpScaled(d, 10));
        tv.setBackground(bg);
        return tv;
    }

    private void dismissControlApprovalImmediate() {
        if (approvalTimeoutRunnable != null) {
            mainHandler.removeCallbacks(approvalTimeoutRunnable);
            approvalTimeoutRunnable = null;
        }
        if (approvalView != null && approvalWindowManager != null) {
            try { approvalWindowManager.removeView(approvalView); } catch (Exception ignored) {}
        }
        approvalView = null;
        approvalWindowManager = null;
    }

    public void hide() {
        mainHandler.post(this::hideImmediate);
    }

    private void hideImmediate() {
        mainHandler.removeCallbacks(autoHideRunnable);
        mainHandler.removeCallbacks(transitionToThinkingRunnable);
        mainHandler.removeCallbacks(restorePillTouchRunnable);
        mainHandler.removeCallbacks(resumeSafetyRunnable);
        dismissControlApprovalImmediate();
        suspendedForCapture = false;
        wasShowingBeforeSuspend = false;
        pillTouchPaused = false;
        stopAnimators();
        detachBorder();
        detachPill();
        showing = false;
        blinkIntensity = 0f;
        captureOnlyMode = false;
    }

    private int resolveTargetDisplayId(int requestedDisplayId) {
        if (displayManager == null) {
            return Display.DEFAULT_DISPLAY;
        }
        Display d = displayManager.getDisplay(requestedDisplayId);
        if (d != null && d.getState() != Display.STATE_OFF) {
            if (d.getDisplayId() == Display.DEFAULT_DISPLAY || (d.getFlags() & Display.FLAG_PRIVATE) == 0) {
                return d.getDisplayId();
            }
        }
        return Display.DEFAULT_DISPLAY;
    }

    private Context contextForDisplay(int displayId) {
        if (displayManager != null && displayId != Display.DEFAULT_DISPLAY) {
            Display d = displayManager.getDisplay(displayId);
            if (d != null && d.getState() != Display.STATE_OFF) {
                try {
                    return ctx.createDisplayContext(d);
                } catch (Exception ignored) {}
            }
        }
        return ctx;
    }

    private float densityFor(Context targetCtx) {
        try {
            float d = targetCtx.getResources().getDisplayMetrics().density;
            if (d > 0.4f && d < 6f) return d;
        } catch (Exception ignored) {}
        return ctx.getResources().getDisplayMetrics().density;
    }

    private int dpScaled(float density, int v) {
        return Math.round(v * density);
    }

    private void attachBorder(int displayId) {
        Context targetCtx = contextForDisplay(displayId);
        WindowManager wm = (WindowManager) targetCtx.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;

        borderDensity = densityFor(targetCtx);
        BorderFrameView view = new BorderFrameView(targetCtx, borderDensity);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.TOP | Gravity.START;
        // UNSPECIFIED ensures the overlay never participates in DisplayRotation or triggers auto-rotate
        lp.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            wm.addView(view, lp);
            borderWindowManager = wm;
            borderView = view;
            attachedDisplayId = displayId;
        } catch (Exception ignored) {
            borderWindowManager = null;
            borderView = null;
            attachedDisplayId = -1;
        }
    }

    private void detachBorder() {
        if (borderView != null && borderWindowManager != null) {
            try { borderWindowManager.removeView(borderView); } catch (Exception ignored) {}
        }
        borderView = null;
        borderWindowManager = null;
        attachedDisplayId = -1;
    }

    private void attachPill(int displayId) {
        if (pillView != null) return;
        Context pillCtx = contextForDisplay(displayId);
        pillWindowManager = (WindowManager) pillCtx.getSystemService(Context.WINDOW_SERVICE);
        if (pillWindowManager == null) return;

        pillDensity = densityFor(pillCtx);
        DisplayMetrics dm = pillCtx.getResources().getDisplayMetrics();
        pillDisplayWidth = Math.max(320, dm.widthPixels);
        pillDisplayHeight = Math.max(320, dm.heightPixels);

        LinearLayout pill = new LinearLayout(pillCtx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dpScaled(pillDensity, 12), dpScaled(pillDensity, 6), dpScaled(pillDensity, 7), dpScaled(pillDensity, 6));

        pillBgDrawable = new GradientDrawable();
        pillBgDrawable.setColor(Color.argb(242, 17, 17, 20));
        pillBgDrawable.setStroke(dpScaled(pillDensity, 1), getStateColor());
        pillBgDrawable.setCornerRadius(dpScaled(pillDensity, 18));
        pill.setBackground(pillBgDrawable);

        pillDotView = new TextView(pillCtx);
        pillDotView.setText("● ");
        pillDotView.setTextColor(getStateColor());
        pillDotView.setTextSize(11f);
        pill.addView(pillDotView);

        pillLabelView = new TextView(pillCtx);
        pillLabelView.setText("Pocket AGY · " + currentLabel);
        pillLabelView.setTextColor(Color.parseColor("#ECECEF"));
        pillLabelView.setTextSize(11.5f);
        pillLabelView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pillLabelView.setSingleLine(true);
        pillLabelView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        pillLabelView.setMaxWidth(dpScaled(pillDensity, 210));
        pillLabelView.setPadding(0, 0, dpScaled(pillDensity, 10), 0);
        pill.addView(pillLabelView);

        TextView stopBtn = new TextView(pillCtx);
        stopBtn.setText("■ Stop");
        stopBtn.setTextColor(Color.parseColor("#FCA5A5"));
        stopBtn.setTextSize(11f);
        stopBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        stopBtn.setPadding(dpScaled(pillDensity, 9), dpScaled(pillDensity, 4), dpScaled(pillDensity, 9), dpScaled(pillDensity, 4));
        GradientDrawable stopBg = new GradientDrawable();
        stopBg.setColor(Color.parseColor("#2A1517"));
        stopBg.setStroke(dpScaled(pillDensity, 1), Color.parseColor("#EF4444"));
        stopBg.setCornerRadius(dpScaled(pillDensity, 10));
        stopBtn.setBackground(stopBg);
        pill.addView(stopBtn);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        );
        // Anchor in safe top-right corner away from center URL/search bars; clamp drag within screen bounds
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = dpScaled(pillDensity, 12);
        lp.y = dpScaled(pillDensity, 48);
        lp.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;

        final int touchSlop = Math.max(8, ViewConfiguration.get(pillCtx).getScaledTouchSlop());
        final int safeMarginX = dpScaled(pillDensity, 6);
        final int safeTopY = dpScaled(pillDensity, 28);
        final int safeBottomY = dpScaled(pillDensity, 28);

        View.OnTouchListener dragOrTapListener = new View.OnTouchListener() {
            private int startX, startY;
            private float downRawX, downRawY;
            private boolean dragged;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (pillLp == null || pillWindowManager == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = pillLp.x;
                        startY = pillLp.y;
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        dragged = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = event.getRawX() - downRawX;
                        float dy = event.getRawY() - downRawY;
                        if (!dragged && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                            dragged = true;
                        }
                        if (dragged) {
                            int pw = Math.max(pill.getWidth(), dpScaled(pillDensity, 160));
                            int ph = Math.max(pill.getHeight(), dpScaled(pillDensity, 36));
                            // Gravity.END means larger x moves left
                            int nextX = startX - Math.round(dx);
                            int nextY = startY + Math.round(dy);
                            int maxX = Math.max(safeMarginX, pillDisplayWidth - pw - safeMarginX);
                            int maxY = Math.max(safeTopY, pillDisplayHeight - ph - safeBottomY);
                            pillLp.x = Math.max(safeMarginX, Math.min(maxX, nextX));
                            pillLp.y = Math.max(safeTopY, Math.min(maxY, nextY));
                            try { pillWindowManager.updateViewLayout(pill, pillLp); } catch (Exception ignored) {}
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (!dragged && v == stopBtn) {
                            hideImmediate();
                            if (stopCallback != null) stopCallback.onStopRequested();
                        }
                        return true;
                }
                return false;
            }
        };

        pill.setOnTouchListener(dragOrTapListener);
        stopBtn.setOnTouchListener(dragOrTapListener);

        try {
            pill.setAlpha(0f);
            pillWindowManager.addView(pill, lp);
            pill.animate().alpha(1f).setDuration(180L).start();
            pillView = pill;
            pillLp = lp;
            pillDisplayId = displayId;
            pillTouchPaused = false;
        } catch (Exception ignored) {
            pillView = null;
            pillLp = null;
            pillDisplayId = -1;
        }
    }

    private void detachPill() {
        if (pillView != null && pillWindowManager != null) {
            try { pillWindowManager.removeView(pillView); } catch (Exception ignored) {}
        }
        pillView = null;
        pillLp = null;
        pillBgDrawable = null;
        pillDotView = null;
        pillLabelView = null;
        pillWindowManager = null;
        pillDisplayId = -1;
        pillTouchPaused = false;
    }

    private void updatePillAppearance() {
        int color = (blinkIntensity > 0.25f) ? CAPTURE_BLINK_GLOW : getStateColor();
        if (pillBgDrawable != null) {
            pillBgDrawable.setStroke(dpScaled(pillDensity, 1), color);
        }
        if (pillDotView != null) {
            pillDotView.setTextColor(color);
        }
        if (pillLabelView != null) {
            String prefix = (targetDisplayId != Display.DEFAULT_DISPLAY) ? "DeX · " : "";
            pillLabelView.setText(prefix + "Pocket AGY · " + currentLabel);
        }
    }

    private int getStateColor() {
        return (currentState == OverlayState.ACTING) ? actingColor : thinkingColor;
    }

    private boolean isClockwiseSpin() {
        if ("cw".equals(spinDirection)) return true;
        if ("ccw".equals(spinDirection)) return false;
        return currentState == OverlayState.ACTING;
    }

    private void invalidateBorder() {
        if (borderView != null && borderView.getVisibility() == View.VISIBLE) {
            borderView.invalidate();
        }
    }

    private void startAnimators() {
        if (suspendedForCapture) return;
        if (pulseAnimator == null) {
            pulseAnimator = ValueAnimator.ofFloat(0.68f, 1.0f);
            pulseAnimator.setDuration(1000);
            pulseAnimator.setRepeatMode(ValueAnimator.REVERSE);
            pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
            pulseAnimator.addUpdateListener(anim -> {
                pulseAlpha = (Float) anim.getAnimatedValue();
                invalidateBorder();
            });
            pulseAnimator.start();
        }
        if (spinAnimator == null) {
            spinAnimator = ValueAnimator.ofFloat(0f, 1f);
            spinAnimator.setDuration(1100);
            spinAnimator.setInterpolator(new LinearInterpolator());
            spinAnimator.setRepeatCount(ValueAnimator.INFINITE);
            spinAnimator.addUpdateListener(anim -> {
                spinPhase = (Float) anim.getAnimatedValue();
                invalidateBorder();
            });
            spinAnimator.start();
        }
    }

    private void stopAnimators() {
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }
        if (spinAnimator != null) {
            spinAnimator.cancel();
            spinAnimator = null;
        }
        if (blinkAnimator != null) {
            blinkAnimator.cancel();
            blinkAnimator = null;
        }
        blinkIntensity = 0f;
        captureOnlyMode = false;
    }

    private void triggerBlinkAnimation(final Runnable onComplete) {
        if (blinkAnimator != null) {
            blinkAnimator.cancel();
        }
        blinkIntensity = 1.0f;
        blinkAnimator = ValueAnimator.ofFloat(1f, 1f, 1f, 0.88f, 0.35f);
        blinkAnimator.setDuration(1400);
        blinkAnimator.addUpdateListener(anim -> {
            blinkIntensity = (Float) anim.getAnimatedValue();
            invalidateBorder();
            updatePillAppearance();
        });
        blinkAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled = false;
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (!cancelled && onComplete != null) {
                    onComplete.run();
                }
            }
        });
        blinkAnimator.start();
    }

    private String cleanLabel(String label, String fallback) {
        if (label == null) return fallback;
        String trimmed = label.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    private class BorderFrameView extends View {
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint lightSegPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint darkSegPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint blinkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path borderPath = new Path();
        private final float localDensity;

        BorderFrameView(Context context, float localDensity) {
            super(context);
            this.localDensity = localDensity;
            glowPaint.setStyle(Paint.Style.STROKE);
            lightSegPaint.setStyle(Paint.Style.STROKE);
            darkSegPaint.setStyle(Paint.Style.STROKE);
            blinkPaint.setStyle(Paint.Style.STROKE);
        }

        private float dpLocal(int v) {
            return v * localDensity;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float strokePx = dpLocal(strokeDp);
            float glowPx = strokePx * 2.5f;
            float inset = strokePx / 2f;
            float radius = dpLocal(targetDisplayId == Display.DEFAULT_DISPLAY ? 18 : 8);
            rect.set(inset, inset, w - inset, h - inset);
            borderPath.reset();
            borderPath.addRoundRect(rect, radius, radius, Path.Direction.CW);

            // Pure white-only flash on screenshot or UI dump (no colored segments underneath)
            if (captureOnlyMode || blinkIntensity > 0.15f) {
                float alphaScale = Math.max(0f, Math.min(1f, blinkIntensity));
                blinkPaint.setColor(CAPTURE_BLINK_GLOW);
                blinkPaint.setStrokeWidth(strokePx * 2.8f);
                blinkPaint.setAlpha(Math.round(135 * alphaScale));
                canvas.drawPath(borderPath, blinkPaint);

                blinkPaint.setColor(CAPTURE_BLINK_COLOR);
                blinkPaint.setStrokeWidth(strokePx * 1.35f);
                blinkPaint.setAlpha(Math.round(255 * alphaScale));
                canvas.drawPath(borderPath, blinkPaint);
                return;
            }

            int baseColor = getStateColor();
            int lighterColor = blendWithWhite(baseColor, 0.58f);

            // 1. Soft outer glow
            glowPaint.setColor(baseColor);
            glowPaint.setStrokeWidth(glowPx);
            glowPaint.setAlpha(Math.round(78 * pulseAlpha));
            canvas.drawPath(borderPath, glowPaint);

            // 2. Base lighter-color perimeter track
            lightSegPaint.setColor(lighterColor);
            lightSegPaint.setStrokeWidth(strokePx);
            lightSegPaint.setAlpha(Math.round(230 * pulseAlpha));
            canvas.drawPath(borderPath, lightSegPaint);

            // 3. Spinning primary-color segments chasing CW or CCW around the perimeter
            float segLen = dpLocal(42);
            float gapLen = dpLocal(38);
            float period = segLen + gapLen;
            float phase = isClockwiseSpin() ? -(spinPhase * period) : (spinPhase * period);
            darkSegPaint.setColor(baseColor);
            darkSegPaint.setStrokeWidth(strokePx);
            darkSegPaint.setAlpha(255);
            darkSegPaint.setPathEffect(new DashPathEffect(new float[] { segLen, gapLen }, phase));
            canvas.drawPath(borderPath, darkSegPaint);
        }
    }

    private static int blendWithWhite(int color, float ratio) {
        int r = Math.round(Color.red(color) + (255 - Color.red(color)) * ratio);
        int g = Math.round(Color.green(color) + (255 - Color.green(color)) * ratio);
        int b = Math.round(Color.blue(color) + (255 - Color.blue(color)) * ratio);
        return Color.argb(255, Math.min(255, r), Math.min(255, g), Math.min(255, b));
    }
}
