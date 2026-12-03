package cn.sanmajiao.xustschedule;

import org.json.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.regex.*;

final class Schedule {
    static final String[] DAYS = {"一","二","三","四","五","六","日"};
    static final Pattern WEEKS = Pattern.compile("(\\d{1,2})(?:\\s*[-~至到—–－]\\s*(\\d{1,2}))?");
    static final Pattern SEMESTER = Pattern.compile("(20\\d\\d)(?:\\s*[-–—－/]\\s*(20\\d\\d))?\\s*(?:学年)?\\s*[- /，,]*\\s*(?:第\\s*)?([12一二])(?:\\s*学期)?");
    static final int MAX_WEEKS = 30;
    static final int MAX_PERIODS = 16;
    static final int UNKNOWN = 0;

    static LocalDate today() { return LocalDate.now(SchoolProfile.DEFAULT.zone()); }

    static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    static String currentId() {
        LocalDate date = today();
        int month = date.getMonthValue();
        return month >= 8 ? date.getYear()+"-1" : (date.getYear()-1)+"-"+(month == 1 ? 1 : 2);
    }

    static String label(String id) {
        String[] parts = id.split("-");
        return parts[0]+"–"+(Integer.parseInt(parts[0])+1)+"  第"+parts[1]+"学期";
    }

    static String termId(String value) {
        String text = value.trim();
        if (text.matches("20\\d\\d-[12]")) return text;
        Matcher m = SEMESTER.matcher(text);
        if (!m.find()) return "";
        return m.group(1)+"-"+("1一".contains(m.group(3)) ? "1" : "2");
    }

    static LocalDate suggestedStart(String id) { return SchoolProfile.DEFAULT.suggestedStart(id); }

    static int mask(String raw) {
        if (raw == null) return UNKNOWN;
        String value = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFKC)
            .replace('、', ',').replace(';', ',').replace('。', ',');
        List<String> groups = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int parentheses = 0;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == ',' && parentheses == 0) {
                groups.add(current.toString());
                current.setLength(0);
            } else {
                if (ch == '(') parentheses++;
                if (ch == ')' && parentheses > 0) parentheses--;
                current.append(ch);
            }
        }
        groups.add(current.toString());
        int result = 0;
        List<String> unqualified = new ArrayList<>();
        for (String segment : groups) {
            String group = segment.trim();
            // A trailing 周(单/双) also qualifies preceding bare ranges in that list.
            if (!group.contains("周") && !group.contains("单") && !group.contains("双")) {
                unqualified.add(group);
                continue;
            }
            if (group.contains("单") || group.contains("双")) {
                unqualified.add(group);
                group = String.join("/", unqualified);
            } else {
                for (String bare : unqualified) result |= groupMask(bare);
            }
            unqualified.clear();
            result |= groupMask(group);
        }
        for (String bare : unqualified) result |= groupMask(bare);
        return result;
    }

    private static int groupMask(String group) {
        int result = 0;
        Matcher matcher = WEEKS.matcher(group);
        boolean odd = group.contains("单"), even = group.contains("双");
        while (matcher.find()) {
            int start = Integer.parseInt(matcher.group(1));
            int end = matcher.group(2) == null ? start : Integer.parseInt(matcher.group(2));
            for (int w = Math.max(1,start); w <= Math.min(MAX_WEEKS,end); w++) {
                if (odd == even || (w % 2 == 1) == odd) result |= 1 << (w-1);
            }
        }
        return result;
    }

    static String weekLabel(int bits) {
        if (bits == UNKNOWN) return "周次未标注";
        StringJoiner out = new StringJoiner("、");
        for (int i = 1; i <= MAX_WEEKS; i++) {
            if ((bits & (1 << (i-1))) == 0) continue;
            int end = i;
            while (end < MAX_WEEKS && (bits & (1 << end)) != 0) end++;
            out.add(end == i ? ""+i : i+"–"+end);
            i = end;
        }
        return out+"周";
    }

    static final class Course {
        final String name, room, teacher, campus;
        final int day, first, last, weeks;
        Course(String name, String room, String teacher, String campus, int day, int first, int last, int weeks) {
            this.name = name.trim(); this.room = room.trim(); this.teacher = teacher.trim(); this.campus = campus.trim();
            this.day = day; this.first = first; this.last = last; this.weeks = weeks;
        }

        boolean valid() { return !name.isEmpty() && day >= 1 && day <= 7 && first >= 1 && last >= first && last <= MAX_PERIODS; }
        boolean active(int week) {
            return week >= 1 && week <= MAX_WEEKS && (weeks == UNKNOWN || (weeks & (1 << (week-1))) != 0);
        }
        String location() { return room.isEmpty() ? "教室待定" : room; }
        String period() { return "第 "+first+(last == first ? "" : "–"+last)+" 节"; }

        JSONObject json() throws JSONException {
            return new JSONObject().put("n",name).put("r",room).put("t",teacher).put("c",campus)
                .put("d",day).put("a",first).put("b",last).put("w",weeks);
        }

        static Course load(JSONObject o) {
            return new Course(o.optString("n"),o.optString("r"),o.optString("t"),o.optString("c"),
                o.optInt("d"),o.optInt("a"),o.optInt("b"),o.optInt("w") & ((1 << MAX_WEEKS) - 1));
        }
    }

    static final Comparator<Course> ORDER = Comparator.comparingInt((Course c) -> c.day)
        .thenComparingInt(c -> c.first).thenComparingInt(c -> c.last).thenComparing(c -> c.name);

    static final class Term {
        final String id;
        final LocalDate start;
        final List<Course> courses;
        final String[] times;
        Term(String id, LocalDate start, List<Course> courses, String[] times) {
            this.id = id; this.start = monday(start);
            this.courses = new ArrayList<>(courses);
            this.courses.sort(ORDER);
            this.times = times.clone();
        }
        int weekOn(LocalDate date) { return (int) ChronoUnit.WEEKS.between(start, monday(date)) + 1; }
        int currentWeek() { return weekOn(today()); }
        int weeks() {
            int total = 20;
            for (Course c : courses) total = Math.max(total, 32 - Integer.numberOfLeadingZeros(c.weeks));
            return total;
        }
        int periods() {
            int total = 10;
            for (Course c : courses) total = Math.max(total, c.last);
            for (int i = total; i < Math.min(times.length, MAX_PERIODS); i++) {
                if (!times[i].isEmpty()) total = i + 1;
            }
            return total;
        }
        String time(int p) { return p > 0 && p <= times.length ? times[p-1] : ""; }
        JSONObject json() throws JSONException {
            JSONArray list = new JSONArray();
            for (Course c : courses) list.put(c.json());
            return new JSONObject().put("id",id).put("start",start.toString())
                .put("courses",list).put("times",new JSONArray(Arrays.asList(times)));
        }
        static Term load(JSONObject o) throws JSONException {
            JSONArray list = o.getJSONArray("courses");
            List<Course> courses = new ArrayList<>();
            for (int i=0;i<list.length();i++) {
                Course c = Course.load(list.getJSONObject(i));
                if (c.valid()) courses.add(c);
            }
            String id = o.getString("id");
            if (!id.matches("20\\d\\d-[12]")) throw new JSONException("Invalid term");
            String[] times = PeriodTimes.defaults();
            JSONArray stored = o.optJSONArray("times");
            if (stored != null) {
                times = new String[MAX_PERIODS];
                for (int i=0;i<times.length;i++) times[i] = stored.optString(i,"");
            }
            return new Term(id,LocalDate.parse(o.getString("start")),courses,times);
        }
    }
}
