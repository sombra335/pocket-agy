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
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Built-in Native Android ARM64 & Self-ADB Command Runner for Pocket AGY v2.2.
 * Executes bare-metal sh, toybox, curl, agy, and adb commands directly on Android
 * with live output streaming, command history (hardware Up/Down on DeX), and quick-action chips.
 */
public class TerminalSheetHelper {

    private static final Pattern ANSI_PATTERN = Pattern.compile("\u001B\\[[;\\d]*[ -/]*[@-~]");

    private final Activity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<String> history = new ArrayList<>();
    private int historyIdx = -1;

    private Dialog dialog;
    private TextView consoleView;
    private ScrollView consoleScroll;
    private EditText cmdInput;
    private Button runBtn;
    private final StringBuilder transcript = new StringBuilder();
    private volatile Process currentProcess;

    public TerminalSheetHelper(Activity activity) {
        this.activity = activity;
    }

    public boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }

    public void dismiss() {
        killRunningProcess();
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
    }

    public void show() {
        if (dialog != null && dialog.isShowing()) return;

        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(pill("#111114", "#232328", 16));
        root.setPadding(dp(14), dp(12), dp(14), dp(14));

        // Top Header
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(8));

        TextView title = new TextView(activity);
        title.setText(">_ Command Runner");
        title.setTextColor(Color.parseColor("#FFFFFF"));
        title.setTextSize(17f);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button copyBtn = makeHeaderBtn("Copy");
        copyBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Pocket AGY Terminal", transcript.toString()));
                Toast.makeText(activity, "Output copied", Toast.LENGTH_SHORT).show();
            }
        });
        header.addView(copyBtn);

        Button clearBtn = makeHeaderBtn("Clear");
        clearBtn.setOnClickListener(v -> {
            transcript.setLength(0);
            consoleView.setText("Pocket AGY Native Android ARM64 shell ready. Type any command below.\n");
        });
        header.addView(clearBtn);

        Button closeBtn = makeHeaderBtn("✕");
        closeBtn.setOnClickListener(v -> dismiss());
        header.addView(closeBtn);
        root.addView(header);

        // Quick command chips row
        HorizontalScrollView chipScroll = new HorizontalScrollView(activity);
        chipScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = new LinearLayout(activity);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(0, 0, 0, dp(8));

        String[][] quickCmds = new String[][] {
            { "agy version", "agy --version" },
            { "adb devices", "adb devices" },
            { "skills", "ls -la \"$HOME/.gemini/config/skills\"" },
            { "shared files", "ls -la /sdcard/PocketAGY" },
            { "battery", "adb shell dumpsys battery | grep -E 'level|status|temperature'" },
            { "DeX displays", "adb shell dumpsys display | grep -E 'mDisplayId=|DisplayDeviceInfo'" },
            { "conversations", "agy conversations list" }
        };
        for (String[] pair : quickCmds) {
            Button chip = makeChip(pair[0]);
            chip.setOnClickListener(v -> executeCommand(pair[1]));
            chipRow.addView(chip);
        }
        chipScroll.addView(chipRow);
        root.addView(chipScroll);

        // Monospace output console
        consoleScroll = new ScrollView(activity);
        consoleScroll.setBackground(pill("#0B0B0D", "#232328", 10));
        consoleScroll.setPadding(dp(10), dp(10), dp(10), dp(10));

        consoleView = new TextView(activity);
        consoleView.setTextColor(Color.parseColor("#E2E8F0"));
        consoleView.setTextSize(11.5f);
        consoleView.setTypeface(Typeface.MONOSPACE);
        consoleView.setTextIsSelectable(true);
        if (transcript.length() == 0) {
            transcript.append("Pocket AGY Native ARM64 Android Shell (Zero proot)\n")
                      .append("Run native agy, adb, sh, toybox, pocket-tap-text, or pocket-type.\n\n");
        }
        consoleView.setText(transcript.toString());
        consoleScroll.addView(consoleView);
        root.addView(consoleScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Command input bar
        LinearLayout inputBar = new LinearLayout(activity);
        inputBar.setOrientation(LinearLayout.HORIZONTAL);
        inputBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ibLp.topMargin = dp(10);
        inputBar.setLayoutParams(ibLp);

        cmdInput = new EditText(activity);
        cmdInput.setHint("$ command (e.g. adb devices, agy usage, ls $HOME/shared)");
        cmdInput.setHintTextColor(Color.parseColor("#71717A"));
        cmdInput.setTextColor(Color.parseColor("#ECECEF"));
        cmdInput.setTextSize(13f);
        cmdInput.setTypeface(Typeface.MONOSPACE);
        cmdInput.setSingleLine(true);
        cmdInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        cmdInput.setBackground(pill("#1A1A20", "#2C2C34", 10));
        cmdInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        cmdInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND
                || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                submitCurrentInput();
                return true;
            }
            return false;
        });
        cmdInput.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP && !history.isEmpty()) {
                    if (historyIdx < 0) historyIdx = history.size() - 1;
                    else if (historyIdx > 0) historyIdx--;
                    cmdInput.setText(history.get(historyIdx));
                    cmdInput.setSelection(cmdInput.getText().length());
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && !history.isEmpty()) {
                    if (historyIdx >= 0 && historyIdx < history.size() - 1) {
                        historyIdx++;
                        cmdInput.setText(history.get(historyIdx));
                        cmdInput.setSelection(cmdInput.getText().length());
                    } else {
                        historyIdx = -1;
                        cmdInput.setText("");
                    }
                    return true;
                }
            }
            return false;
        });
        LinearLayout.LayoutParams inpLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        inpLp.rightMargin = dp(8);
        inputBar.addView(cmdInput, inpLp);

        runBtn = new Button(activity);
        runBtn.setText("Run");
        runBtn.setAllCaps(false);
        runBtn.setTextColor(Color.parseColor("#FFFFFF"));
        runBtn.setTypeface(null, Typeface.BOLD);
        runBtn.setBackground(pill("#8B5CF6", "#A78BFA", 12));
        runBtn.setMinWidth(dp(64));
        runBtn.setOnClickListener(v -> {
            if (currentProcess != null && currentProcess.isAlive()) {
                killRunningProcess();
                appendConsole("\n^C [terminated]\n");
                runBtn.setText("Run");
                runBtn.setBackground(pill("#8B5CF6", "#A78BFA", 12));
            } else {
                submitCurrentInput();
            }
        });
        inputBar.addView(runBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)));
        root.addView(inputBar);

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = activity.getResources().getDisplayMetrics().widthPixels;
            int screenH = activity.getResources().getDisplayMetrics().heightPixels;
            int targetW = Math.min(dp(720), Math.round(screenW * 0.95f));
            int targetH = Math.round(screenH * 0.82f);
            dialog.getWindow().setLayout(targetW, targetH);
        }
        dialog.show();
    }

    private void submitCurrentInput() {
        String cmd = cmdInput.getText().toString().trim();
        if (cmd.isEmpty()) return;
        cmdInput.setText("");
        history.add(cmd);
        historyIdx = -1;
        executeCommand(cmd);
    }

    public void executeCommand(final String cmd) {
        if (!EngineManager.isEngineInstalled(activity)) {
            appendConsole("$ " + cmd + "\n[!] Install the Local Engine first in Setup.\n\n");
            return;
        }
        killRunningProcess();
        appendConsole("$ " + cmd + "\n");
        runBtn.setText("Kill");
        runBtn.setBackground(pill("#7F1D1D", "#EF4444", 12));

        new Thread(() -> {
            try {
                Process p = EngineManager.createProotProcess(activity, cmd).start();
                currentProcess = p;
                try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        final String clean = ANSI_PATTERN.matcher(line).replaceAll("");
                        handler.post(() -> appendConsole(clean + "\n"));
                    }
                }
                int code = p.waitFor();
                handler.post(() -> {
                    appendConsole("[exit " + code + "]\n\n");
                    runBtn.setText("Run");
                    runBtn.setBackground(pill("#8B5CF6", "#A78BFA", 12));
                });
            } catch (Exception e) {
                handler.post(() -> {
                    appendConsole("Error: " + e.getMessage() + "\n\n");
                    runBtn.setText("Run");
                    runBtn.setBackground(pill("#8B5CF6", "#A78BFA", 12));
                });
            } finally {
                currentProcess = null;
            }
        }).start();
    }

    private void killRunningProcess() {
        if (currentProcess != null) {
            try { currentProcess.destroyForcibly(); } catch (Exception ignored) {}
            currentProcess = null;
        }
    }

    private void appendConsole(String chunk) {
        transcript.append(chunk);
        if (transcript.length() > 16000) {
            transcript.delete(0, transcript.length() - 12000);
        }
        if (consoleView != null) {
            consoleView.setText(transcript.toString());
        }
        if (consoleScroll != null) {
            consoleScroll.post(() -> consoleScroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    private Button makeHeaderBtn(String label) {
        Button b = new Button(activity);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(11.5f);
        b.setTextColor(Color.parseColor("#E2E8F0"));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(10), dp(5), dp(10), dp(5));
        b.setBackground(pill("#14141C", "#26FFFFFF", 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        lp.leftMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeChip(String label) {
        Button b = new Button(activity);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(11f);
        b.setTextColor(Color.parseColor("#C4B5FD"));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(10), dp(5), dp(10), dp(5));
        b.setBackground(pill("#12101F", "#338B5CF6", 99));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        lp.rightMargin = dp(6);
        b.setLayoutParams(lp);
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
