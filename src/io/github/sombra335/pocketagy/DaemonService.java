package io.github.sombra335.pocketagy;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.BufferedReader;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DaemonService extends Service {

    public static final String ACTION_START = "io.github.sombra335.pocketagy.START_DAEMON";
    public static final String ACTION_STOP = "io.github.sombra335.pocketagy.STOP_DAEMON";
    public static final String ACTION_STATUS = "io.github.sombra335.pocketagy.DAEMON_STATUS";
    public static final String ACTION_HUB_READY = "io.github.sombra335.pocketagy.HUB_READY";
    public static final String ACTION_TEST_OVERLAY = "io.github.sombra335.pocketagy.TEST_OVERLAY";
    public static final String ACTION_TEST_CAPTURE = "io.github.sombra335.pocketagy.TEST_CAPTURE";
    public static final String ACTION_DEMO_SHOWCASE = "io.github.sombra335.pocketagy.DEMO_SHOWCASE";
    public static final String ACTION_REFRESH_OVERLAY = "io.github.sombra335.pocketagy.REFRESH_OVERLAY";
    public static final String ACTION_REVOKE_CONTROL_SESSION = "io.github.sombra335.pocketagy.REVOKE_CONTROL_SESSION";
    public static final String ACTION_TEST_CONTROL_PROMPT = "io.github.sombra335.pocketagy.TEST_CONTROL_PROMPT";
    public static final String EXTRA_DEVICE_NAME = "device_name";
    public static final String EXTRA_ADB_PORT = "adb_port";
    public static final String EXTRA_RUNNING = "running";
    public static final String EXTRA_HUB_URL = "hub_url";

    public static final String PREFS_NAME = "pocket_agy_prefs";
    public static final String KEY_WORKSPACE_MODE = "workspace_mode"; // "hub" | "cloud"
    public static final String KEY_ENABLE_REMOTE_PC = "enable_remote_pc";
    public static final String KEY_PHONE_CONTROL_MODE = "phone_control_mode"; // "full" | "ask" | "off"
    public static final String KEY_OVERLAY_MODE = "overlay_mode";
    public static final String KEY_OVERLAY_COLOR = "overlay_color";
    public static final String KEY_OVERLAY_THICKNESS = "overlay_thickness";
    public static final String KEY_OVERLAY_PILL = "overlay_pill";
    public static final String KEY_OVERLAY_SPIN = "overlay_spin";
    public static final String KEY_OVERLAY_CAPTURE_FLASH = "overlay_capture_flash";
    public static final String KEY_TOOL_PERMISSION = "tool_permission";
    public static final String KEY_AGENT_MODE = "agent_mode";
    public static final String KEY_ARTIFACT_POLICY = "artifact_review_policy";
    public static final String KEY_ALLOW_NON_WORKSPACE = "allow_non_workspace";

    public static final int HUB_PORT = 4400;
    private static final String CHANNEL_ID = "pocket_agy_daemon";
    private static final int NOTIF_ID = 101;
    private static final int OVERLAY_PORT = 18765;
    private static final Pattern HUB_URL_PATTERN = Pattern.compile("(https?://(?:localhost|127\\.0\\.0\\.1):[0-9]+/[^\\s\"'<>]*)");

    private static volatile boolean running = false;
    private static volatile String currentHubUrl = null;
    private static volatile long controlSessionAllowUntilMs = 0L;

    public static boolean isControlSessionActive() {
        return System.currentTimeMillis() < controlSessionAllowUntilMs;
    }

    public static long getControlSessionRemainingSec() {
        long rem = controlSessionAllowUntilMs - System.currentTimeMillis();
        return rem > 0 ? (rem + 999L) / 1000L : 0L;
    }

    public static void revokeControlSession() {
        controlSessionAllowUntilMs = 0L;
    }

    private volatile boolean stopRequested = false;
    private Process hubProcess;
    private Process remoteProcess;
    private Thread hubWorkerThread;
    private Thread remoteWorkerThread;
    private PowerManager.WakeLock wakeLock;

    private ControlOverlayManager overlayManager;
    private ServerSocket overlayServer;
    private Thread overlayServerThread;
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;

    public static boolean isRunning() {
        return running;
    }

    public static String getCurrentHubUrl() {
        return currentHubUrl;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        overlayManager = new ControlOverlayManager(this, () -> {
            stopDaemon();
            stopSelf();
        });
        applyOverlayStyleFromPrefs();
        startOverlayHttpServer();
        registerNetworkAutoReconnect();
    }

    private void registerNetworkAutoReconnect() {
        try {
            connectivityManager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (connectivityManager != null) {
                networkCallback = new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network network) {
                        if (!running) return;
                        new Thread(() -> {
                            try {
                                String port = sanitizePort(getPrefs().getString("adb_port", "5555"));
                                EngineManager.runNativeAndCapture(
                                    DaemonService.this,
                                    "adb connect 127.0.0.1:" + port + " >/dev/null 2>&1 || adb connect 127.0.0.1:5555 >/dev/null 2>&1 || true"
                                );
                            } catch (Exception ignored) {}
                        }).start();
                    }
                };
                connectivityManager.registerDefaultNetworkCallback(networkCallback);
            }
        } catch (Exception ignored) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            stopDaemon();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_TEST_OVERLAY.equals(action)) {
            applyOverlayStyleFromPrefs();
            overlayManager.showState(ControlOverlayManager.OverlayState.ACTING, "Preview · Clicking", android.view.Display.DEFAULT_DISPLAY, 5000L);
            if (!running) stopSelfAfterDelay(5300L);
            return START_NOT_STICKY;
        }
        if (ACTION_TEST_CAPTURE.equals(action)) {
            applyOverlayStyleFromPrefs();
            overlayManager.showCaptureFlash("Capturing screen", android.view.Display.DEFAULT_DISPLAY);
            if (!running) stopSelfAfterDelay(2200L);
            return START_NOT_STICKY;
        }
        if (ACTION_DEMO_SHOWCASE.equals(action)) {
            applyOverlayStyleFromPrefs();
            overlayManager.showDemoShowcase(android.view.Display.DEFAULT_DISPLAY);
            if (!running) stopSelfAfterDelay(7000L);
            return START_NOT_STICKY;
        }
        if (ACTION_REFRESH_OVERLAY.equals(action)) {
            applyOverlayStyleFromPrefs();
            String mode = getPrefs().getString(KEY_OVERLAY_MODE, "auto");
            if ("always".equals(mode) && running) {
                overlayManager.showState(ControlOverlayManager.OverlayState.THINKING, "Thinking…", android.view.Display.DEFAULT_DISPLAY, 0L);
            } else if ("off".equals(mode) || !running) {
                overlayManager.hide();
            }
            return START_STICKY;
        }
        if (ACTION_REVOKE_CONTROL_SESSION.equals(action)) {
            revokeControlSession();
            return START_STICKY;
        }
        if (ACTION_TEST_CONTROL_PROMPT.equals(action)) {
            overlayManager.showControlApprovalPrompt(
                "Preview · Tap screen",
                "adb shell input tap 540 1200",
                android.view.Display.DEFAULT_DISPLAY,
                decision -> {
                    if ("allow_session".equals(decision)) {
                        controlSessionAllowUntilMs = System.currentTimeMillis() + 5L * 60L * 1000L;
                    }
                }
            );
            if (!running) stopSelfAfterDelay(32_000L);
            return START_NOT_STICKY;
        }

        String deviceName = intent != null && intent.hasExtra(EXTRA_DEVICE_NAME)
            ? intent.getStringExtra(EXTRA_DEVICE_NAME)
            : EngineManager.getDefaultDeviceName(this);
        String adbPort = intent != null && intent.hasExtra(EXTRA_ADB_PORT)
            ? intent.getStringExtra(EXTRA_ADB_PORT)
            : "5555";

        String wsMode = getPrefs().getString(KEY_WORKSPACE_MODE, "hub");
        String notifText = "hub".equals(wsMode)
            ? "Native Desktop Hub active · " + deviceName
            : "Native Agent active · " + deviceName;
        startForeground(NOTIF_ID, buildNotification(notifText));
        applyOverlayStyleFromPrefs();
        if ("always".equals(getPrefs().getString(KEY_OVERLAY_MODE, "auto"))) {
            overlayManager.showState(ControlOverlayManager.OverlayState.THINKING, "Thinking…", android.view.Display.DEFAULT_DISPLAY, 0L);
        }
        startDaemon(deviceName, adbPort);
        return START_STICKY;
    }

    private SharedPreferences getPrefs() {
        return getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
    }

    private void applyOverlayStyleFromPrefs() {
        if (overlayManager == null) return;
        SharedPreferences p = getPrefs();
        String colorHex = p.getString(KEY_OVERLAY_COLOR, "#8B5CF6");
        int color;
        try {
            color = Color.parseColor(colorHex);
        } catch (Exception e) {
            color = Color.parseColor("#8B5CF6");
        }
        int thickness = p.getInt(KEY_OVERLAY_THICKNESS, 5);
        boolean showPill = p.getBoolean(KEY_OVERLAY_PILL, true);
        String spinDir = p.getString(KEY_OVERLAY_SPIN, "auto");
        boolean alwaysOn = "always".equals(p.getString(KEY_OVERLAY_MODE, "auto"));
        overlayManager.updateStyle(color, thickness, showPill, spinDir, alwaysOn);
    }

    private void stopSelfAfterDelay(long delayMs) {
        new Thread(() -> {
            try { Thread.sleep(delayMs); } catch (InterruptedException ignored) {}
            if (!running) {
                stopSelf();
            }
        }).start();
    }

    private void startOverlayHttpServer() {
        if (overlayServerThread != null) return;
        overlayServerThread = new Thread(() -> {
            try {
                overlayServer = new ServerSocket(OVERLAY_PORT, 32, InetAddress.getByName("127.0.0.1"));
                while (!Thread.currentThread().isInterrupted() && overlayServer != null && !overlayServer.isClosed()) {
                    try {
                        final Socket client = overlayServer.accept();
                        new Thread(() -> handleHttpClient(client)).start();
                    } catch (Exception ignored) {}
                }
            } catch (Exception ignored) {}
        });
        overlayServerThread.start();
    }

    private void handleHttpClient(Socket client) {
        try (Socket c = client) {
            c.setSoTimeout(3000);
            BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream()));
            String reqLine = br.readLine();
            String body = "ok";
            if (reqLine != null) {
                body = handleOverlayRequest(reqLine);
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            OutputStream out = c.getOutputStream();
            String header = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: " + bytes.length + "\r\nConnection: close\r\n\r\n";
            out.write(header.getBytes(StandardCharsets.UTF_8));
            out.write(bytes);
            out.flush();
        } catch (Exception ignored) {}
    }

    private String handleOverlayRequest(String reqLine) {
        String path = reqLine;
        int sp1 = reqLine.indexOf(' ');
        if (sp1 > 0) {
            int sp2 = reqLine.indexOf(' ', sp1 + 1);
            path = sp2 > sp1 ? reqLine.substring(sp1 + 1, sp2) : reqLine.substring(sp1 + 1);
        }
        // Handle native xdg-open / browser launch requests
        if (path.startsWith("/open")) {
            String targetUrl = parseStringQueryParam(path, "url", "");
            if (targetUrl.startsWith("https://") || targetUrl.startsWith("http://")) {
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(targetUrl));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Exception ignored) {}
            }
            return "ok";
        }
        // MCP-style Phone Control authorization endpoint
        if (path.startsWith("/control/authorize")) {
            String ctrlMode = getPrefs().getString(KEY_PHONE_CONTROL_MODE, "full");
            if ("off".equals(ctrlMode)) return "DENY";
            if ("full".equals(ctrlMode)) return "ALLOW";
            if (isControlSessionActive()) return "ALLOW";
            if (overlayManager == null) return "DENY";

            String actionLabel = parseStringQueryParam(path, "action", "Control device");
            String cmdPreview = parseStringQueryParam(path, "cmd", "adb command");
            int displayId = parseIntQueryParam(path, "display",
                parseIntQueryParam(path, "displayId", android.view.Display.DEFAULT_DISPLAY));
            if (displayId < 0 || displayId > 1000) {
                displayId = overlayManager.getTargetDisplayId();
            }

            final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            final String[] result = new String[] { "DENY" };
            overlayManager.showControlApprovalPrompt(actionLabel, cmdPreview, displayId, decision -> {
                if ("allow_once".equals(decision)) {
                    result[0] = "ALLOW";
                } else if ("allow_session".equals(decision)) {
                    controlSessionAllowUntilMs = System.currentTimeMillis() + 5L * 60L * 1000L;
                    result[0] = "ALLOW";
                } else {
                    result[0] = "DENY";
                }
                latch.countDown();
            });
            try {
                latch.await(32, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {}
            return result[0];
        }
        if (overlayManager == null) return "ok";
        String mode = getPrefs().getString(KEY_OVERLAY_MODE, "auto");
        if ("off".equals(mode)) {
            overlayManager.hide();
            return "ok";
        }
        if (path.startsWith("/overlay/off")) {
            if ("auto".equals(mode)) {
                overlayManager.hide();
            }
            return "ok";
        }
        if (path.startsWith("/overlay/suspend")) {
            int ms = parseIntQueryParam(path, "ms", 4000);
            overlayManager.suspendForCapture(ms);
            return "ok";
        }
        if (path.startsWith("/overlay/touchpause")) {
            int ms = parseIntQueryParam(path, "ms", 700);
            overlayManager.pausePillTouch(ms);
            return "ok";
        }

        int displayId = parseIntQueryParam(path, "display",
            parseIntQueryParam(path, "displayId", android.view.Display.DEFAULT_DISPLAY));
        if (displayId < 0 || displayId > 1000) {
            displayId = overlayManager.getTargetDisplayId();
        }

        if (path.startsWith("/overlay/demo")) {
            applyOverlayStyleFromPrefs();
            overlayManager.showDemoShowcase(displayId);
            return "ok";
        }
        if (path.startsWith("/overlay/capture") || path.startsWith("/overlay/blink")) {
            if (getPrefs().getBoolean(KEY_OVERLAY_CAPTURE_FLASH, true)) {
                String label = parseStringQueryParam(path, "label", "Capturing screen");
                applyOverlayStyleFromPrefs();
                overlayManager.showCaptureFlash(label, displayId);
            }
            return "ok";
        }
        if (path.startsWith("/overlay/thinking") || path.startsWith("/overlay/idle")) {
            String label = parseStringQueryParam(path, "label", "Thinking…");
            applyOverlayStyleFromPrefs();
            long duration = "always".equals(mode) ? 0L : 8000L;
            overlayManager.showState(ControlOverlayManager.OverlayState.THINKING, label, displayId, duration);
            return "ok";
        }
        if (path.startsWith("/overlay/on")) {
            String label = parseStringQueryParam(path, "label", "Controlling screen");
            String stateParam = parseStringQueryParam(path, "state", "acting");
            ControlOverlayManager.OverlayState state = "thinking".equalsIgnoreCase(stateParam) || "idle".equalsIgnoreCase(stateParam)
                ? ControlOverlayManager.OverlayState.THINKING
                : ControlOverlayManager.OverlayState.ACTING;
            applyOverlayStyleFromPrefs();
            long duration = "always".equals(mode) ? 0L : 8000L;
            overlayManager.showState(state, label, displayId, duration);
        }
        return "ok";
    }

    private String parseStringQueryParam(String path, String key, String fallback) {
        int qMark = path.indexOf('?');
        if (qMark < 0) return fallback;
        String query = path.substring(qMark + 1);
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).equals(key)) {
                String raw = pair.substring(eq + 1);
                try {
                    return URLDecoder.decode(raw, "UTF-8");
                } catch (Exception ignored) {
                    return raw;
                }
            }
        }
        return fallback;
    }

    private int parseIntQueryParam(String path, String key, int fallback) {
        String val = parseStringQueryParam(path, key, "");
        if (val.isEmpty()) return fallback;
        try {
            return Integer.parseInt(val.replaceAll("[^0-9-]", ""));
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private synchronized void startDaemon(String deviceName, String adbPort) {
        boolean anyAlive = (hubProcess != null && hubProcess.isAlive())
            || (remoteProcess != null && remoteProcess.isAlive());
        if (running && anyAlive) {
            broadcastStatus(true);
            if (currentHubUrl != null) {
                broadcastHubReady(currentHubUrl);
            }
            return;
        }
        destroyProcesses();
        stopRequested = false;
        running = true;
        currentHubUrl = null;
        broadcastStatus(true);

        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PocketAGY::DaemonWakeLock");
                wakeLock.acquire(10 * 60 * 60 * 1000L);
            }
        } catch (Exception ignored) {}

        final String safeName = deviceName.replace("'", "").replace("\"", "");
        final String safePort = sanitizePort(adbPort);
        final SharedPreferences prefs = getPrefs();
        final String wsMode = prefs.getString(KEY_WORKSPACE_MODE, "hub");
        final boolean startLocalHub = "hub".equals(wsMode);
        final boolean startRemotePc = !"hub".equals(wsMode) || prefs.getBoolean(KEY_ENABLE_REMOTE_PC, true);

        hubWorkerThread = new Thread(() -> {
            try (FileOutputStream logOut = new FileOutputStream(EngineManager.getLogFile(this), false)) {
                try {
                    EngineManager.writePhoneMemory(this, safeName, safePort);
                    EngineManager.installAdbOverlayWrapper(this);
                    EngineManager.installAndroidHelpers(this);
                    EngineManager.installAndroidSkills(this);
                    EngineManager.syncCliSettings(
                        this,
                        prefs.getString(KEY_TOOL_PERMISSION, "request-review"),
                        prefs.getString(KEY_AGENT_MODE, ""),
                        prefs.getString(KEY_ARTIFACT_POLICY, "asks-for-review"),
                        prefs.getBoolean(KEY_ALLOW_NON_WORKSPACE, false)
                    );
                    appendLog(logOut, "Pocket AGY v2.2 Native synced helpers, bash shim, 6 skills & settings for " + safeName);
                } catch (Exception memEx) {
                    appendLog(logOut, "WARN: startup sync failed: " + memEx.getMessage());
                }

                // Reconnect native self-ADB cleanly before launching Hub/Remote
                try {
                    EngineManager.runNativeAndCapture(
                        this,
                        "adb connect 127.0.0.1:" + safePort + " >/dev/null 2>&1 || true; " +
                        (!"5555".equals(safePort) ? "adb connect 127.0.0.1:5555 >/dev/null 2>&1 || true; " : "") +
                        "true"
                    );
                } catch (Exception ignored) {}

                if (startRemotePc) {
                    launchRemoteControlWorker(safeName);
                }

                if (startLocalHub) {
                    // Auto-heal watchdog loop: restarts Local Desktop Hub if it crashes unexpectedly
                    int restarts = 0;
                    while (!stopRequested && restarts < 5) {
                        appendLog(logOut, "Starting Bare-Metal Local Hub on 127.0.0.1:" + HUB_PORT + " (attempt " + (restarts + 1) + ")...");
                        Process localHub = EngineManager.createNativeProcess(
                            this,
                            "exec agy --hub --hub-port " + HUB_PORT
                        ).start();
                        hubProcess = localHub;

                        try (BufferedReader br = new BufferedReader(new InputStreamReader(localHub.getInputStream()))) {
                            String line;
                            while ((line = br.readLine()) != null) {
                                appendLog(logOut, "[hub] " + line);
                                Matcher m = HUB_URL_PATTERN.matcher(line);
                                if (m.find()) {
                                    String rawUrl = m.group(1).replace("http://localhost:", "http://127.0.0.1:");
                                    currentHubUrl = rawUrl;
                                    restarts = 0;
                                    broadcastHubReady(rawUrl);
                                }
                            }
                        }
                        int exitCode = localHub.waitFor();
                        appendLog(logOut, "[hub] exited with code " + exitCode);
                        if (stopRequested) break;
                        restarts++;
                        try { Thread.sleep(2500L); } catch (InterruptedException ie) { break; }
                    }
                } else {
                    if (remoteWorkerThread != null) {
                        remoteWorkerThread.join();
                    }
                }
            } catch (Exception e) {
                appendLogSafe("INFO: " + e.getMessage());
            } finally {
                if (stopRequested || ((hubProcess == null || !hubProcess.isAlive()) && (remoteProcess == null || !remoteProcess.isAlive()))) {
                    running = false;
                    currentHubUrl = null;
                    if (overlayManager != null) overlayManager.hide();
                    broadcastStatus(false);
                }
            }
        });
        hubWorkerThread.start();
    }

    private void launchRemoteControlWorker(final String safeName) {
        remoteWorkerThread = new Thread(() -> {
            int restarts = 0;
            while (!stopRequested && restarts < 4) {
                Process localRemote = null;
                try {
                    String cmd =
                        "agy remote-control start --name '" + safeName + "' >/dev/null 2>&1 || true; " +
                        "if [ -f \"$HOME/.gemini/antigravity-cli/antigravity-cli-daemon.pid\" ]; then " +
                        "  kill $(cat \"$HOME/.gemini/antigravity-cli/antigravity-cli-daemon.pid\") 2>/dev/null || true; " +
                        "  sleep 1; " +
                        "fi; " +
                        "exec agy remote-control serve";
                    localRemote = EngineManager.createNativeProcess(this, cmd).start();
                    remoteProcess = localRemote;
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(localRemote.getInputStream()))) {
                        String line;
                        while ((line = br.readLine()) != null) {
                            appendLogSafe("[remote] " + line);
                        }
                    }
                    localRemote.waitFor();
                    if (stopRequested) break;
                    restarts++;
                    try { Thread.sleep(3000L); } catch (InterruptedException ie) { break; }
                } catch (Exception e) {
                    appendLogSafe("[remote] " + e.getMessage());
                    break;
                } finally {
                    if (remoteProcess == localRemote) {
                        remoteProcess = null;
                    }
                }
            }
        });
        remoteWorkerThread.start();
    }

    private static String sanitizePort(String port) {
        String safe = port != null ? port.replaceAll("[^0-9]", "") : "";
        return (safe.isEmpty() || safe.length() > 5) ? "5555" : safe;
    }

    private static synchronized void appendLog(FileOutputStream out, String line) {
        try {
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (Exception ignored) {}
    }

    private synchronized void appendLogSafe(String line) {
        try (FileOutputStream logOut = new FileOutputStream(EngineManager.getLogFile(this), true)) {
            logOut.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    private void destroyProcesses() {
        if (hubProcess != null) {
            try { hubProcess.destroyForcibly(); } catch (Exception ignored) {}
            hubProcess = null;
        }
        if (remoteProcess != null) {
            try { remoteProcess.destroyForcibly(); } catch (Exception ignored) {}
            remoteProcess = null;
        }
    }

    private synchronized void stopDaemon() {
        stopRequested = true;
        running = false;
        currentHubUrl = null;
        if (overlayManager != null) {
            overlayManager.hide();
        }
        destroyProcesses();
        if (wakeLock != null && wakeLock.isHeld()) {
            try { wakeLock.release(); } catch (Exception ignored) {}
        }
        broadcastStatus(false);
    }

    private void broadcastStatus(boolean isRunning) {
        Intent i = new Intent(ACTION_STATUS);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_RUNNING, isRunning);
        sendBroadcast(i);
    }

    private void broadcastHubReady(String url) {
        Intent i = new Intent(ACTION_HUB_READY);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_HUB_URL, url);
        sendBroadcast(i);
    }

    private Notification buildNotification(String text) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "Pocket AGY Local Daemon", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }

        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? new Notification.Builder(this, CHANNEL_ID)
            : new Notification.Builder(this);

        return b.setContentTitle("Pocket AGY v2.3 Native")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentIntent(pi)
            .setOngoing(true)
            .build();
    }

    @Override
    public void onDestroy() {
        if (connectivityManager != null && networkCallback != null) {
            try { connectivityManager.unregisterNetworkCallback(networkCallback); } catch (Exception ignored) {}
            networkCallback = null;
        }
        if (overlayServer != null) {
            try { overlayServer.close(); } catch (Exception ignored) {}
            overlayServer = null;
        }
        if (overlayServerThread != null) {
            overlayServerThread.interrupt();
            overlayServerThread = null;
        }
        stopDaemon();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
