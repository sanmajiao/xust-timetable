package cn.sanmajiao.xustschedule;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 课表多格式纯数据导出器（JSON / CSV / ICS）。
 *
 * <p>调用方：{@link ExportFlow} 以及 JVM 回归测试 {@code checks/ImporterChecks.java}。
 * 输入为 {@link Schedule.Term}、可选考试列表与时区；输出为可直接保存或分享的 UTF-8 字节数组，
 * 不依赖 Android UI 或第三方库。
 *
 * <p>策略说明：
 * 1. JSON 导出保留学期的 {@code startDate}、{@code times} 和正方字段名 {@code kbList}，保证经 {@link Importer} 无损回导；
 * 2. CSV 导出带 UTF-8 BOM（\uFEFF）并对包含逗号、换行或引号的字段做 RFC-4180 转义，保证 Excel/WPS 中文不乱码；
 * 3. ICS 导出按课程实际有效上课周展开 {@code VEVENT}，跳过未标注周次或缺少合法节次起止时间的课程，
 *    并使用基于学期与课程字段的确定性 {@code UID} 避免重复导入日历时产生重复日程。
 *
 * <p>停用方式：从 {@link ExportFlow} 移除对应格式选项即可，不影响主应用查看、编辑与导入流程。
 */
final class TimetableExporter {
    private static final DateTimeFormatter ICS_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT);
    private static final DateTimeFormatter ICS_UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT);

    private TimetableExporter() {}

    /** 生成安全的文件名（不含路径分隔符），onlyWeek &gt; 0 时附带周次后缀。 */
    static String fileName(Schedule.Term term, int onlyWeek, String ext) {
        String[] parts = term.id.split("-", 2);
        int startYear = Integer.parseInt(parts[0]);
        String termLabel = startYear + "-" + (startYear + 1) + "第" + parts[1] + "学期";
        String suffix = onlyWeek > 0 ? "-第" + onlyWeek + "周" : "";
        return "西科课表-" + termLabel + suffix + "." + ext;
    }

    /** 导出为可无损重新导入的 UTF-8 JSON（含作息时间与开学日期）。 */
    static byte[] toJson(Schedule.Term term) throws JSONException {
        String[] parts = term.id.split("-", 2);
        JSONArray list = new JSONArray();
        for (Schedule.Course course : term.courses) {
            String period = course.first == course.last
                    ? Integer.toString(course.first)
                    : course.first + "-" + course.last;
            String weeks = course.weeks == Schedule.UNKNOWN ? "" : Schedule.weekLabel(course.weeks);
            list.put(new JSONObject()
                    .put("kcmc", course.name)
                    .put("xqj", Integer.toString(course.day))
                    .put("jcs", period)
                    .put("zcd", weeks)
                    .put("cdmc", course.room)
                    .put("xm", course.teacher)
                    .put("xqmc", course.campus));
        }
        JSONObject root = new JSONObject()
                .put("xnm", parts[0])
                .put("xqm", "1".equals(parts[1]) ? "3" : "12")
                .put("term", term.id)
                .put("startDate", term.start.toString())
                .put("times", new JSONArray(Arrays.asList(term.times)))
                .put("kbList", list);
        return root.toString(2).getBytes(StandardCharsets.UTF_8);
    }

    /** 导出为带 UTF-8 BOM 的标准 CSV，兼容 Excel/WPS 打开及本应用重新导入。 */
    static byte[] toCsv(Schedule.Term term) {
        StringBuilder out = new StringBuilder("\uFEFF课程名称,星期,节次,周次,教室,教师,校区\r\n");
        for (Schedule.Course course : term.courses) {
            String period = course.first == course.last
                    ? Integer.toString(course.first)
                    : course.first + "-" + course.last;
            String weeks = course.weeks == Schedule.UNKNOWN ? "" : Schedule.weekLabel(course.weeks);
            out.append(csvCell(course.name)).append(',')
                    .append("星期").append(Schedule.DAYS[course.day - 1]).append(',')
                    .append(period).append(',')
                    .append(csvCell(weeks)).append(',')
                    .append(csvCell(course.room)).append(',')
                    .append(csvCell(course.teacher)).append(',')
                    .append(csvCell(course.campus)).append("\r\n");
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** 导出为标准 RFC-5545 ICS 日历文件，可直接导入手机系统日历。 */
    static byte[] toIcs(Schedule.Term term, List<ExamSchedule.Exam> exams, ZoneId zone) {
        StringBuilder out = new StringBuilder();
        String zoneId = zone.getId();
        String dtStamp = ICS_UTC.format(LocalDateTime.now(ZoneId.of("UTC")));
        out.append("BEGIN:VCALENDAR\r\n")
                .append("VERSION:2.0\r\n")
                .append("PRODID:-//XUSTSchedule//CN//1.5.0\r\n")
                .append("CALSCALE:GREGORIAN\r\n")
                .append("X-WR-CALNAME:").append(icsText(Schedule.label(term.id))).append("\r\n")
                .append("X-WR-TIMEZONE:").append(icsText(zoneId)).append("\r\n");

        int totalWeeks = term.weeks();
        for (int idx = 0; idx < term.courses.size(); idx++) {
            Schedule.Course course = term.courses.get(idx);
            if (course.weeks == Schedule.UNKNOWN) continue;
            LocalTime start = PeriodTimes.clockEdge(term.time(course.first), true);
            LocalTime end = PeriodTimes.clockEdge(term.time(course.last), false);
            if (start == null || end == null || !end.isAfter(start)) continue;

            for (int w = 1; w <= totalWeeks; w++) {
                if (!course.active(w)) continue;
                LocalDate date = term.start.plusWeeks(w - 1L).plusDays(course.day - 1L);
                String uid = "course-" + term.id + "-w" + w + "-" + idx + "-" + Integer.toHexString(course.name.hashCode())
                        + "@xustschedule.local";
                StringBuilder desc = new StringBuilder("第 ").append(w).append(" 周 · ").append(course.period());
                if (!course.teacher.isEmpty()) desc.append("\\n教师：").append(icsText(course.teacher));
                if (!course.campus.isEmpty()) desc.append("\\n校区：").append(icsText(course.campus));
                String location = course.room.isEmpty() ? course.campus : (course.campus.isEmpty() ? course.room : course.campus + " " + course.room);
                appendEvent(out, uid, dtStamp, zoneId, date.atTime(start), date.atTime(end),
                        course.name, location, desc.toString());
            }
        }

        if (exams != null) {
            LocalDate windowStart = term.start.minusDays(7);
            LocalDate windowEnd = term.start.plusWeeks(totalWeeks).plusDays(14);
            for (int i = 0; i < exams.size(); i++) {
                ExamSchedule.Exam exam = exams.get(i);
                if (exam.date.isBefore(windowStart) || exam.date.isAfter(windowEnd)) continue;
                LocalTime end = exam.end != null && exam.end.isAfter(exam.start) ? exam.end : exam.start.plusHours(2);
                String uid = "exam-" + exam.date + "-" + i + "-" + Integer.toHexString(exam.course.hashCode())
                        + "@xustschedule.local";
                String location = exam.room + (exam.seat.isEmpty() ? "" : (exam.room.isEmpty() ? "座位 " : " 座位 ") + exam.seat);
                String desc = "考试时间：" + exam.timeLabel() + (exam.seat.isEmpty() ? "" : "\\n座位号：" + icsText(exam.seat));
                appendEvent(out, uid, dtStamp, zoneId, exam.date.atTime(exam.start), exam.date.atTime(end),
                        "[考试] " + exam.course, location, desc);
            }
        }

        out.append("END:VCALENDAR\r\n");
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void appendEvent(StringBuilder out, String uid, String dtStamp, String zoneId,
            LocalDateTime start, LocalDateTime end, String summary, String location, String description) {
        out.append("BEGIN:VEVENT\r\n")
                .append("UID:").append(uid).append("\r\n")
                .append("DTSTAMP:").append(dtStamp).append("\r\n")
                .append("DTSTART;TZID=").append(zoneId).append(":").append(ICS_STAMP.format(start)).append("\r\n")
                .append("DTEND;TZID=").append(zoneId).append(":").append(ICS_STAMP.format(end)).append("\r\n")
                .append("SUMMARY:").append(icsText(summary)).append("\r\n");
        if (!location.isEmpty()) out.append("LOCATION:").append(icsText(location)).append("\r\n");
        if (!description.isEmpty()) out.append("DESCRIPTION:").append(description).append("\r\n");
        out.append("END:VEVENT\r\n");
    }

    private static String csvCell(String text) {
        if (text == null || text.isEmpty()) return "";
        boolean quote = text.indexOf(',') >= 0 || text.indexOf('"') >= 0
                || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0;
        if (!quote) return text;
        return '"' + text.replace("\"", "\"\"") + '"';
    }

    private static String icsText(String text) {
        if (text == null) return "";
        return text.replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace(",", "\\,")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n")
                .replace("\r", "");
    }
}
