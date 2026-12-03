package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static cn.sanmajiao.xustschedule.TimetableUi.*;

final class ImportFlow {
    private static final int PICK_FILE = 11;
    private static final int OPEN_PORTAL = 12;

    private final Activity activity;
    private final TermEditor editor;
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private boolean reading;
    private String proposedTerm = "";

    ImportFlow(Activity activity, TermEditor editor) {
        this.activity = activity;
        this.editor = editor;
        PortalDownload.clearInterruptedExports(activity);
    }

    void show(String selectedTerm) {
        if (reading) {
            Toast.makeText(activity, "正在读取课表…", Toast.LENGTH_SHORT).show();
            return;
        }
        proposedTerm = selectedTerm;
        LinearLayout body = dialogBody(activity);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("导入课表").setView(scroll(body))
                .setNegativeButton("取消", null).create();
        addChoice(body, "从教务网页导入", 0, () -> {
            dialog.dismiss();
            activity.startActivityForResult(new Intent(activity, PortalActivity.class), OPEN_PORTAL);
        });
        addLine(body, "使用校方「移动端打开」二维码对应的课表入口", 13, MUTED);
        addChoice(body, "从文件导入", 12, () -> {
            dialog.dismiss();
            chooseFile();
        });
        addLine(body, "正方 JSON、旧版 WakeUp、CSV、部分 XLSX、正方课表文字 PDF", 13, MUTED);
        dialog.show();
    }

    private void addChoice(LinearLayout body, String label, int spacing, Runnable action) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(activity, spacing);
        body.addView(choice(label, action), params);
    }

    void onResult(int request, int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null) return;
        if (request == PICK_FILE && data.getData() != null) {
            Uri uri = data.getData();
            parse(() -> {
                try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IOException("No content");
                    return CourseFile.read(activity, in);
                }
            }, false);
        } else if (request == OPEN_PORTAL) {
            if (data.getBooleanExtra(PortalActivity.EXTRA_FILE_FALLBACK, false)) chooseFile();
            else {
                String payload = data.getStringExtra(PortalActivity.EXTRA_PAYLOAD);
                if (payload != null) parse(() -> PortalCapture.decode(new JSONObject(payload)), true);
            }
        }
    }

    void close() { reader.shutdownNow(); }

    private Button choice(String title, Runnable action) {
        Button choice = button(activity, title, ACCENT, WHITE, action);
        choice.setTextSize(16);
        choice.setMinimumHeight(dp(activity, 52));
        GradientDrawable border = rounded(activity, WHITE, 8);
        border.setStroke(dp(activity, 1), ACCENT);
        choice.setBackground(new RippleDrawable(ColorStateList.valueOf(0x20274dc6), border, null));
        return choice;
    }

    private void chooseFile() {
        try {
            activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_FILE);
        } catch (ActivityNotFoundException unavailable) {
            message(activity, "无法打开文件", "设备上没有可用的系统文件选择器。");
        }
    }


    private interface Read { Importer.Result run() throws Exception; }

    private void parse(Read action, boolean portal) {
        if (reading) return;
        reading = true;
        String selected = proposedTerm;
        Toast.makeText(activity, "正在读取课表…", Toast.LENGTH_SHORT).show();
        reader.execute(() -> {
            Importer.Result parsed;
            boolean pluginMissing = false;
            try { parsed = action.run(); } catch (Exception badInput) { parsed = null; pluginMissing = PdfPlugin.isMissing(badInput); }
            boolean needPlugin = pluginMissing;
            Importer.Result found = parsed;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                reading = false;
                if (needPlugin) {
                    PdfPlugin.offerInstall(activity);
                } else if (found == null || found.entries.isEmpty()) {
                    if (portal) new AlertDialog.Builder(activity).setTitle("没有识别到可导入的课程")
                            .setMessage("请在教务中打开个人的整学期课表后重试。已有课表文件时也可以直接导入。")
                            .setPositiveButton("从文件导入", (d, w) -> chooseFile()).setNegativeButton("关闭", null).show();
                    else message(activity, "无法读取课表", "没有可识别的课程。请检查文件格式和大小。教务 PDF 应包含可选中的文字。");
                } else if (found.entries.size() > 500) {
                    message(activity, "课表课程过多", "请导入单个学期的个人课表（最多 500 条）。");
                } else editor.confirmImport(found, selected);
            });
        });
    }
}

