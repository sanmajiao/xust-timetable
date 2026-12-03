package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Rect;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

final class CourseEditor {
    interface Callback {
        /** Returns true after the change has been saved. A null course requests deletion. */
        boolean save(Schedule.Course replacement);
    }

    private CourseEditor() {}

    static void show(Activity activity, Schedule.Course existing, Callback callback) {
        LinearLayout body = form(activity);
        EditText name = field(body, "课程名称", existing == null ? "" : existing.name);
        EditText room = field(body, "教室", existing == null ? "" : existing.room);
        EditText teacher = field(body, "任课老师", existing == null ? "" : existing.teacher);
        EditText campus = field(body, "校区", existing == null ? "" : existing.campus);

        String[] days = new String[Schedule.DAYS.length];
        for (int i = 0; i < days.length; i++) days[i] = "周" + Schedule.DAYS[i];
        Spinner weekday = spinner(activity, days, existing == null ? 0 : existing.day - 1);
        addLabeled(body, "星期", weekday);

        LinearLayout periodRow = new LinearLayout(activity);
        body.addView(periodRow);
        LinearLayout startField = column(activity);
        LinearLayout endField = column(activity);
        periodRow.addView(startField, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams endParams = new LinearLayout.LayoutParams(0, -2, 1);
        endParams.leftMargin = dp(activity, 12);
        periodRow.addView(endField, endParams);
        Spinner first = numberSpinner(activity, Schedule.MAX_PERIODS, existing == null ? 1 : existing.first);
        Spinner last = numberSpinner(activity, Schedule.MAX_PERIODS, existing == null ? 1 : existing.last);
        addLabeled(startField, "开始节次", first);
        addLabeled(endField, "结束节次", last);
        TextView periodError = error(body);

        int[] weeks = {existing == null ? (1 << 16) - 1 : existing.weeks};
        TextView summary = new TextView(activity);
        summary.setText(weekSummary(weeks[0]));
        Button chooseWeeks = new Button(activity);
        chooseWeeks.setText("选择上课周");
        chooseWeeks.setOnClickListener(v -> {
            InputMethodManager input = activity.getSystemService(InputMethodManager.class);
            if (input != null) input.hideSoftInputFromWindow(v.getWindowToken(), 0);
            CourseWeekSelection.show(activity, weeks[0], selected -> {
                weeks[0] = selected;
                summary.setText(weekSummary(selected));
            });
        });
        body.addView(chooseWeeks, new LinearLayout.LayoutParams(-1, -2));
        body.addView(summary);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(existing == null ? "添加课程" : "编辑课程")
                .setView(scroll(body))
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null);
        if (existing != null) builder.setNeutralButton("删除课程", null);
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String courseName = name.getText().toString().trim();
                if (courseName.isEmpty()) {
                    name.requestFocus();
                    name.setError("请输入课程名称");
                    return;
                }
                int start = first.getSelectedItemPosition() + 1;
                int end = last.getSelectedItemPosition() + 1;
                if (end < start) {
                    showError(periodError, "结束节次不能早于开始节次。");
                    return;
                }
                periodError.setVisibility(View.GONE);
                Schedule.Course updated = new Schedule.Course(courseName, room.getText().toString(),
                        teacher.getText().toString(), campus.getText().toString(),
                        weekday.getSelectedItemPosition() + 1, start, end, weeks[0]);
                if (callback.save(updated)) dialog.dismiss();
            });
            if (existing != null) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                        new AlertDialog.Builder(activity).setTitle("删除这条课程？")
                                .setNegativeButton("取消", null)
                                .setPositiveButton("删除", (confirmation, which) -> {
                                    if (callback.save(null)) dialog.dismiss();
                                }).show());
            }
        });
        dialog.show();
    }

    private static String weekSummary(int weeks) {
        return "上课周：" + (weeks == Schedule.UNKNOWN ? "待定（暂按每周显示）" : Schedule.weekLabel(weeks));
    }

    private static EditText field(LinearLayout body, String caption, String value) {
        EditText field = new EditText(body.getContext());
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setText(value);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Math.max(256, value.length()))});
        addLabeled(body, caption, field);
        return field;
    }

    static LinearLayout form(Context context) {
        LinearLayout body = column(context);
        body.setPadding(dp(context, 24), dp(context, 4), dp(context, 24), dp(context, 16));
        body.setFocusableInTouchMode(true);
        return body;
    }

    static ScrollView scroll(LinearLayout body) {
        ScrollView scroll = new ScrollView(body.getContext());
        scroll.addView(body);
        return scroll;
    }

    static LinearLayout column(Context context) {
        LinearLayout result = new LinearLayout(context);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    static void addLabeled(LinearLayout body, String caption, View input) {
        Context context = body.getContext();
        if (input.getId() == View.NO_ID) input.setId(View.generateViewId());
        input.setContentDescription(caption);
        input.setMinimumHeight(dp(context, 48));
        TextView label = new TextView(context);
        label.setText(caption);
        label.setLabelFor(input.getId());
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-1, -2);
        labelParams.topMargin = dp(context, 8);
        body.addView(label, labelParams);
        body.addView(input, new LinearLayout.LayoutParams(-1, -2));
    }

    static Spinner numberSpinner(Context context, int count, int initial) {
        String[] numbers = new String[count];
        for (int i = 0; i < numbers.length; i++) numbers[i] = Integer.toString(i + 1);
        return spinner(context, numbers, initial - 1);
    }

    private static Spinner spinner(Context context, String[] values, int position) {
        Spinner input = new Spinner(context, Spinner.MODE_DROPDOWN);
        ArrayAdapter<String> options = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, values);
        options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        input.setAdapter(options);
        input.setSelection(position);
        return input;
    }

    static TextView error(LinearLayout body) {
        TextView error = new TextView(body.getContext());
        error.setTextColor(0xffb3261e);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        error.setVisibility(View.GONE);
        body.addView(error);
        return error;
    }

    static void showError(TextView view, String message) {
        view.setText(message);
        view.setVisibility(View.VISIBLE);
        view.post(() -> view.requestRectangleOnScreen(new Rect(0, 0, view.getWidth(), view.getHeight())));
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}

