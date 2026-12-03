package cn.sanmajiao.xustschedule;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Finds the next quiet interval from dated courses and the term's saved bell times. */
final class ClassQuietSchedule {
    static final class Window {
        final long start, end;

        Window(long start, long end) {
            this.start = start;
            this.end = end;
        }
    }

    private ClassQuietSchedule() {}

    // Follow the actual date even when the user is viewing a different semester or week.
    static Window next(Collection<Schedule.Term> terms, ZonedDateTime now) {
        TreeMap<LocalDate, Schedule.Term> calendar = new TreeMap<>();
        for (Schedule.Term term : terms) {
            calendar.merge(term.start, term, (a, b) -> a.id.compareTo(b.id) >= 0 ? a : b);
        }
        LocalDate day = now.toLocalDate();
        long clock = now.toInstant().toEpochMilli();
        while (day != null) {
            Map.Entry<LocalDate, Schedule.Term> current = calendar.floorEntry(day);
            if (current == null || !TimetableWeek.contains(current.getValue(), day)) {
                day = calendar.higherKey(day);
                continue;
            }
            Window window = onDay(current.getValue(), day, now.getZone(), clock);
            if (window != null) return window;
            day = day.plusDays(1);
        }
        return null;
    }

    private static Window onDay(Schedule.Term term, LocalDate day, ZoneId zone, long now) {
        int week = term.weekOn(day);
        int weekday = day.getDayOfWeek().getValue();
        List<Window> windows = new ArrayList<>();
        for (Schedule.Course course : term.courses) {
            if (course.day != weekday || !course.active(week)) continue;
            LocalTime start = edge(term.time(course.first), true);
            LocalTime end = edge(term.time(course.last), false);
            // A missing bell time cannot safely be used to mute or restore the device.
            if (start != null && end != null && end.isAfter(start)) {
                windows.add(new Window(day.atTime(start).atZone(zone).toInstant().toEpochMilli(),
                        day.atTime(end).atZone(zone).toInstant().toEpochMilli()));
            }
        }
        windows.sort(Comparator.comparingLong(window -> window.start));
        Window merged = null;
        for (Window window : windows) {
            if (merged == null) merged = window;
            else if (window.start <= merged.end) merged = new Window(merged.start, Math.max(merged.end, window.end));
            else if (merged.end > now) return merged;
            else merged = window;
        }
        return merged != null && merged.end > now ? merged : null;
    }

    private static LocalTime edge(String range, boolean start) {
        if (range.isEmpty()) return null;
        try {
            return LocalTime.parse(PeriodTimes.edge(range, start));
        } catch (DateTimeException invalid) {
            return null;
        }
    }
}
