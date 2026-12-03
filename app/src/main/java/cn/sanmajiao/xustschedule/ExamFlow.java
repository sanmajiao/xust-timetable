package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.Collections;
import java.util.List;

import static cn.sanmajiao.xustschedule.TimetableUi.*;

final class ExamFlow {
    static final int REQUEST = 47;
    private static final String CACHE = "exams";
    private final Activity activity;
    private final Runnable onSaved;
    private List<ExamSchedule.Exam> cached;
    private boolean cacheUnreadable;

    ExamFlow(Activity activity, Runnable onSaved) {
        this.activity = activity;
        this.onSaved = onSaved;
    }

    private SharedPreferences saved() {
        return activity.getSharedPreferences("exam-schedule", Activity.MODE_PRIVATE);
    }

    private void update() {
        activity.startActivityForResult(new Intent(activity, PortalActivity.class)
            .putExtra(PortalActivity.EXTRA_EXAM, true), REQUEST);
    }

    List<ExamSchedule.Exam> items() {
        if (cached == null) {
            try {
                cached = ExamSchedule.read(new JSONArray(saved().getString(CACHE, "[]")));
            } catch (JSONException unreadable) {
                cacheUnreadable = true;
                cached = Collections.emptyList();
            }
        }
        return cached;
    }

    void show() {
        List<ExamSchedule.Exam> items = items();
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity).setTitle("考试安排")
            .setPositiveButton("更新考试", (box, which) -> update()).setNegativeButton("关闭", null);
        if (cacheUnreadable) dialog.setMessage("无法读取本机的考试安排，可重新导入。");
        else dialog.setView(scroll(list(items)));
        dialog.show();
    }

    void showDay(List<ExamSchedule.Exam> items) {
        new AlertDialog.Builder(activity).setTitle(items.get(0).date + " 考试")
            .setView(scroll(list(items))).setNegativeButton("关闭", null).show();
    }

    void showExam(ExamSchedule.Exam exam) {
        showDay(Collections.singletonList(exam));
    }

    void receive(int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null) return;
        String payload = data.getStringExtra(PortalActivity.EXTRA_PAYLOAD);
        if (payload == null) return;
        try {
            List<ExamSchedule.Exam> items = ExamSchedule.read(new JSONArray(payload));
            if (items.isEmpty()) return;
            new AlertDialog.Builder(activity).setTitle("导入 " + items.size() + " 场考试")
                .setView(scroll(list(items)))
                .setPositiveButton("保存考试", (dialog, which) -> {
                    saved().edit().putString(CACHE, payload).apply();
                    cached = items;
                    cacheUnreadable = false;
                    onSaved.run();
                    Toast.makeText(activity, "考试安排已保存", Toast.LENGTH_SHORT).show();
                    show();
                }).setNegativeButton("取消", null).show();
        } catch (JSONException invalid) {
            message(activity, "无法导入考试", invalid.getMessage());
        }
    }

    private LinearLayout list(List<ExamSchedule.Exam> items) {
        LinearLayout body = dialogBody(activity);
        if (items.isEmpty()) addLine(body, "点「更新考试」，用学校统一身份认证登录后查询。", 14, MUTED);
        for (ExamSchedule.Exam exam : items) {
            LinearLayout block = column(activity);
            block.setPadding(dp(activity, 10), dp(activity, 9), dp(activity, 10), dp(activity, 9));
            block.setBackground(rounded(activity, PAGE, 8));
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, -2);
            gap.bottomMargin = dp(activity, 6);
            body.addView(block, gap);
            block.addView(label(activity, exam.course, 15, INK, true));
            addLine(block, exam.timeLabel(), 14, ACCENT);
            String details = exam.room;
            if (!exam.seat.isEmpty()) details += (details.isEmpty() ? "" : "  ·  ") + "座位 " + exam.seat;
            if (!details.isEmpty()) addLine(block, details, 13, MUTED);
        }
        return body;
    }
}

