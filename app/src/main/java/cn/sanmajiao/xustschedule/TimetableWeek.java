package cn.sanmajiao.xustschedule;

import java.time.LocalDate;
import java.util.Collection;

final class TimetableWeek {
    private TimetableWeek() {}

    static int clamp(Schedule.Term term, int week) {
        return term == null ? 1 : Math.max(1, Math.min(term.weeks(), week));
    }

    static boolean contains(Schedule.Term term, LocalDate date) {
        int current = term.weekOn(date);
        return current >= 1 && current <= term.weeks();
    }

    static int openingWeek(Schedule.Term term, LocalDate today) {
        if (term == null || !contains(term, today)) return 1;
        return term.weekOn(today);
    }

    static String openingTerm(Collection<Schedule.Term> terms, String previous, LocalDate today) {
        Schedule.Term current = null;
        for (Schedule.Term term : terms) {
            if (contains(term, today) && (current == null || term.start.isAfter(current.start)
                    || (term.start.equals(current.start) && term.id.compareTo(current.id) > 0))) {
                current = term;
            }
        }
        return current == null ? previous : current.id;
    }

    static boolean weekChanged(LocalDate previous, LocalDate current) {
        return !Schedule.monday(previous).equals(Schedule.monday(current));
    }
}

