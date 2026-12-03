package cn.sanmajiao.xustschedule;

import org.json.JSONArray;
import org.json.JSONException;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ExamSchedule {
    private static final Pattern DATE = Pattern.compile("(?<!\\d)(20\\d{2})\\s*[-/.年]\\s*(\\d{1,2})\\s*[-/.月]\\s*(\\d{1,2})(?!\\d)");
    private static final Pattern TIME = Pattern.compile("(?<!\\d)(\\d{1,2})\\s*:\\s*(\\d{2})(?!\\d)");

    static final class Exam {
        final String course, room, seat;
        final LocalDate date;
        final LocalTime start, end;

        Exam(String course, LocalDate date, LocalTime start, LocalTime end, String room, String seat) {
            this.course = course;
            this.date = date;
            this.start = start;
            this.end = end;
            this.room = room;
            this.seat = seat;
        }

        LocalDateTime startsAt() { return date.atTime(start); }

        String timeLabel() { return date + "  " + start + (end == null ? "" : "–" + end); }
    }

    private ExamSchedule() {}

    static List<Exam> read(JSONArray rows) throws JSONException {
        if (rows.length() > 200) throw new JSONException("考试记录过多");
        List<Exam> exams = new ArrayList<>();
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONArray row = rows.getJSONArray(i);
            String course = row.optString(0).trim();
            String when = Normalizer.normalize(row.optString(1), Normalizer.Form.NFKC);
            if (course.isEmpty() || course.length() > 160 || when.length() > 160) {
                throw new JSONException("考试课程或时间格式异常");
            }
            if (when.matches("(?:待定|尚未安排|未安排|未公布|待公布|[-—]+)")) continue;
            Matcher date = DATE.matcher(when);
            Matcher time = TIME.matcher(when);
            if (!date.find() || !time.find()) throw new JSONException("有考试尚未公布具体日期或时间");
            try {
                LocalDate day = LocalDate.of(number(date, 1), number(date, 2), number(date, 3));
                LocalTime first = LocalTime.of(number(time, 1), number(time, 2));
                LocalTime last = time.find() ? LocalTime.of(number(time, 1), number(time, 2)) : null;
                if (last != null && !last.isAfter(first)) throw new JSONException("考试结束时间异常");
                String room = row.optString(2).trim(), seat = row.optString(3).trim();
                if (room.length() > 120 || seat.length() > 30) throw new JSONException("考场信息格式异常");
                String key = course + "\u0000" + day + "\u0000" + first + "\u0000" + last
                    + "\u0000" + room + "\u0000" + seat;
                if (keys.add(key)) exams.add(new Exam(course, day, first, last, room, seat));
            } catch (DateTimeException invalid) {
                throw new JSONException("考试日期或时间无效");
            }
        }
        exams.sort(Comparator.comparing((Exam exam) -> exam.date).thenComparing(exam -> exam.start)
            .thenComparing(exam -> exam.course));
        return exams;
    }

    static List<List<Exam>> week(List<Exam> exams, LocalDate monday) {
        List<List<Exam>> days = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) days.add(new ArrayList<>());
        LocalDate end = monday.plusDays(7);
        for (Exam exam : exams) {
            if (!exam.date.isBefore(monday) && exam.date.isBefore(end)) {
                days.get(exam.date.getDayOfWeek().getValue() - 1).add(exam);
            }
        }
        return days;
    }

    static Exam nearest(List<Exam> exams, LocalDateTime now) {
        for (Exam exam : exams) if (!exam.startsAt().isBefore(now)) return exam;
        return null;
    }

    static String countdown(Exam exam, LocalDateTime now) {
        long minutes = Math.max(0, Duration.between(now, exam.startsAt()).toMinutes());
        if (minutes == 0) return "不足 1 分钟";
        long days = minutes / 1440, hours = minutes / 60 % 24;
        String remaining = days > 0 ? days + " 天 " : "";
        if (hours > 0) remaining += hours + " 小时 ";
        return remaining + (minutes % 60) + " 分钟";
    }

    private static int number(Matcher value, int group) { return Integer.parseInt(value.group(group)); }
}

