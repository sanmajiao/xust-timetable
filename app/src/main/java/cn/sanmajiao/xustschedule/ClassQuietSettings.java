package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;

import static cn.sanmajiao.xustschedule.TimetableUi.*;

/** Opt-in and system permission links for class quiet mode. Refreshed on return from Settings. */
final class ClassQuietSettings {
    private final Activity activity;
    private AlertDialog dialog;
    private Button dnd, exact;

    ClassQuietSettings(Activity activity) { this.activity = activity; }

    void show() {
        LinearLayout body = dialogBody(activity);
        Switch enabled = new Switch(activity);
        enabled.setText("上课免打扰");
        enabled.setTextColor(INK);
        enabled.setTextSize(16);
        enabled.setMinHeight(dp(activity, 48));
        enabled.setChecked(ClassQuiet.enabled(activity));
        body.addView(enabled);
        addLine(body, "按课表的上课时间开启，下课自动结束。上课前已开启的免打扰保持原样。", 14, MUTED);
        dnd = button(activity, "授权免打扰", ACCENT, BLUE_PALE,
                () -> open(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)));
        exact = button(activity, "允许设置精确闹钟", ACCENT, BLUE_PALE,
                () -> open(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.fromParts("package", activity.getPackageName(), null))));
        addPermission(body, dnd);
        addPermission(body, exact);
        dialog = new AlertDialog.Builder(activity).setTitle("上课免打扰").setView(scroll(body))
                .setPositiveButton("完成", null).show();
        enabled.setOnCheckedChangeListener((button, checked) -> {
            ClassQuiet.setEnabled(activity, checked);
            refresh();
        });
        refresh();
    }

    void refresh() {
        if (dialog == null || !dialog.isShowing()) return;
        boolean enabled = ClassQuiet.enabled(activity);
        dnd.setVisibility(enabled && !ClassQuiet.hasDndAccess(activity) ? View.VISIBLE : View.GONE);
        exact.setVisibility(enabled && !ClassQuiet.hasExactAlarms(activity) ? View.VISIBLE : View.GONE);
    }

    private void addPermission(LinearLayout body, Button button) {
        LinearLayout.LayoutParams margin = new LinearLayout.LayoutParams(-1, -2);
        margin.topMargin = dp(activity, 8);
        body.addView(button, margin);
    }

    private void open(Intent settings) {
        try {
            activity.startActivity(settings);
        } catch (ActivityNotFoundException unsupported) {
            message(activity, "需要系统授权", "请在系统设置中为西科课表允许相应权限。");
        }
    }
}
