package cn.sanmajiao.xustschedule;

import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;

final class PeriodTimes {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    private PeriodTimes() {}

    static String[] defaults() {
        String[] periods = Arrays.copyOf(SchoolProfile.DEFAULT.defaultPeriodTimes(), Schedule.MAX_PERIODS);
        for (int i = 0; i < periods.length; i++) if (periods[i] == null) periods[i] = "";
        return periods;
    }

    static String[] forImport(Schedule.Term existing, String[] imported) {
        if (existing != null) return existing.times.clone();
        String[] out = defaults();
        if (imported == null) return out;
        for (int i = 0; i < Math.min(out.length, imported.length); i++) {
            if (imported[i] == null) continue;
            String[] parts = imported[i].split("[–—-]", 2);
            if (parts.length != 2) continue;
            String valid = range(parts[0], parts[1]);
            if (valid != null) out[i] = valid;
        }
        return out;
    }

    static String edge(String period, boolean start) {
        if (period.isEmpty()) return "";
        String[] parts = period.split("[–—-]", 2);
        return start ? parts[0] : parts[parts.length - 1];
    }

    /** 解析节次时间字符串（如 "08:00–08:45"）的起止时刻，无法解析时返回 null。 */
    static LocalTime clockEdge(String period, boolean start) {
        if (period == null || period.isEmpty()) return null;
        try {
            return LocalTime.parse(edge(period, start));
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    static String range(String from, String until) {
        if (from.trim().isEmpty() && until.trim().isEmpty()) return "";
        String a = clock(from), b = clock(until);
        if (a == null || b == null || a.compareTo(b) >= 0) return null;
        return a + "–" + b;
    }

    private static String clock(String value) {
        String text = value.trim().replace('：', ':');
        if (!text.matches("\\d{1,2}:\\d{2}")) return null;
        if (text.length() == 4) text = "0" + text;
        try {
            return TIME.format(LocalTime.parse(text));
        } catch (DateTimeException invalid) {
            return null;
        }
    }
}

