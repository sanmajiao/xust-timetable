package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import java.io.OutputStream;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static cn.sanmajiao.xustschedule.TimetableUi.message;

/**
 * 课表导出交互流程控制器（PDF 整学期 / PDF 当前周 / JSON / CSV / ICS，支持保存文件或直接分享）。
 *
 * <p>调用方：{@link MainActivity}（由「设置 → 导出课表」入口触发，并在 {@code onActivityResult} 与 {@code onDestroy} 联动）。
 * 输入：当前选中的 {@link Schedule.Term}、当前浏览周次与已保存考试列表；
 * 输出：写入系统文件保存器选定的 {@code Uri}，或暂存至 {@link ExportShareProvider} 后拉起系统分享面板。
 *
 * <p>线程与生命周期策略：PDF 渲染与文件序列化均在单线程后台 {@link ExecutorService} 执行，完成后回主线程提示或拉起 Intent；
 * 退出页面时由 {@link #close()} 立即关闭线程池。
 *
 * <p>停用方式：从 {@link MainActivity} 的设置菜单移除「导出课表」项即可，不改变其余任何界面或数据存储。
 */
final class ExportFlow {
    static final int REQUEST_CREATE = 48;

    private enum Format {
        PDF_TERM("PDF 课表（整学期）", "pdf", "application/pdf", false),
        PDF_WEEK("PDF 课表（仅第 %d 周）", "pdf", "application/pdf", true),
        JSON("JSON 备份（可完整重新导入）", "json", "application/json", false),
        CSV("CSV 表格（Excel / WPS）", "csv", "text/csv", false),
        ICS("ICS 日历（系统日历）", "ics", "text/calendar", false);

        final String label, ext, mime;
        final boolean weekOnly;

        Format(String label, String ext, String mime, boolean weekOnly) {
            this.label = label;
            this.ext = ext;
            this.mime = mime;
            this.weekOnly = weekOnly;
        }
    }

    private final Activity activity;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Schedule.Term pendingTerm;
    private int pendingWeek;
    private List<ExamSchedule.Exam> pendingExams = Collections.emptyList();
    private Format pendingFormat;
    private boolean busy;

    ExportFlow(Activity activity) {
        this.activity = activity;
    }

    void show(Schedule.Term term, int currentWeek, List<ExamSchedule.Exam> exams) {
        if (term == null || busy) return;
        Format[] formats = Format.values();
        String[] items = new String[formats.length];
        for (int i = 0; i < formats.length; i++) {
            items[i] = formats[i].weekOnly
                    ? String.format(java.util.Locale.ROOT, formats[i].label, currentWeek)
                    : formats[i].label;
        }
        new AlertDialog.Builder(activity)
                .setTitle("导出课表")
                .setItems(items, (dialog, which) -> chooseDelivery(term, currentWeek, exams, formats[which]))
                .setNegativeButton("取消", null)
                .show();
    }

    private void chooseDelivery(Schedule.Term term, int currentWeek, List<ExamSchedule.Exam> exams, Format format) {
        String[] actions = {"保存到本地文件", "直接分享（微信 / QQ 等）"};
        new AlertDialog.Builder(activity)
                .setTitle(format.weekOnly ? "导出第 " + currentWeek + " 周 PDF" : format.label)
                .setItems(actions, (dialog, which) -> {
                    pendingTerm = term;
                    pendingWeek = format.weekOnly ? currentWeek : 0;
                    pendingExams = exams == null ? Collections.emptyList() : exams;
                    pendingFormat = format;
                    if (which == 0) launchCreateDocument(term, pendingWeek, format);
                    else shareDirectly();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void launchCreateDocument(Schedule.Term term, int onlyWeek, Format format) {
        String name = TimetableExporter.fileName(term, onlyWeek, format.ext);
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(format.mime)
                    .putExtra(Intent.EXTRA_TITLE, name);
            activity.startActivityForResult(intent, REQUEST_CREATE);
        } catch (ActivityNotFoundException unavailable) {
            message(activity, "无法保存文件", "设备上没有可用的系统文件选择器，可以尝试直接分享。");
        }
    }

    void onResult(int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return;
        if (pendingTerm == null || pendingFormat == null || busy) return;
        Uri target = data.getData();
        Schedule.Term term = pendingTerm;
        int onlyWeek = pendingWeek;
        List<ExamSchedule.Exam> exams = pendingExams;
        Format format = pendingFormat;
        busy = true;
        Toast.makeText(activity, "正在导出课表…", Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            String error = null;
            try {
                byte[] bytes = buildPayload(term, onlyWeek, exams, format);
                try (OutputStream out = activity.getContentResolver().openOutputStream(target)) {
                    if (out == null) throw new java.io.IOException("无法写入目标文件");
                    out.write(bytes);
                }
            } catch (Exception failure) {
                error = failure.getMessage();
            }
            String failure = error;
            activity.runOnUiThread(() -> {
                busy = false;
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (failure == null) {
                    Toast.makeText(activity, "课表已导出", Toast.LENGTH_SHORT).show();
                } else {
                    message(activity, "导出失败", failure);
                }
            });
        });
    }

    private void shareDirectly() {
        if (pendingTerm == null || pendingFormat == null || busy) return;
        Schedule.Term term = pendingTerm;
        int onlyWeek = pendingWeek;
        List<ExamSchedule.Exam> exams = pendingExams;
        Format format = pendingFormat;
        busy = true;
        Toast.makeText(activity, "正在准备分享文件…", Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            Uri uri = null;
            String error = null;
            String fileName = TimetableExporter.fileName(term, onlyWeek, format.ext);
            try {
                byte[] bytes = buildPayload(term, onlyWeek, exams, format);
                uri = ExportShareProvider.stage(activity, fileName, bytes);
            } catch (Exception failure) {
                error = failure.getMessage();
            }
            Uri shared = uri;
            String failure = error;
            activity.runOnUiThread(() -> {
                busy = false;
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (shared == null) {
                    message(activity, "无法生成分享文件", failure == null ? "请重试" : failure);
                    return;
                }
                Intent send = new Intent(Intent.ACTION_SEND)
                        .setType(format.mime)
                        .putExtra(Intent.EXTRA_STREAM, shared)
                        .putExtra(Intent.EXTRA_SUBJECT, fileName)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setClipData(ClipData.newRawUri(fileName, shared));
                try {
                    activity.startActivity(Intent.createChooser(send, "分享课表"));
                } catch (ActivityNotFoundException unavailable) {
                    message(activity, "无法分享", "未找到可接收该文件的应用。");
                }
            });
        });
    }

    private static byte[] buildPayload(Schedule.Term term, int onlyWeek, List<ExamSchedule.Exam> exams, Format format)
            throws Exception {
        switch (format) {
            case PDF_TERM:
                return TimetablePdfWriter.render(term, 0, exams);
            case PDF_WEEK:
                return TimetablePdfWriter.render(term, onlyWeek, exams);
            case JSON:
                return TimetableExporter.toJson(term);
            case CSV:
                return TimetableExporter.toCsv(term);
            case ICS:
                return TimetableExporter.toIcs(term, exams, SchoolProfile.DEFAULT.zone());
            default:
                throw new IllegalArgumentException("未知格式");
        }
    }

    void close() {
        worker.shutdownNow();
    }
}
