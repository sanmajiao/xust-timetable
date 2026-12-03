package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.ToggleButton;

import java.util.function.IntConsumer;

final class CourseWeekSelection {
    private static final int COLUMNS = 5;
    private static final int SELECTED = 0xff274dc6;
    private static final int AVAILABLE = 0xffedf1fa;

    private CourseWeekSelection() {}

    static void show(Activity activity, int current, IntConsumer callback) {
        LinearLayout body = CourseEditor.form(activity);
        TextView instructions = new TextView(activity);
        instructions.setText("按范围选择全部、单周或双周，也可以逐周点选。");
        body.addView(instructions);

        int first = current == Schedule.UNKNOWN ? 1 : Integer.numberOfTrailingZeros(current) + 1;
        int last = current == Schedule.UNKNOWN ? 16 : Integer.SIZE - Integer.numberOfLeadingZeros(current);
        Spinner start = CourseEditor.numberSpinner(activity, Schedule.MAX_WEEKS, first);
        Spinner end = CourseEditor.numberSpinner(activity, Schedule.MAX_WEEKS, last);
        LinearLayout rangeRow = new LinearLayout(activity);
        body.addView(rangeRow);
        LinearLayout startField = CourseEditor.column(activity);
        LinearLayout endField = CourseEditor.column(activity);
        rangeRow.addView(startField, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams endParams = new LinearLayout.LayoutParams(0, -2, 1);
        endParams.leftMargin = CourseEditor.dp(activity, 12);
        rangeRow.addView(endField, endParams);
        CourseEditor.addLabeled(startField, "起始周", start);
        CourseEditor.addLabeled(endField, "结束周", end);
        TextView rangeError = CourseEditor.error(body);

        LinearLayout presets = new LinearLayout(activity);
        body.addView(presets);
        Button all = preset(presets, "全选");
        Button odd = preset(presets, "单周");
        Button even = preset(presets, "双周");

        CheckBox unknown = new CheckBox(activity);
        unknown.setText("周次待定（暂按每周显示）");
        unknown.setMinHeight(CourseEditor.dp(activity, 48));
        body.addView(unknown);

        ToggleButton[] choices = new ToggleButton[Schedule.MAX_WEEKS];
        LinearLayout row = null;
        for (int i = 0; i < choices.length; i++) {
            if (i % COLUMNS == 0) {
                row = new LinearLayout(activity);
                body.addView(row);
            }
            ToggleButton choice = weekButton(activity, i + 1);
            choice.setChecked((current & (1 << i)) != 0);
            choices[i] = choice;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, CourseEditor.dp(activity, 44), 1);
            p.setMargins(CourseEditor.dp(activity, 2), CourseEditor.dp(activity, 2),
                    CourseEditor.dp(activity, 2), CourseEditor.dp(activity, 2));
            row.addView(choice, p);
        }
        TextView selectionError = CourseEditor.error(body);
        for (ToggleButton choice : choices) {
            choice.setOnCheckedChangeListener((button, selected) -> selectionError.setVisibility(View.GONE));
        }
        unknown.setOnCheckedChangeListener((button, checked) -> {
            for (ToggleButton choice : choices) choice.setEnabled(!checked);
            selectionError.setVisibility(View.GONE);
        });
        unknown.setChecked(current == Schedule.UNKNOWN);
        all.setOnClickListener(v -> applyRange(start, end, rangeError, unknown, choices, -1));
        odd.setOnClickListener(v -> applyRange(start, end, rangeError, unknown, choices, 1));
        even.setOnClickListener(v -> applyRange(start, end, rangeError, unknown, choices, 0));

        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("选择上课周")
                .setView(CourseEditor.scroll(body))
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int selected = Schedule.UNKNOWN;
            if (!unknown.isChecked()) {
                for (int i = 0; i < choices.length; i++) {
                    if (choices[i].isChecked()) selected |= 1 << i;
                }
                if (selected == Schedule.UNKNOWN) {
                    CourseEditor.showError(selectionError, "请至少选择一周，或勾选周次待定。");
                    return;
                }
            }
            callback.accept(selected);
            dialog.dismiss();
        }));
        dialog.show();
    }

    private static Button preset(LinearLayout row, String label) {
        Button action = new Button(row.getContext());
        action.setText(label);
        action.setMinimumWidth(0);
        action.setMinWidth(0);
        row.addView(action, new LinearLayout.LayoutParams(0, -2, 1));
        return action;
    }

    private static void applyRange(Spinner start, Spinner end, TextView error, CheckBox unknown,
                                   ToggleButton[] choices, int parity) {
        int first = start.getSelectedItemPosition() + 1;
        int last = end.getSelectedItemPosition() + 1;
        if (first > last) {
            CourseEditor.showError(error, "结束周不能早于起始周。");
            return;
        }
        if (first == last && parity >= 0 && first % 2 != parity) {
            CourseEditor.showError(error, "这个范围内没有所选的单双周。");
            return;
        }
        error.setVisibility(View.GONE);
        unknown.setChecked(false);
        for (int i = 0; i < choices.length; i++) {
            int week = i + 1;
            choices[i].setChecked(week >= first && week <= last && (parity < 0 || week % 2 == parity));
        }
    }

    private static ToggleButton weekButton(Activity activity, int week) {
        ToggleButton button = new ToggleButton(activity);
        String label = Integer.toString(week);
        button.setText(label);
        button.setTextOn(label);
        button.setTextOff(label);
        button.setContentDescription("第 " + week + " 周");
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(0, 0, 0, 0);
        int[][] states = {{-android.R.attr.state_enabled}, {android.R.attr.state_checked}, {}};
        button.setTextColor(new ColorStateList(states, new int[]{0xff65748e, Color.WHITE, 0xff25334e}));
        StateListDrawable backgrounds = new StateListDrawable();
        backgrounds.addState(states[0], fill(activity, 0xfff1f3f7));
        backgrounds.addState(states[1], fill(activity, SELECTED));
        backgrounds.addState(states[2], fill(activity, AVAILABLE));
        button.setBackground(backgrounds);
        return button;
    }

    private static GradientDrawable fill(Activity activity, int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(CourseEditor.dp(activity, 6));
        shape.setColor(color);
        return shape;
    }
}

