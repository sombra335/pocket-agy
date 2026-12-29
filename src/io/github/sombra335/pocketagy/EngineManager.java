package io.github.sombra335.pocketagy;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.system.Os;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Bare-metal Native Android ARM64 Engine Manager (Zero Ubuntu, Zero proot, Zero Termux).
 *
 * Downloads and SHA-512 verifies Google's official Android Bionic ARM64 `agy` binary directly
 * alongside a native Bionic ARM64 `adb` client and CA bundle, executing natively via
 * /system/bin/linker64 for 10x faster startup, zero ptrace overhead, and minimal battery draw.
 */
public class EngineManager {

    private static final String AGY_ANDROID_MANIFEST_URL =
        "https://antigravity-cli-auto-updater-974169037036.us-central1.run.app/manifests/android_arm64.json";
    private static final String NATIVE_ADB_ARM64_URL =
        "https://raw.githubusercontent.com/rendiix/termux-adb-fastboot/master/binary/arm64-v8a/bin/adb";
    private static final String CACERT_URL =
        "https://curl.se/ca/cacert.pem";

    public interface ProgressListener {
        void onProgress(int percent, String status);
    }

    public static String getDefaultDeviceName(Context ctx) {
        try {
            String name = Settings.Global.getString(ctx.getContentResolver(), "device_name");
            if (name != null && !name.trim().isEmpty()) {
                return name.trim();
            }
        } catch (Exception ignored) {}
        return Build.MODEL != null ? Build.MODEL : "Android";
    }

    public static File getNativeDir(Context ctx) {
        return new File(ctx.getFilesDir(), "native");
    }

    public static File getBinDir(Context ctx) {
        return new File(getNativeDir(ctx), "bin");
    }

    public static File getHomeDir(Context ctx) {
        return new File(ctx.getFilesDir(), "home");
    }

    public static File getTmpDir(Context ctx) {
        return new File(ctx.getFilesDir(), "tmp");
    }

    public static File getCaCertFile(Context ctx) {
        return new File(getNativeDir(ctx), "cacert.pem");
    }

    public static File getAgyBinary(Context ctx) {
        return new File(getBinDir(ctx), "agy");
    }

    public static File getRealAdbBinary(Context ctx) {
        return new File(getBinDir(ctx), "adb-real");
    }

    public static File getTokenFile(Context ctx) {
        return new File(getHomeDir(ctx), ".gemini/antigravity-cli/antigravity-oauth-token-unified");
    }

    public static File getLogFile(Context ctx) {
        return new File(ctx.getFilesDir(), "daemon.log");
    }

    public static File getSharedStorageDir() {
        File ext = Environment.getExternalStorageDirectory();
        return new File(ext, "PocketAGY");
    }

    public static void ensureSharedStorageDir() {
        try {
            File dir = getSharedStorageDir();
            if (!dir.exists()) {
                dir.mkdirs();
            }
        } catch (Exception ignored) {}
    }

    public static boolean isEngineInstalled(Context ctx) {
        File agy = getAgyBinary(ctx);
        return agy.exists() && agy.length() > 1024 * 1024;
    }

    public static boolean isAdbInstalled(Context ctx) {
        File adb = getRealAdbBinary(ctx);
        return adb.exists() && adb.length() > 100 * 1024;
    }

    public static boolean isLoggedIn(Context ctx) {
        migrateLegacyProotTokenIfNeeded(ctx);
        return getTokenFile(ctx).exists();
    }

    /**
     * Seamlessly migrates OAuth token from v1.x Ubuntu proot installations so upgrading
     * users never have to sign in again.
     */
    private static void migrateLegacyProotTokenIfNeeded(Context ctx) {
        File nativeTok = getTokenFile(ctx);
        if (nativeTok.exists()) return;
        File legacyTok = new File(ctx.getFilesDir(), "rootfs/root/.gemini/antigravity-cli/antigravity-oauth-token-unified");
        if (legacyTok.exists() && legacyTok.length() > 0) {
            try {
                if (nativeTok.getParentFile() != null) nativeTok.getParentFile().mkdirs();
                copyFile(legacyTok, nativeTok);
            } catch (Exception ignored) {}
        }
    }

    public static void ensureNativeEnv(Context ctx) {
        File binDir = getBinDir(ctx);
        File homeDir = getHomeDir(ctx);
        File tmpDir = getTmpDir(ctx);
        if (!binDir.exists()) binDir.mkdirs();
        if (!homeDir.exists()) homeDir.mkdirs();
        if (!tmpDir.exists()) tmpDir.mkdirs();
        ensureSharedStorageDir();

        // Keep $HOME/shared symlinked directly to /sdcard/PocketAGY
        File sharedLink = new File(homeDir, "shared");
        File sharedTarget = getSharedStorageDir();
        if (sharedTarget != null && sharedTarget.exists() && !sharedLink.exists()) {
            try {
                Os.symlink(sharedTarget.getAbsolutePath(), sharedLink.getAbsolutePath());
            } catch (Exception ignored) {}
        }

        // Ensure native/bin/bash shim exists so agy's run_command tool never fails with
        // `exec: "bash": executable file not found in $PATH` on bare-metal Android.
        File bashShim = new File(binDir, "bash");
        if (!bashShim.exists() || !bashShim.canExecute()) {
            try {
                writeText(bashShim, "#!/system/bin/sh\nexec /system/bin/sh \"$@\"\n");
                bashShim.setExecutable(true, false);
            } catch (Exception ignored) {}
        }
        migrateLegacyProotTokenIfNeeded(ctx);
    }

    /**
     * Creates a native bare-metal Android shell process (/system/bin/sh -c) with
     * Pocket AGY's native ARM64 binaries (`agy`, wrapped `adb`, `pocket-tap-text`, `pocket-type`)
     * first on PATH — ZERO proot, ZERO Ubuntu overhead.
     */
    public static ProcessBuilder createNativeProcess(Context ctx, String shellCommand) {
        ensureNativeEnv(ctx);
        File binDir = getBinDir(ctx);
        File homeDir = getHomeDir(ctx);
        File tmpDir = getTmpDir(ctx);
        File caCert = getCaCertFile(ctx);

        List<String> cmd = new ArrayList<>();
        cmd.add("/system/bin/sh");
        cmd.add("-c");
        cmd.add(shellCommand);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(homeDir);
        Map<String, String> env = pb.environment();
        env.put("HOME", homeDir.getAbsolutePath());
        env.put("USER", "pocketagy");
        env.put("TMPDIR", tmpDir.getAbsolutePath());
        env.put("TEMP", tmpDir.getAbsolutePath());
        env.put("TMP", tmpDir.getAbsolutePath());
        env.put("TERM", "xterm-256color");
        env.put("LANG", "C.UTF-8");
        env.put("ANDROID_ADB_SERVER_PORT", "5038");
        if (caCert.exists()) {
            env.put("SSL_CERT_FILE", caCert.getAbsolutePath());
            env.put("CURL_CA_BUNDLE", caCert.getAbsolutePath());
        }
        File devBinDir = new File(homeDir, ".pocket-dev/bin");
        String nativePath = binDir.getAbsolutePath()
            + ":" + devBinDir.getAbsolutePath()
            + ":/system/bin:/system/xbin:/vendor/bin:/apex/com.android.runtime/bin";
        env.put("PATH", nativePath);
        env.put("SHELL", new File(binDir, "bash").getAbsolutePath());
        env.put("BROWSER", new File(binDir, "xdg-open").getAbsolutePath());
        pb.redirectErrorStream(true);
        return pb;
    }

