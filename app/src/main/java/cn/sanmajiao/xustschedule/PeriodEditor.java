package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.Predicate;

import static cn.sanmajiao.xustschedule.TimetableUi.*;

final class PeriodEditor {
    private PeriodEditor() {}

    static void show(Activity activity, Schedule.Term term, Predicate<Schedule.Term> save) {
        LinearLayout body = dialogBody(activity);
        addLine(body, "按实际课时填写，例如 08:05。起止都留空可隐藏该节时间。", 14, MUTED);
        EditText[] starts = new EditText[Schedule.MAX_PERIODS];
        EditText[] ends = new EditText[Schedule.MAX_PERIODS];
        List<SchoolProfile.PeriodPreset> presets = SchoolProfile.DEFAULT.periodPresets();
        if (!presets.isEmpty()) {
            String[] names = new String[presets.size()];
            for (int i = 0; i < names.length; i++) names[i] = presets.get(i).label();
            Button preset = button(activity, "套用学校作息", ACCENT, BLUE_PALE, () ->
                    new AlertDialog.Builder(activity).setTitle("选择校区作息")
                            .setItems(names, (dialog, position) ->
                                    fill(starts, ends, presets.get(position).times()))
                            .setNegativeButton("取消", null).show());
            LinearLayout.LayoutParams margin = new LinearLayout.LayoutParams(-1, -2);
            margin.topMargin = dp(activity, 8);
            body.addView(preset, margin);
        }
        for (int i = 0; i < starts.length; i++) {
            LinearLayout row = row(activity);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = label(activity, "第 " + (i + 1) + " 节", 13, INK, true);
            row.addView(name, new LinearLayout.LayoutParams(dp(activity, 62), -2));
            starts[i] = clockField(activity, "开始", "第 " + (i + 1) + " 节开始时间");
            ends[i] = clockField(activity, "结束", "第 " + (i + 1) + " 节结束时间");
            row.addView(starts[i], new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(ends[i], new LinearLayout.LayoutParams(0, -2, 1));
            body.addView(row);
        }
        fill(starts, ends, term.times);

        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("校正每节课时间").setView(scroll(body))
                .setPositiveButton("保存", null).setNegativeButton("取消", null).create();
        dialog.setOnShowListener(ignored -> {
            fitKeyboard(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String[] times = new String[starts.length];
                for (int i = 0; i < times.length; i++) {
                    String from = starts[i].getText().toString();
                    String until = ends[i].getText().toString();
                    times[i] = PeriodTimes.range(from, until);
                    if (times[i] == null) {
                        EditText target = from.trim().isEmpty() ? starts[i] : ends[i];
                        target.requestFocus();
                        target.setError("请填写有效时间，结束须晚于开始");
                        return;
                    }
                }
                if (save.test(new Schedule.Term(term.id, term.start, term.courses, times))) dialog.dismiss();
            });
        });
        dialog.show();
    }

    private static EditText clockField(Activity activity, String hint, String description) {
        EditText field = edit(activity, "", InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME, 5);
        field.setHint(hint);
        field.setContentDescription(description);
        return field;
    }

    private static void fill(EditText[] starts, EditText[] ends, String[] times) {
        for (int i = 0; i < starts.length; i++) {
            String time = i < times.length && times[i] != null ? times[i] : "";
            starts[i].setText(PeriodTimes.edge(time, true));
            ends[i].setText(PeriodTimes.edge(time, false));
        }
    }
}

