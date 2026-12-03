package cn.sanmajiao.xustschedule;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Converts exam times into positions on the term's existing period grid. */
final class ExamGrid {
    static class Span {
        int first, last;
        int lane, laneCount = 1;

        Span(int first, int last) {
            this.first = first;
            this.last = last;
        }
    }

    static final class Entry extends Span {
        final ExamSchedule.Exam exam;
        final float startOffset, endOffset;

        Entry(ExamSchedule.Exam exam, Period first, Period last) {
            super(first.row, last.row);
            this.exam = exam;
            startOffset = first.offset(minute(exam.start));
            endOffset = exam.end == null ? 1 : last.offset(minute(exam.end));
        }
    }

    private static final class Period {
        final int row, start, end;

        Period(int row, String time) {
            this.row = row;
            start = minute(LocalTime.parse(PeriodTimes.edge(time, true)));
            end = minute(LocalTime.parse(PeriodTimes.edge(time, false)));
        }

        float offset(int time) {
            return Math.max(0, Math.min(1, (time - start) / (float) (end - start)));
        }
    }

    private ExamGrid() {}

    static List<List<Entry>> week(List<ExamSchedule.Exam> exams, Schedule.Term term, int week) {
        List<List<Entry>> result = new ArrayList<>(7);
        List<Period> periods = new ArrayList<>();
        for (List<ExamSchedule.Exam> day : ExamSchedule.week(exams, term.start.plusWeeks(week - 1L))) {
            List<Entry> entries = new ArrayList<>(day.size());
            if (!day.isEmpty() && periods.isEmpty()) {
                periods = periods(term.times);
                if (periods.isEmpty()) periods = periods(PeriodTimes.defaults());
            }
            for (ExamSchedule.Exam exam : day) {
                int first = startRow(periods, minute(exam.start));
                int last = first;
                // An end exactly at the next period's start still belongs to the earlier period.
                while (exam.end != null && last + 1 < periods.size()
                        && periods.get(last + 1).start < minute(exam.end)) last++;
                entries.add(new Entry(exam, periods.get(first), periods.get(last)));
            }
            result.add(entries);
        }
        return result;
    }

    private static List<Period> periods(String[] times) {
        List<Period> result = new ArrayList<>();
        for (int i = 0; i < times.length; i++) {
            String range = PeriodTimes.range(PeriodTimes.edge(times[i], true), PeriodTimes.edge(times[i], false));
            if (range == null || range.isEmpty()) continue;
            Period period = new Period(i + 1, range);
            // Keep the axis monotonic even when an edited period overlaps a preceding one.
            if (result.isEmpty() || period.start >= result.get(result.size() - 1).end) result.add(period);
        }
        return result;
    }

    private static int startRow(List<Period> periods, int time) {
        int row = 0;
        // The nearer period owns starts in the gap, e.g. 14:00 belongs next to 14:10.
        while (row + 1 < periods.size()
                && 2 * time >= periods.get(row).end + periods.get(row + 1).start) row++;
        return row;
    }

    private static int minute(LocalTime time) { return time.getHour() * 60 + time.getMinute(); }

    /**
     * Assign side-by-side lanes only within a group of touching row spans. Each touched row
     * reserves the full lane so short cards can grow for readable text without covering neighbours.
     * Returns the most lanes any group on this day uses.
     */
    static int place(List<Span> spans) {
        spans.sort(Comparator.comparingInt(span -> span.first));
        int widest = 1;
        for (int start = 0; start < spans.size();) {
            int end = start;
            int last = 0;
            List<Integer> laneEnds = new ArrayList<>();
            while (end < spans.size() && (end == start || spans.get(end).first <= last)) {
                Span span = spans.get(end++);
                last = Math.max(last, span.last);
                int lane = 0;
                while (lane < laneEnds.size() && laneEnds.get(lane) >= span.first) lane++;
                span.lane = lane;
                if (lane == laneEnds.size()) laneEnds.add(span.last);
                else laneEnds.set(lane, span.last);
            }
            for (int i = start; i < end; i++) spans.get(i).laneCount = laneEnds.size();
            widest = Math.max(widest, laneEnds.size());
            start = end;
        }
        return widest;
    }
}