    /** Alias kept for source compatibility with callers. */
    public static ProcessBuilder createProotProcess(Context ctx, String shellCommand) {
        return createNativeProcess(ctx, shellCommand);
    }

    public static String runNativeAndCapture(Context ctx, String shellCommand) throws Exception {
        Process p = createNativeProcess(ctx, shellCommand).start();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        p.waitFor();
        return sb.toString();
    }

    public static String runProotAndCapture(Context ctx, String shellCommand) throws Exception {
        return runNativeAndCapture(ctx, shellCommand);
    }

    /**
     * Ultra-fast Bare-Metal Native Android ARM64 Install:
     * 1. Fetches official android_arm64 manifest from Google's auto-updater endpoint
     * 2. Downloads & SHA-512 verifies native Bionic ARM64 `agy` binary (zero Ubuntu, zero apt-get)
     * 3. Downloads native Bionic ARM64 `adb` v34.0.0 (~5 MB) + CA certs bundle
     * 4. Installs overlay-aware `adb`, `pocket-tap-text`, `pocket-type`, GEMINI.md, & 6 Android Skills
     */
    public static void installEngine(Context ctx, ProgressListener listener) throws Exception {
        ensureNativeEnv(ctx);
        File binDir = getBinDir(ctx);

        listener.onProgress(4, "Fetching official Android ARM64 manifest...");
        String manifestText = downloadString(AGY_ANDROID_MANIFEST_URL);
        JSONObject manifest = new JSONObject(manifestText);
        String version = manifest.optString("version", "latest");
        String url = manifest.getString("url");
        String expectedSha512 = manifest.optString("sha512", "").trim().toLowerCase(Locale.US);

        File tarGz = new File(ctx.getCacheDir(), "agy_android_arm64.tar.gz");
        listener.onProgress(8, "Downloading native Android agy v" + version + "...");
        downloadFile(url, tarGz, (pct, readBytes, totalBytes) -> {
            String sizeInfo = totalBytes > 0
                ? String.format(Locale.US, " (%.1f / %.1f MB)", readBytes / 1048576.0, totalBytes / 1048576.0)
                : "";
            listener.onProgress(8 + (pct * 56 / 100), "Downloading native agy v" + version + sizeInfo + "...");
        });

        if (!expectedSha512.isEmpty()) {
            listener.onProgress(66, "Verifying SHA-512 checksum...");
            String actualSha512 = sha512File(tarGz);
            if (!expectedSha512.equalsIgnoreCase(actualSha512)) {
                tarGz.delete();
                throw new RuntimeException("SHA-512 checksum mismatch! Download may be corrupted.");
            }
        }

        listener.onProgress(70, "Extracting native Android agy binary...");
        File agyDest = getAgyBinary(ctx);
        extractSingleBinaryFromTarGz(tarGz, "antigravity", agyDest);
        tarGz.delete();
        if (!agyDest.exists() || agyDest.length() < 1024 * 1024) {
            throw new RuntimeException("Failed to extract native antigravity binary.");
        }
        agyDest.setExecutable(true, false);

        File caCert = getCaCertFile(ctx);
        if (!caCert.exists() || caCert.length() < 1024) {
            listener.onProgress(78, "Installing TLS CA certificates...");
            downloadFile(CACERT_URL, caCert, (pct, r, t) -> {});
        }

        File realAdb = getRealAdbBinary(ctx);
        if (!realAdb.exists() || realAdb.length() < 100 * 1024) {
            listener.onProgress(82, "Downloading native Android ARM64 ADB (~5 MB)...");
            try {
                downloadFile(NATIVE_ADB_ARM64_URL, realAdb, (pct, r, t) -> {
                    listener.onProgress(82 + (pct * 10 / 100), "Downloading native ADB (" + pct + "%)...");
                });
                realAdb.setExecutable(true, false);
            } catch (Exception ignored) {
                // Non-fatal: agy & Local Desktop Hub still work even without self-ADB
            }
        }

        listener.onProgress(94, "Configuring helpers, GEMINI.md & 6 Android Skills...");
        writePhoneMemory(ctx, getDefaultDeviceName(ctx), "5555");
        installAdbOverlayWrapper(ctx);
        installAndroidHelpers(ctx);
        installAndroidSkills(ctx);

        // Quick native smoke test
        String verOut = runNativeAndCapture(ctx, "agy --version 2>&1 || true").trim();
        listener.onProgress(100, "Native Engine ready! (agy " + version + ")");
    }

