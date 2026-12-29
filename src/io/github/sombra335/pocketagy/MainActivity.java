package io.github.sombra335.pocketagy;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.PowerManager;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.Base64;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {

    private static final String ANTIGRAVITY_URL = "https://antigravity.google.com";
    private static final String PREFS_NAME = "pocket_agy_prefs";
    private static final String KEY_DEVICE_NAME = "device_name";
    private static final String KEY_STOP_ON_EXIT = "stop_on_exit";
    private static final String KEY_ADB_PORT = "adb_port";
    private static final String KEY_SEEN_TOUR = "seen_quickstart_v2";
    private static final String KEY_APP_LANG = "app_language";
    private static final String KEY_KEEP_SCREEN_ON = "keep_screen_on";
    private static final int REQ_FILE_CHOOSER = 2001;
    private static final int REQ_NOTIF_PERM = 2002;

    private static final String[][] LANGUAGES = new String[][] {
        { "auto", "Auto (System)" },
        { "en", "English" },
        { "es", "Español" },
        { "zh", "中文 (简体)" },
        { "hi", "हिन्दी" },
        { "ar", "العربية" },
        { "pt", "Português" },
        { "fr", "Français" },
        { "ru", "Русский" },
        { "ja", "日本語" },
        { "de", "Deutsch" },
        { "ko", "한국어" },
        { "in", "Bahasa Indonesia" },
        { "tr", "Türkçe" },
        { "vi", "Tiếng Việt" },
        { "it", "Italiano" },
        { "pl", "Polski" },
        { "uk", "Українська" },
        { "nl", "Nederlands" },
        { "th", "ไทย" },
        { "bn", "বাংলা" }
    };

    private long lastBackPressedMs = 0L;
    private long lastUsageFetchMs = 0L;
    private Switch settingsKeepScreenSwitch;
    private Button settingsLangBtn;

    private SharedPreferences prefs;
    private LinearLayout rootLayout;
    private LinearLayout workspaceView;
    private ScrollView onboardingView;
    private LinearLayout settingsView;
    private PocketWebView webView;
    private LinearLayout hubLoadingOverlay;
    private TextView hubLoadingTitle;
    private TextView hubLoadingSub;

    // Header & Adaptive Chrome (Antigravity matte-obsidian Top Bar + minimal Phone Bottom Bar)
    private ImageView brandMarkView;
    private TextView brandTitleText;
    private TextView devicePillBtn;
    private Button modeSwitchPillBtn;
    private TextView usagePillBtn;
    private Button pasteHeaderBtn;
    private Button filesHeaderBtn;
    private Button termHeaderBtn;
    private Button reloadHeaderBtn;
    private Button settingsHeaderBtn;
    private LinearLayout phoneBottomDock;
    private LinearLayout onboardingContainer;
    private LinearLayout settingsContent;
    private String lastUsageDetails = "Tap Refresh to fetch 5h and 7d quota from agy usage.";
    private final Runnable usagePollRunnable = new Runnable() {
        @Override
        public void run() {
            fetchUsageAsync(false);
            handler.postDelayed(this, 180_000L);
        }
    };

    // Native v2.0 helpers
    private SwarmPanelHelper swarmPanel;
    private TerminalSheetHelper terminalSheet;
    private QuickstartTourHelper quickstartTour;
    private AppUpdaterHelper appUpdater;
    private TextView settingsBatteryBadge;
    private Button settingsBatteryBtn;

    // Onboarding widgets
    private ProgressBar setupProgress;
    private TextView setupStatusText;
    private Button installEngineBtn;
    private Button cliLoginBtn;
    private TextView loginStatusText;
    private LinearLayout authCodeRow;
    private EditText authCodeInput;
    private Button submitAuthBtn;
    private Button finishSetupBtn;

    // Settings widgets
    private TextView settingsAgentStatus;
    private Button settingsAgentToggleBtn;
    private EditText settingsNameInput;
    private Switch settingsStopSwitch;
    private Button wsModeHubBtn, wsModeCloudBtn;
    private Switch settingsRemotePcSwitch;
    private TextView settingsAdbBadge;
    private TextView settingsNsdHint;
    private EditText settingsPairPort;
    private EditText settingsPairCode;
    private EditText settingsConnPort;
    private TextView settingsAdbOutput;

    // Overlay, Phone Control Guard & Auto-Accept Settings widgets
    private TextView settingsControlGuardBadge;
    private Button ctrlModeFullBtn, ctrlModeAskBtn, ctrlModeOffBtn;
    private Button settingsRevokeSessionBtn;
    private TextView settingsOverlayBadge;
    private Button settingsGrantOverlayBtn;
    private Button modeAutoBtn, modeAlwaysBtn, modeOffBtn;
    private Button colorPurpleBtn, colorCyanBtn, colorGreenBtn, colorAmberBtn, colorBlueBtn;
    private Button thickThinBtn, thickMedBtn, thickThickBtn;
    private Button spinAutoBtn, spinCwBtn, spinCcwBtn;
    private Switch settingsOverlayPillSwitch;
    private Switch settingsCaptureFlashSwitch;
    private TextView settingsStorageBadge;
    private Button settingsGrantStorageBtn;
    private boolean lastStorageGranted = false;
    private Button tabAgentBtn, tabOverlayBtn, tabAppsBtn, tabAdbBtn;
    private LinearLayout cardAgent, cardControlGuard, cardAdb, cardOverlay, cardApps, cardShared, cardPerms, cardMore;
    private LinearLayout manualPairingContainer;
    private int activeSettingsTab = 0;
    private Switch settingsRestrictAppsSwitch;
    private EditText settingsAppSearchInput;
    private TextView settingsAppCountBadge;
    private LinearLayout settingsAppListContainer;
    private java.util.List<AppEntry> installedAppsCache = new java.util.ArrayList<>();
    private final java.util.Set<String> allowedAppsSet = new java.util.HashSet<>();
    private Switch settingsAcceptEditsSwitch;
    private Switch settingsAutoArtifactsSwitch;
    private Switch settingsAllowOutsideSwitch;

    private static class AppEntry {
        final String label;
        final String packageName;
        AppEntry(String label, String packageName) {
            this.label = label;
            this.packageName = packageName;
        }
    }

    private AdbDiscoveryHelper adbDiscovery;
    private Process loginProcess;
    private BufferedWriter loginStdin;
    private ValueCallback<Uri[]> fileCallback;
    private String loadedHubUrl = null;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final BroadcastReceiver statusReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            boolean isRunning = intent.getBooleanExtra(DaemonService.EXTRA_RUNNING, false);
            updateDaemonUi(isRunning);
        }
    };

    private final BroadcastReceiver hubReadyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String url = intent.getStringExtra(DaemonService.EXTRA_HUB_URL);
            if (url != null && !url.isEmpty() && isLocalHubMode()) {
                loadHubUrlIfNeeded(url);
            }
        }
    };

    private final BroadcastReceiver pairingReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            boolean ok = intent.getBooleanExtra(PairingNotificationHelper.EXTRA_SUCCESS, false);
            String msg = intent.getStringExtra(PairingNotificationHelper.EXTRA_MESSAGE);
            if (settingsAdbOutput != null) {
                settingsAdbOutput.setVisibility(View.VISIBLE);
                settingsAdbOutput.setTextColor(Color.parseColor(ok ? "#10B981" : "#F87171"));
                settingsAdbOutput.setText(msg != null ? msg : (ok ? "Paired!" : "Pairing failed"));
            }
            if (settingsView != null && settingsView.getVisibility() == View.VISIBLE) {
                checkAdbStatusAsync();
            }
        }
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        SharedPreferences p = newBase.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String lang = p.getString(KEY_APP_LANG, "auto");
        if (lang != null && !"auto".equals(lang) && !lang.isEmpty()) {
            java.util.Locale loc = new java.util.Locale(lang);
            java.util.Locale.setDefault(loc);
            Configuration cfg = new Configuration(newBase.getResources().getConfiguration());
            cfg.setLocale(loc);
            cfg.setLayoutDirection(loc);
            super.attachBaseContext(newBase.createConfigurationContext(cfg));
            return;
        }
        super.attachBaseContext(newBase);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        applyKeepScreenOnPref();

        if (!prefs.contains(KEY_DEVICE_NAME)) {
            prefs.edit().putString(KEY_DEVICE_NAME, EngineManager.getDefaultDeviceName(this)).apply();
        }
        if (!prefs.contains(DaemonService.KEY_WORKSPACE_MODE)) {
            prefs.edit().putString(DaemonService.KEY_WORKSPACE_MODE, "hub").apply();
        }
        if (!prefs.contains(DaemonService.KEY_OVERLAY_COLOR)) {
            prefs.edit().putString(DaemonService.KEY_OVERLAY_COLOR, "#8B5CF6").apply();
        }

        swarmPanel = new SwarmPanelHelper(this, this::injectPromptIntoWebView);
        terminalSheet = new TerminalSheetHelper(this);
        quickstartTour = new QuickstartTourHelper(this);
        appUpdater = new AppUpdaterHelper(this);

        requestNotificationPermissionIfNeeded();

        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(Color.parseColor("#0B0B0D"));
        rootLayout.setFitsSystemWindows(true);

        buildWorkspaceView();
        buildOnboardingView();
        buildSettingsView();

        rootLayout.addView(workspaceView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rootLayout.addView(onboardingView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rootLayout.addView(settingsView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(rootLayout);
        applyResponsiveLayout();

        IntentFilter filter = new IntentFilter(DaemonService.ACTION_STATUS);
        IntentFilter hubFilter = new IntentFilter(DaemonService.ACTION_HUB_READY);
        IntentFilter pairFilter = new IntentFilter(PairingNotificationHelper.ACTION_PAIRING_RESULT);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(statusReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            registerReceiver(hubReadyReceiver, hubFilter, Context.RECEIVER_NOT_EXPORTED);
            registerReceiver(pairingReceiver, pairFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(statusReceiver, filter);
            registerReceiver(hubReadyReceiver, hubFilter);
            registerReceiver(pairingReceiver, pairFilter);
        }

        refreshMode();
        handleLaunchIntent(getIntent());
        handler.postDelayed(() -> appUpdater.checkSilentlyIfDue(), 4500);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent);
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent == null) return;
        String panel = intent.getStringExtra("open_panel");
        if (panel == null || panel.isEmpty()) return;
        handler.postDelayed(() -> {
            if ("settings".equalsIgnoreCase(panel)) {
                openSettingsView();
                int tab = intent.getIntExtra("settings_tab", 0);
                selectSettingsTab(Math.max(0, Math.min(3, tab)));
            } else if ("swarms".equalsIgnoreCase(panel)) {
                swarmPanel.show();
            } else if ("terminal".equalsIgnoreCase(panel)) {
                terminalSheet.show();
            } else if ("quickstart".equalsIgnoreCase(panel)) {
                quickstartTour.show(() -> prefs.edit().putBoolean(KEY_SEEN_TOUR, true).apply());
            } else if ("commands".equalsIgnoreCase(panel)) {
                showQuickCommandsDialog();
            } else if ("demo".equalsIgnoreCase(panel)) {
                sendOverlayAction(DaemonService.ACTION_DEMO_SHOWCASE);
            }
        }, 350);
    }

    private boolean isLocalHubMode() {
        return "hub".equals(prefs.getString(DaemonService.KEY_WORKSPACE_MODE, "hub"));
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERM);
            }
        }
    }

    private void refreshMode() {
        boolean ready = EngineManager.isEngineInstalled(this) && EngineManager.isLoggedIn(this);
        settingsView.setVisibility(View.GONE);
        stopAdbDiscovery();
        updateWorkspaceModeChip();
        if (ready) {
            onboardingView.setVisibility(View.GONE);
            workspaceView.setVisibility(View.VISIBLE);
            updateDaemonUi(DaemonService.isRunning());
            startDaemonService();
            loadActiveWorkspaceTarget();
            handler.removeCallbacks(usagePollRunnable);
            handler.postDelayed(usagePollRunnable, 1500);
            if (!prefs.getBoolean(KEY_SEEN_TOUR, false)) {
                prefs.edit().putBoolean(KEY_SEEN_TOUR, true).apply();
                handler.postDelayed(() -> quickstartTour.show(null), 500);
            }
        } else {
            workspaceView.setVisibility(View.GONE);
            onboardingView.setVisibility(View.VISIBLE);
            refreshOnboardingState();
        }
    }

    private void loadActiveWorkspaceTarget() {
        if (isLocalHubMode()) {
            String hubUrl = DaemonService.getCurrentHubUrl();
            if (hubUrl != null && !hubUrl.isEmpty()) {
                loadHubUrlIfNeeded(hubUrl);
            } else {
                showHubLoadingOverlay("Starting Local Desktop Hub…", "Booting native ARM64 Hub on 127.0.0.1:" + DaemonService.HUB_PORT);
            }
        } else {
            hideHubLoadingOverlay();
            String cur = webView.getUrl();
            if (cur == null || cur.startsWith("http://127.0.0.1") || cur.startsWith("http://localhost")) {
                webView.loadUrl(ANTIGRAVITY_URL);
            }
        }
    }

    private void loadHubUrlIfNeeded(String url) {
        if (url == null || url.isEmpty()) return;
        hideHubLoadingOverlay();
        if (!url.equals(loadedHubUrl) || webView.getUrl() == null || !webView.getUrl().startsWith("http://127.0.0.1")) {
            loadedHubUrl = url;
            webView.loadUrl(url);
        }
    }

    private void showHubLoadingOverlay(String title, String sub) {
        if (hubLoadingOverlay != null) {
            hubLoadingTitle.setText(title);
            hubLoadingSub.setText(sub);
            hubLoadingOverlay.setVisibility(View.VISIBLE);
        }
    }

    private void hideHubLoadingOverlay() {
        if (hubLoadingOverlay != null) {
            hubLoadingOverlay.setVisibility(View.GONE);
        }
    }

    private void toggleWorkspaceMode() {
        String next = isLocalHubMode() ? "cloud" : "hub";
        prefs.edit().putString(DaemonService.KEY_WORKSPACE_MODE, next).apply();
        updateWorkspaceModeChip();
        loadedHubUrl = null;
        if ("hub".equals(next)) {
            if (DaemonService.getCurrentHubUrl() == null) {
                stopDaemonService();
                handler.postDelayed(this::startDaemonService, 450);
            }
            Toast.makeText(this, "Switched to Local Desktop Hub", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Switched to Cloud Workspace", Toast.LENGTH_SHORT).show();
        }
        loadActiveWorkspaceTarget();
    }

    private void updateWorkspaceModeChip() {
        if (modeSwitchPillBtn == null) return;
        boolean hub = isLocalHubMode();
        boolean compact = getResources().getConfiguration().screenWidthDp < 540;
        modeSwitchPillBtn.setText(hub ? (compact ? "⚡" : "⚡ Hub") : (compact ? "☁" : "☁ Cloud"));
        modeSwitchPillBtn.setTextColor(Color.parseColor(hub ? "#C4B5FD" : "#93C5FD"));
        modeSwitchPillBtn.setBackground(pillDrawable(hub ? "#1E1A2D" : "#151E2E", hub ? "#3B315E" : "#253A5E", 10));
    }

    private void buildWorkspaceView() {
        workspaceView = new LinearLayout(this);
        workspaceView.setOrientation(LinearLayout.VERTICAL);

        // Clean Antigravity matte-obsidian Top Bar (generous padding so DeX titlebar & Phone cutouts never clip)
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Color.parseColor("#111114"));
        bar.setMinimumHeight(dp(48));
        bar.setPadding(dp(12), dp(8), dp(12), dp(8));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        brandMarkView = new ImageView(this);
        brandMarkView.setImageResource(R.drawable.ic_brand_mark);
        brandMarkView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(dp(16), dp(16));
        markLp.rightMargin = dp(7);
        bar.addView(brandMarkView, markLp);

        brandTitleText = new TextView(this);
        brandTitleText.setText("Pocket AGY");
        brandTitleText.setTextColor(Color.parseColor("#ECECEF"));
        brandTitleText.setTextSize(14.5f);
        brandTitleText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        brandTitleText.setLetterSpacing(-0.01f);
        brandTitleText.setSingleLine(true);
        bar.addView(brandTitleText);

        devicePillBtn = new TextView(this);
        devicePillBtn.setTextSize(11.5f);
        devicePillBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        devicePillBtn.setSingleLine(true);
        devicePillBtn.setEllipsize(TextUtils.TruncateAt.END);
        devicePillBtn.setGravity(Gravity.CENTER_VERTICAL);
        devicePillBtn.setMinHeight(dp(28));
        devicePillBtn.setBackground(pillDrawable("#1A1A1F", "#2A2A31", 14));
        devicePillBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        setDevicePillState("#FBBF24", getDeviceName());
        devicePillBtn.setOnClickListener(v -> {
            if (DaemonService.isRunning()) stopDaemonService();
            else startDaemonService();
        });
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        pillLp.leftMargin = dp(8);
        bar.addView(devicePillBtn, pillLp);

        modeSwitchPillBtn = makeHeaderBtn("⚡ Hub");
        modeSwitchPillBtn.setOnClickListener(v -> toggleWorkspaceMode());
        bar.addView(modeSwitchPillBtn);

        // Minimalist 5h / 7d Quota Pill (tap for full breakdown + refresh)
        usagePillBtn = new TextView(this);
        usagePillBtn.setText("5h -- · 7d --");
        usagePillBtn.setTextColor(Color.parseColor("#9CA3AF"));
        usagePillBtn.setTextSize(11f);
        usagePillBtn.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        usagePillBtn.setSingleLine(true);
        usagePillBtn.setGravity(Gravity.CENTER_VERTICAL);
        usagePillBtn.setBackground(pillDrawable("#1A1A1F", "#2A2A31", 14));
        usagePillBtn.setPadding(dp(9), dp(4), dp(9), dp(4));
        usagePillBtn.setOnClickListener(v -> showUsageDialog());
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        uLp.leftMargin = dp(6);
        bar.addView(usagePillBtn, uLp);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        // Smart Clipboard Paste button (tap: auto image/latest-screenshot/text; long-press: force latest screenshot)
        pasteHeaderBtn = makeHeaderBtn("📋");
        pasteHeaderBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            pasteLatestFromClipboard(false);
        });
        pasteHeaderBtn.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            pasteLatestFromClipboard(true);
            return true;
        });
        bar.addView(pasteHeaderBtn);

        // Shared Files button on top bar
        filesHeaderBtn = makeHeaderBtn("📁");
        filesHeaderBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            openSharedFolder();
        });
        bar.addView(filesHeaderBtn);

        // DeX compact top actions (on Phone these live in the minimal 3-button bottom bar)
        termHeaderBtn = makeHeaderBtn(">_");
        termHeaderBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            terminalSheet.show();
        });
        bar.addView(termHeaderBtn);

        reloadHeaderBtn = makeGhostIconBtn("↻");
        reloadHeaderBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (isLocalHubMode() && DaemonService.getCurrentHubUrl() == null) {
                startDaemonService();
                loadActiveWorkspaceTarget();
            } else {
                webView.reload();
            }
        });
        reloadHeaderBtn.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            hardReloadWorkspace();
            return true;
        });
        bar.addView(reloadHeaderBtn);

        settingsHeaderBtn = makeGhostIconBtn("⚙");
        settingsHeaderBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            openSettingsView();
        });
        bar.addView(settingsHeaderBtn);

        workspaceView.addView(bar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View divider = new View(this);
        divider.setBackgroundColor(Color.parseColor("#232328"));
        workspaceView.addView(divider, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        // Full-width Rich-Content WebView Workspace (supports Android keyboard image paste + Ctrl+V)
        FrameLayout webContainer = new FrameLayout(this);
        webView = new PocketWebView(this);
        webView.setOnCommitImageListener((uri, mime, info) ->
            pasteImageUriToWebView(uri, mime, "keyboard", () -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 && info != null) {
                    try { info.releasePermission(); } catch (Exception ignored) {}
                }
            })
        );
        configureWebView(webView);
        webContainer.addView(webView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Clean native dark loading state while Local Hub boots
        hubLoadingOverlay = new LinearLayout(this);
        hubLoadingOverlay.setOrientation(LinearLayout.VERTICAL);
        hubLoadingOverlay.setGravity(Gravity.CENTER);
        hubLoadingOverlay.setBackgroundColor(Color.parseColor("#0B0B0D"));
        hubLoadingOverlay.setPadding(dp(28), dp(28), dp(28), dp(28));
        hubLoadingOverlay.setVisibility(View.GONE);

        ProgressBar spinner = new ProgressBar(this);
        hubLoadingOverlay.addView(spinner);

        hubLoadingTitle = new TextView(this);
        hubLoadingTitle.setText(getString(R.string.hub_loading_title));
        hubLoadingTitle.setTextColor(Color.parseColor("#ECECEF"));
        hubLoadingTitle.setTextSize(17f);
        hubLoadingTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        hubLoadingTitle.setGravity(Gravity.CENTER);
        hubLoadingTitle.setPadding(0, dp(14), 0, dp(6));
        hubLoadingOverlay.addView(hubLoadingTitle);

        hubLoadingSub = new TextView(this);
        hubLoadingSub.setText(getString(R.string.hub_loading_sub, DaemonService.HUB_PORT));
        hubLoadingSub.setTextColor(Color.parseColor("#9CA3AF"));
        hubLoadingSub.setTextSize(12.5f);
        hubLoadingSub.setGravity(Gravity.CENTER);
        hubLoadingOverlay.addView(hubLoadingSub);

        Button fallbackCloudBtn = makeSecondaryBtn(getString(R.string.btn_fallback_cloud));
        fallbackCloudBtn.setOnClickListener(v -> toggleWorkspaceMode());
        LinearLayout.LayoutParams fcLp = new LinearLayout.LayoutParams(dp(250), dp(42));
        fcLp.topMargin = dp(18);
        hubLoadingOverlay.addView(fallbackCloudBtn, fcLp);

        webContainer.addView(hubLoadingOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Drag-and-drop support for Samsung DeX multi-window workflows
        webContainer.setOnDragListener((v, event) -> {
            if (event.getAction() == DragEvent.ACTION_DROP) {
                ClipData cd = event.getClipData();
                if (cd != null && cd.getItemCount() > 0) {
                    CharSequence text = cd.getItemAt(0).coerceToText(this);
                    if (text != null && text.length() > 0) {
                        injectPromptIntoWebView(text.toString());
                    }
                }
                return true;
            }
            return true;
        });

        workspaceView.addView(webContainer, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Phone Thumb-Zone Bottom Dock (shown only on compact phone screens < 540dp)
        phoneBottomDock = buildPhoneBottomDock();
        workspaceView.addView(phoneBottomDock, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private LinearLayout buildPhoneBottomDock() {
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setBackgroundColor(Color.parseColor("#111114"));
        dock.setPadding(dp(8), dp(6), dp(8), dp(8));
        dock.setGravity(Gravity.CENTER_VERTICAL);

        dock.addView(makeDockBtn(getString(R.string.dock_terminal), v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            terminalSheet.show();
        }), chipLp(true));
        dock.addView(makeDockBtn(getString(R.string.dock_commands), v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            showQuickCommandsDialog();
        }), chipLp(true));
        Button dockReload = makeDockBtn(getString(R.string.dock_reload), v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (webView != null) webView.reload();
        });
        dockReload.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            hardReloadWorkspace();
            return true;
        });
        dock.addView(dockReload, chipLp(false));
        return dock;
    }

    private void hardReloadWorkspace() {
        if (webView != null) {
            webView.clearCache(true);
            webView.reload();
            Toast.makeText(this, getString(R.string.toast_hard_reload), Toast.LENGTH_SHORT).show();
        }
    }

    private void applyKeepScreenOnPref() {
        if (prefs != null && prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private String getLanguageDisplayName(String code) {
        for (String[] pair : LANGUAGES) {
            if (pair[0].equals(code)) return pair[1];
        }
        return LANGUAGES[0][1];
    }

    private void showLanguagePickerDialog() {
        String[] labels = new String[LANGUAGES.length];
        String current = prefs.getString(KEY_APP_LANG, "auto");
        int checked = 0;
        for (int i = 0; i < LANGUAGES.length; i++) {
            labels[i] = LANGUAGES[i][1];
            if (LANGUAGES[i][0].equals(current)) checked = i;
        }
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.label_language))
            .setSingleChoiceItems(labels, checked, (d, which) -> {
                String chosen = LANGUAGES[which][0];
                prefs.edit().putString(KEY_APP_LANG, chosen).apply();
                d.dismiss();
                recreate();
            })
            .setNegativeButton(getString(R.string.btn_back), null)
            .show();
    }

    private void fetchUsageAsync(final boolean showToast) {
        if (!EngineManager.isEngineInstalled(this) || !EngineManager.isLoggedIn(this)) return;
        lastUsageFetchMs = System.currentTimeMillis();
        new Thread(() -> {
            try {
                String raw = EngineManager.runNativeAndCapture(this, "agy usage --json 2>/dev/null || true");
                int brace = raw.indexOf('{');
                if (brace < 0) return;
                JSONObject root = new JSONObject(raw.substring(brace));
                JSONObject data = root.optJSONObject("command") != null
                    ? root.getJSONObject("command").optJSONObject("data") : null;
                if (data == null) return;
                JSONArray groups = data.optJSONArray("groups");
                if (groups == null || groups.length() == 0) return;

                int pct5h = -1;
                int pct7d = -1;
                StringBuilder details = new StringBuilder();
                for (int i = 0; i < groups.length(); i++) {
                    JSONObject g = groups.getJSONObject(i);
                    String gName = g.optString("name", "Models");
                    details.append(gName).append("\n");
                    JSONArray buckets = g.optJSONArray("buckets");
                    if (buckets != null) {
                        for (int j = 0; j < buckets.length(); j++) {
                            JSONObject b = buckets.getJSONObject(j);
                            String win = b.optString("window", "");
                            int pct = (int) Math.round(b.optDouble("remaining_fraction", 0.0) * 100.0);
                            String desc = b.optString("description", "");
                            if (i == 0 && "5h".equalsIgnoreCase(win)) pct5h = pct;
                            if (i == 0 && ("weekly".equalsIgnoreCase(win) || "7d".equalsIgnoreCase(win))) pct7d = pct;
                            details.append("  • ").append(b.optString("name", win)).append(": ").append(pct).append("%");
                            if (!desc.isEmpty()) details.append("\n    ").append(desc);
                            details.append("\n");
                        }
                    }
                    details.append("\n");
                }
                final int f5 = pct5h;
                final int f7 = pct7d;
                lastUsageDetails = details.toString().trim();
                handler.post(() -> {
                    if (usagePillBtn != null && f5 >= 0 && f7 >= 0) {
                        usagePillBtn.setText("5h " + f5 + "% · 7d " + f7 + "%");
                        int minPct = Math.min(f5, f7);
                        String fg = minPct < 20 ? "#F87171" : (minPct < 50 ? "#FBBF24" : "#34D399");
                        usagePillBtn.setTextColor(Color.parseColor(fg));
                    }
                    if (showToast) {
                        Toast.makeText(this, "Usage refreshed", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception ignored) {}
        }).start();
    }

    private void showUsageDialog() {
        new AlertDialog.Builder(this)
            .setTitle("Usage Quota (5h & 7d)")
            .setMessage(lastUsageDetails)
            .setPositiveButton("Refresh", (d, w) -> fetchUsageAsync(true))
            .setNegativeButton("Close", null)
            .show();
    }

    /**
     * Smart Android Clipboard + Latest Screenshot Paste (works with Ctrl+V, top Paste button, and long-press).
     *
     * Priority:
     * 1. If forceScreenshot is true -> immediately paste newest screenshot from DCIM/Pictures/MediaStore.
     * 2. If ClipboardManager primary clip contains an image/* URI -> paste that image.
     * 3. Compare newest screenshot timestamp (within last 2 min) against ClipboardManager clip timestamp:
     *    on Samsung One UI, hardware screenshots save to DCIM/Screenshots without replacing plain text
     *    in ClipboardManager, so if a screenshot is NEWER than the last copied text, paste the screenshot!
     * 4. Otherwise paste clipboard text cleanly.
     */
    private boolean trySmartCtrlVPaste() {
        if (workspaceView == null || workspaceView.getVisibility() != View.VISIBLE) return false;
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = (cm != null && cm.hasPrimaryClip()) ? cm.getPrimaryClip() : null;
            if (clip != null && clip.getItemCount() > 0) {
                Uri uri = clip.getItemAt(0).getUri();
                if (uri != null) {
                    String mime = getContentResolver().getType(uri);
                    if (mime != null && mime.startsWith("image/")) {
                        pasteImageUriToWebView(uri, mime, "clipboard", null);
                        return true;
                    }
                }
            }
            long clipTs = getClipTimestampMs(clip);
            RecentImage recentShot = findLatestScreenshot();
            long now = System.currentTimeMillis();
            if (recentShot != null && (now - recentShot.modifiedMs) <= 120_000L && recentShot.modifiedMs > clipTs) {
                pasteRecentImageToWebView(recentShot);
                return true;
            }
        } catch (Exception ignored) {}
        // Plain text -> let WebView handle native Ctrl+V smoothly (zero cursor flicker!)
        return false;
    }

    private void pasteLatestFromClipboard(boolean forceScreenshot) {
        try {
            if (forceScreenshot) {
                RecentImage shot = findLatestScreenshot();
                if (shot != null) {
                    pasteRecentImageToWebView(shot);
                } else {
                    Toast.makeText(this, "No recent screenshot found (grant Storage access in Settings)", Toast.LENGTH_SHORT).show();
                }
                return;
            }
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = (cm != null && cm.hasPrimaryClip()) ? cm.getPrimaryClip() : null;
            if (clip != null && clip.getItemCount() > 0) {
                Uri uri = clip.getItemAt(0).getUri();
                if (uri != null) {
                    String mime = getContentResolver().getType(uri);
                    if (mime != null && mime.startsWith("image/")) {
                        pasteImageUriToWebView(uri, mime, "clipboard", null);
                        return;
                    }
                }
            }
            long clipTs = getClipTimestampMs(clip);
            RecentImage recentShot = findLatestScreenshot();
            long now = System.currentTimeMillis();
            if (recentShot != null && (now - recentShot.modifiedMs) <= 120_000L && recentShot.modifiedMs > clipTs) {
                pasteRecentImageToWebView(recentShot);
                return;
            }
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence txt = clip.getItemAt(0).coerceToText(this);
                if (txt != null && txt.length() > 0) {
                    injectPromptIntoWebView(txt.toString());
                    return;
                }
            }
            if (recentShot != null) {
                pasteRecentImageToWebView(recentShot);
                return;
            }
            Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Paste failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private long getClipTimestampMs(ClipData clip) {
        if (clip == null || clip.getDescription() == null) return 0L;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return clip.getDescription().getTimestamp();
        }
        return 0L;
    }

    private static class RecentImage {
        final File file;
        final Uri uri;
        final String name;
        final String mime;
        final long modifiedMs;
        RecentImage(File file, Uri uri, String name, String mime, long modifiedMs) {
            this.file = file;
            this.uri = uri;
            this.name = name;
            this.mime = mime;
            this.modifiedMs = modifiedMs;
        }
    }

    private RecentImage findLatestScreenshot() {
        RecentImage best = null;
        // 1. Direct filesystem scan of Samsung/Android screenshot folders (fast & works with All Files Access)
        File ext = Environment.getExternalStorageDirectory();
        File[] dirs = new File[] {
            new File(ext, "DCIM/Screenshots"),
            new File(ext, "Pictures/Screenshots")
        };
        for (File dir : dirs) {
            if (!dir.exists() || !dir.isDirectory()) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (!f.isFile() || f.length() < 100) continue;
                String lower = f.getName().toLowerCase(java.util.Locale.US);
                if (!(lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp"))) continue;
                long mod = f.lastModified();
                if (best == null || mod > best.modifiedMs) {
                    String mime = lower.endsWith(".jpg") || lower.endsWith(".jpeg") ? "image/jpeg"
                        : (lower.endsWith(".webp") ? "image/webp" : "image/png");
                    best = new RecentImage(f, null, f.getName(), mime, mod);
                }
            }
        }
        // 2. MediaStore fallback (works even without MANAGE_EXTERNAL_STORAGE when READ_MEDIA_IMAGES is granted)
        try {
            String[] proj = new String[] {
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.MIME_TYPE,
                MediaStore.Images.Media.DATE_ADDED
            };
            String sel = MediaStore.Images.Media.DISPLAY_NAME + " LIKE ? OR " + MediaStore.Images.Media.BUCKET_DISPLAY_NAME + " LIKE ?";
            String[] args = new String[] { "%Screenshot%", "%Screenshot%" };
            try (Cursor c = getContentResolver().query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    proj, sel, args,
                    MediaStore.Images.Media.DATE_ADDED + " DESC")) {
                if (c != null && c.moveToFirst()) {
                    long id = c.getLong(0);
                    String name = c.getString(1);
                    String mime = c.getString(2);
                    long addedMs = c.getLong(3) * 1000L;
                    if (best == null || addedMs > best.modifiedMs) {
                        Uri u = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, String.valueOf(id));
                        best = new RecentImage(null, u, name != null ? name : "screenshot.png", mime != null ? mime : "image/png", addedMs);
                    }
                }
            }
        } catch (Exception ignored) {}
        return best;
    }

    private void pasteRecentImageToWebView(final RecentImage img) {
        if (img.file != null) {
            Toast.makeText(this, "Pasting latest screenshot…", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                try {
                    byte[] bytes = readAllBytes(new FileInputStream(img.file), 14 * 1024 * 1024);
                    injectImageBytesToWebView(bytes, img.mime, img.name);
                } catch (Exception e) {
                    handler.post(() -> Toast.makeText(this, "Screenshot paste error: " + e.getMessage(), Toast.LENGTH_LONG).show());
                }
            }).start();
        } else if (img.uri != null) {
            pasteImageUriToWebView(img.uri, img.mime, "screenshot", null);
        }
    }

    private void pasteImageUriToWebView(final Uri uri, final String mime, final String sourceLabel, final Runnable onDone) {
        Toast.makeText(this, "Pasting image from " + sourceLabel + "…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                byte[] bytes;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new RuntimeException("Cannot open image stream");
                    bytes = readAllBytes(in, 14 * 1024 * 1024);
                }
                String safeMime = (mime != null && mime.startsWith("image/")) ? mime : "image/png";
                String ext = safeMime.contains("jpeg") || safeMime.contains("jpg") ? "jpg"
                    : (safeMime.contains("webp") ? "webp" : (safeMime.contains("gif") ? "gif" : "png"));
                String fileName = "paste_" + (System.currentTimeMillis() / 1000) + "." + ext;
                injectImageBytesToWebView(bytes, safeMime, fileName);
            } catch (Exception e) {
                handler.post(() -> Toast.makeText(this, "Image paste error: " + e.getMessage(), Toast.LENGTH_LONG).show());
            } finally {
                if (onDone != null) handler.post(onDone);
            }
        }).start();
    }

    private static byte[] readAllBytes(InputStream in, int maxBytes) throws Exception {
        try (InputStream src = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = src.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > maxBytes) throw new RuntimeException("Image > " + (maxBytes / 1048576) + " MB");
            }
            return out.toByteArray();
        }
    }

    private void injectImageBytesToWebView(byte[] bytes, String mime, String fileName) {
        EngineManager.ensureSharedStorageDir();
        File savedFile = new File(EngineManager.getSharedStorageDir(), fileName);
        try (FileOutputStream fos = new FileOutputStream(savedFile)) {
            fos.write(bytes);
        } catch (Exception ignored) {}

        final String b64 = Base64.encodeToString(bytes, Base64.NO_WRAP);
        final String js =
            "(function(b64, mime, fname){" +
            "  try {" +
            "    var bin = atob(b64);" +
            "    var arr = new Uint8Array(bin.length);" +
            "    for(var i=0;i<bin.length;i++) arr[i]=bin.charCodeAt(i);" +
            "    var file = new File([arr], fname, {type: mime});" +
            "    var dt = new DataTransfer();" +
            "    dt.items.add(file);" +
            "    var target = document.activeElement;" +
            "    if(!target || target===document.body){" +
            "      target = document.querySelector('textarea, [contenteditable=\"true\"], input[type=\"text\"]') || document.body;" +
            "    }" +
            "    target.focus && target.focus();" +
            "    var ev = new ClipboardEvent('paste', {bubbles:true, cancelable:true, clipboardData:dt});" +
            "    target.dispatchEvent(ev);" +
            "    if(!ev.defaultPrevented){" +
            "      var fileInputs = document.querySelectorAll('input[type=\"file\"]');" +
            "      for(var k=0;k<fileInputs.length;k++){" +
            "        try { fileInputs[k].files = dt.files; fileInputs[k].dispatchEvent(new Event('change', {bubbles:true})); break; } catch(_){}" +
            "      }" +
            "      var dropEv = new DragEvent('drop', {bubbles:true, cancelable:true, dataTransfer:dt});" +
            "      target.dispatchEvent(dropEv);" +
            "    }" +
            "    return 'ok';" +
            "  } catch(e){ return 'err:' + e.message; }" +
            "})(" + JSONObject.quote(b64) + "," + JSONObject.quote(mime) + "," + JSONObject.quote(fileName) + ");";

        handler.post(() -> {
            if (webView != null) {
                webView.evaluateJavascript(js, res ->
                    Toast.makeText(this, "Pasted " + fileName, Toast.LENGTH_SHORT).show());
            }
        });
    }

    private Button makeDockBtn(String label, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(11.5f);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(Color.parseColor("#ECECEF"));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setSingleLine(true);
        b.setBackground(pillDrawable("#1A1A1F", "#2C2C34", 10));
        b.setOnClickListener(listener);
        return b;
    }

    private void showQuickCommandsDialog() {
        final String[] labels = new String[] {
            "/teamwork — Launch parallel multi-agent swarm",
            "/goal — Autonomous end-to-end execution",
            "/plan — Step-by-step architecture plan",
            "/boost — Deep thinking + rigorous verification",
            "/grill-me — Interactive design interview",
            "/compact — Summarize & free context window",
            "/schedule — Recurring job or timer",
            "📱 Phone Control — Inspect UI & automate screen",
            "🖥 DeX Workspace — Control Samsung DeX display",
            "🎬 Demo Showcase — 6s animated overlay preview"
        };
        final String[] payloads = new String[] {
            "/teamwork ",
            "/goal ",
            "/plan ",
            "/boost ",
            "/grill-me ",
            "/compact",
            "/schedule ",
            "Use android-phone-control (pocket-tap-text / pocket-type) to ",
            "Use android-dex-workspace to inspect my DeX display and ",
            "__DEMO__"
        };
        new AlertDialog.Builder(this)
            .setTitle("Quick Slash Commands & Actions")
            .setItems(labels, (d, which) -> {
                if ("__DEMO__".equals(payloads[which])) {
                    triggerDemoShowcase();
                } else {
                    injectPromptIntoWebView(payloads[which]);
                }
            })
            .setNegativeButton("Close", null)
            .show();
    }

    private void triggerDemoShowcase() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Grant overlay permission to run Demo Showcase.", Toast.LENGTH_SHORT).show();
            openOverlayPermissionSettings();
            return;
        }
        sendOverlayAction(DaemonService.ACTION_DEMO_SHOWCASE);
        Toast.makeText(this, "Playing 6s Demo Showcase overlay…", Toast.LENGTH_SHORT).show();
    }

    private void injectPromptIntoWebView(String promptText) {
        if (promptText == null || promptText.isEmpty()) return;
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Pocket AGY Command", promptText));
            }
        } catch (Exception ignored) {}

        if (webView == null || workspaceView.getVisibility() != View.VISIBLE) {
            Toast.makeText(this, "Copied command to clipboard: " + promptText, Toast.LENGTH_SHORT).show();
            return;
        }
        String quoted = JSONObject.quote(promptText);
        String js =
            "(function(txt){" +
            "  var el = document.activeElement;" +
            "  if(!el || (el.tagName!=='TEXTAREA' && el.tagName!=='INPUT' && !el.isContentEditable)){" +
            "    el = document.querySelector('textarea, [contenteditable=\"true\"], input[type=\"text\"]');" +
            "  }" +
            "  if(!el) return 'copied';" +
            "  el.focus();" +
            "  if(el.isContentEditable){" +
            "    document.execCommand('insertText', false, txt);" +
            "  } else {" +
            "    var setter = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value');" +
            "    if(setter && setter.set){ setter.set.call(el, txt); } else { el.value = txt; }" +
            "    el.dispatchEvent(new Event('input', {bubbles:true}));" +
            "  }" +
            "  return 'injected';" +
            "})(" + quoted + ");";
        webView.evaluateJavascript(js, res -> {
            if (res != null && res.contains("injected")) {
                Toast.makeText(this, "Inserted into workspace composer", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Copied to clipboard — tap prompt & paste", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void buildOnboardingView() {
        onboardingView = new ScrollView(this);
        onboardingView.setFillViewport(true);
        onboardingView.setBackgroundColor(Color.parseColor("#0B0B0D"));

        onboardingContainer = new LinearLayout(this);
        onboardingContainer.setOrientation(LinearLayout.VERTICAL);
        onboardingContainer.setPadding(dp(16), dp(24), dp(16), dp(28));
        onboardingContainer.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout container = onboardingContainer;

        TextView badge = new TextView(this);
        badge.setText(getString(R.string.welcome_badge));
        badge.setTextColor(Color.parseColor("#D4D4D8"));
        badge.setTextSize(11f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        badge.setBackground(pillDrawable("#1A1A1F", "#2C2C34", 99));
        badge.setPadding(dp(12), dp(4), dp(12), dp(4));
        container.addView(badge);

        TextView title = new TextView(this);
        title.setText(getString(R.string.welcome_title));
        title.setTextColor(Color.parseColor("#ECECEF"));
        title.setTextSize(24f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(10), 0, 0);
        container.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText(getString(R.string.welcome_subtitle, getDeviceName()));
        subtitle.setTextColor(Color.parseColor("#9CA3AF"));
        subtitle.setTextSize(13.5f);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, dp(6), 0, dp(16));
        container.addView(subtitle);

        // Quickstart / Tools row on Onboarding
        LinearLayout quickRow = makeChipRow();
        Button tourBtn = makeChipBtn(getString(R.string.btn_quickstart_tour), v -> quickstartTour.show(null));
        Button previewSettingsBtn = makeChipBtn(getString(R.string.btn_settings_overlay), v -> openSettingsView());
        quickRow.addView(tourBtn, chipLp(true));
        quickRow.addView(previewSettingsBtn, chipLp(false));
        LinearLayout.LayoutParams qrLp = (LinearLayout.LayoutParams) quickRow.getLayoutParams();
        qrLp.bottomMargin = dp(14);
        container.addView(quickRow);

        // Card 1: Engine Installation
        LinearLayout card1 = makeCard();
        card1.addView(makeCardTitle(getString(R.string.card_engine_title)));
        card1.addView(makeCardDesc(getString(R.string.card_engine_desc)));

        setupProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        setupProgress.setMax(100);
        setupProgress.setProgress(0);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        pLp.topMargin = dp(12);
        card1.addView(setupProgress, pLp);

        setupStatusText = new TextView(this);
        setupStatusText.setText(getString(R.string.engine_ready_status));
        setupStatusText.setTextColor(Color.parseColor("#A78BFA"));
        setupStatusText.setTextSize(12f);
        setupStatusText.setPadding(0, dp(6), 0, dp(10));
        card1.addView(setupStatusText);

        installEngineBtn = makePrimaryBtn(getString(R.string.btn_install_engine));
        installEngineBtn.setOnClickListener(v -> runEngineInstall());
        card1.addView(installEngineBtn);
        container.addView(card1);

        // Card 2: Google Account Sign-In
        LinearLayout card2 = makeCard();
        card2.addView(makeCardTitle(getString(R.string.card_signin_title)));
        card2.addView(makeCardDesc(getString(R.string.card_signin_desc)));

        cliLoginBtn = makePrimaryBtn(getString(R.string.btn_signin_google));
        cliLoginBtn.setOnClickListener(v -> startCliLogin());
        card2.addView(cliLoginBtn);

        loginStatusText = new TextView(this);
        loginStatusText.setTextColor(Color.parseColor("#8AB4F8"));
        loginStatusText.setTextSize(12f);
        loginStatusText.setPadding(0, dp(8), 0, 0);
        loginStatusText.setVisibility(View.GONE);
        card2.addView(loginStatusText);

        authCodeRow = new LinearLayout(this);
        authCodeRow.setOrientation(LinearLayout.VERTICAL);
        authCodeRow.setVisibility(View.GONE);
        authCodeInput = makeInput("Paste authorization code or callback URL");
        authCodeRow.addView(authCodeInput);
        submitAuthBtn = makePrimaryBtn(getString(R.string.btn_verify_login));
        submitAuthBtn.setOnClickListener(v -> submitAuthCode());
        authCodeRow.addView(submitAuthBtn);
        card2.addView(authCodeRow);
        container.addView(card2);

        // Card 3: Wireless ADB Tutorial (Optional)
        LinearLayout card3 = makeCard();
        card3.addView(makeCardTitle(getString(R.string.card_adb_title)));
        card3.addView(makeCardDesc(getString(R.string.card_adb_desc)));
        Button devBtn = makeSecondaryBtn(getString(R.string.btn_start_pairing));
        devBtn.setOnClickListener(v -> openDeveloperOptions());
        card3.addView(devBtn);
        container.addView(card3);

        finishSetupBtn = makePrimaryBtn(getString(R.string.btn_launch_workspace));
        finishSetupBtn.setOnClickListener(v -> refreshMode());
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        fLp.topMargin = dp(12);
        container.addView(finishSetupBtn, fLp);

        onboardingView.addView(container, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
    }

    private void buildSettingsView() {
        settingsView = new LinearLayout(this);
        settingsView.setOrientation(LinearLayout.VERTICAL);
        settingsView.setBackgroundColor(Color.parseColor("#0B0B0D"));
        settingsView.setVisibility(View.GONE);

        // Top Bar with Back button
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor(Color.parseColor("#111114"));
        topBar.setPadding(dp(14), dp(10), dp(14), dp(10));
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        Button backBtn = makeHeaderBtn(getString(R.string.btn_back));
        LinearLayout.LayoutParams backLp = (LinearLayout.LayoutParams) backBtn.getLayoutParams();
        backLp.leftMargin = 0;
        backBtn.setOnClickListener(v -> closeSettingsView());
        topBar.addView(backBtn);

        TextView title = new TextView(this);
        title.setText(getString(R.string.settings_title));
        title.setTextColor(Color.parseColor("#ECECEF"));
        title.setTextSize(17f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.leftMargin = dp(14);
        topBar.addView(title, tLp);

        settingsView.addView(topBar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View divider = new View(this);
        divider.setBackgroundColor(Color.parseColor("#232328"));
        settingsView.addView(divider, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        // Clean 4-tab switcher for Settings
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundColor(Color.parseColor("#111114"));
        tabBar.setPadding(dp(14), dp(8), dp(14), dp(10));
        tabAgentBtn = makeChipBtn(getString(R.string.tab_agent), v -> selectSettingsTab(0));
        tabOverlayBtn = makeChipBtn(getString(R.string.tab_overlay), v -> selectSettingsTab(1));
        tabAppsBtn = makeChipBtn(getString(R.string.tab_apps), v -> selectSettingsTab(2));
        tabAdbBtn = makeChipBtn(getString(R.string.tab_adb), v -> selectSettingsTab(3));
        tabBar.addView(tabAgentBtn, chipLp(true));
        tabBar.addView(tabOverlayBtn, chipLp(true));
        tabBar.addView(tabAppsBtn, chipLp(true));
        tabBar.addView(tabAdbBtn, chipLp(false));
        settingsView.addView(tabBar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        settingsContent = new LinearLayout(this);
        settingsContent.setOrientation(LinearLayout.VERTICAL);
        settingsContent.setPadding(dp(16), dp(16), dp(16), dp(28));
        LinearLayout content = settingsContent;

        // Card 1: Device & Agent
        cardAgent = makeCard();
        cardAgent.addView(makeCardTitle(getString(R.string.card_device_title)));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(0, dp(4), 0, dp(10));
        settingsAgentStatus = new TextView(this);
        settingsAgentStatus.setTextSize(13f);
        settingsAgentStatus.setTypeface(null, Typeface.BOLD);
        statusRow.addView(settingsAgentStatus, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        settingsAgentToggleBtn = makeHeaderBtn("Stop");
        settingsAgentToggleBtn.setOnClickListener(v -> {
            if (DaemonService.isRunning()) stopDaemonService();
            else startDaemonService();
            handler.postDelayed(this::refreshSettingsStatus, 400);
        });
        statusRow.addView(settingsAgentToggleBtn);
        cardAgent.addView(statusRow);

        cardAgent.addView(makeFieldLabel(getString(R.string.label_workspace_engine)));
        LinearLayout wsRow = makeChipRow();
        wsModeHubBtn = makeChipBtn(getString(R.string.btn_local_hub), v -> setWorkspaceModePref("hub"));
        wsModeCloudBtn = makeChipBtn(getString(R.string.btn_cloud_web), v -> setWorkspaceModePref("cloud"));
        wsRow.addView(wsModeHubBtn, chipLp(true));
        wsRow.addView(wsModeCloudBtn, chipLp(false));
        cardAgent.addView(wsRow);

        cardAgent.addView(makeFieldLabel(getString(R.string.label_language)));
        settingsLangBtn = makeSecondaryBtn("🌐 " + getLanguageDisplayName(prefs.getString(KEY_APP_LANG, "auto")));
        settingsLangBtn.setOnClickListener(v -> showLanguagePickerDialog());
        cardAgent.addView(settingsLangBtn);

        settingsRemotePcSwitch = new Switch(this);
        settingsRemotePcSwitch.setText(getString(R.string.switch_remote_pc));
        settingsRemotePcSwitch.setTextColor(Color.parseColor("#CBD5E1"));
        settingsRemotePcSwitch.setTextSize(13f);
        settingsRemotePcSwitch.setPadding(0, dp(12), 0, dp(4));
        cardAgent.addView(settingsRemotePcSwitch);

        settingsKeepScreenSwitch = new Switch(this);
        settingsKeepScreenSwitch.setText(getString(R.string.switch_keep_screen_on));
        settingsKeepScreenSwitch.setTextColor(Color.parseColor("#CBD5E1"));
        settingsKeepScreenSwitch.setTextSize(13f);
        settingsKeepScreenSwitch.setPadding(0, dp(8), 0, dp(4));
        settingsKeepScreenSwitch.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, checked).apply();
            applyKeepScreenOnPref();
        });
        cardAgent.addView(settingsKeepScreenSwitch);

        cardAgent.addView(makeFieldLabel(getString(R.string.label_device_name)));
        settingsNameInput = makeInput("Device Name");
        cardAgent.addView(settingsNameInput);

        settingsStopSwitch = new Switch(this);
        settingsStopSwitch.setText(getString(R.string.switch_stop_on_exit));
        settingsStopSwitch.setTextColor(Color.parseColor("#CBD5E1"));
        settingsStopSwitch.setTextSize(13f);
        settingsStopSwitch.setPadding(0, dp(12), 0, dp(8));
        cardAgent.addView(settingsStopSwitch);

        settingsBatteryBadge = new TextView(this);
        settingsBatteryBadge.setTextSize(12f);
        settingsBatteryBadge.setPadding(0, dp(4), 0, dp(4));
        cardAgent.addView(settingsBatteryBadge);

        settingsBatteryBtn = makeSecondaryBtn(getString(R.string.btn_disable_battery_kill));
        settingsBatteryBtn.setOnClickListener(v -> requestIgnoreBatteryOptimizations());
        cardAgent.addView(settingsBatteryBtn);

        Button saveDeviceBtn = makePrimaryBtn(getString(R.string.btn_save_restart));
        saveDeviceBtn.setOnClickListener(v -> {
            String newName = settingsNameInput.getText().toString().trim();
            if (newName.isEmpty()) newName = EngineManager.getDefaultDeviceName(this);
            prefs.edit()
                .putString(KEY_DEVICE_NAME, newName)
                .putBoolean(KEY_STOP_ON_EXIT, settingsStopSwitch.isChecked())
                .putBoolean(DaemonService.KEY_ENABLE_REMOTE_PC, settingsRemotePcSwitch.isChecked())
                .putString(KEY_ADB_PORT, settingsConnPort.getText().toString().trim())
                .apply();
            updateDaemonUi(DaemonService.isRunning());
            updateWorkspaceModeChip();
            loadedHubUrl = null;
            stopDaemonService();
            handler.postDelayed(() -> {
                startDaemonService();
                refreshSettingsStatus();
            }, 600);
            Toast.makeText(this, "Saved! Restarting as " + newName, Toast.LENGTH_SHORT).show();
        });
        cardAgent.addView(saveDeviceBtn);
        content.addView(cardAgent);

        // Card 2: Phone Control (Wireless ADB)
        cardAdb = makeCard();
        LinearLayout adbHeaderRow = new LinearLayout(this);
        adbHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        adbHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView adbTitle = makeCardTitle("Phone Control (Wireless ADB)");
        adbHeaderRow.addView(adbTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button reconnectBtn = makeHeaderBtn("Reconnect");
        reconnectBtn.setOnClickListener(v -> runAdbPairOrConnect(true));
        adbHeaderRow.addView(reconnectBtn);
        cardAdb.addView(adbHeaderRow);

        settingsAdbBadge = new TextView(this);
        settingsAdbBadge.setText("Checking self-ADB...");
        settingsAdbBadge.setTextColor(Color.parseColor("#94A3B8"));
        settingsAdbBadge.setTextSize(12f);
        settingsAdbBadge.setPadding(0, dp(2), 0, dp(8));
        cardAdb.addView(settingsAdbBadge);

        cardAdb.addView(makeCardDesc(
            "1. Tap 'Start Wireless Pairing' below, turn on Wireless debugging, and tap 'Pair device with pairing code'.\n" +
            "2. Pull down your notifications, type the 6-digit code, and tap Send."
        ));

        Button openDevBtn = makePrimaryBtn("Start Wireless Pairing");
        openDevBtn.setOnClickListener(v -> openDeveloperOptions());
        cardAdb.addView(openDevBtn);

        Button mobileAdbBtn = makeSecondaryBtn("Enable Mobile-Data Control (No Wi-Fi needed)");
        mobileAdbBtn.setOnClickListener(v -> runMobileDataAdbSetup());
        cardAdb.addView(mobileAdbBtn);

        settingsNsdHint = new TextView(this);
        settingsNsdHint.setText("Listening for Wireless Debugging ports...");
        settingsNsdHint.setTextColor(Color.parseColor("#A78BFA"));
        settingsNsdHint.setTextSize(12f);
        settingsNsdHint.setPadding(0, dp(10), 0, dp(2));
        cardAdb.addView(settingsNsdHint);

        Button toggleManualBtn = makeSecondaryBtn("Manual Pairing (Advanced) ▾");
        cardAdb.addView(toggleManualBtn);

        manualPairingContainer = new LinearLayout(this);
        manualPairingContainer.setOrientation(LinearLayout.VERTICAL);
        manualPairingContainer.setVisibility(View.GONE);

        manualPairingContainer.addView(makeFieldLabel("Pairing Port (leave blank if already paired)"));
        settingsPairPort = makeInput("e.g. 39231");
        settingsPairPort.setInputType(InputType.TYPE_CLASS_NUMBER);
        manualPairingContainer.addView(settingsPairPort);

        manualPairingContainer.addView(makeFieldLabel("6-Digit Pairing Code"));
        settingsPairCode = makeInput("e.g. 940381");
        settingsPairCode.setInputType(InputType.TYPE_CLASS_NUMBER);
        manualPairingContainer.addView(settingsPairCode);

        manualPairingContainer.addView(makeFieldLabel("Connection Port (5555 if tcpip enabled, or Wireless port)"));
        settingsConnPort = makeInput("e.g. 5555");
        settingsConnPort.setInputType(InputType.TYPE_CLASS_NUMBER);
        manualPairingContainer.addView(settingsConnPort);

        Button pairConnectBtn = makePrimaryBtn("Pair & Connect Manually");
        pairConnectBtn.setOnClickListener(v -> runAdbPairOrConnect(false));
        manualPairingContainer.addView(pairConnectBtn);
        cardAdb.addView(manualPairingContainer);

        toggleManualBtn.setOnClickListener(v -> {
            boolean show = manualPairingContainer.getVisibility() != View.VISIBLE;
            manualPairingContainer.setVisibility(show ? View.VISIBLE : View.GONE);
            toggleManualBtn.setText(show ? "Manual Pairing (Advanced) ▴" : "Manual Pairing (Advanced) ▾");
        });

        settingsAdbOutput = new TextView(this);
        settingsAdbOutput.setTextColor(Color.parseColor("#9CA3AF"));
        settingsAdbOutput.setTextSize(12f);
        settingsAdbOutput.setBackground(pillDrawable("#111114", "#232328", 10));
        settingsAdbOutput.setPadding(dp(12), dp(10), dp(12), dp(10));
        settingsAdbOutput.setVisibility(View.GONE);
        LinearLayout.LayoutParams outLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        outLp.topMargin = dp(10);
        cardAdb.addView(settingsAdbOutput, outLp);

        content.addView(cardAdb);

        // Card 3A: Phone Control Guard (MCP-style Ask Before Control vs Full Access)
        cardControlGuard = makeCard();
        cardControlGuard.addView(makeCardTitle("Phone Control Permissions (MCP Guard)"));

        settingsControlGuardBadge = new TextView(this);
        settingsControlGuardBadge.setTextSize(12.5f);
        settingsControlGuardBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        settingsControlGuardBadge.setPadding(0, dp(2), 0, dp(6));
        cardControlGuard.addView(settingsControlGuardBadge);

        cardControlGuard.addView(makeCardDesc(
            "Choose whether Pocket AGY asks for your confirmation before controlling your phone/DeX (tap, swipe, type, launch apps, screenshots) or has autonomous full access — just like desktop MCP."
        ));

        cardControlGuard.addView(makeFieldLabel("Control Access Mode"));
        LinearLayout ctrlModeRow = makeChipRow();
        ctrlModeAskBtn = makeChipBtn("🔒 Ask First", v -> setPhoneControlMode("ask"));
        ctrlModeFullBtn = makeChipBtn("⚡ Full Access", v -> setPhoneControlMode("full"));
        ctrlModeOffBtn = makeChipBtn("✕ Blocked", v -> setPhoneControlMode("off"));
        ctrlModeRow.addView(ctrlModeAskBtn, chipLp(true));
        ctrlModeRow.addView(ctrlModeFullBtn, chipLp(true));
        ctrlModeRow.addView(ctrlModeOffBtn, chipLp(false));
        cardControlGuard.addView(ctrlModeRow);

        LinearLayout guardActionRow = makeChipRow();
        Button testPromptBtn = makeChipBtn("Preview Prompt", v -> {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Grant overlay permission below to preview the floating guard card.", Toast.LENGTH_LONG).show();
                openOverlayPermissionSettings();
                return;
            }
            sendOverlayAction(DaemonService.ACTION_TEST_CONTROL_PROMPT);
        });
        settingsRevokeSessionBtn = makeChipBtn("🔒 Lock 5m Session", v -> {
            sendOverlayAction(DaemonService.ACTION_REVOKE_CONTROL_SESSION);
            Toast.makeText(this, "5-minute approval session locked", Toast.LENGTH_SHORT).show();
            handler.postDelayed(this::refreshOverlayAndCliUi, 150);
        });
        guardActionRow.addView(testPromptBtn, chipLp(true));
        guardActionRow.addView(settingsRevokeSessionBtn, chipLp(false));
        cardControlGuard.addView(guardActionRow);
        content.addView(cardControlGuard);

        // Card 3B: Screen Control Frame (Overlay)
        cardOverlay = makeCard();
        cardOverlay.addView(makeCardTitle("Screen Control Border & Pill"));

        settingsOverlayBadge = new TextView(this);
        settingsOverlayBadge.setTextSize(12f);
        settingsOverlayBadge.setPadding(0, dp(2), 0, dp(6));
        cardOverlay.addView(settingsOverlayBadge);

        cardOverlay.addView(makeCardDesc(
            "DPI-calibrated per-display glowing border (Phone or Samsung DeX) + safe-corner draggable Stop pill. Auto-suspends during screenshots/UI dumps and auto-pauses touch during automated taps."
        ));

        settingsGrantOverlayBtn = makeSecondaryBtn("Grant Overlay Permission");
        settingsGrantOverlayBtn.setOnClickListener(v -> openOverlayPermissionSettings());
        cardOverlay.addView(settingsGrantOverlayBtn);

        cardOverlay.addView(makeFieldLabel("Frame Mode"));
        LinearLayout modeRow = makeChipRow();
        modeAutoBtn = makeChipBtn("Auto", v -> setOverlayMode("auto"));
        modeAlwaysBtn = makeChipBtn("Always On", v -> setOverlayMode("always"));
        modeOffBtn = makeChipBtn("Off", v -> setOverlayMode("off"));
        modeRow.addView(modeAutoBtn, chipLp(true));
        modeRow.addView(modeAlwaysBtn, chipLp(true));
        modeRow.addView(modeOffBtn, chipLp(false));
        cardOverlay.addView(modeRow);

        cardOverlay.addView(makeFieldLabel("Border Color"));
        LinearLayout colorRow = makeChipRow();
        colorPurpleBtn = makeChipBtn("● Violet", v -> setOverlayColor("#8B5CF6"));
        colorCyanBtn = makeChipBtn("● Cyan", v -> setOverlayColor("#22D3EE"));
        colorGreenBtn = makeChipBtn("● Emerald", v -> setOverlayColor("#34D399"));
        colorAmberBtn = makeChipBtn("● Amber", v -> setOverlayColor("#FBBF24"));
        colorBlueBtn = makeChipBtn("● Blue", v -> setOverlayColor("#8AB4F8"));
        colorRow.addView(colorPurpleBtn, chipLp(true));
        colorRow.addView(colorCyanBtn, chipLp(true));
        colorRow.addView(colorGreenBtn, chipLp(true));
        colorRow.addView(colorAmberBtn, chipLp(true));
        colorRow.addView(colorBlueBtn, chipLp(false));
        cardOverlay.addView(colorRow);

        cardOverlay.addView(makeFieldLabel("Border Thickness"));
        LinearLayout thickRow = makeChipRow();
        thickThinBtn = makeChipBtn("Thin", v -> setOverlayThickness(3));
        thickMedBtn = makeChipBtn("Medium", v -> setOverlayThickness(5));
        thickThickBtn = makeChipBtn("Thick", v -> setOverlayThickness(8));
        thickRow.addView(thickThinBtn, chipLp(true));
        thickRow.addView(thickMedBtn, chipLp(true));
        thickRow.addView(thickThickBtn, chipLp(false));
        cardOverlay.addView(thickRow);

        cardOverlay.addView(makeFieldLabel("Spin Direction"));
        LinearLayout spinRow = makeChipRow();
        spinAutoBtn = makeChipBtn("Auto (CW/CCW)", v -> setOverlaySpin("auto"));
        spinCwBtn = makeChipBtn("Clockwise", v -> setOverlaySpin("cw"));
        spinCcwBtn = makeChipBtn("Anticlockwise", v -> setOverlaySpin("ccw"));
        spinRow.addView(spinAutoBtn, chipLp(true));
        spinRow.addView(spinCwBtn, chipLp(true));
        spinRow.addView(spinCcwBtn, chipLp(false));
        cardOverlay.addView(spinRow);

        settingsOverlayPillSwitch = new Switch(this);
        settingsOverlayPillSwitch.setText("Show floating status & Stop pill");
        settingsOverlayPillSwitch.setTextColor(Color.parseColor("#CBD5E1"));
        settingsOverlayPillSwitch.setTextSize(13f);
        settingsOverlayPillSwitch.setPadding(0, dp(12), 0, dp(8));
        settingsOverlayPillSwitch.setOnCheckedChangeListener((btn, checked) -> {
            prefs.edit().putBoolean(DaemonService.KEY_OVERLAY_PILL, checked).apply();
            sendOverlayAction(DaemonService.ACTION_REFRESH_OVERLAY);
        });
        cardOverlay.addView(settingsOverlayPillSwitch);

        settingsCaptureFlashSwitch = new Switch(this);
        settingsCaptureFlashSwitch.setText("Flash white frame after taking screenshots");
        settingsCaptureFlashSwitch.setTextColor(Color.parseColor("#CBD5E1"));
        settingsCaptureFlashSwitch.setTextSize(13f);
        settingsCaptureFlashSwitch.setPadding(0, dp(4), 0, dp(10));
        settingsCaptureFlashSwitch.setOnCheckedChangeListener((btn, checked) ->
            prefs.edit().putBoolean(DaemonService.KEY_OVERLAY_CAPTURE_FLASH, checked).apply());
        cardOverlay.addView(settingsCaptureFlashSwitch);

        LinearLayout previewRow = makeChipRow();
        Button previewOverlayBtn = makeChipBtn("Preview (5s)", v -> {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Grant overlay permission first.", Toast.LENGTH_SHORT).show();
                openOverlayPermissionSettings();
                return;
            }
            sendOverlayAction(DaemonService.ACTION_TEST_OVERLAY);
        });
        Button previewCaptureBtn = makeChipBtn("White Flash", v -> {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Grant overlay permission first.", Toast.LENGTH_SHORT).show();
                openOverlayPermissionSettings();
                return;
            }
            sendOverlayAction(DaemonService.ACTION_TEST_CAPTURE);
        });
        Button demoShowcaseBtn = makeChipBtn("🎬 Demo (6s)", v -> triggerDemoShowcase());
        previewRow.addView(previewOverlayBtn, chipLp(true));
        previewRow.addView(previewCaptureBtn, chipLp(true));
        previewRow.addView(demoShowcaseBtn, chipLp(false));
        cardOverlay.addView(previewRow);
        content.addView(cardOverlay);

        // Card 3B: App Access Control
        cardApps = makeCard();
        cardApps.addView(makeCardTitle("App Access Control"));
        cardApps.addView(makeCardDesc(
            "Choose which installed apps Pocket AGY is allowed to launch or automate via self-ADB."
        ));

        settingsAppCountBadge = new TextView(this);
        settingsAppCountBadge.setTextSize(13f);
        settingsAppCountBadge.setPadding(0, 0, 0, dp(8));
        cardApps.addView(settingsAppCountBadge);

        settingsRestrictAppsSwitch = new Switch(this);
        settingsRestrictAppsSwitch.setText("Restrict agent to selected apps only");
        settingsRestrictAppsSwitch.setTextColor(Color.parseColor("#E2E8F0"));
        settingsRestrictAppsSwitch.setTextSize(13f);
        settingsRestrictAppsSwitch.setPadding(0, dp(4), 0, dp(10));
        settingsRestrictAppsSwitch.setOnCheckedChangeListener((btn, checked) -> {
            prefs.edit().putBoolean("restrict_apps", checked).apply();
            EngineManager.syncAllowedApps(this);
            refreshAppAccessBadge();
        });
        cardApps.addView(settingsRestrictAppsSwitch);

        LinearLayout appActionRow = makeChipRow();
        Button allowAllAppsBtn = makeChipBtn("Select All", v -> setAllAppsAllowed(true));
        Button clearAppsBtn = makeChipBtn("Clear All", v -> setAllAppsAllowed(false));
        appActionRow.addView(allowAllAppsBtn, chipLp(true));
        appActionRow.addView(clearAppsBtn, chipLp(false));
        cardApps.addView(appActionRow);

        settingsAppSearchInput = makeInput("Filter installed apps...");
        settingsAppSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderFilteredAppsList(s != null ? s.toString() : "");
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        cardApps.addView(settingsAppSearchInput);

        settingsAppListContainer = new LinearLayout(this);
        settingsAppListContainer.setOrientation(LinearLayout.VERTICAL);
        settingsAppListContainer.setPadding(0, dp(10), 0, 0);
        cardApps.addView(settingsAppListContainer);

        content.addView(cardApps);

        // Card 3b: Common Shared Storage Folder
        cardShared = makeCard();
        cardShared.addView(makeCardTitle("Shared Phone Folder"));
        settingsStorageBadge = new TextView(this);
        settingsStorageBadge.setTextSize(12f);
        settingsStorageBadge.setPadding(0, dp(2), 0, dp(6));
        cardShared.addView(settingsStorageBadge);
        cardShared.addView(makeCardDesc(
            "Common folder at /sdcard/PocketAGY (symlinked to $HOME/shared) so both you and Pocket AGY can easily save and open files with zero copy overhead."
        ));
        LinearLayout sharedBtnRow = makeChipRow();
        settingsGrantStorageBtn = makeChipBtn("Grant Storage Access", v -> requestStorageAccess());
        Button openSharedBtn = makeChipBtn("Open Shared Folder", v -> openSharedFolder());
        sharedBtnRow.addView(settingsGrantStorageBtn, chipLp(true));
        sharedBtnRow.addView(openSharedBtn, chipLp(false));
        cardShared.addView(sharedBtnRow);
        content.addView(cardShared);

        // Card 4: Auto-Accept & Agent Permissions
        cardPerms = makeCard();
        cardPerms.addView(makeCardTitle(getString(R.string.card_perms_title)));
        cardPerms.addView(makeCardDesc(getString(R.string.card_perms_desc)));

        LinearLayout presetRow = makeChipRow();
        Button handsFreeBtn = makeChipBtn(getString(R.string.btn_hands_free), v -> applyPermissionPreset(true));
        Button safePresetBtn = makeChipBtn(getString(R.string.btn_safe_preset), v -> applyPermissionPreset(false));
        presetRow.addView(handsFreeBtn, chipLp(true));
        presetRow.addView(safePresetBtn, chipLp(false));
        cardPerms.addView(presetRow);

        settingsAcceptEditsSwitch = new Switch(this);
        settingsAcceptEditsSwitch.setText(getString(R.string.switch_accept_edits));
        settingsAcceptEditsSwitch.setTextColor(Color.parseColor("#CBD5E1"));
        settingsAcceptEditsSwitch.setTextSize(13f);
        settingsAcceptEditsSwitch.setPadding(0, dp(12), 0, dp(6));
        cardPerms.addView(settingsAcceptEditsSwitch);

        settingsAutoArtifactsSwitch = new Switch(this);
        settingsAutoArtifactsSwitch.setText(getString(R.string.switch_auto_artifacts));
        settingsAutoArtifactsSwitch.setTextColor(Color.parseColor("#CBD5E1"));
        settingsAutoArtifactsSwitch.setTextSize(13f);
        settingsAutoArtifactsSwitch.setPadding(0, dp(6), 0, dp(6));
        cardPerms.addView(settingsAutoArtifactsSwitch);

        settingsAllowOutsideSwitch = new Switch(this);
        settingsAllowOutsideSwitch.setText(getString(R.string.switch_allow_outside));
        settingsAllowOutsideSwitch.setTextColor(Color.parseColor("#CBD5E1"));
        settingsAllowOutsideSwitch.setTextSize(13f);
        settingsAllowOutsideSwitch.setPadding(0, dp(6), 0, dp(10));
        cardPerms.addView(settingsAllowOutsideSwitch);

        Button applyPermsBtn = makePrimaryBtn(getString(R.string.btn_sync_agent));
        applyPermsBtn.setOnClickListener(v -> applyCliSettingsNow());
        cardPerms.addView(applyPermsBtn);
        content.addView(cardPerms);

        // Card 5: Help, Quickstart, Updates & Account
        cardMore = makeCard();
        cardMore.addView(makeCardTitle(getString(R.string.card_updates_title)));

        Button updateCheckBtn = makePrimaryBtn(getString(R.string.btn_check_updates, appUpdater.getCurrentVersionName()));
        updateCheckBtn.setOnClickListener(v -> appUpdater.checkForUpdates(false));
        cardMore.addView(updateCheckBtn);

        Button tourSettingsBtn = makeSecondaryBtn(getString(R.string.btn_open_tour));
        tourSettingsBtn.setOnClickListener(v -> quickstartTour.show(null));
        cardMore.addView(tourSettingsBtn);

        Button openTermSettingsBtn = makeSecondaryBtn(getString(R.string.btn_open_terminal));
        openTermSettingsBtn.setOnClickListener(v -> terminalSheet.show());
        cardMore.addView(openTermSettingsBtn);

        Button copyHubUrlBtn = makeSecondaryBtn(getString(R.string.btn_copy_hub_url));
        copyHubUrlBtn.setOnClickListener(v -> {
            String url = DaemonService.getCurrentHubUrl();
            if (url == null || url.isEmpty()) url = "http://127.0.0.1:" + DaemonService.HUB_PORT;
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Pocket AGY Hub", url));
            Toast.makeText(this, "Copied: " + url, Toast.LENGTH_SHORT).show();
        });
        cardMore.addView(copyHubUrlBtn);

        Button logsBtn = makeSecondaryBtn(getString(R.string.btn_view_logs));
        logsBtn.setOnClickListener(v -> showLogsDialog());
        cardMore.addView(logsBtn);

        Button setupBtn = makeSecondaryBtn(getString(R.string.btn_setup_wizard));
        setupBtn.setOnClickListener(v -> {
            closeSettingsView();
            workspaceView.setVisibility(View.GONE);
            onboardingView.setVisibility(View.VISIBLE);
            refreshOnboardingState();
        });
        cardMore.addView(setupBtn);

        content.addView(cardMore);
        scroll.addView(content, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        settingsView.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    private void setWorkspaceModePref(String mode) {
        prefs.edit().putString(DaemonService.KEY_WORKSPACE_MODE, mode).apply();
        refreshOverlayAndCliUi();
        updateWorkspaceModeChip();
    }

    private void openSettingsView() {
        settingsNameInput.setText(getDeviceName());
        settingsStopSwitch.setChecked(prefs.getBoolean(KEY_STOP_ON_EXIT, true));
        settingsRemotePcSwitch.setChecked(prefs.getBoolean(DaemonService.KEY_ENABLE_REMOTE_PC, true));
        if (settingsKeepScreenSwitch != null) {
            settingsKeepScreenSwitch.setChecked(prefs.getBoolean(KEY_KEEP_SCREEN_ON, false));
        }
        if (settingsLangBtn != null) {
            settingsLangBtn.setText("🌐 " + getLanguageDisplayName(prefs.getString(KEY_APP_LANG, "auto")));
        }
        String savedPort = prefs.getString(KEY_ADB_PORT, "5555").replaceAll("[^0-9]", "");
        if (savedPort.isEmpty() || savedPort.length() > 5) {
            savedPort = "5555";
            prefs.edit().putString(KEY_ADB_PORT, "5555").apply();
        }
        settingsConnPort.setText(savedPort);
        refreshSettingsStatus();
        refreshOverlayAndCliUi();
        loadAllowedAppsState();
        selectSettingsTab(activeSettingsTab);
        checkAdbStatusAsync();
        startAdbDiscovery();

        onboardingView.setVisibility(View.GONE);
        workspaceView.setVisibility(View.GONE);
        settingsView.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean nowStorage = hasAllFilesAccess();
        if (nowStorage && !lastStorageGranted && DaemonService.isRunning()) {
            stopDaemonService();
            handler.postDelayed(this::startDaemonService, 600);
            Toast.makeText(this, "Storage granted! Syncing /sdcard/PocketAGY ($HOME/shared)…", Toast.LENGTH_SHORT).show();
        }
        lastStorageGranted = nowStorage;
        if (settingsView != null && settingsView.getVisibility() == View.VISIBLE) {
            refreshOverlayAndCliUi();
        }
        if (workspaceView != null && workspaceView.getVisibility() == View.VISIBLE
                && (System.currentTimeMillis() - lastUsageFetchMs) > 60_000L) {
            fetchUsageAsync(false);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_ESCAPE) {
                if (swarmPanel != null && swarmPanel.isShowing()) { swarmPanel.dismiss(); return true; }
                if (terminalSheet != null && terminalSheet.isShowing()) { terminalSheet.dismiss(); return true; }
                if (settingsView != null && settingsView.getVisibility() == View.VISIBLE) { closeSettingsView(); return true; }
            }
            if (event.isCtrlPressed()) {
                if (code == KeyEvent.KEYCODE_V) {
                    if (event.isShiftPressed()) {
                        pasteLatestFromClipboard(true);
                        return true;
                    }
                    if (trySmartCtrlVPaste()) return true;
                }
                if (code == KeyEvent.KEYCODE_K) { showQuickCommandsDialog(); return true; }
                if (code == KeyEvent.KEYCODE_M) { swarmPanel.show(); return true; }
                if (code == KeyEvent.KEYCODE_T || code == KeyEvent.KEYCODE_GRAVE) { terminalSheet.show(); return true; }
                if (code == KeyEvent.KEYCODE_R && webView != null) { webView.reload(); return true; }
                if (code == KeyEvent.KEYCODE_COMMA) {
                    if (settingsView.getVisibility() == View.VISIBLE) closeSettingsView();
                    else openSettingsView();
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void selectSettingsTab(int tabIndex) {
        activeSettingsTab = tabIndex;
        styleChip(tabAgentBtn, tabIndex == 0);
        styleChip(tabOverlayBtn, tabIndex == 1);
        styleChip(tabAppsBtn, tabIndex == 2);
        styleChip(tabAdbBtn, tabIndex == 3);
        if (cardAgent != null) cardAgent.setVisibility(tabIndex == 0 ? View.VISIBLE : View.GONE);
        if (cardPerms != null) cardPerms.setVisibility(tabIndex == 0 ? View.VISIBLE : View.GONE);
        if (cardMore != null) cardMore.setVisibility(tabIndex == 0 ? View.VISIBLE : View.GONE);
        if (cardControlGuard != null) cardControlGuard.setVisibility(tabIndex == 1 ? View.VISIBLE : View.GONE);
        if (cardOverlay != null) cardOverlay.setVisibility(tabIndex == 1 ? View.VISIBLE : View.GONE);
        if (cardApps != null) {
            cardApps.setVisibility(tabIndex == 2 ? View.VISIBLE : View.GONE);
            if (tabIndex == 2 && installedAppsCache.isEmpty()) {
                loadInstalledAppsAsync();
            }
        }
        if (cardAdb != null) cardAdb.setVisibility(tabIndex == 3 ? View.VISIBLE : View.GONE);
        if (cardShared != null) cardShared.setVisibility(tabIndex == 3 ? View.VISIBLE : View.GONE);
    }

    private void loadAllowedAppsState() {
        allowedAppsSet.clear();
        java.util.Set<String> saved = prefs.getStringSet("allowed_apps", null);
        if (saved != null) allowedAppsSet.addAll(saved);
        if (settingsRestrictAppsSwitch != null) {
            settingsRestrictAppsSwitch.setChecked(prefs.getBoolean("restrict_apps", false));
        }
        refreshAppAccessBadge();
    }

    private void refreshAppAccessBadge() {
        if (settingsAppCountBadge == null) return;
        boolean restrict = prefs.getBoolean("restrict_apps", false);
        if (!restrict) {
            settingsAppCountBadge.setText("Access mode: ● All installed apps allowed");
            settingsAppCountBadge.setTextColor(Color.parseColor("#10B981"));
        } else {
            settingsAppCountBadge.setText("Access mode: ● Allowlist (" + allowedAppsSet.size() + " apps selected)");
            settingsAppCountBadge.setTextColor(Color.parseColor("#A78BFA"));
        }
    }

    private void setAllAppsAllowed(boolean allow) {
        allowedAppsSet.clear();
        if (allow) {
            for (AppEntry app : installedAppsCache) {
                allowedAppsSet.add(app.packageName);
            }
        }
        prefs.edit().putStringSet("allowed_apps", new java.util.HashSet<>(allowedAppsSet)).apply();
        EngineManager.syncAllowedApps(this);
        refreshAppAccessBadge();
        String q = settingsAppSearchInput != null ? settingsAppSearchInput.getText().toString() : "";
        renderFilteredAppsList(q);
    }

    private void loadInstalledAppsAsync() {
        if (settingsAppListContainer == null) return;
        settingsAppListContainer.removeAllViews();
        TextView loading = new TextView(this);
        loading.setText("Loading installed apps...");
        loading.setTextColor(Color.parseColor("#94A3B8"));
        loading.setTextSize(12f);
        settingsAppListContainer.addView(loading);

        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
            mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            java.util.List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);
            java.util.Map<String, AppEntry> dedup = new java.util.HashMap<>();
            for (ResolveInfo ri : resolved) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg == null || pkg.equals(getPackageName()) || dedup.containsKey(pkg)) continue;
                CharSequence cs = ri.loadLabel(pm);
                String label = cs != null ? cs.toString() : pkg;
                dedup.put(pkg, new AppEntry(label, pkg));
            }
            java.util.List<AppEntry> sorted = new java.util.ArrayList<>(dedup.values());
            sorted.sort((a, b) -> a.label.compareToIgnoreCase(b.label));
            handler.post(() -> {
                installedAppsCache = sorted;
                String q = settingsAppSearchInput != null ? settingsAppSearchInput.getText().toString() : "";
                renderFilteredAppsList(q);
            });
        }).start();
    }

    private void renderFilteredAppsList(String query) {
        if (settingsAppListContainer == null) return;
        settingsAppListContainer.removeAllViews();
        String q = query != null ? query.trim().toLowerCase(java.util.Locale.US) : "";
        int shown = 0;
        for (final AppEntry app : installedAppsCache) {
            if (!q.isEmpty()
                && !app.label.toLowerCase(java.util.Locale.US).contains(q)
                && !app.packageName.toLowerCase(java.util.Locale.US).contains(q)) {
                continue;
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(pillDrawable("#111114", "#232328", 10));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = dp(8);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            TextView nameTv = new TextView(this);
            nameTv.setText(app.label);
            nameTv.setTextColor(Color.parseColor("#ECECEF"));
            nameTv.setTextSize(13f);
            nameTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            TextView pkgTv = new TextView(this);
            pkgTv.setText(app.packageName);
            pkgTv.setTextColor(Color.parseColor("#71717A"));
            pkgTv.setTextSize(11f);
            textCol.addView(nameTv);
            textCol.addView(pkgTv);
            row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Switch sw = new Switch(this);
            sw.setChecked(allowedAppsSet.contains(app.packageName));
            sw.setOnCheckedChangeListener((b, checked) -> {
                if (checked) allowedAppsSet.add(app.packageName);
                else allowedAppsSet.remove(app.packageName);
                prefs.edit().putStringSet("allowed_apps", new java.util.HashSet<>(allowedAppsSet)).apply();
                EngineManager.syncAllowedApps(this);
                refreshAppAccessBadge();
            });
            row.addView(sw);
            settingsAppListContainer.addView(row, rLp);
            shown++;
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("No matching launchable apps found.");
            empty.setTextColor(Color.parseColor("#71717A"));
            empty.setTextSize(12f);
            settingsAppListContainer.addView(empty);
        }
    }

    private void setOverlaySpin(String dir) {
        prefs.edit().putString(DaemonService.KEY_OVERLAY_SPIN, dir).apply();
        refreshOverlayAndCliUi();
        sendOverlayAction(DaemonService.ACTION_REFRESH_OVERLAY);
    }

    private void openOverlayPermissionSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void setPhoneControlMode(String mode) {
        prefs.edit().putString(DaemonService.KEY_PHONE_CONTROL_MODE, mode).apply();
        if (!"ask".equals(mode)) {
            sendOverlayAction(DaemonService.ACTION_REVOKE_CONTROL_SESSION);
        }
        EngineManager.syncPhoneControlMode(this);
        new Thread(() -> {
            try {
                EngineManager.writePhoneMemory(this, getDeviceName(), prefs.getString(KEY_ADB_PORT, "5555"));
            } catch (Exception ignored) {}
        }).start();
        refreshOverlayAndCliUi();
        if ("ask".equals(mode) && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Grant Overlay Permission below so approval cards can appear on top of any app.", Toast.LENGTH_LONG).show();
        }
    }

    private void setOverlayMode(String mode) {
        prefs.edit().putString(DaemonService.KEY_OVERLAY_MODE, mode).apply();
        refreshOverlayAndCliUi();
        sendOverlayAction(DaemonService.ACTION_REFRESH_OVERLAY);
    }

    private void setOverlayColor(String hex) {
        prefs.edit().putString(DaemonService.KEY_OVERLAY_COLOR, hex).apply();
        refreshOverlayAndCliUi();
        sendOverlayAction(DaemonService.ACTION_REFRESH_OVERLAY);
    }

    private void setOverlayThickness(int dpVal) {
        prefs.edit().putInt(DaemonService.KEY_OVERLAY_THICKNESS, dpVal).apply();
        refreshOverlayAndCliUi();
        sendOverlayAction(DaemonService.ACTION_REFRESH_OVERLAY);
    }

    private void applyPermissionPreset(boolean handsFree) {
        prefs.edit()
            .putString(DaemonService.KEY_TOOL_PERMISSION, handsFree ? "always-proceed" : "request-review")
            .putString(DaemonService.KEY_AGENT_MODE, handsFree ? "accept-edits" : "")
            .putString(DaemonService.KEY_ARTIFACT_POLICY, handsFree ? "always-proceed" : "asks-for-review")
            .putBoolean(DaemonService.KEY_ALLOW_NON_WORKSPACE, handsFree)
            .apply();
        refreshOverlayAndCliUi();
        applyCliSettingsNow();
    }

    private void applyCliSettingsNow() {
        String toolPerm = prefs.getString(DaemonService.KEY_TOOL_PERMISSION, "request-review");
        String agentMode = settingsAcceptEditsSwitch.isChecked() ? "accept-edits" : "";
        String artifactPolicy = settingsAutoArtifactsSwitch.isChecked() ? "always-proceed" : "asks-for-review";
        boolean allowOutside = settingsAllowOutsideSwitch.isChecked();

        prefs.edit()
            .putString(DaemonService.KEY_AGENT_MODE, agentMode)
            .putString(DaemonService.KEY_ARTIFACT_POLICY, artifactPolicy)
            .putBoolean(DaemonService.KEY_ALLOW_NON_WORKSPACE, allowOutside)
            .apply();

        new Thread(() -> {
            try {
                EngineManager.syncCliSettings(this, toolPerm, agentMode, artifactPolicy, allowOutside);
                EngineManager.writePhoneMemory(this, getDeviceName(), prefs.getString(KEY_ADB_PORT, "5555"));
                EngineManager.installAdbOverlayWrapper(this);
                EngineManager.installAndroidHelpers(this);
                EngineManager.installAndroidSkills(this);
                handler.post(() -> {
                    Toast.makeText(this, "Settings, helpers & 6 Android skills synced!", Toast.LENGTH_SHORT).show();
                    if (DaemonService.isRunning()) {
                        stopDaemonService();
                        handler.postDelayed(this::startDaemonService, 600);
                    }
                });
            } catch (Exception e) {
                handler.post(() -> Toast.makeText(this, "Sync failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void refreshOverlayAndCliUi() {
        boolean hubMode = isLocalHubMode();
        styleChip(wsModeHubBtn, hubMode);
        styleChip(wsModeCloudBtn, !hubMode);

        boolean batteryExempt = isIgnoringBatteryOptimizations();
        if (settingsBatteryBadge != null) {
            settingsBatteryBadge.setText(batteryExempt
                ? "Background keep-alive: ● Unrestricted ✓ (Zero OS kills)"
                : "Background keep-alive: ● Optimized (tap below to prevent OS kills)");
            settingsBatteryBadge.setTextColor(Color.parseColor(batteryExempt ? "#34D399" : "#FBBF24"));
        }
        if (settingsBatteryBtn != null) {
            settingsBatteryBtn.setVisibility(batteryExempt ? View.GONE : View.VISIBLE);
        }

        boolean canOverlay = Settings.canDrawOverlays(this);
        if (settingsOverlayBadge != null) {
            settingsOverlayBadge.setText(canOverlay
                ? "Overlay permission: ● Granted ✓"
                : "Overlay permission: ● Not granted (tap below to enable)");
            settingsOverlayBadge.setTextColor(Color.parseColor(canOverlay ? "#34D399" : "#FBBF24"));
        }
        if (settingsGrantOverlayBtn != null) {
            settingsGrantOverlayBtn.setText(canOverlay ? "Manage Overlay Permission" : "Grant Overlay Permission");
        }

        String ctrlMode = prefs.getString(DaemonService.KEY_PHONE_CONTROL_MODE, "full");
        styleChip(ctrlModeAskBtn, "ask".equals(ctrlMode));
        styleChip(ctrlModeFullBtn, "full".equals(ctrlMode));
        styleChip(ctrlModeOffBtn, "off".equals(ctrlMode));
        if (settingsControlGuardBadge != null) {
            if ("ask".equals(ctrlMode)) {
                if (DaemonService.isControlSessionActive()) {
                    long rem = DaemonService.getControlSessionRemainingSec();
                    settingsControlGuardBadge.setText("Policy: ● Ask First (5m session active · " + rem + "s left)");
                    settingsControlGuardBadge.setTextColor(Color.parseColor("#34D399"));
                } else {
                    settingsControlGuardBadge.setText("Policy: ● Ask Before Control (MCP confirmation active)");
                    settingsControlGuardBadge.setTextColor(Color.parseColor("#FBBF24"));
                }
            } else if ("off".equals(ctrlMode)) {
                settingsControlGuardBadge.setText("Policy: ● Blocked (self-ADB phone control disabled)");
                settingsControlGuardBadge.setTextColor(Color.parseColor("#F87171"));
            } else {
                settingsControlGuardBadge.setText("Policy: ● Full Access (autonomous phone & DeX control)");
                settingsControlGuardBadge.setTextColor(Color.parseColor("#34D399"));
            }
        }
        if (settingsRevokeSessionBtn != null) {
            boolean active = DaemonService.isControlSessionActive();
            settingsRevokeSessionBtn.setEnabled(active);
            settingsRevokeSessionBtn.setAlpha(active ? 1.0f : 0.45f);
        }

        String mode = prefs.getString(DaemonService.KEY_OVERLAY_MODE, "auto");
        styleChip(modeAutoBtn, "auto".equals(mode));
        styleChip(modeAlwaysBtn, "always".equals(mode));
        styleChip(modeOffBtn, "off".equals(mode));

        String colorHex = prefs.getString(DaemonService.KEY_OVERLAY_COLOR, "#8B5CF6");
        styleChip(colorPurpleBtn, "#8B5CF6".equalsIgnoreCase(colorHex) || "#A78BFA".equalsIgnoreCase(colorHex));
        styleChip(colorCyanBtn, "#22D3EE".equalsIgnoreCase(colorHex) || "#06B6D4".equalsIgnoreCase(colorHex));
        styleChip(colorGreenBtn, "#34D399".equalsIgnoreCase(colorHex));
        styleChip(colorAmberBtn, "#FBBF24".equalsIgnoreCase(colorHex));
        styleChip(colorBlueBtn, "#3B82F6".equalsIgnoreCase(colorHex) || "#8AB4F8".equalsIgnoreCase(colorHex));

        int thick = prefs.getInt(DaemonService.KEY_OVERLAY_THICKNESS, 5);
        styleChip(thickThinBtn, thick <= 3);
        styleChip(thickMedBtn, thick > 3 && thick <= 6);
        styleChip(thickThickBtn, thick > 6);

        String spinDir = prefs.getString(DaemonService.KEY_OVERLAY_SPIN, "auto");
        styleChip(spinAutoBtn, "auto".equals(spinDir));
        styleChip(spinCwBtn, "cw".equals(spinDir));
        styleChip(spinCcwBtn, "ccw".equals(spinDir));

        boolean storageOk = hasAllFilesAccess();
        lastStorageGranted = storageOk;
        if (settingsStorageBadge != null) {
            settingsStorageBadge.setText(storageOk
                ? "Storage access: ● Granted ✓ (/sdcard/PocketAGY active)"
                : "Storage access: ● Not granted (tap below to enable)");
            settingsStorageBadge.setTextColor(Color.parseColor(storageOk ? "#10B981" : "#FBBF24"));
        }
        if (settingsGrantStorageBtn != null) {
            settingsGrantStorageBtn.setVisibility(storageOk ? View.GONE : View.VISIBLE);
        }

        if (settingsOverlayPillSwitch != null) {
            settingsOverlayPillSwitch.setChecked(prefs.getBoolean(DaemonService.KEY_OVERLAY_PILL, true));
        }
        if (settingsCaptureFlashSwitch != null) {
            settingsCaptureFlashSwitch.setChecked(prefs.getBoolean(DaemonService.KEY_OVERLAY_CAPTURE_FLASH, true));
        }

        if (settingsAcceptEditsSwitch != null) {
            settingsAcceptEditsSwitch.setChecked("accept-edits".equals(prefs.getString(DaemonService.KEY_AGENT_MODE, "")));
        }
        if (settingsAutoArtifactsSwitch != null) {
            settingsAutoArtifactsSwitch.setChecked("always-proceed".equals(prefs.getString(DaemonService.KEY_ARTIFACT_POLICY, "asks-for-review")));
        }
        if (settingsAllowOutsideSwitch != null) {
            settingsAllowOutsideSwitch.setChecked(prefs.getBoolean(DaemonService.KEY_ALLOW_NON_WORKSPACE, false));
        }
    }

    private void sendOverlayAction(String action) {
        Intent i = new Intent(this, DaemonService.class);
        i.setAction(action);
        startService(i);
    }

    private LinearLayout makeChipRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        row.setLayoutParams(lp);
        return row;
    }

    private LinearLayout.LayoutParams chipLp(boolean withEndMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        if (withEndMargin) lp.rightMargin = dp(6);
        return lp;
    }

    private Button makeChipBtn(String label, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(11f);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setSingleLine(true);
        b.setTextColor(Color.parseColor("#9CA3AF"));
        b.setBackground(pillDrawable("#141418", "#232328", 10));
        b.setOnClickListener(listener);
        return b;
    }

    private void styleChip(Button b, boolean selected) {
        if (b == null) return;
        if (selected) {
            b.setTextColor(Color.parseColor("#ECECEF"));
            b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            b.setBackground(pillDrawable("#23232B", "#3F3F4A", 10));
        } else {
            b.setTextColor(Color.parseColor("#9CA3AF"));
            b.setTypeface(null, Typeface.NORMAL);
            b.setBackground(pillDrawable("#141418", "#232328", 10));
        }
    }

    private void closeSettingsView() {
        stopAdbDiscovery();
        settingsView.setVisibility(View.GONE);
        boolean ready = EngineManager.isEngineInstalled(this) && EngineManager.isLoggedIn(this);
        if (ready) {
            workspaceView.setVisibility(View.VISIBLE);
            loadActiveWorkspaceTarget();
        } else {
            onboardingView.setVisibility(View.VISIBLE);
        }
    }

    private void refreshSettingsStatus() {
        boolean on = DaemonService.isRunning();
        String suffix = (on && isLocalHubMode() && DaemonService.getCurrentHubUrl() != null)
            ? " · Local Hub :4400" : "";
        settingsAgentStatus.setText(on ? "Agent: ● Online (" + getDeviceName() + ")" + suffix : "Agent: ● Offline");
        settingsAgentStatus.setTextColor(Color.parseColor(on ? "#34D399" : "#94A3B8"));
        settingsAgentToggleBtn.setText(on ? "Stop" : "Start");
    }

    private void checkAdbStatusAsync() {
        settingsAdbBadge.setText("Checking self-ADB...");
        settingsAdbBadge.setTextColor(Color.parseColor("#94A3B8"));
        if (!EngineManager.isEngineInstalled(this)) {
            settingsAdbBadge.setText("Self-ADB: ● Install Local Engine first");
            settingsAdbBadge.setTextColor(Color.parseColor("#FBBF24"));
            return;
        }
        new Thread(() -> {
            try {
                String res = EngineManager.getAdbDevices(this);
                boolean connected = res.contains("127.0.0.1:") && res.contains("\tdevice");
                handler.post(() -> {
                    if (connected) {
                        settingsAdbBadge.setText("Self-ADB: ● Connected (phone control active)");
                        settingsAdbBadge.setTextColor(Color.parseColor("#34D399"));
                    } else {
                        settingsAdbBadge.setText("Self-ADB: ● Not connected yet");
                        settingsAdbBadge.setTextColor(Color.parseColor("#FBBF24"));
                    }
                });
            } catch (Exception e) {
                handler.post(() -> {
                    settingsAdbBadge.setText("Self-ADB check error: " + e.getMessage());
                    settingsAdbBadge.setTextColor(Color.parseColor("#F87171"));
                });
            }
        }).start();
    }

    private void runAdbPairOrConnect(boolean reconnectOnly) {
        String pp = reconnectOnly ? "" : settingsPairPort.getText().toString().trim();
        String pc = reconnectOnly ? "" : settingsPairCode.getText().toString().trim();
        String cp = settingsConnPort.getText().toString().replaceAll("[^0-9]", "");
        if (cp.isEmpty() || cp.length() > 5) cp = "5555";
        prefs.edit().putString(KEY_ADB_PORT, cp).apply();

        final String connPortFinal = cp;
        settingsAdbOutput.setVisibility(View.VISIBLE);
        settingsAdbOutput.setTextColor(Color.parseColor("#8AB4F8"));
        settingsAdbOutput.setText("Connecting self-ADB...");

        new Thread(() -> {
            try {
                String out = EngineManager.pairAndConnectAdb(this, pp, pc, connPortFinal).trim();
                boolean ok = (out.contains("connected to") || out.contains("already connected") || out.contains("Successfully paired"))
                    && !out.contains("Failed") && !out.contains("cannot connect");
                handler.post(() -> {
                    settingsAdbOutput.setTextColor(Color.parseColor(ok ? "#34D399" : "#F87171"));
                    settingsAdbOutput.setText(out.isEmpty() ? "No output" : out);
                    checkAdbStatusAsync();
                });
            } catch (Exception e) {
                handler.post(() -> {
                    settingsAdbOutput.setTextColor(Color.parseColor("#F87171"));
                    settingsAdbOutput.setText("Error: " + e.getMessage());
                });
            }
        }).start();
    }

    private void runMobileDataAdbSetup() {
        String cp = settingsConnPort.getText().toString().replaceAll("[^0-9]", "");
        if (cp.isEmpty() || cp.length() > 5) cp = "5555";
        final String currentPort = cp;

        settingsAdbOutput.setVisibility(View.VISIBLE);
        settingsAdbOutput.setTextColor(Color.parseColor("#8AB4F8"));
        settingsAdbOutput.setText("Enabling persistent tcpip 5555 & anti-kill...");

        new Thread(() -> {
            try {
                String out = EngineManager.enableMobileDataAdbAndOptimize(this, currentPort).trim();
                boolean authorized = out.contains("127.0.0.1:5555\tdevice");
                boolean unauth = out.contains("unauthorized");
                boolean switched = out.contains("restarting in TCP mode port: 5555") || authorized;
                if (switched) {
                    prefs.edit().putString(KEY_ADB_PORT, "5555").apply();
                }
                handler.post(() -> {
                    if (switched) {
                        settingsConnPort.setText("5555");
                    }
                    String msg = out.isEmpty() ? "Done" : out;
                    if (unauth) {
                        msg += "\n\nTip: Tap 'Always allow' on the USB debugging prompt, then tap Reconnect.";
                    }
                    settingsAdbOutput.setTextColor(Color.parseColor(authorized ? "#34D399" : (switched ? "#FBBF24" : "#F87171")));
                    settingsAdbOutput.setText(msg);
                    checkAdbStatusAsync();
                });
            } catch (Exception e) {
                handler.post(() -> {
                    settingsAdbOutput.setTextColor(Color.parseColor("#F87171"));
                    settingsAdbOutput.setText("Error: " + e.getMessage());
                });
            }
        }).start();
    }

    private void startAdbDiscovery() {
        if (adbDiscovery != null) return;
        adbDiscovery = new AdbDiscoveryHelper(this, new AdbDiscoveryHelper.Listener() {
            @Override
            public void onPairingPortFound(int port) {
                if (settingsPairPort.getText().toString().trim().isEmpty()) {
                    settingsPairPort.setText(String.valueOf(port));
                }
                settingsNsdHint.setText("Detected Wireless Debugging pairing port: " + port);
                settingsNsdHint.setTextColor(Color.parseColor("#10B981"));
                PairingNotificationHelper.showPairingInputNotification(MainActivity.this, port);
            }

            @Override
            public void onConnectPortFound(int port) {
                String current = settingsConnPort.getText().toString().trim();
                if (current.isEmpty() || "5555".equals(current)) {
                    settingsConnPort.setText(String.valueOf(port));
                }
                prefs.edit().putInt(PairingNotificationHelper.KEY_LAST_CONNECT_PORT, port).apply();
                settingsNsdHint.setText("Detected Wireless Debugging connection port: " + port);
                settingsNsdHint.setTextColor(Color.parseColor("#10B981"));
            }
        });
        adbDiscovery.start();
    }

    private void stopAdbDiscovery() {
        if (adbDiscovery != null) {
            adbDiscovery.stop();
            adbDiscovery = null;
        }
    }

    private void refreshOnboardingState() {
        boolean installed = EngineManager.isEngineInstalled(this);
        boolean loggedIn = EngineManager.isLoggedIn(this);
        if (installed) {
            setupProgress.setProgress(100);
            setupStatusText.setText(getString(R.string.engine_installed));
            setupStatusText.setTextColor(Color.parseColor("#34D399"));
            installEngineBtn.setText(getString(R.string.btn_reinstall_engine));
        }
        cliLoginBtn.setEnabled(installed);
        if (loggedIn) {
            cliLoginBtn.setText(getString(R.string.btn_signed_in));
        }
        finishSetupBtn.setEnabled(installed && loggedIn);
        finishSetupBtn.setAlpha(installed && loggedIn ? 1.0f : 0.45f);
    }

    private void runEngineInstall() {
        installEngineBtn.setEnabled(false);
        new Thread(() -> {
            try {
                EngineManager.installEngine(this, (pct, msg) -> handler.post(() -> {
                    setupProgress.setProgress(pct);
                    setupStatusText.setText(msg);
                }));
                handler.post(() -> {
                    installEngineBtn.setEnabled(true);
                    refreshOnboardingState();
                    Toast.makeText(this, "Engine & 6 Android Skills installed!", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                handler.post(() -> {
                    installEngineBtn.setEnabled(true);
                    setupStatusText.setText("Error: " + e.getMessage());
                    setupStatusText.setTextColor(Color.parseColor("#F87171"));
                });
            }
        }).start();
    }

    private void startCliLogin() {
        cliLoginBtn.setEnabled(false);
        authCodeRow.setVisibility(View.VISIBLE);
        loginStatusText.setVisibility(View.VISIBLE);
        loginStatusText.setTextColor(Color.parseColor("#8AB4F8"));
        loginStatusText.setText("Starting account sign-in...");
        new Thread(() -> {
            try {
                if (loginProcess != null) loginProcess.destroyForcibly();
                loginProcess = EngineManager.createProotProcess(this, "agy login").start();
                loginStdin = new BufferedWriter(new OutputStreamWriter(loginProcess.getOutputStream()));
                BufferedReader br = new BufferedReader(new InputStreamReader(loginProcess.getInputStream()));
                String line;
                boolean opened = false;
                while ((line = br.readLine()) != null) {
                    String trimmed = line.trim();
                    if (!opened && trimmed.startsWith("https://accounts.google.com/")) {
                        opened = true;
                        handler.post(() -> {
                            loginStatusText.setTextColor(Color.parseColor("#8AB4F8"));
                            loginStatusText.setText("Opening sign-in in browser... Paste the code below.");
                            openInCustomTab(trimmed);
                        });
                    }
                    if (trimmed.contains("Error:") || trimmed.contains("failed")) {
                        final String errLine = trimmed;
                        handler.post(() -> {
                            loginStatusText.setTextColor(Color.parseColor("#F87171"));
                            loginStatusText.setText(errLine);
                        });
                    }
                    if (trimmed.contains("Signed in as")) {
                        final String okLine = trimmed;
                        handler.post(() -> {
                            cliLoginBtn.setEnabled(true);
                            authCodeRow.setVisibility(View.GONE);
                            loginStatusText.setTextColor(Color.parseColor("#34D399"));
                            loginStatusText.setText(okLine);
                            refreshOnboardingState();
                            refreshMode();
                        });
                    }
                }
                handler.post(() -> cliLoginBtn.setEnabled(true));
            } catch (Exception e) {
                handler.post(() -> {
                    cliLoginBtn.setEnabled(true);
                    loginStatusText.setTextColor(Color.parseColor("#F87171"));
                    loginStatusText.setText("Login error: " + e.getMessage());
                    Toast.makeText(this, "Login error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void submitAuthCode() {
        String code = authCodeInput.getText().toString().trim();
        if (code.isEmpty() || loginStdin == null) return;
        loginStatusText.setVisibility(View.VISIBLE);
        loginStatusText.setTextColor(Color.parseColor("#8AB4F8"));
        loginStatusText.setText("Verifying...");
        new Thread(() -> {
            try {
                loginStdin.write(code + "\n");
                loginStdin.flush();
            } catch (Exception e) {
                handler.post(() -> {
                    loginStatusText.setTextColor(Color.parseColor("#F87171"));
                    loginStatusText.setText("Error: " + e.getMessage());
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private void showLogsDialog() {
        StringBuilder sb = new StringBuilder();
        File f = EngineManager.getLogFile(this);
        if (f.exists()) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
            } catch (Exception e) {
                sb.append("Error reading log: ").append(e.getMessage());
            }
        } else {
            sb.append("No daemon logs yet.");
        }
        new AlertDialog.Builder(this)
            .setTitle("Agent & Local Hub Logs")
            .setMessage(sb.length() > 4000 ? sb.substring(sb.length() - 4000) : sb.toString())
            .setPositiveButton("OK", null)
            .show();
    }

    private void startDaemonService() {
        Intent i = new Intent(this, DaemonService.class);
        i.setAction(DaemonService.ACTION_START);
        i.putExtra(DaemonService.EXTRA_DEVICE_NAME, getDeviceName());
        i.putExtra(DaemonService.EXTRA_ADB_PORT, prefs.getString(KEY_ADB_PORT, "5555"));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(i);
        } else {
            startService(i);
        }
    }

    private void stopDaemonService() {
        Intent i = new Intent(this, DaemonService.class);
        i.setAction(DaemonService.ACTION_STOP);
        startService(i);
    }

    private void updateDaemonUi(boolean isRunning) {
        if (devicePillBtn != null) {
            setDevicePillState(isRunning ? "#34D399" : "#71717A", getDeviceName());
        }
        if (settingsView != null && settingsView.getVisibility() == View.VISIBLE) {
            refreshSettingsStatus();
        }
    }

    private void setDevicePillState(String dotColorHex, String deviceName) {
        String text = "● " + deviceName;
        SpannableString span = new SpannableString(text);
        span.setSpan(new ForegroundColorSpan(Color.parseColor(dotColorHex)),
            0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        span.setSpan(new ForegroundColorSpan(Color.parseColor("#D4D4D8")),
            1, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        devicePillBtn.setText(span);
    }

    private Button makeGhostIconBtn(String glyph) {
        Button b = new Button(this);
        b.setText(glyph);
        b.setAllCaps(false);
        b.setTextSize(15f);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(0, 0, 0, 0);
        b.setTextColor(Color.parseColor("#9CA3AF"));
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(Color.parseColor("#1E1E24"));
        pressed.setCornerRadius(dp(8));
        GradientDrawable idle = new GradientDrawable();
        idle.setColor(Color.TRANSPARENT);
        idle.setCornerRadius(dp(8));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, pressed);
        bg.addState(new int[]{}, idle);
        b.setBackground(bg);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(32), dp(32));
        lp.leftMargin = dp(4);
        b.setLayoutParams(lp);
        return b;
    }

    private void openInCustomTab(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            Bundle extras = new Bundle();
            extras.putBinder("android.support.customtabs.extra.SESSION", null);
            i.putExtras(extras);
            i.putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", Color.parseColor("#111114"));
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show();
        }
    }

    private void openDeveloperOptions() {
        startAdbDiscovery();
        PairingNotificationHelper.showPairingInputNotification(this, 0);
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private class PocketJsBridge {
        @JavascriptInterface
        public void openExternal(final String url) {
            if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return;
            handler.post(() -> openInCustomTab(url));
        }
    }

    private void configureWebView(WebView wv) {
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);

        wv.addJavascriptInterface(new PocketJsBridge(), "PocketAGYBridge");

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(wv, true);

        wv.setBackgroundColor(Color.parseColor("#0B0B0D"));
        wv.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                String host = request.getUrl().getHost();
                // Always open Google OAuth sign-in in the real system browser (auto-redirects back to localhost!)
                if (host != null && ("accounts.google.com".equals(host) || host.endsWith(".accounts.google.com"))) {
                    openInCustomTab(url);
                    return true;
                }
                if (host != null && ("127.0.0.1".equals(host) || "localhost".equals(host)
                        || host.endsWith("google.com") || host.endsWith("googleapis.com")
                        || host.endsWith("gstatic.com") || host.endsWith("googleusercontent.com"))) {
                    return false;
                }
                openInCustomTab(url);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (view instanceof PocketWebView) {
                    ((PocketWebView) view).setWorkspaceUrl(url);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (view instanceof PocketWebView) {
                    ((PocketWebView) view).setWorkspaceUrl(url);
                }
                hideHubLoadingOverlay();
                injectMobileDexCss(view);
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                super.doUpdateVisitedHistory(view, url, isReload);
                if (view instanceof PocketWebView) {
                    ((PocketWebView) view).setWorkspaceUrl(url);
                }
                injectMobileDexCss(view);
            }
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                WebView tmp = new WebView(MainActivity.this);
                tmp.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                        openInCustomTab(req.getUrl().toString());
                        return true;
                    }
                    @Override
                    public void onPageStarted(WebView v, String url, android.graphics.Bitmap favicon) {
                        if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) {
                            openInCustomTab(url);
                            v.stopLoading();
                        }
                    }
                });
                ((WebView.WebViewTransport) resultMsg.obj).setWebView(tmp);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                try {
                    startActivityForResult(params.createIntent(), REQ_FILE_CHOOSER);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });
    }

    private void injectMobileDexCss(WebView view) {
        String js =
            "(function(){" +
            "  if(!document.getElementById('pocket-agy-ux')){" +
            "    var st = document.createElement('style');" +
            "    st.id = 'pocket-agy-ux';" +
            "    st.textContent = " +
            "      'html, body { overscroll-behavior-y: contain; -webkit-tap-highlight-color: rgba(236,236,239,0.14); }' +" +
            "      '::-webkit-scrollbar { width: 6px; height: 6px; }' +" +
            "      '::-webkit-scrollbar-thumb { background: rgba(236,236,239,0.22); border-radius: 99px; }' +" +
            "      '@media (max-width: 600px) { button, [role=\"button\"] { touch-action: manipulation; } }';" +
            "    document.head.appendChild(st);" +
            "  }" +
            "  if(!window.__pocketAgyOAuthHooked && window.PocketAGYBridge){" +
            "    window.__pocketAgyOAuthHooked = true;" +
            "    var origOpen = window.open;" +
            "    window.open = function(u){" +
            "      if(typeof u === 'string' && u.indexOf('accounts.google.com') >= 0){" +
            "        window.PocketAGYBridge.openExternal(u); return null;" +
            "      }" +
            "      return origOpen ? origOpen.apply(window, arguments) : null;" +
            "    };" +
            "    if(navigator.clipboard && navigator.clipboard.writeText){" +
            "      var origWrite = navigator.clipboard.writeText.bind(navigator.clipboard);" +
            "      navigator.clipboard.writeText = function(t){" +
            "        if(typeof t === 'string' && t.indexOf('https://accounts.google.com/') === 0){" +
            "          window.PocketAGYBridge.openExternal(t);" +
            "        }" +
            "        return origWrite(t);" +
            "      };" +
            "    }" +
            "  }" +
            "  if(!window.__pocketAgyEnterHooked){" +
            "    window.__pocketAgyEnterHooked = true;" +
            "    function insertNewline(el){" +
            "      if(!el) return;" +
            "      if(el.tagName === 'TEXTAREA'){" +
            "        var start = typeof el.selectionStart === 'number' ? el.selectionStart : el.value.length;" +
            "        var end = typeof el.selectionEnd === 'number' ? el.selectionEnd : start;" +
            "        var nextVal = el.value.slice(0, start) + '\\n' + el.value.slice(end);" +
            "        var desc = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value');" +
            "        if(desc && desc.set){ desc.set.call(el, nextVal); } else { el.value = nextVal; }" +
            "        try { el.selectionStart = el.selectionEnd = start + 1; } catch(_){}" +
            "        el.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertLineBreak', data: '\\n' }));" +
            "        return;" +
            "      }" +
            "      if(el.isContentEditable){" +
            "        var ok = false;" +
            "        try { ok = document.execCommand('insertLineBreak'); } catch(_){}" +
            "        if(!ok){ try { document.execCommand('insertText', false, '\\n'); } catch(_){} }" +
            "      }" +
            "    }" +
            "    function dispatchSyntheticEnter(el, isShift){" +
            "      var init = { key:'Enter', code:'Enter', keyCode:13, which:13, shiftKey:!!isShift, bubbles:true, cancelable:true };" +
            "      var kd = new KeyboardEvent('keydown', init);" +
            "      try { Object.defineProperty(kd, '__pocketSynthetic', { value: true }); } catch(_){ kd.__pocketSynthetic = true; }" +
            "      var notCanceled = el.dispatchEvent(kd);" +
            "      var ku = new KeyboardEvent('keyup', init);" +
            "      try { Object.defineProperty(ku, '__pocketSynthetic', { value: true }); } catch(_){ ku.__pocketSynthetic = true; }" +
            "      el.dispatchEvent(ku);" +
            "      return !notCanceled;" +
            "    }" +
            "    function isVisible(n){" +
            "      if(!n) return false;" +
            "      var r = n.getBoundingClientRect();" +
            "      return r.width > 0 && r.height > 0;" +
            "    }" +
            "    function findSendButton(el){" +
            "      var node = el;" +
            "      for(var d=0; d<8 && node && node!==document.body; d++){" +
            "        node = node.parentElement;" +
            "        if(!node) break;" +
            "        var btn = node.querySelector(" +
            "          'button[type=\"submit\"], button[aria-label*=\"send\" i], button[aria-label*=\"submit\" i], ' +" +
            "          'button[aria-label*=\"enviar\" i], button[title*=\"send\" i], button[title*=\"submit\" i], ' +" +
            "          'button[data-testid*=\"send\" i], [role=\"button\"][aria-label*=\"send\" i]');" +
            "        if(btn && isVisible(btn)) return btn;" +
            "      }" +
            "      return null;" +
            "    }" +
            "    function findOpenMenuOption(){" +
            "      var sels = [" +
            "        '[role=\"listbox\"] [role=\"option\"][aria-selected=\"true\"]'," +
            "        '[role=\"listbox\"] [aria-selected=\"true\"]'," +
            "        '[role=\"menu\"] [role=\"menuitem\"][data-highlighted]'," +
            "        '[role=\"menu\"] [role=\"menuitem\"]:focus'," +
            "        '[data-radix-popper-content-wrapper] [aria-selected=\"true\"]'," +
            "        '[data-radix-popper-content-wrapper] [data-highlighted]'" +
            "      ];" +
            "      for(var i=0; i<sels.length; i++){" +
            "        var opt = document.querySelector(sels[i]);" +
            "        if(opt && isVisible(opt)) return opt;" +
            "      }" +
            "      return null;" +
            "    }" +
            "    window.__pocketAgyKeyEnter = function(isShift){" +
            "      var el = document.activeElement;" +
            "      if(!el || el === document.body){" +
            "        el = document.querySelector('textarea, [contenteditable=\"true\"]');" +
            "        if(!el) return;" +
            "        el.focus();" +
            "      }" +
            "      if(el.closest && el.closest('.xterm, .monaco-editor, .cm-editor, .CodeMirror, [data-terminal]')){" +
            "        if(!dispatchSyntheticEnter(el, isShift) && (el.tagName==='TEXTAREA' || el.isContentEditable)){" +
            "          insertNewline(el);" +
            "        }" +
            "        return;" +
            "      }" +
            "      if(!isShift){" +
            "        var menuOpt = findOpenMenuOption();" +
            "        if(menuOpt){ menuOpt.click(); return; }" +
            "      }" +
            "      if(el.tagName==='BUTTON' || el.tagName==='A' || el.getAttribute('role')==='button'){" +
            "        if(!isShift) el.click();" +
            "        return;" +
            "      }" +
            "      if(el.tagName==='INPUT'){" +
            "        if(!isShift){" +
            "          var h = dispatchSyntheticEnter(el, false);" +
            "          if(!h && el.form && el.form.requestSubmit){ try { el.form.requestSubmit(); } catch(_){} }" +
            "        }" +
            "        return;" +
            "      }" +
            "      if(el.tagName==='TEXTAREA' || el.isContentEditable){" +
            "        if(isShift){" +
            "          if(!dispatchSyntheticEnter(el, true)){ insertNewline(el); }" +
            "          return;" +
            "        }" +
            "        var sendBtn = findSendButton(el);" +
            "        if(sendBtn){" +
            "          var dis = !!sendBtn.disabled || sendBtn.getAttribute('aria-disabled')==='true';" +
            "          if(!dis) sendBtn.click();" +
            "          return;" +
            "        }" +
            "        if(dispatchSyntheticEnter(el, false)) return;" +
            "        var form = el.closest ? el.closest('form') : null;" +
            "        if(form && form.requestSubmit){ try { form.requestSubmit(); return; } catch(_){} }" +
            "        insertNewline(el);" +
            "        return;" +
            "      }" +
            "      dispatchSyntheticEnter(el, isShift);" +
            "    };" +
            "    document.addEventListener('keydown', function(e){" +
            "      if(e.__pocketSynthetic || e.isComposing) return;" +
            "      if(e.key !== 'Enter' || e.ctrlKey || e.altKey || e.metaKey) return;" +
            "      var el = document.activeElement;" +
            "      if(!el || (el.tagName !== 'TEXTAREA' && !el.isContentEditable)) return;" +
            "      if(el.closest && el.closest('.xterm, .monaco-editor, .cm-editor, .CodeMirror, [data-terminal]')) return;" +
            "      e.preventDefault();" +
            "      e.stopImmediatePropagation();" +
            "      window.__pocketAgyKeyEnter(!!e.shiftKey);" +
            "    }, true);" +
            "  }" +
            "})();";
        view.evaluateJavascript(js, null);
    }

    private String getDeviceName() {
        return prefs.getString(KEY_DEVICE_NAME, EngineManager.getDefaultDeviceName(this));
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(pillDrawable("#151519", "#24242A", 14));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView makeCardTitle(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextColor(Color.parseColor("#ECECEF"));
        tv.setTextSize(15.5f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setPadding(0, dp(2), 0, dp(4));
        return tv;
    }

    private TextView makeCardDesc(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextColor(Color.parseColor("#9CA3AF"));
        tv.setTextSize(12.5f);
        tv.setPadding(0, 0, 0, dp(10));
        return tv;
    }

    private TextView makeFieldLabel(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextColor(Color.parseColor("#D4D4D8"));
        tv.setTextSize(12f);
        tv.setPadding(0, dp(10), 0, dp(2));
        return tv;
    }

    private Button makePrimaryBtn(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor("#0B0B0D"));
        b.setTypeface(null, Typeface.BOLD);
        b.setBackground(pillDrawable("#ECECEF", "#ECECEF", 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeSecondaryBtn(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor("#ECECEF"));
        b.setBackground(pillDrawable("#1E1E24", "#2C2C34", 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeHeaderBtn(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextSize(12f);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setTextColor(Color.parseColor("#ECECEF"));
        b.setBackground(pillDrawable("#1A1A1F", "#2C2C34", 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        lp.leftMargin = dp(6);
        b.setLayoutParams(lp);
        b.setPadding(dp(10), 0, dp(10), 0);
        return b;
    }

    private EditText makeInput(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(Color.parseColor("#71717A"));
        et.setTextColor(Color.parseColor("#ECECEF"));
        et.setTextSize(13f);
        et.setSingleLine(true);
        et.setBackground(pillDrawable("#1A1A20", "#2C2C34", 10));
        et.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        et.setLayoutParams(lp);
        return et;
    }

    private GradientDrawable pillDrawable(String fillHex, String strokeHex) {
        return pillDrawable(fillHex, strokeHex, 14);
    }

    private GradientDrawable pillDrawable(String fillHex, String strokeHex, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fillHex));
        gd.setStroke(dp(1), Color.parseColor(strokeHex));
        gd.setCornerRadius(dp(radiusDp));
        return gd;
    }

    private void applyResponsiveLayout() {
        boolean compact = getResources().getConfiguration().screenWidthDp < 540;
        if (brandMarkView != null) {
            brandMarkView.setVisibility(compact ? View.GONE : View.VISIBLE);
        }
        if (brandTitleText != null) {
            brandTitleText.setVisibility(compact ? View.GONE : View.VISIBLE);
        }
        if (phoneBottomDock != null) {
            phoneBottomDock.setVisibility(compact ? View.VISIBLE : View.GONE);
        }
        // On compact phones, move Terminal / Reload to minimal bottom bar so top bar stays clean & never clips
        if (termHeaderBtn != null) termHeaderBtn.setVisibility(compact ? View.GONE : View.VISIBLE);
        if (reloadHeaderBtn != null) reloadHeaderBtn.setVisibility(compact ? View.GONE : View.VISIBLE);

        if (devicePillBtn != null) {
            devicePillBtn.setMaxWidth(dp(compact ? 92 : 190));
            LinearLayout.LayoutParams pillLp = (LinearLayout.LayoutParams) devicePillBtn.getLayoutParams();
            pillLp.leftMargin = compact ? 0 : dp(8);
            devicePillBtn.setLayoutParams(pillLp);
        }
        if (modeSwitchPillBtn != null) {
            modeSwitchPillBtn.setText(isLocalHubMode() ? (compact ? "⚡" : "⚡ Hub") : (compact ? "☁" : "☁ Cloud"));
            modeSwitchPillBtn.setPadding(dp(compact ? 8 : 10), 0, dp(compact ? 8 : 10), 0);
        }
        if (pasteHeaderBtn != null) {
            pasteHeaderBtn.setText(compact ? "📋" : getString(R.string.top_paste));
            pasteHeaderBtn.setPadding(dp(compact ? 8 : 10), 0, dp(compact ? 8 : 10), 0);
        }
        if (filesHeaderBtn != null) {
            filesHeaderBtn.setText(compact ? "📁" : getString(R.string.top_files));
            filesHeaderBtn.setPadding(dp(compact ? 8 : 10), 0, dp(compact ? 8 : 10), 0);
        }
        if (settingsHeaderBtn != null) {
            settingsHeaderBtn.setText("⚙");
            settingsHeaderBtn.setTextSize(15f);
            LinearLayout.LayoutParams sLp = (LinearLayout.LayoutParams) settingsHeaderBtn.getLayoutParams();
            sLp.width = dp(32);
            sLp.height = dp(32);
            settingsHeaderBtn.setPadding(0, 0, 0, 0);
            settingsHeaderBtn.setLayoutParams(sLp);
        }

        int hPad = compact ? dp(16) : Math.max(dp(24), (getResources().getDisplayMetrics().widthPixels * 18) / 100);
        if (onboardingContainer != null) {
            FrameLayout.LayoutParams ocLp = (FrameLayout.LayoutParams) onboardingContainer.getLayoutParams();
            ocLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            ocLp.gravity = Gravity.CENTER_HORIZONTAL;
            onboardingContainer.setLayoutParams(ocLp);
            onboardingContainer.setPadding(hPad, dp(24), hPad, dp(28));
        }
        if (settingsContent != null) {
            FrameLayout.LayoutParams scLp = (FrameLayout.LayoutParams) settingsContent.getLayoutParams();
            scLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            scLp.gravity = Gravity.CENTER_HORIZONTAL;
            settingsContent.setLayoutParams(scLp);
            settingsContent.setPadding(hPad, dp(16), hPad, dp(28));
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyResponsiveLayout();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE_CHOOSER && fileCallback != null) {
            Uri[] results = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            fileCallback.onReceiveValue(results);
            fileCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (settingsView != null && settingsView.getVisibility() == View.VISIBLE) {
            closeSettingsView();
        } else if (workspaceView != null && workspaceView.getVisibility() == View.VISIBLE && webView.canGoBack()) {
            webView.goBack();
        } else if (workspaceView != null && workspaceView.getVisibility() == View.VISIBLE) {
            long now = System.currentTimeMillis();
            if (now - lastBackPressedMs < 2000L) {
                super.onBackPressed();
            } else {
                lastBackPressedMs = now;
                Toast.makeText(this, getString(R.string.toast_press_back_again), Toast.LENGTH_SHORT).show();
            }
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(usagePollRunnable);
        stopAdbDiscovery();
        if (swarmPanel != null) swarmPanel.dismiss();
        if (terminalSheet != null) terminalSheet.dismiss();
        try { unregisterReceiver(statusReceiver); } catch (Exception ignored) {}
        try { unregisterReceiver(hubReadyReceiver); } catch (Exception ignored) {}
        try { unregisterReceiver(pairingReceiver); } catch (Exception ignored) {}
        if (isFinishing() && prefs.getBoolean(KEY_STOP_ON_EXIT, true)) {
            stopDaemonService();
        }
        super.onDestroy();
    }

    private boolean isIgnoringBatteryOptimizations() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Exception ignored) {
            return false;
        }
    }

    private void requestIgnoreBatteryOptimizations() {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {}
        }
    }

    private void requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Intent i = new Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION");
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
                return;
            } catch (Exception ignored) {}
        }
        requestPermissions(new String[] {
            android.Manifest.permission.READ_EXTERNAL_STORAGE,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        }, 102);
        EngineManager.ensureSharedStorageDir();
    }

    private boolean hasAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void openSharedFolder() {
        EngineManager.ensureSharedStorageDir();
        File dir = EngineManager.getSharedStorageDir();
        Uri docUri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3APocketAGY");
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(docUri, "vnd.android.document/directory");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return;
        } catch (Exception ignored) {}
        try {
            Intent myFiles = getPackageManager().getLaunchIntentForPackage("com.sec.android.app.myfiles");
            if (myFiles != null) {
                startActivity(myFiles);
                Toast.makeText(this, "Open Internal storage -> PocketAGY", Toast.LENGTH_LONG).show();
                return;
            }
        } catch (Exception ignored) {}
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Intent tree = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                tree.putExtra(DocumentsContract.EXTRA_INITIAL_URI, docUri);
                startActivity(tree);
                return;
            }
        } catch (Exception ignored) {}
        Toast.makeText(this, "Shared folder: " + dir.getAbsolutePath(), Toast.LENGTH_LONG).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
