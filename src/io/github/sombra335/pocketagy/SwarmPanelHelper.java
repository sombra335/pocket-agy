package io.github.sombra335.pocketagy;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Native Synapse-Dark Swarm & Agent View panel for Phone and Samsung DeX.
 * Lets users launch /teamwork multi-agent swarms, run headless agy turns,
 * inspect live conversations, or inject slash commands directly into the active workspace.
 */
public class SwarmPanelHelper {

    public interface PromptCallback {
        void onInjectPrompt(String promptText);
    }

    private final Activity activity;
    private final PromptCallback promptCallback;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Dialog dialog;
    private TextView convOutputView;
    private TextView streamOutputView;
    private EditText objectiveInput;
    private Button runHeadlessBtn;
    private volatile Process activeSwarmProc;

    public SwarmPanelHelper(Activity activity, PromptCallback promptCallback) {
        this.activity = activity;
        this.promptCallback = promptCallback;
    }

    public boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }

    public void dismiss() {
        if (activeSwarmProc != null) {
            try { activeSwarmProc.destroyForcibly(); } catch (Exception ignored) {}
            activeSwarmProc = null;
        }
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
    }

    public void show() {
        if (dialog != null && dialog.isShowing()) {
            refreshConversations();
            return;
        }

        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(pill("#111114", "#232328", 16));
        root.setPadding(dp(16), dp(14), dp(16), dp(16));

        // Header
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(10));

        TextView title = new TextView(activity);
        title.setText("Swarms & Agent View");
        title.setTextColor(Color.parseColor("#ECECEF"));
        title.setTextSize(17f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button refreshBtn = makeSmallBtn("↻ Sync");
        refreshBtn.setOnClickListener(v -> refreshConversations());
        header.addView(refreshBtn);

        Button closeBtn = makeSmallBtn("✕");
        closeBtn.setOnClickListener(v -> dismiss());
        header.addView(closeBtn);
        root.addView(header);

        ScrollView scroll = new ScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);

        // Quick Swarm Launcher Card
        LinearLayout launchCard = makeSectionCard();
        launchCard.addView(makeSectionTitle("Launch Multi-Agent Swarm"));
        launchCard.addView(makeSectionDesc("Describe a goal to coordinate parallel agents (research, code, UI automation, verification)."));

        objectiveInput = new EditText(activity);
        objectiveInput.setHint("e.g. Audit repo, fix bugs, and capture screenshots...");
        objectiveInput.setHintTextColor(Color.parseColor("#71717A"));
        objectiveInput.setTextColor(Color.parseColor("#FFFFFF"));
        objectiveInput.setTextSize(13f);
        objectiveInput.setMinLines(2);
        objectiveInput.setMaxLines(4);
        objectiveInput.setBackground(pill("#050507", "#26FFFFFF", 12));
        objectiveInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        launchCard.addView(objectiveInput);

        LinearLayout actionRow = new LinearLayout(activity);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arLp.topMargin = dp(10);
        actionRow.setLayoutParams(arLp);

        Button injectSwarmBtn = makeAccentBtn("Launch /teamwork in Hub", "#8B5CF6", "#FFFFFF");
        injectSwarmBtn.setOnClickListener(v -> {
            String obj = objectiveInput.getText().toString().trim();
            String prompt = obj.isEmpty()
                ? "/teamwork Let's split this task across parallel specialist agents and coordinate results cleanly."
                : "/teamwork " + obj;
            dismiss();
            if (promptCallback != null) promptCallback.onInjectPrompt(prompt);
        });
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        b1Lp.rightMargin = dp(6);
        actionRow.addView(injectSwarmBtn, b1Lp);

        runHeadlessBtn = makeAccentBtn("Run Headless CLI", "#14141C", "#E2E8F0");
        runHeadlessBtn.setOnClickListener(v -> runHeadlessSwarm(false));
        actionRow.addView(runHeadlessBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
        launchCard.addView(actionRow);

        Button resumeLastBtn = makeAccentBtn("↻ Resume Last Session (agy --continue)", "#0E1726", "#93C5FD");
        resumeLastBtn.setOnClickListener(v -> runHeadlessSwarm(true));
        LinearLayout.LayoutParams rlLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        rlLp.topMargin = dp(8);
        launchCard.addView(resumeLastBtn, rlLp);

        streamOutputView = new TextView(activity);
        streamOutputView.setTextColor(Color.parseColor("#34D399"));
        streamOutputView.setTextSize(11f);
        streamOutputView.setTypeface(Typeface.MONOSPACE);
        streamOutputView.setBackground(pill("#040406", "#1E293B", 10));
        streamOutputView.setPadding(dp(10), dp(8), dp(10), dp(8));
        streamOutputView.setVisibility(View.GONE);
        LinearLayout.LayoutParams soLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        soLp.topMargin = dp(8);
        launchCard.addView(streamOutputView, soLp);

        body.addView(launchCard);

        // One-Tap Swarm & Workflow Presets
        LinearLayout presetsCard = makeSectionCard();
        presetsCard.addView(makeSectionTitle("Desktop-Grade Swarm & Workflow Presets"));
        presetsCard.addView(makePresetItem(
            "/teamwork · Multi-Agent Swarm",
            "Spawns parallel specialist subagents (Researcher, Builder, Verifier) with zero file collisions.",
            "/teamwork Coordinate a small parallel agent swarm to complete the next milestone: "
        ));
        presetsCard.addView(makePresetItem(
            "/goal · Autonomous Overnight Runner",
            "Runs thoroughly until every verification check passes without stopping prematurely.",
            "/goal Complete this objective end-to-end and verify every step: "
        ));
        presetsCard.addView(makePresetItem(
            "/plan · Deep Architectural Plan",
            "Designs a step-by-step technical plan before touching code or phone UI.",
            "/plan Design a clear architecture and implementation plan for: "
        ));
        presetsCard.addView(makePresetItem(
            "/boost · Deep Thinking + Verification",
            "Multi-perspective reasoning, edge-case audit, and rigorous final testing.",
            "/boost Deeply analyze, implement, and verify: "
        ));
        presetsCard.addView(makePresetItem(
            "Android Phone + DeX Automation Swarm",
            "Uses pocket-tap-text, pocket-type, and single-UI-operator swarm rules safely.",
            "/teamwork Use the android-agent-swarms and android-phone-control skills. Keep only 1 UI operator touching the screen while other agents research/build: "
        ));
        body.addView(presetsCard);

        // Active & Recent Conversations Card
        LinearLayout convCard = makeSectionCard();
        convCard.addView(makeSectionTitle("Saved Local Conversations (agy)"));
        convCard.addView(makeSectionDesc("Live snapshot from your on-device Antigravity CLI store."));

        convOutputView = new TextView(activity);
        convOutputView.setText("Loading conversations...");
        convOutputView.setTextColor(Color.parseColor("#CBD5E1"));
        convOutputView.setTextSize(11f);
        convOutputView.setTypeface(Typeface.MONOSPACE);
        convOutputView.setBackground(pill("#040406", "#1AFFFFFF", 10));
        convOutputView.setPadding(dp(10), dp(10), dp(10), dp(10));
        convCard.addView(convOutputView);

        body.addView(convCard);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = activity.getResources().getDisplayMetrics().widthPixels;
            int screenH = activity.getResources().getDisplayMetrics().heightPixels;
            int targetW = Math.min(dp(640), Math.round(screenW * 0.94f));
            int targetH = Math.round(screenH * 0.84f);
            dialog.getWindow().setLayout(targetW, targetH);
        }
        dialog.show();
        refreshConversations();
    }

    private void runHeadlessSwarm(final boolean continueLast) {
        String obj = objectiveInput.getText().toString().trim();
        if (obj.isEmpty() && !continueLast) {
            Toast.makeText(activity, "Enter a task or swarm goal first.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (obj.isEmpty()) {
            obj = "Summarize where we left off and continue the next step.";
        }
        if (!EngineManager.isEngineInstalled(activity)) {
            Toast.makeText(activity, "Install the Native Engine first.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (activeSwarmProc != null && activeSwarmProc.isAlive()) {
            activeSwarmProc.destroyForcibly();
            activeSwarmProc = null;
            runHeadlessBtn.setText("Run Headless CLI");
            return;
        }

        final String flags = continueLast ? "--continue -p --mode accept-edits" : "-p --mode accept-edits";
        streamOutputView.setVisibility(View.VISIBLE);
        streamOutputView.setText("$ agy " + flags + " \"" + obj + "\"\nRunning...\n");
        runHeadlessBtn.setText("Stop Run");

        final String escaped = obj.replace("'", "'\"'\"'");
        new Thread(() -> {
            StringBuilder buf = new StringBuilder();
            try {
                Process p = EngineManager.createNativeProcess(
                    activity,
                    "agy " + flags + " '" + escaped + "'"
                ).start();
                activeSwarmProc = p;
                try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        buf.append(line).append('\n');
                        final String snap = buf.length() > 6000 ? buf.substring(buf.length() - 6000) : buf.toString();
                        handler.post(() -> streamOutputView.setText(snap));
                    }
                }
                int rc = p.waitFor();
                buf.append("\n[exit ").append(rc).append("]");
                final String finalSnap = buf.length() > 6000 ? buf.substring(buf.length() - 6000) : buf.toString();
                handler.post(() -> {
                    streamOutputView.setText(finalSnap);
                    runHeadlessBtn.setText("Run Headless CLI");
                });
            } catch (Exception e) {
                handler.post(() -> {
                    streamOutputView.setText("Error: " + e.getMessage());
                    runHeadlessBtn.setText("Run Headless CLI");
                });
            } finally {
                activeSwarmProc = null;
            }
        }).start();
    }

    private void refreshConversations() {
        if (convOutputView == null) return;
        if (!EngineManager.isEngineInstalled(activity)) {
            convOutputView.setText("Engine not installed yet. Complete Setup to list local conversations.");
            return;
        }
        convOutputView.setText("Fetching local conversations...");
        new Thread(() -> {
            try {
                String out = EngineManager.runProotAndCapture(activity, "agy conversations list 2>&1 | head -n 40").trim();
                handler.post(() -> convOutputView.setText(out.isEmpty() ? "No saved conversations yet." : out));
            } catch (Exception e) {
                handler.post(() -> convOutputView.setText("Error: " + e.getMessage()));
            }
        }).start();
    }

    private LinearLayout makePresetItem(String title, String desc, final String template) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackground(pill("#0C0C12", "#1F2937", 12));
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);

        TextView t = new TextView(activity);
        t.setText(title);
        t.setTextColor(Color.parseColor("#C4B5FD"));
        t.setTextSize(13f);
        t.setTypeface(null, Typeface.BOLD);
        row.addView(t);

        TextView d = new TextView(activity);
        d.setText(desc);
        d.setTextColor(Color.parseColor("#94A3B8"));
        d.setTextSize(11.5f);
        d.setPadding(0, dp(2), 0, 0);
        row.addView(d);

        row.setOnClickListener(v -> {
            copyToClipboard(template);
            dismiss();
            if (promptCallback != null) promptCallback.onInjectPrompt(template);
        });
        return row;
    }

    private void copyToClipboard(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Pocket AGY Swarm", text));
        } catch (Exception ignored) {}
    }

    private LinearLayout makeSectionCard() {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(pill("#151519", "#24242A", 14));
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView makeSectionTitle(String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#FFFFFF"));
        tv.setTextSize(14f);
        tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    private TextView makeSectionDesc(String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#A1A1AA"));
        tv.setTextSize(12f);
        tv.setPadding(0, dp(3), 0, dp(8));
        return tv;
    }

    private Button makeSmallBtn(String text) {
        Button b = new Button(activity);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12f);
        b.setTextColor(Color.parseColor("#FFFFFF"));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        b.setBackground(pill("#1A1A1F", "#2C2C34", 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        lp.leftMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeAccentBtn(String text, String fill, String fg) {
        Button b = new Button(activity);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12f);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(Color.parseColor(fg));
        b.setBackground(pill(fill, "#33FFFFFF", 12));
        return b;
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