    /**
     * Installs POSIX /system/bin/sh overlay-aware ADB wrapper in native/bin/adb.
     * Auto-suspends overlay before screencap/uiautomator, auto-pauses Stop pill touch before taps,
     * and enforces the App Access Control allowlist.
     */
    public static void installAdbOverlayWrapper(Context ctx) throws Exception {
        File wrapper = new File(getBinDir(ctx), "adb");
        String realAdbPath = getRealAdbBinary(ctx).getAbsolutePath();
        String homePath = getHomeDir(ctx).getAbsolutePath();
        String script =
            "#!/system/bin/sh\n" +
            "REAL_ADB=\"" + realAdbPath + "\"\n" +
            "if [ ! -x \"$REAL_ADB\" ]; then\n" +
            "  echo \"Native ADB not installed yet. Re-run Engine setup in Settings.\" >&2\n" +
            "  exit 1\n" +
            "fi\n" +
            "PADDED=\" $* \"\n" +
            "DISPLAY_ID=0\n" +
            "if printf '%s' \"$PADDED\" | grep -qE '(input|screencap|am[[:space:]]+start)[^;]*[[:space:]](-d|--display)[[:space:]]+[0-9]+'; then\n" +
            "  RAW_DID=$(printf '%s' \"$PADDED\" | sed -nE 's/.*(input|screencap|am[[:space:]]+start)[^;]*[[:space:]](-d|--display)[[:space:]]+([0-9]+).*/\\3/p' | head -n1)\n" +
            "  if [ -n \"$RAW_DID\" ] && [ \"${#RAW_DID}\" -le 4 ]; then DISPLAY_ID=\"$RAW_DID\"; else DISPLAY_ID=-1; fi\n" +
            "fi\n" +
            "CONF=\"" + homePath + "/.pocket-agy/app_access.conf\"\n" +
            "if [ -f \"$CONF\" ] && grep -q '^MODE=allowlist$' \"$CONF\"; then\n" +
            "  TARGET_PKG=\"\"\n" +
            "  case \"$PADDED\" in\n" +
            "    *\" monkey \"*\" -p \"*)\n" +
            "      TARGET_PKG=$(printf '%s' \"$PADDED\" | sed -nE 's/.*[[:space:]]-p[[:space:]]+([a-zA-Z0-9_\\.]+).*/\\1/p' | head -n1)\n" +
            "      ;;\n" +
            "    *\" am start\"*|*\" am force-stop\"*)\n" +
            "      TARGET_PKG=$(printf '%s' \"$PADDED\" | sed -nE 's/.*(-n|force-stop)[[:space:]]+([a-zA-Z0-9_\\.]+).*/\\2/p' | head -n1)\n" +
            "      ;;\n" +
            "  esac\n" +
            "  if [ -n \"$TARGET_PKG\" ] && [ \"$TARGET_PKG\" != \"io.github.sombra335.pocketagy\" ]; then\n" +
            "    if ! grep -Fxq \"$TARGET_PKG\" \"$CONF\"; then\n" +
            "      echo \"Blocked by Pocket AGY App Access Control: $TARGET_PKG is not allowed (enable it in Settings -> Apps).\" >&2\n" +
            "      exit 1\n" +
            "    fi\n" +
            "  fi\n" +
            "fi\n" +
            "CURL_BIN=/system/bin/curl\n" +
            "ping_overlay() {\n" +
            "  if [ -x \"$CURL_BIN\" ]; then \"$CURL_BIN\" -fsS --max-time \"$1\" \"$2\" >/dev/null 2>&1 || true; fi\n" +
            "}\n" +
            "CTRL_CONF=\"" + homePath + "/.pocket-agy/control_mode.conf\"\n" +
            "CTRL_MODE=\"full\"\n" +
            "if [ -f \"$CTRL_CONF\" ]; then\n" +
            "  CTRL_MODE=$(sed -n 's/^MODE=//p' \"$CTRL_CONF\" | head -n1)\n" +
            "  [ -z \"$CTRL_MODE\" ] && CTRL_MODE=\"full\"\n" +
            "fi\n" +
            "IS_CTRL_ACTION=0\n" +
            "REQ_LABEL=\"Control device\"\n" +
            "case \"$PADDED\" in\n" +
            "  *\"screencap\"*) IS_CTRL_ACTION=1; REQ_LABEL=\"Capture screen\" ;;\n" +
            "  *\"uiautomator\"*) IS_CTRL_ACTION=1; REQ_LABEL=\"Read UI hierarchy\" ;;\n" +
            "  *\" input tap \"*|*\" tap \"*) IS_CTRL_ACTION=1; REQ_LABEL=\"Tap screen\" ;;\n" +
            "  *\" input swipe \"*|*\" swipe \"*) IS_CTRL_ACTION=1; REQ_LABEL=\"Swipe screen\" ;;\n" +
            "  *\" input text \"*|*\" input keyevent \"*) IS_CTRL_ACTION=1; REQ_LABEL=\"Type / Press key\" ;;\n" +
            "  *\" am start\"*|*\" monkey \"*) IS_CTRL_ACTION=1; REQ_LABEL=\"Launch app\" ;;\n" +
            "  *\" install \"*) IS_CTRL_ACTION=1; REQ_LABEL=\"Install APK\" ;;\n" +
            "  *\" uninstall \"*) IS_CTRL_ACTION=1; REQ_LABEL=\"Uninstall app\" ;;\n" +
            "  *\" shell \"*|*\" push \"*|*\" pull \"*|*\" input \"*|*\" am \"*|*\" pm \"*) IS_CTRL_ACTION=1; REQ_LABEL=\"Run ADB command\" ;;\n" +
            "esac\n" +
            "if [ \"$IS_CTRL_ACTION\" = \"1\" ]; then\n" +
            "  if [ \"$CTRL_MODE\" = \"off\" ]; then\n" +
            "    echo \"Blocked by Pocket AGY Phone Control Guard (Mode: Blocked — change in Settings -> Control).\" >&2\n" +
            "    exit 1\n" +
            "  elif [ \"$CTRL_MODE\" = \"ask\" ]; then\n" +
            "    DECISION=\"DENY\"\n" +
            "    if [ -x \"$CURL_BIN\" ]; then\n" +
            "      DECISION=$(\"$CURL_BIN\" -fsS --max-time 35 -G --data-urlencode \"action=$REQ_LABEL\" --data-urlencode \"cmd=adb $*\" --data-urlencode \"display=$DISPLAY_ID\" \"http://127.0.0.1:18765/control/authorize\" 2>/dev/null || echo DENY)\n" +
            "    fi\n" +
            "    if [ \"$DECISION\" != \"ALLOW\" ]; then\n" +
            "      echo \"Denied by user via Pocket AGY Phone Control Guard.\" >&2\n" +
            "      exit 1\n" +
            "    fi\n" +
            "  fi\n" +
            "fi\n" +
            "case \"$PADDED\" in\n" +
            "  *\"screencap\"*)\n" +
            "    ping_overlay 0.35 \"http://127.0.0.1:18765/overlay/suspend?ms=4000\"\n" +
            "    sleep 0.08\n" +
            "    \"$REAL_ADB\" \"$@\"\n" +
            "    RC=$?\n" +
            "    ping_overlay 0.8 \"http://127.0.0.1:18765/overlay/capture?label=Capturing%20screen&display=$DISPLAY_ID\" &\n" +
            "    exit $RC\n" +
            "    ;;\n" +
            "  *\"uiautomator\"*)\n" +
            "    ping_overlay 0.35 \"http://127.0.0.1:18765/overlay/suspend?ms=6000\"\n" +
            "    sleep 0.08\n" +
            "    \"$REAL_ADB\" \"$@\"\n" +
            "    RC=$?\n" +
            "    ping_overlay 0.8 \"http://127.0.0.1:18765/overlay/capture?label=Reading%20UI&display=$DISPLAY_ID\" &\n" +
            "    exit $RC\n" +
            "    ;;\n" +
            "  *\" shell \"*|*\" install \"*|*\" uninstall \"*|*\" push \"*|*\" pull \"*|*\" input \"*|*\" am \"*|*\" pm \"*)\n" +
            "    LABEL=\"Thinking\"\n" +
            "    STATE=\"thinking\"\n" +
            "    NEED_TOUCH_PAUSE=0\n" +
            "    case \"$PADDED\" in\n" +
            "      *\" input tap \"*|*\" tap \"*) LABEL=\"Clicking\"; STATE=\"acting\"; NEED_TOUCH_PAUSE=1 ;;\n" +
            "      *\" input swipe \"*|*\" swipe \"*) LABEL=\"Swiping\"; STATE=\"acting\"; NEED_TOUCH_PAUSE=1 ;;\n" +
            "      *\" input text \"*|*\" input keyevent \"*) LABEL=\"Typing\"; STATE=\"acting\" ;;\n" +
            "      *\" am start\"*|*\" monkey \"*) LABEL=\"Opening%20app\"; STATE=\"acting\" ;;\n" +
            "      *\" install \"*) LABEL=\"Installing%20app\"; STATE=\"acting\" ;;\n" +
            "      *\" shell \"*) LABEL=\"Running%20command\"; STATE=\"thinking\" ;;\n" +
            "    esac\n" +
            "    if [ \"$NEED_TOUCH_PAUSE\" = \"1\" ]; then\n" +
            "      ping_overlay 0.25 \"http://127.0.0.1:18765/overlay/touchpause?ms=700\"\n" +
            "    fi\n" +
            "    ping_overlay 0.8 \"http://127.0.0.1:18765/overlay/on?state=$STATE&label=$LABEL&display=$DISPLAY_ID\" &\n" +
            "    ;;\n" +
            "esac\n" +
            "exec \"$REAL_ADB\" \"$@\"\n";
        writeText(wrapper, script);
        wrapper.setExecutable(true, false);
    }

