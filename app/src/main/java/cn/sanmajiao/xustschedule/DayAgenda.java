package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static cn.sanmajiao.xustschedule.TimetableUi.*;

final class DayAgenda {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M月d日", Locale.ROOT);
    private static final int INACTIVE = 0xff555f6d;

    private DayAgenda() {}

    static void show(Activity activity, Schedule.Term term, int week, int day, boolean showInactive,
            TimetableView.Listener open) {
        LocalDate date = term.start.plusWeeks(week - 1L).plusDays(day - 1L);
        List<Schedule.Course> courses = new ArrayList<>();
        boolean hasActive = false;
        for (Schedule.Course course : term.courses) {
            if (course.day != day) continue;
            boolean active = course.active(week);
            hasActive |= active;
            if (active || showInactive) courses.add(course);
        }
        showList(activity, term, week, DATE.format(date) + "  周" + Schedule.DAYS[day - 1],
                courses, !hasActive, false, open);
    }

    static void showOverlap(Activity activity, Schedule.Term term, int week, List<Schedule.Course> courses,
            TimetableView.Listener open) {
        showList(activity, term, week, "重叠课程 · " + courses.size() + " 条", courses, false, true, open);
    }

    private static void showList(Activity activity, Schedule.Term term, int week, String title,
            List<Schedule.Course> courses, boolean noActive, boolean overlap, TimetableView.Listener open) {
        LinearLayout body = dialogBody(activity);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(title)
                .setView(scroll(body)).setPositiveButton("关闭", null).create();
        Map<String, Integer> colors = TimetableView.courseColors(term);
        if (noActive) addLine(body, "当天没有课", 15, MUTED);
        for (Schedule.Course course : courses) {
            if (course.active(week)) addCourse(body, term, course, true, colors, overlap, dialog, open);
        }
        for (Schedule.Course course : courses) {
            if (!course.active(week)) addCourse(body, term, course, false, colors, overlap, dialog, open);
        }
        dialog.show();
    }

    private static void addCourse(LinearLayout body, Schedule.Term term, Schedule.Course course, boolean active,
            Map<String, Integer> colors, boolean overlap, AlertDialog dialog, TimetableView.Listener open) {
        Activity activity = (Activity) body.getContext();
        int hue = active ? colors.get(course.name) : INACTIVE;
        LinearLayout item = column(activity);
        int pad = dp(activity, 10);
        item.setPadding(pad, pad, pad, pad);
        GradientDrawable background = rounded(activity, active ? BLUE_PALE : 0xffebedf0, 8);
        item.setBackground(new RippleDrawable(ColorStateList.valueOf(0x20274dc6), background, null));
        String hours = CourseDetails.hours(term, course);
        String timing = course.period() + (hours.isEmpty() ? "" : "  ·  " + hours);
        String status = !active ? "非本周" : course.weeks == Schedule.UNKNOWN ? "周次未标注" : overlap ? "本周" : "";
        if (!status.isEmpty()) timing += "  ·  " + status;
        item.addView(label(activity, timing, 12, hue, false));
        addLine(item, course.name, 15, hue);
        TextView room = label(activity, course.location(), 18, active ? INK : INACTIVE, true);
        LinearLayout.LayoutParams roomParams = new LinearLayout.LayoutParams(-1, -2);
        roomParams.topMargin = dp(activity, 5);
        item.addView(room, roomParams);
        item.setContentDescription(timing + "，" + course.name + "，" + course.location());
        item.setFocusable(true);
        item.setOnClickListener(v -> {
            dialog.dismiss();
            open.open(course);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(activity, 8);
        body.addView(item, params);
    }
}
