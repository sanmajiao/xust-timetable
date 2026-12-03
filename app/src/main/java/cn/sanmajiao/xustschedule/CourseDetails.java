package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.LinearLayout;

import static cn.sanmajiao.xustschedule.TimetableUi.*;

final class CourseDetails {
    private CourseDetails() {}

    static void show(Activity activity, Schedule.Term term, Schedule.Course course, int week, Runnable edit) {
        LinearLayout body = dialogBody(activity);
        addDetail(body, "课程名称", course.name);
        addDetail(body, "上课时间", "周" + Schedule.DAYS[course.day - 1] + " · " + course.period());
        String hours = hours(term, course);
        if (!hours.isEmpty()) addDetail(body, "课时", hours);
        addDetail(body, "教室", course.location());
        addDetail(body, "教师", course.teacher.isEmpty() ? "未提供" : course.teacher);
        addDetail(body, "校区", course.campus.isEmpty() ? "未提供" : course.campus);
        addDetail(body, "上课周次", Schedule.weekLabel(course.weeks));
        addDetail(body, "第 " + week + " 周", course.weeks == Schedule.UNKNOWN ? "来源没有标注周次，暂按每周显示"
                : course.active(week) ? "本周上课" : "非本周");
        new AlertDialog.Builder(activity).setTitle("课程详情").setView(scroll(body))
                .setNeutralButton("编辑课程", (d, w) -> edit.run()).setPositiveButton("关闭", null).show();
    }

    static String hours(Schedule.Term term, Schedule.Course course) {
        String first = term.time(course.first), last = term.time(course.last);
        if (first.isEmpty() && last.isEmpty()) return "";
        return course.first == course.last ? first : clockEdge(first, true) + "–" + clockEdge(last, false);
    }

    private static String clockEdge(String text, boolean start) {
        return text.isEmpty() ? "待定" : PeriodTimes.edge(text, start);
    }

    private static void addDetail(LinearLayout body, String title, String value) {
        addLine(body, title, 12, MUTED);
        addLine(body, value, 15, INK);
    }
}