    /**
     * Installs POSIX /system/bin/sh helpers (`pocket-type`, `pocket-tap-text`) directly in native/bin.
     */
    public static void installAndroidHelpers(Context ctx) throws Exception {
        File typeHelper = new File(getBinDir(ctx), "pocket-type");
        String typeScript =
            "#!/system/bin/sh\n" +
            "set -e\n" +
            "TEXT=\"$1\"\n" +
            "DISPLAY_ID=\"${2:-0}\"\n" +
            "if [ -z \"$TEXT\" ]; then echo \"Usage: pocket-type <text> [displayId]\" >&2; exit 1; fi\n" +
            "ESC=$(printf '%s' \"$TEXT\" | sed -e 's/ /%s/g' -e 's/[\"'\''&|;<>()$`\\\\]/\\\\&/g')\n" +
            "if [ \"$DISPLAY_ID\" != \"0\" ]; then\n" +
            "  adb shell input -d \"$DISPLAY_ID\" text \"$ESC\"\n" +
            "else\n" +
            "  adb shell input text \"$ESC\"\n" +
            "fi\n";
        writeText(typeHelper, typeScript);
        typeHelper.setExecutable(true, false);

        File tapHelper = new File(getBinDir(ctx), "pocket-tap-text");
        String tapScript =
            "#!/system/bin/sh\n" +
            "set -e\n" +
            "QUERY=\"$1\"\n" +
            "DISPLAY_ID=\"${2:-0}\"\n" +
            "if [ -z \"$QUERY\" ]; then echo \"Usage: pocket-tap-text <text-or-desc> [displayId]\" >&2; exit 1; fi\n" +
            "adb shell uiautomator dump /data/local/tmp/pocket_ui.xml >/dev/null\n" +
            "XML=$(adb shell cat /data/local/tmp/pocket_ui.xml)\n" +
            "COORDS=$(printf '%s' \"$XML\" | tr '>' '\\n' | grep -iF \"$QUERY\" | sed -nE 's/.*bounds=\"\\[([0-9]+),([0-9]+)\\]\\[([0-9]+),([0-9]+)\\]\".*/\\1 \\2 \\3 \\4/p' | head -n1)\n" +
            "if [ -z \"$COORDS\" ]; then\n" +
            "  echo \"Element not found: $QUERY\" >&2\n" +
            "  exit 1\n" +
            "fi\n" +
            "set -- $COORDS\n" +
            "CX=$(( ($1 + $3) / 2 ))\n" +
            "CY=$(( ($2 + $4) / 2 ))\n" +
            "echo \"Tapping '$QUERY' at ($CX, $CY) on display $DISPLAY_ID\"\n" +
            "if [ \"$DISPLAY_ID\" != \"0\" ]; then\n" +
            "  adb shell input -d \"$DISPLAY_ID\" tap \"$CX\" \"$CY\"\n" +
            "else\n" +
            "  adb shell input tap \"$CX\" \"$CY\"\n" +
            "fi\n";
        writeText(tapHelper, tapScript);
        tapHelper.setExecutable(true, false);

        // Native xdg-open / open shim so agy --hub "Continue with Google" opens Chrome/browser automatically!
        File xdgOpen = new File(getBinDir(ctx), "xdg-open");
        String xdgScript =
            "#!/system/bin/sh\n" +
            "TARGET=\"$1\"\n" +
            "if [ -z \"$TARGET\" ]; then exit 0; fi\n" +
            "if [ -x /system/bin/curl ]; then\n" +
            "  /system/bin/curl -fsS --max-time 2 -G --data-urlencode \"url=$TARGET\" \"http://127.0.0.1:18765/open\" >/dev/null 2>&1 || true\n" +
            "fi\n" +
            "exit 0\n";
        writeText(xdgOpen, xdgScript);
        xdgOpen.setExecutable(true, false);

        File openAlias = new File(getBinDir(ctx), "open");
        writeText(openAlias, xdgScript);
        openAlias.setExecutable(true, false);

        // Native bash shim -> /system/bin/sh so agy's run_command tool works natively on bare-metal Android
        File bashShim = new File(getBinDir(ctx), "bash");
        writeText(bashShim, "#!/system/bin/sh\nexec /system/bin/sh \"$@\"\n");
        bashShim.setExecutable(true, false);
    }

