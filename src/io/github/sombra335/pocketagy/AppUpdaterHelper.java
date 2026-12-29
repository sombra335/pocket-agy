package io.github.sombra335.pocketagy;

import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Built-in GitHub Releases Auto-Updater for Pocket AGY.
 * Queries https://api.github.com/repos/sombra335/pocket-agy/releases/latest,
 * compares semantic versions, downloads the ARM64 APK with progress, and installs it
 * cleanly via Android's native PackageInstaller Session API (zero FileProvider XML needed).
 */
public class AppUpdaterHelper {

    private static final String RELEASES_API =
        "https://api.github.com/repos/sombra335/pocket-agy/releases/latest";
    private static final String KEY_LAST_CHECK = "last_update_check_ms";
    private static final long AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L;

    private final Activity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());

    public AppUpdaterHelper(Activity activity) {
        this.activity = activity;
    }

    public String getCurrentVersionName() {
        try {
            PackageInfo pi = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            if (pi.versionName != null) return pi.versionName;
        } catch (Exception ignored) {}
        return "2.0.0";
    }

    public void checkSilentlyIfDue() {
        SharedPreferences prefs = activity.getSharedPreferences(DaemonService.PREFS_NAME, Activity.MODE_PRIVATE);
        long last = prefs.getLong(KEY_LAST_CHECK, 0L);
        long now = System.currentTimeMillis();
        if (now - last < AUTO_CHECK_INTERVAL_MS) return;
        prefs.edit().putLong(KEY_LAST_CHECK, now).apply();
        checkForUpdates(true);
    }

    public void checkForUpdates(final boolean silentIfUpToDate) {
        if (!silentIfUpToDate) {
            Toast.makeText(activity, "Checking GitHub Releases for updates…", Toast.LENGTH_SHORT).show();
        }
        new Thread(() -> {
            try {
                URL url = new URL(RELEASES_API);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(12000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "PocketAGY/" + getCurrentVersionName());
                int code = conn.getResponseCode();
                if (code >= 400) {
                    if (!silentIfUpToDate) {
                        handler.post(() -> Toast.makeText(activity, "Update check failed (HTTP " + code + ")", Toast.LENGTH_SHORT).show());
                    }
                    return;
                }
                String jsonStr;
                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                    jsonStr = out.toString("UTF-8");
                }

                JSONObject rel = new JSONObject(jsonStr);
                String tagName = rel.optString("tag_name", "").trim();
                String latestVer = tagName.startsWith("v") || tagName.startsWith("V") ? tagName.substring(1) : tagName;
                String currentVer = getCurrentVersionName();
                String releaseNotes = rel.optString("body", "Bug fixes and improvements.").trim();
                String htmlUrl = rel.optString("html_url", "https://github.com/sombra335/pocket-agy/releases/latest");

                String apkUrl = null;
                String apkName = "pocket-agy-update.apk";
                long apkSize = 0;
                JSONArray assets = rel.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.getJSONObject(i);
                        String name = a.optString("name", "");
                        if (name.endsWith(".apk")) {
                            apkUrl = a.optString("browser_download_url", null);
                            apkName = name;
                            apkSize = a.optLong("size", 0);
                            break;
                        }
                    }
                }

                boolean hasNewer = compareSemver(latestVer, currentVer) > 0;
                final String finalApkUrl = apkUrl;
                final String finalApkName = apkName;
                final long finalApkSize = apkSize;

                handler.post(() -> {
                    if (activity.isFinishing()) return;
                    if (hasNewer) {
                        showUpdateDialog(currentVer, latestVer, releaseNotes, finalApkUrl, finalApkName, finalApkSize, htmlUrl);
                    } else if (!silentIfUpToDate) {
                        Toast.makeText(activity, "Pocket AGY v" + currentVer + " is up to date ✓", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                if (!silentIfUpToDate) {
                    handler.post(() -> Toast.makeText(activity, "Update check error: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                }
            }
        }).start();
    }

    private void showUpdateDialog(
            String currentVer,
            String latestVer,
            String releaseNotes,
            final String apkUrl,
            final String apkName,
            long apkSize,
            final String htmlUrl) {
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(pill("#111114", "#232328", 16));
        root.setPadding(dp(18), dp(16), dp(18), dp(16));

        TextView badge = new TextView(activity);
        badge.setText("UPDATE AVAILABLE · v" + currentVer + " → v" + latestVer);
        badge.setTextColor(Color.parseColor("#34D399"));
        badge.setTextSize(11f);
        badge.setTypeface(null, Typeface.BOLD);
        root.addView(badge);

        TextView title = new TextView(activity);
        title.setText("Pocket AGY v" + latestVer);
        title.setTextColor(Color.parseColor("#ECECEF"));
        title.setTextSize(19f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setPadding(0, dp(4), 0, dp(8));
        root.addView(title);

        ScrollView noteScroll = new ScrollView(activity);
        TextView notesTv = new TextView(activity);
        String sizeLine = apkSize > 0 ? String.format(Locale.US, "\n\nAPK: %s (%.1f KB)", apkName, apkSize / 1024.0) : "";
        notesTv.setText((releaseNotes.length() > 1400 ? releaseNotes.substring(0, 1400) + "…" : releaseNotes) + sizeLine);
        notesTv.setTextColor(Color.parseColor("#CBD5E1"));
        notesTv.setTextSize(12.5f);
        noteScroll.addView(notesTv);
        LinearLayout.LayoutParams nsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(160));
        nsLp.bottomMargin = dp(12);
        root.addView(noteScroll, nsLp);

        final ProgressBar progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        root.addView(progress);

        final TextView statusTv = new TextView(activity);
        statusTv.setTextColor(Color.parseColor("#A78BFA"));
        statusTv.setTextSize(12f);
        statusTv.setPadding(0, dp(6), 0, dp(8));
        statusTv.setVisibility(View.GONE);
        root.addView(statusTv);

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        Button laterBtn = new Button(activity);
        laterBtn.setText("Later");
        laterBtn.setAllCaps(false);
        laterBtn.setTextColor(Color.parseColor("#A1A1AA"));
        laterBtn.setBackground(pill("#14141C", "#26FFFFFF", 14));
        laterBtn.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        b1Lp.rightMargin = dp(8);
        btnRow.addView(laterBtn, b1Lp);

        final Button updateBtn = new Button(activity);
        updateBtn.setText(apkUrl != null ? "Download & Install" : "Open Release Page");
        updateBtn.setAllCaps(false);
        updateBtn.setTextColor(Color.parseColor("#FFFFFF"));
        updateBtn.setTypeface(null, Typeface.BOLD);
        updateBtn.setBackground(pill("#8B5CF6", "#A78BFA", 14));
        updateBtn.setOnClickListener(v -> {
            if (apkUrl == null) {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(htmlUrl)));
                dialog.dismiss();
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.getPackageManager().canRequestPackageInstalls()) {
                Toast.makeText(activity, "Allow 'Install unknown apps' for Pocket AGY, then tap Update again.", Toast.LENGTH_LONG).show();
                Intent perm = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(perm);
                return;
            }
            updateBtn.setEnabled(false);
            progress.setVisibility(View.VISIBLE);
            statusTv.setVisibility(View.VISIBLE);
            statusTv.setText("Downloading " + apkName + "…");
            downloadAndInstallApk(apkUrl, progress, statusTv, updateBtn, dialog);
        });
        btnRow.addView(updateBtn, new LinearLayout.LayoutParams(0, dp(42), 1.4f));
        root.addView(btnRow);

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = activity.getResources().getDisplayMetrics().widthPixels;
            dialog.getWindow().setLayout(Math.min(dp(500), Math.round(screenW * 0.92f)), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
    }

    private void downloadAndInstallApk(
            final String apkUrl,
            final ProgressBar progress,
            final TextView statusTv,
            final Button updateBtn,
            final Dialog dialog) {
        new Thread(() -> {
            File outFile = new File(activity.getCacheDir(), "pocket-agy-update.apk");
            try {
                URL url = new URL(apkUrl);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(true);
                int code = conn.getResponseCode();
                if (code >= 400) throw new RuntimeException("HTTP " + code);
                long total = conn.getContentLengthLong();
                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream out = new FileOutputStream(outFile)) {
                    byte[] buf = new byte[32768];
                    long read = 0;
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                        read += n;
                        if (total > 0) {
                            final int pct = (int) (read * 100 / total);
                            handler.post(() -> {
                                progress.setProgress(pct);
                                statusTv.setText("Downloading update (" + pct + "%)…");
                            });
                        }
                    }
                }
                handler.post(() -> statusTv.setText("Launching Android installer…"));
                installViaPackageInstaller(outFile);
                handler.post(dialog::dismiss);
            } catch (Exception e) {
                handler.post(() -> {
                    updateBtn.setEnabled(true);
                    statusTv.setTextColor(Color.parseColor("#F87171"));
                    statusTv.setText("Update failed: " + e.getMessage());
                });
            }
        }).start();
    }

    private void installViaPackageInstaller(File apkFile) throws Exception {
        PackageInstaller installer = activity.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(activity.getPackageName());
        int sessionId = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            try (OutputStream out = session.openWrite("pocket-agy-update", 0, apkFile.length());
                 InputStream in = new FileInputStream(apkFile)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                session.fsync(out);
            }
            Intent callbackIntent = new Intent(activity, MainActivity.class);
            callbackIntent.setAction("io.github.sombra335.pocketagy.INSTALL_COMMIT");
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                flags |= PendingIntent.FLAG_MUTABLE;
            }
            PendingIntent pi = PendingIntent.getActivity(activity, 3001, callbackIntent, flags);
            session.commit(pi.getIntentSender());
        }
    }

    public static int compareSemver(String a, String b) {
        if (a == null) a = "0";
        if (b == null) b = "0";
        String[] pa = a.split("[^0-9]+");
        String[] pb = b.split("[^0-9]+");
        int max = Math.max(pa.length, pb.length);
        for (int i = 0; i < max; i++) {
            int va = (i < pa.length && !pa[i].isEmpty()) ? Integer.parseInt(pa[i]) : 0;
            int vb = (i < pb.length && !pb[i].isEmpty()) ? Integer.parseInt(pb[i]) : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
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
