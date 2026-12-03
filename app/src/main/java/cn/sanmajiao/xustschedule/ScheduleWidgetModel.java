package cn.sanmajiao.xustschedule;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 桌面小组件的纯数据与分页模型（零 Android 依赖，可直接由 JVM 回归测试）。
 *
 * <p>调用方：{@link ScheduleWidgetProvider} 以及 {@code checks/ImporterChecks.java}。
 * 输入：本机保存的学期集合、当前选中学期 ID、考试列表与当前日期时间；
 * 输出：聚焦视图（供 1×2 / 2×1 显示当前或下节课）与单日分页视图（供 2×2 / 4×2 显示当日课表）。
 *
 * <p>翻页策略：
 * 1. 聚焦视图在 [今天-7天, 今天+14天] 的全部课表/考试条目间按单条前后翻页，基准点为今天下一节未结束的课程；
 * 2. 单日分页视图严格遵守「先翻当天下一页，翻完后再切下一天；向前翻完当天第一页后切到前一天的最后一页」；
 * 3. {@link #nextRefreshMillis} 返回下一次课程开始/结束或次日 00:00:05 的最近时刻，供后台闹钟自动切换“下节课”。
 *
 * <p>停用方式：移除清单中的 Widget Receiver 即可停用全部桌面小组件，不影响主界面运行。
 */
final class ScheduleWidgetModel {
    static final int FOCUS_PAST_DAYS = 7;
    static final int FOCUS_FUTURE_DAYS = 14;
    static final int DAY_MIN_OFFSET = -14;
    static final int DAY_MAX_OFFSET = 30;
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("M/d", Locale.ROOT);

    static final class Entry {
        final boolean exam;
        final String title, location, timeRange, periodLabel;
        final LocalDate date;
        final LocalTime start, end;
        final int sortPeriod;

        Entry(boolean exam, String title, String location, String timeRange, String periodLabel,
                LocalDate date, LocalTime start, LocalTime end, int sortPeriod) {
            this.exam = exam;
            this.title = title;
            this.location = location;
            this.timeRange = timeRange;
            this.periodLabel = periodLabel;
            this.date = date;
            this.start = start;
            this.end = end;
            this.sortPeriod = sortPeriod;
        }

        int sortMinute() {
            return start != null ? start.getHour() * 60 + start.getMinute() : 24 * 60 + sortPeriod;
        }
    }

    static final class FocusPage {
        final Entry entry;
        final String statusTag, pageHint;
        final boolean ongoing, canPrev, canNext, isHome;
        final int clampedOffset;

        FocusPage(Entry entry, String statusTag, String pageHint, boolean ongoing,
                boolean canPrev, boolean canNext, boolean isHome, int clampedOffset) {
            this.entry = entry;
            this.statusTag = statusTag;
            this.pageHint = pageHint;
            this.ongoing = ongoing;
            this.canPrev = canPrev;
            this.canNext = canNext;
            this.isHome = isHome;
            this.clampedOffset = clampedOffset;
        }
    }

    static final class DayPage {
        final List<Entry> items;
        final int highlightIndex;
        final String dayLabel, weekLabel, pageLabel;
        final int dayOffset, pageIndex, totalCount;
        final boolean hasTerm, canPrev, canNext, isTodayHome;

        DayPage(List<Entry> items, int highlightIndex, String dayLabel, String weekLabel, String pageLabel,
                int dayOffset, int pageIndex, int totalCount, boolean hasTerm,
                boolean canPrev, boolean canNext, boolean isTodayHome) {
            this.items = items;
            this.highlightIndex = highlightIndex;
            this.dayLabel = dayLabel;
            this.weekLabel = weekLabel;
            this.pageLabel = pageLabel;
            this.dayOffset = dayOffset;
            this.pageIndex = pageIndex;
            this.totalCount = totalCount;
            this.hasTerm = hasTerm;
            this.canPrev = canPrev;
            this.canNext = canNext;
            this.isTodayHome = isTodayHome;
        }
    }

    private static final Comparator<Entry> ENTRY_ORDER = Comparator
            .comparingInt(Entry::sortMinute)
            .thenComparingInt(e -> e.sortPeriod)
            .thenComparingInt(e -> e.exam ? 0 : 1)
            .thenComparing(e -> e.title);

    private ScheduleWidgetModel() {}

    static Schedule.Term activeTerm(Collection<Schedule.Term> terms, String selected, LocalDate date) {
        if (terms == null || terms.isEmpty()) return null;
        String matched = TimetableWeek.openingTerm(terms, selected, date);
        for (Schedule.Term term : terms) {
            if (term.id.equals(matched)) return term;
        }
        return terms.iterator().next();
    }

    static List<Entry> entriesForDate(Collection<Schedule.Term> terms, String selected,
            List<ExamSchedule.Exam> exams, LocalDate date) {
        List<Entry> entries = new ArrayList<>();
        Schedule.Term term = activeTerm(terms, selected, date);
        if (term != null && TimetableWeek.contains(term, date)) {
            int week = term.weekOn(date);
            int weekday = date.getDayOfWeek().getValue();
            for (Schedule.Course course : term.courses) {
                if (course.day != weekday || !course.active(week)) continue;
                LocalTime start = PeriodTimes.clockEdge(term.time(course.first), true);
                LocalTime end = PeriodTimes.clockEdge(term.time(course.last), false);
                String range = (start != null && end != null && end.isAfter(start))
                        ? start + "–" + end : "";
                String periodLabel = course.first == course.last
                        ? course.first + "节" : course.first + "-" + course.last + "节";
                entries.add(new Entry(false, course.name, course.location(), range, periodLabel,
                        date, start, end, course.first));
            }
        }
        if (exams != null) {
            for (ExamSchedule.Exam exam : exams) {
                if (!exam.date.equals(date)) continue;
                String range = exam.start + (exam.end == null ? "" : "–" + exam.end);
                String loc = exam.room.isEmpty() ? "考场待定"
                        : exam.seat.isEmpty() ? exam.room : exam.room + " · 座" + exam.seat;
                entries.add(new Entry(true, "[考试] " + exam.course, loc, range, "考试",
                        date, exam.start, exam.end, 0));
            }
        }
        entries.sort(ENTRY_ORDER);
        return entries;
    }

    static FocusPage focus(Collection<Schedule.Term> terms, String selected,
            List<ExamSchedule.Exam> exams, LocalDateTime now, int itemOffset) {
        LocalDate today = now.toLocalDate();
        LocalTime nowTime = now.toLocalTime();
        List<Entry> window = new ArrayList<>();
        int baseIndex = -1;
        for (int d = -FOCUS_PAST_DAYS; d <= FOCUS_FUTURE_DAYS; d++) {
            LocalDate date = today.plusDays(d);
            for (Entry entry : entriesForDate(terms, selected, exams, date)) {
                if (baseIndex < 0 && (d > 0 || (d == 0 && !isFinished(entry, nowTime)))) {
                    baseIndex = window.size();
                }
                window.add(entry);
            }
        }
        if (window.isEmpty()) {
            return new FocusPage(null, "近期无课", "", false, false, false, true, 0);
        }
        boolean noUpcoming = baseIndex < 0;
        if (noUpcoming) baseIndex = window.size();

        int maxIndex = noUpcoming ? window.size() : window.size() - 1;
        int target = Math.max(0, Math.min(maxIndex, baseIndex + itemOffset));
        int clampedOffset = target - baseIndex;
        boolean canPrev = target > 0;
        boolean canNext = target < maxIndex;

        if (target >= window.size()) {
            return new FocusPage(null, "近期无课", "", false, canPrev, false, clampedOffset == 0, clampedOffset);
        }
        Entry entry = window.get(target);
        boolean ongoing = entry.date.equals(today) && isOngoing(entry, nowTime);
        String status = focusStatus(entry, today, nowTime, ongoing);
        String hint = entry.date.equals(today) ? "今天" : SHORT_DATE.format(entry.date);
        return new FocusPage(entry, status, hint, ongoing, canPrev, canNext, clampedOffset == 0, clampedOffset);
    }

    static DayPage dayPage(Collection<Schedule.Term> terms, String selected,
            List<ExamSchedule.Exam> exams, LocalDateTime now, int dayOffset, int pageIndex, int pageSize) {
        int clampedDay = Math.max(DAY_MIN_OFFSET, Math.min(DAY_MAX_OFFSET, dayOffset));
        LocalDate today = now.toLocalDate();
        LocalTime nowTime = now.toLocalTime();
        LocalDate targetDate = today.plusDays(clampedDay);

        Schedule.Term term = activeTerm(terms, selected, targetDate);
        boolean hasTerm = term != null;
        List<Entry> all = entriesForDate(terms, selected, exams, targetDate);
        int size = Math.max(1, pageSize);
        int pageCount = all.isEmpty() ? 1 : (all.size() + size - 1) / size;
        int clampedPage = Math.max(0, Math.min(pageCount - 1, pageIndex));

        int from = Math.min(all.size(), clampedPage * size);
        int to = Math.min(all.size(), from + size);
        List<Entry> slice = Collections.unmodifiableList(new ArrayList<>(all.subList(from, to)));

        int highlight = -1;
        if (clampedDay == 0) {
            for (int i = 0; i < slice.size(); i++) {
                if (!isFinished(slice.get(i), nowTime)) {
                    highlight = i;
                    break;
                }
            }
        }

        String dayLabel = formatDayLabel(targetDate, clampedDay);
        String weekLabel;
        if (!hasTerm) {
            weekLabel = "未导入课表";
        } else if (TimetableWeek.contains(term, targetDate)) {
            weekLabel = "第" + term.weekOn(targetDate) + "周";
        } else {
            weekLabel = "假期/非教学周";
        }
        String pageLabel = all.isEmpty() ? "0节" : (clampedPage + 1) + "/" + pageCount;
        boolean canPrev = clampedPage > 0 || clampedDay > DAY_MIN_OFFSET;
        boolean canNext = (clampedPage + 1) * size < all.size() || clampedDay < DAY_MAX_OFFSET;
        return new DayPage(slice, highlight, dayLabel, weekLabel, pageLabel,
                clampedDay, clampedPage, all.size(), hasTerm, canPrev, canNext,
                clampedDay == 0 && clampedPage == 0);
    }

    static int[] stepNext(Collection<Schedule.Term> terms, String selected,
            List<ExamSchedule.Exam> exams, LocalDateTime now, int dayOffset, int pageIndex, int pageSize) {
        DayPage current = dayPage(terms, selected, exams, now, dayOffset, pageIndex, pageSize);
        int size = Math.max(1, pageSize);
        if ((current.pageIndex + 1) * size < current.totalCount) {
            return new int[]{current.dayOffset, current.pageIndex + 1};
        }
        if (current.dayOffset < DAY_MAX_OFFSET) {
            return new int[]{current.dayOffset + 1, 0};
        }
        return new int[]{current.dayOffset, current.pageIndex};
    }

    static int[] stepPrev(Collection<Schedule.Term> terms, String selected,
            List<ExamSchedule.Exam> exams, LocalDateTime now, int dayOffset, int pageIndex, int pageSize) {
        DayPage current = dayPage(terms, selected, exams, now, dayOffset, pageIndex, pageSize);
        int size = Math.max(1, pageSize);
        if (current.pageIndex > 0) {
            return new int[]{current.dayOffset, current.pageIndex - 1};
        }
        if (current.dayOffset > DAY_MIN_OFFSET) {
            int prevDay = current.dayOffset - 1;
            List<Entry> prevEntries = entriesForDate(terms, selected, exams, now.toLocalDate().plusDays(prevDay));
            int lastPage = prevEntries.isEmpty() ? 0 : (prevEntries.size() - 1) / size;
            return new int[]{prevDay, lastPage};
        }
        return new int[]{current.dayOffset, current.pageIndex};
    }

    static long nextRefreshMillis(Collection<Schedule.Term> terms, String selected,
            List<ExamSchedule.Exam> exams, ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        long nowMillis = now.toInstant().toEpochMilli();
        long earliest = today.plusDays(1).atTime(0, 0, 5).atZone(now.getZone()).toInstant().toEpochMilli();
        for (Entry entry : entriesForDate(terms, selected, exams, today)) {
            if (entry.start != null) {
                long startMs = today.atTime(entry.start).atZone(now.getZone()).toInstant().toEpochMilli();
                if (startMs > nowMillis + 1000L) earliest = Math.min(earliest, startMs + 1000L);
            }
            if (entry.end != null) {
                long endMs = today.atTime(entry.end).atZone(now.getZone()).toInstant().toEpochMilli();
                if (endMs > nowMillis + 1000L) earliest = Math.min(earliest, endMs + 1000L);
            }
        }
        return Math.max(nowMillis + 5_000L, earliest);
    }

    private static boolean isOngoing(Entry entry, LocalTime nowTime) {
        if (entry.start == null) return false;
        LocalTime end = entry.end != null ? entry.end : entry.start.plusMinutes(45);
        return !nowTime.isBefore(entry.start) && nowTime.isBefore(end);
    }

    private static boolean isFinished(Entry entry, LocalTime nowTime) {
        if (entry.end != null) return !nowTime.isBefore(entry.end);
        if (entry.start != null) return !nowTime.isBefore(entry.start.plusMinutes(45));
        return false;
    }

    private static String focusStatus(Entry entry, LocalDate today, LocalTime nowTime, boolean ongoing) {
        if (entry.date.equals(today)) {
            if (ongoing) return entry.exam ? "考试中" : "进行中";
            if (entry.start != null && nowTime.isBefore(entry.start)) {
                long mins = Duration.between(nowTime, entry.start).toMinutes();
                if (mins <= 1) return "即将开始";
                if (mins < 60) return mins + "分钟后";
                return "今日下节";
            }
            return isFinished(entry, nowTime) ? "已结束" : "今天";
        }
        if (entry.date.equals(today.plusDays(1))) return "明天";
        if (entry.date.equals(today.minusDays(1))) return "昨天";
        return SHORT_DATE.format(entry.date) + " 周" + Schedule.DAYS[entry.date.getDayOfWeek().getValue() - 1];
    }

    private static String formatDayLabel(LocalDate date, int dayOffset) {
        String wd = "周" + Schedule.DAYS[date.getDayOfWeek().getValue() - 1];
        if (dayOffset == 0) return "今天 " + wd;
        if (dayOffset == 1) return "明天 " + wd;
        if (dayOffset == -1) return "昨天 " + wd;
        return SHORT_DATE.format(date) + " " + wd;
    }
}