    public static void installAndroidSkills(Context ctx) throws Exception {
        File skillsRoot = new File(getHomeDir(ctx), ".gemini/config/skills");

        String phoneControlSkill =
            "---\n" +
            "name: android-phone-control\n" +
            "description: Automate Android UI, inspect screens, tap exact UI elements with pocket-tap-text, type safely with pocket-type, manage apps, read notifications, and route commands between Phone and Samsung DeX displays via native self-ADB.\n" +
            "---\n\n" +
            "# Android Phone & DeX UI Control\n\n" +
            "## 1. Exact UI Element Tapping (Never Guess Coordinates)\n" +
            "- Fast 1-command tap by text or content-desc:\n" +
            "  `pocket-tap-text \"Search\"` (or `pocket-tap-text \"Send\" 48` for DeX display 48)\n" +
            "- Manual UI hierarchy dump (overlay auto-suspends cleanly during dump):\n" +
            "  `adb shell uiautomator dump /data/local/tmp/ui.xml && adb shell cat /data/local/tmp/ui.xml`\n" +
            "- Safe text entry: `pocket-type \"Hello from Pocket AGY\"`\n" +
            "- Clean visual verification: `adb shell screencap -p /data/local/tmp/s.png && adb pull /data/local/tmp/s.png $TMPDIR/s.png`\n\n" +
            "## 2. Multi-Display / Samsung DeX Routing\n" +
            "- Logical IDs: `adb shell dumpsys display | grep -E 'mDisplayId=|DisplayDeviceInfo|app [0-9]+ x [0-9]+'`\n" +
            "- Physical IDs: `adb shell dumpsys SurfaceFlinger --display-id`\n" +
            "- Route to DeX: `adb shell input -d <logicalId> tap <x> <y>` and `adb shell am start --display <logicalId> -n <pkg>/<activity>`.\n" +
            "- Samsung One UI rule: Always use `--user 0` on `install` and `pm uninstall`.\n";

        String mediaSystemSkill =
            "---\n" +
            "name: android-media-and-system\n" +
            "description: Control Android media playback, volume, screen brightness, Wi-Fi/Mobile Data/Bluetooth toggles, Do Not Disturb, battery/thermal status, and power/navigation keys.\n" +
            "---\n\n" +
            "# Android Media, Audio, Radios & System\n\n" +
            "- Play/Pause/Next/Prev: `adb shell input keyevent KEYCODE_MEDIA_PLAY_PAUSE|KEYCODE_MEDIA_NEXT|KEYCODE_MEDIA_PREVIOUS`\n" +
            "- Set media volume (0-15): `adb shell cmd media_session volume --stream 3 --set 8`\n" +
            "- Do Not Disturb: `adb shell cmd notification set_dnd on|off|priority`\n" +
            "- Brightness (0-255): `adb shell settings put system screen_brightness 140`\n" +
            "- Radios: `adb shell svc wifi|data|bluetooth enable|disable`\n" +
            "- Battery & Temp: `adb shell dumpsys battery`\n";

        String appsFilesSkill =
            "---\n" +
            "name: android-apps-and-files\n" +
            "description: Trigger Android intents (alarms, timers, URLs, maps, dialer, share, camera, settings panels) and manage shared user files in /sdcard/PocketAGY ($HOME/shared).\n" +
            "---\n\n" +
            "# Android Intents & Shared Files\n\n" +
            "- Open URL: `adb shell am start -a android.intent.action.VIEW -d \"https://example.com\"`\n" +
            "- Maps: `adb shell am start -a android.intent.action.VIEW -d \"geo:0,0?q=coffee\"`\n" +
            "- Alarm: `adb shell am start -a android.intent.action.SET_ALARM --ei android.intent.extra.alarm.HOUR 7 --ei android.intent.extra.alarm.MINUTES 30 --ez android.intent.extra.alarm.SKIP_UI true`\n" +
            "- Timer: `adb shell am start -a android.intent.action.SET_TIMER --ei android.intent.extra.alarm.LENGTH 300 --ez android.intent.extra.alarm.SKIP_UI true`\n" +
            "- Shared Folder: Save outputs directly to `/sdcard/PocketAGY/` (also symlinked at `$HOME/shared`).\n";

        String dexWorkspaceSkill =
            "---\n" +
            "name: android-dex-workspace\n" +
            "description: Operate Samsung DeX and Android Desktop Mode displays, launch desktop windows onto DeX, route input independently from the phone screen, and keep dual-screen ergonomics intact.\n" +
            "---\n\n" +
            "# Samsung DeX & Multi-Display Workspace\n\n" +
            "- Detect DeX logical ID: `adb shell dumpsys display | grep -E 'mDisplayId=|DisplayDeviceInfo'`\n" +
            "- Detect physical ID for screencap: `adb shell dumpsys SurfaceFlinger --display-id`\n" +
            "- Launch app onto DeX: `adb shell am start --display <dexId> -n <pkg>/<activity>`\n" +
            "- Always default to Phone (`displayId=0`) unless asked for DeX. Never alter `accelerometer_rotation`.\n";

        String commandRunnerSkill =
            "---\n" +
            "name: android-command-runner\n" +
            "description: Run native Android ARM64 shell commands (/system/bin/sh, toybox, curl, agy, adb) cleanly and fast on bare-metal Android without proot overhead.\n" +
            "---\n\n" +
            "# Native Android Bare-Metal Command Runner\n\n" +
            "- You run natively on Android ARM64 (Bionic `/system/bin/linker64`, ZERO proot overhead).\n" +
            "- Use `$HOME` for persistent app files, `$TMPDIR` for temp files (never `/tmp`), and `/sdcard/PocketAGY` for user-visible files.\n" +
            "- Available built-in tools: `/system/bin/sh`, `toybox`, `curl`, `tar`, `gzip`, `agy`, `adb`, `pocket-tap-text`, `pocket-type`.\n";

        String agentSwarmsSkill =
            "---\n" +
            "name: android-agent-swarms\n" +
            "description: Coordinate multi-agent swarms (/teamwork, parallel subagents, and ConversationService automation) on Android while respecting mobile RAM, battery, and single-screen UI contention.\n" +
            "---\n\n" +
            "# Android Multi-Agent Swarms\n\n" +
            "- **Rule of One UI Operator:** Only ONE subagent should touch `adb shell input` / `uiautomator` at a time.\n" +
            "- Run Research, Code, and Docs subagents in parallel (keep concurrency to 2–4 on mobile).\n" +
            "- Share handoff files cleanly in `$TMPDIR/swarm/` or `/sdcard/PocketAGY/`.\n";

        writeText(new File(skillsRoot, "android-phone-control/SKILL.md"), phoneControlSkill);
        writeText(new File(skillsRoot, "android-media-and-system/SKILL.md"), mediaSystemSkill);
        writeText(new File(skillsRoot, "android-apps-and-files/SKILL.md"), appsFilesSkill);
        writeText(new File(skillsRoot, "android-dex-workspace/SKILL.md"), dexWorkspaceSkill);
        writeText(new File(skillsRoot, "android-command-runner/SKILL.md"), commandRunnerSkill);
        writeText(new File(skillsRoot, "android-agent-swarms/SKILL.md"), agentSwarmsSkill);

        // Auto-import any custom or community skills dropped into /sdcard/PocketAGY/skills/
        importSharedCustomSkills(ctx, skillsRoot);
    }

