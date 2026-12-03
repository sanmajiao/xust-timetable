package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class AppUpdates {
    private static final String RELEASES =
        "https://api.github.com/repos/sanmajiao/xust-timetable/releases?per_page=12";
    private static final String LAST_CHECK = "lastReleaseCheck";
    private static final long DAY = 86_400_000L;

    private final Activity activity;
    private final SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable automatic = () -> check(false);
    private boolean foreground, checking, showResult;

    AppUpdates(Activity activity) {
        this.activity = activity;
        prefs = activity.getPreferences(Activity.MODE_PRIVATE);
    }

    void start() {
        foreground = true;
        long age = System.currentTimeMillis() - prefs.getLong(LAST_CHECK, 0);
        if (age < 0 || age >= DAY) ui.postDelayed(automatic, 1500);
    }

    void stop() {
        foreground = false;
        showResult = false;
        ui.removeCallbacks(automatic);
    }

    void manual() {
        Toast.makeText(activity, "正在检查更新…", Toast.LENGTH_SHORT).show();
        check(true);
    }

    private void check(boolean userRequested) {
        if (!foreground) return;
        showResult |= userRequested;
        if (checking) return;
        checking = true;
        ui.removeCallbacks(automatic);
        new Thread(() -> {
            AppRelease available = null;
            boolean success = false;
            try {
                available = fetch();
                success = true;
            } catch (Exception unavailable) {
                // A failed update check never interrupts normal timetable use.
            }
            AppRelease result = available;
            boolean reached = success;
            ui.post(() -> complete(result, reached));
        }, "release-check").start();
    }

    private AppRelease fetch() throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(RELEASES).openConnection();
        try {
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(5000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "xust-timetable");
            if (connection.getResponseCode() != 200) throw new java.io.IOException("Release check failed");
            try (InputStream input = connection.getInputStream()) {
                String json = new String(Importer.read(input, 256_000), StandardCharsets.UTF_8);
                return AppRelease.find(json, BuildConfig.VERSION_NAME);
            }
        } finally {
            connection.disconnect();
        }
    }

    private void complete(AppRelease release, boolean success) {
        checking = false;
        boolean manual = showResult;
        showResult = false;
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (success && (foreground || release == null)) {
            prefs.edit().putLong(LAST_CHECK, System.currentTimeMillis()).apply();
        }
        if (!foreground) return;
        if (release != null && manual) {
            new AlertDialog.Builder(activity).setTitle("发现新版本 " + release.version)
                .setMessage("打开 GitHub 下载 APK，下载后由你确认安装。")
                .setPositiveButton("下载新版", (dialog, which) -> open(release))
                .setNegativeButton("稍后", null).show();
        } else if (release != null) {
            toast("发现新版 " + release.version + "，可在设置检查更新");
        } else if (manual) {
            toast(success ? "已是最新版本" : "检查更新失败，请稍后重试");
        }
    }

    private void open(AppRelease release) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(release.download)));
        } catch (ActivityNotFoundException unavailable) {
            TimetableUi.message(activity, "无法打开浏览器", release.download);
        }
    }

    private void toast(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
    }
}

