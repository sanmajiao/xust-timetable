package cn.sanmajiao.xustschedule;

import android.app.AlertDialog;
import android.os.Handler;
import android.webkit.WebView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

final class PortalExport {
    private final PortalActivity activity;
    private final WebView browser;
    private final Handler ui;
    private final String script;
    private final Runnable chooseFile;
    private final Consumer<JSONObject> finishImport;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private AlertDialog dialog;
    private TextView status;
    private ProgressBar progress;
    private PortalDownload download;
    private String page;
    private int attempt;
    private boolean previousPopupSetting;
    private boolean closed;

    PortalExport(PortalActivity activity, WebView browser, Handler ui, String script,
                 Runnable chooseFile, Consumer<JSONObject> finishImport) {
        this.activity = activity;
        this.browser = browser;
        this.ui = ui;
        this.script = script;
        this.chooseFile = chooseFile;
        this.finishImport = finishImport;
    }

    void start(String currentPage) {
        if (closed || dialog != null || !Objects.equals(browser.getUrl(), currentPage)) return;
        int operation = ++attempt;
        page = currentPage;
        showProgress("正在打开校方的课表导出…");
        previousPopupSetting = browser.getSettings().getJavaScriptCanOpenWindowsAutomatically();
        browser.getSettings().setJavaScriptCanOpenWindowsAutomatically(true);
        trigger(operation, "switch", 8);
        ui.postDelayed(() -> {
            if (isCurrent(operation) && download == null) {
                fail("校方网页未提供可下载的文件。可在网页切换到「列表」，点「输出 PDF」，保存后从文件导入。");
            }
        }, 22_000);
    }

    private void trigger(int operation, String mode, int retries) {
        if (!isCurrent(operation) || download != null || !Objects.equals(browser.getUrl(), page)) return;
        browser.evaluateJavascript(script + "(" + JSONObject.quote(mode) + ")", value -> {
            if (!isCurrent(operation) || download != null) return;
            if ("\"export\"".equals(value)) {
                status.setText("正在等待校方生成课表文件…");
            } else if (retries > 0) {
                String next = "\"list\"".equals(value) ? "wait" : mode;
                ui.postDelayed(() -> trigger(operation, next, retries - 1), 650);
            } else {
                fail("页面上没有找到校方的导出按钮。可先点「查询」，或者从已有文件导入。");
            }
        });
    }

    void onDownload(String url, String userAgent) {
        if (!isCurrent(attempt) || download != null) return;
        PortalBlob blob = null;
        if (PortalBlob.accepts(page, url) && Objects.equals(browser.getUrl(), page)) {
            blob = new PortalBlob(activity, browser, ui, page, url);
        } else if (!PortalDownload.accepts(page, url)) {
            fail("校方导出地址无法在应用内下载。可在网页保存文件后，从文件导入。");
            return;
        }
        final PortalDownload operation;
        try {
            operation = new PortalDownload(activity, page, userAgent);
        } catch (Exception invalid) {
            fail("校方导出地址无效。");
            return;
        }
        final PortalBlob source = blob;
        download = operation;
        int token = attempt;
        status.setText("正在下载课表…");
        worker.execute(() -> {
            JSONObject payload = null;
            String failure;
            boolean needPlugin = false;
            try {
                Importer.Result result = operation.read(url, source, (bytes, total) ->
                    ui.post(() -> updateProgress(token, bytes, total)));
                if (!result.entries.isEmpty()) payload = PortalCapture.encode(result);
                failure = "文件已下载，但没有识别到课程。请确认 PDF 包含可选中的课表文字。";
            } catch (PortalDownload.UnreadableFile invalidFile) {
                needPlugin = PdfPlugin.isMissing(invalidFile);
                failure = "文件已下载，但读不出课表。可重新导出文字版 PDF，或导入已有课表文件。";
            } catch (org.json.JSONException invalidSchedule) {
                failure = invalidSchedule.getMessage();
            } catch (Exception downloadFailed) {
                failure = "未能完成下载。请返回教务网页重试，或导入已有课表文件。";
            } finally {
                if (source != null) source.close();
            }
            JSONObject found = payload;
            String message = failure;
            boolean shouldInstall = needPlugin;
            ui.post(() -> {
                if (!isCurrent(token)) return;
                if (shouldInstall) {
                    reset();
                    PdfPlugin.offerInstall(activity);
                } else if (found == null) {
                    fail(message);
                } else {
                    reset();
                    finishImport.accept(found);
                }
            });
        });
    }

    private void showProgress(String message) {
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(24);
        body.setPadding(padding, dp(12), padding, dp(8));
        status = new TextView(activity);
        status.setText(message);
        body.addView(status);
        progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setMax(100);
        LinearLayout.LayoutParams bar = new LinearLayout.LayoutParams(-1, dp(12));
        bar.topMargin = dp(10);
        body.addView(progress, bar);
        dialog = new AlertDialog.Builder(activity).setTitle("下载后导入").setView(body)
            .setNegativeButton("取消", (prompt, which) -> reset())
            .setOnCancelListener(prompt -> reset()).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
    }

    private void updateProgress(int operation, long bytes, long total) {
        if (!isCurrent(operation)) return;
        if (total > 0) {
            int percent = (int) Math.min(100, bytes * 100 / total);
            progress.setIndeterminate(false);
            progress.setProgress(percent);
            status.setText(percent == 100 ? "下载完成，正在读取课表…" : "正在下载课表… " + percent + "%");
        } else {
            status.setText(bytes == 0 ? "正在下载课表…" : "正在下载课表… 已下载 " + ((bytes + 1023) / 1024) + " KB");
        }
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private boolean isCurrent(int operation) {
        return !closed && !activity.isFinishing() && dialog != null && operation == attempt;
    }

    private void fail(String message) {
        reset();
        new AlertDialog.Builder(activity).setTitle("无法下载并导入课表").setMessage(message)
            .setPositiveButton("文件导入", (prompt, which) -> chooseFile.run())
            .setNegativeButton("返回网页", null).show();
    }

    private void reset() {
        attempt++;
        if (download != null) download.cancel();
        download = null;
        if (dialog != null) {
            browser.getSettings().setJavaScriptCanOpenWindowsAutomatically(previousPopupSetting);
            AlertDialog previous = dialog;
            dialog = null;
            previous.dismiss();
        }
        page = null;
    }

    void close() {
        reset();
        closed = true;
        worker.shutdownNow();
    }
}