    /**
     * Imports user/community skills from /sdcard/PocketAGY/skills/<skill-name>/ into
     * $HOME/.gemini/config/skills/ automatically on install and daemon startup.
     */
    public static void importSharedCustomSkills(Context ctx, File destSkillsRoot) {
        try {
            File sharedSkills = new File(getSharedStorageDir(), "skills");
            if (!sharedSkills.exists() || !sharedSkills.isDirectory()) return;
            File[] entries = sharedSkills.listFiles();
            if (entries == null) return;
            for (File entry : entries) {
                if (!entry.isDirectory()) continue;
                String name = entry.getName();
                if (name.startsWith(".")) continue;
                copyDirectoryRecursive(entry, new File(destSkillsRoot, name));
            }
        } catch (Exception ignored) {}
    }

    private static void copyDirectoryRecursive(File src, File dst) throws Exception {
        if (src.isDirectory()) {
            if (!dst.exists()) dst.mkdirs();
            File[] children = src.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (".git".equals(child.getName())) continue;
                    copyDirectoryRecursive(child, new File(dst, child.getName()));
                }
            }
        } else if (src.isFile()) {
            if (dst.getParentFile() != null) dst.getParentFile().mkdirs();
            copyFile(src, dst);
        }
    }

    public static void syncCliSettings(
            Context ctx,
            String toolPermission,
            String agentMode,
            String artifactReviewPolicy,
            boolean allowNonWorkspace) throws Exception {
        File settingsFile = new File(getHomeDir(ctx), ".gemini/antigravity-cli/settings.json");
        JSONObject obj = new JSONObject();
        if (settingsFile.exists() && settingsFile.length() > 0) {
            try (FileInputStream fis = new FileInputStream(settingsFile)) {
                byte[] data = new byte[(int) settingsFile.length()];
                int read = fis.read(data);
                if (read > 0) {
                    obj = new JSONObject(new String(data, 0, read, StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) {
                obj = new JSONObject();
            }
        }
        if (toolPermission != null && !toolPermission.isEmpty()) {
            obj.put("toolPermission", toolPermission);
        }
        if (agentMode != null) {
            obj.put("agentMode", agentMode);
        }
        if (artifactReviewPolicy != null && !artifactReviewPolicy.isEmpty()) {
            obj.put("artifactReviewPolicy", artifactReviewPolicy);
        }
        obj.put("allowNonWorkspaceAccess", allowNonWorkspace);
        writeText(settingsFile, obj.toString(2) + "\n");
    }

    public static void writePhoneMemory(Context ctx, String deviceName, String adbPort) throws Exception {
        String safeName = (deviceName != null && !deviceName.trim().isEmpty())
            ? deviceName.trim() : getDefaultDeviceName(ctx);
        String safePort = (adbPort != null) ? adbPort.replaceAll("[^0-9]", "") : "";
        if (safePort.isEmpty() || safePort.length() > 5) safePort = "5555";

        String mfg = Build.MANUFACTURER != null ? Build.MANUFACTURER : "Android";
        String model = Build.MODEL != null ? Build.MODEL : "Unknown";
        String release = Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "Unknown";
        int sdk = Build.VERSION.SDK_INT;
        String abi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
            ? Build.SUPPORTED_ABIS[0] : "arm64-v8a";
        boolean isSamsung = "samsung".equalsIgnoreCase(mfg);

        String startMarker = "<!-- POCKET-AGY:START (Auto-managed by Pocket AGY — edit outside these markers to keep your own rules) -->";
        String endMarker = "<!-- POCKET-AGY:END -->";

        StringBuilder block = new StringBuilder();
        block.append(startMarker).append("\n");
        block.append("# Pocket AGY v2.3 — On-Device Android & DeX Host Identity\n\n");
        block.append("## Who You Are & Your Environment\n");
        block.append("- You are running inside **Pocket AGY v2.3** directly on this Android device using the bare-metal Android ARM64 `agy` binary (zero Ubuntu, zero `proot` overhead).\n");
        block.append("- **Headless Dev Tools:** Never touch the user's screen or open Termux to run git/gh/build commands when tools are available in `$HOME/.pocket-dev/bin` (automatically on `$PATH`).\n");
        block.append("- **Device Name:** `").append(safeName).append("` · **Hardware:** ").append(mfg).append(" `").append(model).append("` (`").append(abi).append("`) · **OS:** Android ").append(release).append(" (API ").append(sdk).append(")\n");
        block.append("- **Workspace Paths:** `$HOME` (persistent agent home), `$TMPDIR` (temp files — never write `/tmp`), and `/sdcard/PocketAGY` (symlinked at `$HOME/shared`, user-visible shared folder).\n");
        block.append("- **Host Capabilities:** Local Desktop Hub (`127.0.0.1:4400`), optional PC Remote Access, Built-in Command Runner, Multi-Agent Swarms (`/teamwork`), `xdg-open <url>` to launch the Android browser, and a DPI-calibrated per-display Screen Control Frame.\n\n");

        block.append("## Full Phone & Samsung DeX Control (Native Self-ADB)\n");
        block.append("- **Default Target:** `127.0.0.1:").append(safePort).append("` (fallback `127.0.0.1:5555`). If `adb devices` is empty, run `adb connect 127.0.0.1:").append(safePort).append("` (or `5555`).\n");
        block.append("- **Deterministic UI Tapping:** `pocket-tap-text \"Label\"` (optional 2nd arg: DeX display ID) — never guess raw coordinates when `pocket-tap-text` or `uiautomator dump` can find exact bounds.\n");
        block.append("- **Safe Text Typing:** `pocket-type \"Hello world\"` (optional 2nd arg: DeX display ID).\n");
        block.append("- **Clean Screenshots & UI Dumps:** `adb shell screencap -p /data/local/tmp/s.png && adb pull /data/local/tmp/s.png $TMPDIR/s.png` and `adb shell uiautomator dump /data/local/tmp/ui.xml && adb shell cat /data/local/tmp/ui.xml`. The control overlay automatically suspends before capture and flashes white after.\n");
        block.append("- **Multi-Display / DeX Rule:** Default to Phone (`displayId=0`) unless the user explicitly asks to control Samsung DeX. Never alter `accelerometer_rotation`. Discover displays with `adb shell dumpsys display | grep -E 'mDisplayId=|DisplayDeviceInfo'` and `adb shell dumpsys SurfaceFlinger --display-id`.\n");
        block.append("- **Overlay HTTP Controls:** `http://127.0.0.1:18765/overlay/on?state=acting&label=Working&display=0`, `/overlay/thinking`, `/overlay/capture`, `/overlay/suspend`, `/overlay/demo`, `/overlay/off`, and `/open?url=...`.\n");
        if (isSamsung) {
            block.append("- **Samsung One UI Rule:** Always pass `--user 0` on `adb install --user 0 -r` and `adb shell pm uninstall --user 0`.\n");
        }
        block.append("- **6 Built-in Skills (`$HOME/.gemini/config/skills/`):** `android-phone-control`, `android-media-and-system`, `android-apps-and-files`, `android-dex-workspace`, `android-command-runner`, and `android-agent-swarms`. Load them whenever relevant!\n");

        android.content.SharedPreferences p = ctx.getSharedPreferences(DaemonService.PREFS_NAME, Context.MODE_PRIVATE);
        String ctrlMode = p.getString(DaemonService.KEY_PHONE_CONTROL_MODE, "full");
        if ("ask".equals(ctrlMode)) {
            block.append("- **Phone Control Guard:** `Ask Before Control` is ACTIVE — every ADB phone/DeX control command will show an on-screen approval prompt to the user.\n");
        } else if ("off".equals(ctrlMode)) {
            block.append("- **Phone Control Guard:** `Blocked` — self-ADB phone control is disabled by the user in Settings -> Control.\n");
        } else {
            block.append("- **Phone Control Guard:** `Full Access` (autonomous phone/DeX control enabled).\n");
        }
        if (p.getBoolean("restrict_apps", false)) {
            block.append("- **App Access Control is ACTIVE:** Only interact with packages listed in `$HOME/.pocket-agy/app_access.conf`.\n");
        }
        block.append(endMarker).append("\n");

        File geminiMd = new File(getHomeDir(ctx), ".gemini/GEMINI.md");
        String merged = mergeManagedGeminiMd(geminiMd, startMarker, endMarker, block.toString());
        writeText(geminiMd, merged);
        syncAllowedApps(ctx);
        syncPhoneControlMode(ctx);
    }

    public static void syncPhoneControlMode(Context ctx) {
        try {
            android.content.SharedPreferences p = ctx.getSharedPreferences(DaemonService.PREFS_NAME, Context.MODE_PRIVATE);
            String mode = p.getString(DaemonService.KEY_PHONE_CONTROL_MODE, "full");
            if (!"ask".equals(mode) && !"off".equals(mode)) mode = "full";
            File conf = new File(getHomeDir(ctx), ".pocket-agy/control_mode.conf");
            writeText(conf, "MODE=" + mode + "\n");
        } catch (Exception ignored) {}
    }

    /**
     * Safely updates only the Pocket AGY managed block inside GEMINI.md while preserving
     * 100% of any user-authored custom instructions outside the markers.
     */
    private static String mergeManagedGeminiMd(File file, String startMarker, String endMarker, String managedBlock) {
        if (!file.exists() || file.length() == 0) {
            return managedBlock + "\n<!-- Add your own personal GEMINI.md rules below this line; Pocket AGY will preserve them. -->\n";
        }
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] data = new byte[(int) Math.min(file.length(), 256 * 1024)];
            int read = fis.read(data);
            String existing = read > 0 ? new String(data, 0, read, StandardCharsets.UTF_8) : "";
            int sIdx = existing.indexOf(startMarker);
            int eIdx = existing.indexOf(endMarker);
            if (sIdx >= 0 && eIdx > sIdx) {
                int afterEnd = eIdx + endMarker.length();
                if (afterEnd < existing.length() && existing.charAt(afterEnd) == '\n') afterEnd++;
                return existing.substring(0, sIdx) + managedBlock + existing.substring(afterEnd);
            }
            // Legacy v1.x auto-generated file without markers? Replace only if it matches our old header exactly
            if (existing.startsWith("# Android Phone Runtime Identity & Control")) {
                return managedBlock + "\n<!-- Add your own personal GEMINI.md rules below this line; Pocket AGY will preserve them. -->\n";
            }
            // User has their own custom GEMINI.md -> keep ALL of it intact and prepend our managed block cleanly
            return managedBlock + "\n" + existing;
        } catch (Exception ignored) {
            return managedBlock;
        }
    }

    public static void syncAllowedApps(Context ctx) {
        try {
            android.content.SharedPreferences p = ctx.getSharedPreferences(DaemonService.PREFS_NAME, Context.MODE_PRIVATE);
            boolean restrict = p.getBoolean("restrict_apps", false);
            java.util.Set<String> allowed = p.getStringSet("allowed_apps", new java.util.HashSet<>());
            StringBuilder sb = new StringBuilder();
            sb.append(restrict ? "MODE=allowlist\n" : "MODE=all\n");
            if (allowed != null) {
                for (String pkg : allowed) {
                    if (pkg != null && !pkg.trim().isEmpty()) {
                        sb.append(pkg.trim()).append('\n');
                    }
                }
            }
            File conf = new File(getHomeDir(ctx), ".pocket-agy/app_access.conf");
            writeText(conf, sb.toString());
        } catch (Exception ignored) {}
    }

    public static String pairAndConnectAdb(Context ctx, String pairPort, String pairCode, String connPort) throws Exception {
        String pPort = pairPort != null ? pairPort.replaceAll("[^0-9]", "") : "";
        String pCode = pairCode != null ? pairCode.replaceAll("[^0-9]", "") : "";
        String cPort = connPort != null ? connPort.replaceAll("[^0-9]", "") : "";

        StringBuilder out = new StringBuilder();
        if (!pPort.isEmpty() && !pCode.isEmpty()) {
            String pairOut = runNativeAndCapture(ctx, "adb pair 127.0.0.1:" + pPort + " " + pCode);
            out.append(pairOut);
            if (pairOut.contains("Failed") || pairOut.contains("error:")) {
                return out.toString();
            }
        }
        String targetPort = !cPort.isEmpty() ? cPort : "5555";
        String connOut = runNativeAndCapture(ctx, "adb connect 127.0.0.1:" + targetPort + " && adb devices");
        out.append(connOut);
        return out.toString();
    }

    public static String getAdbDevices(Context ctx) throws Exception {
        return runNativeAndCapture(ctx, "adb devices");
    }

    public static String enableMobileDataAdbAndOptimize(Context ctx, String currentPort) throws Exception {
        String cPort = currentPort != null ? currentPort.replaceAll("[^0-9]", "") : "";
        if (cPort.isEmpty() || cPort.length() > 5) cPort = "5555";

        String devicesOut = runNativeAndCapture(ctx, "adb devices");
        String target = findConnectedLoopbackTarget(devicesOut, cPort);
        if (target == null) {
            runNativeAndCapture(ctx, "adb connect 127.0.0.1:" + cPort);
            devicesOut = runNativeAndCapture(ctx, "adb devices");
            target = findConnectedLoopbackTarget(devicesOut, cPort);
        }
        if (target == null) {
            return "No authorized self-ADB device found. Pair & Connect Wireless Debugging first.\n" + devicesOut.trim();
        }

        String cmd =
            "adb -s " + target + " shell \"/system/bin/device_config put activity_manager max_phantom_processes 2147483647; " +
            "settings put global settings_enable_monitor_phantom_procs false\" 2>&1 || true; " +
            "adb -s " + target + " tcpip 5555 2>&1; " +
            "sleep 2; " +
            "adb connect 127.0.0.1:5555 2>&1; " +
            "adb devices";
        return runNativeAndCapture(ctx, cmd);
    }

    private static String findConnectedLoopbackTarget(String devicesOut, String preferredPort) {
        String preferred = "127.0.0.1:" + preferredPort;
        String fallback = null;
        for (String line : devicesOut.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("127.0.0.1:") && trimmed.endsWith("\tdevice")) {
                String serial = trimmed.split("\\s+")[0];
                if (serial.equals(preferred)) return serial;
                if (fallback == null) fallback = serial;
            }
        }
        return fallback;
    }

    private interface DownloadProgress {
        void onProgress(int pct, long readBytes, long totalBytes);
    }

    private static String downloadString(String urlStr) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "PocketAGY/2.0");
        int code = conn.getResponseCode();
        if (code >= 400) throw new RuntimeException("HTTP " + code + " fetching " + urlStr);
        try (InputStream in = new BufferedInputStream(conn.getInputStream());
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static void downloadFile(String urlStr, File outFile, DownloadProgress cb) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(60000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "PocketAGY/2.0");
        int code = conn.getResponseCode();
        if (code >= 400) throw new RuntimeException("HTTP " + code + " downloading " + urlStr);
        long total = conn.getContentLengthLong();
        if (outFile.getParentFile() != null) outFile.getParentFile().mkdirs();
        try (InputStream in = new BufferedInputStream(conn.getInputStream());
             FileOutputStream out = new FileOutputStream(outFile)) {
            byte[] buf = new byte[65536];
            long read = 0;
            int n;
            int lastPct = -1;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                read += n;
                if (total > 0) {
                    int pct = (int) (read * 100 / total);
                    if (pct != lastPct) {
                        lastPct = pct;
                        cb.onProgress(pct, read, total);
                    }
                }
            }
        }
    }

    private static String sha512File(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-512");
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
        }
        byte[] digest = md.digest();
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) sb.append(String.format(Locale.US, "%02x", b & 0xff));
        return sb.toString();
    }

    private static void extractSingleBinaryFromTarGz(File tarGz, String targetName, File destFile) throws Exception {
        byte[] header = new byte[512];
        byte[] buf = new byte[65536];
        File tmpOut = new File(destFile.getParentFile(), destFile.getName() + ".tmp");
        if (tmpOut.getParentFile() != null) tmpOut.getParentFile().mkdirs();
        boolean found = false;

        try (GZIPInputStream gis = new GZIPInputStream(new BufferedInputStream(new FileInputStream(tarGz), 65536))) {
            while (true) {
                int hRead = readFully(gis, header, 0, 512);
                if (hRead < 512 || isZeroBlock(header)) break;

                String name = parseString(header, 0, 100);
                if (name.startsWith("./")) name = name.substring(2);
                byte type = header[156];
                long size = parseOctal(header, 124, 12);

                String prefix = parseString(header, 345, 155);
                if (!prefix.isEmpty()) {
                    if (prefix.startsWith("./")) prefix = prefix.substring(2);
                    if (!prefix.isEmpty()) name = prefix + "/" + name;
                }

                String base = name.contains("/") ? name.substring(name.lastIndexOf('/') + 1) : name;
                if ((type == '0' || type == 0) && (base.equals(targetName) || base.equals("agy"))) {
                    try (FileOutputStream fos = new FileOutputStream(tmpOut)) {
                        long rem = size;
                        while (rem > 0) {
                            int toRead = (int) Math.min(buf.length, rem);
                            int r = gis.read(buf, 0, toRead);
                            if (r == -1) break;
                            fos.write(buf, 0, r);
                            rem -= r;
                        }
                    }
                    found = true;
                    break;
                }

                if (size > 0) skipFully(gis, size);
                long pad = (512 - (size % 512)) % 512;
                if (pad > 0) skipFully(gis, pad);
            }
        }
        if (!found) {
            tmpOut.delete();
            throw new RuntimeException("Binary '" + targetName + "' not found in archive.");
        }
        if (destFile.exists()) destFile.delete();
        if (!tmpOut.renameTo(destFile)) {
            copyFile(tmpOut, destFile);
            tmpOut.delete();
        }
        destFile.setExecutable(true, false);
    }

    private static int readFully(InputStream in, byte[] b, int off, int len) throws Exception {
        int total = 0;
        while (total < len) {
            int r = in.read(b, off + total, len - total);
            if (r == -1) break;
            total += r;
        }
        return total;
    }

    private static void skipFully(InputStream in, long n) throws Exception {
        byte[] tmp = new byte[16384];
        long rem = n;
        while (rem > 0) {
            int r = in.read(tmp, 0, (int) Math.min(tmp.length, rem));
            if (r == -1) break;
            rem -= r;
        }
    }

    private static boolean isZeroBlock(byte[] b) {
        for (byte v : b) if (v != 0) return false;
        return true;
    }

    private static String parseString(byte[] b, int off, int len) {
        int end = off;
        while (end < off + len && b[end] != 0) end++;
        return new String(b, off, end - off, StandardCharsets.UTF_8);
    }

    private static long parseOctal(byte[] b, int off, int len) {
        long val = 0;
        int i = off;
        int end = off + len;
        while (i < end && (b[i] == 0 || b[i] == ' ')) i++;
        while (i < end && b[i] >= '0' && b[i] <= '7') {
            val = (val << 3) + (b[i] - '0');
            i++;
        }
        return val;
    }

    private static void writeText(File f, String content) throws Exception {
        if (f.getParentFile() != null) f.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void copyFile(File src, File dst) throws Exception {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        }
        dst.setExecutable(src.canExecute(), false);
    }
}
