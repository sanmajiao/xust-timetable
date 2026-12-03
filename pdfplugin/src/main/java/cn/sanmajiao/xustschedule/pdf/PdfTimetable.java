package cn.sanmajiao.xustschedule.pdf;

import android.content.Context;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import com.tom_roush.pdfbox.text.TextPosition;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the text exported by the school’s list and weekly grid. */
final class PdfTimetable {
    private static final Pattern TERM = Pattern.compile("(20\\d{2})\\s*[-–—－至]\\s*20\\d{2}\\s*(?:学年)?\\s*(?:第\\s*)?([12一二])\\s*学期");
    private static final Pattern PERIOD = Pattern.compile("^(?:第)?(?:[（(])?(\\d{1,2}(?:[-~～至到—–－,，、]\\d{1,2})*)节?[）)]?$");
    private static final Pattern INLINE_PERIOD = Pattern.compile("[（(]\\s*(\\d{1,2}(?:\\s*[-–—~至,，、]\\s*\\d{1,2})*)\\s*节\\s*[）)]");
    private static final Pattern METADATA = Pattern.compile("(上课地点|上课教室|上课场地|教室|地点|场地|授课教师|任课教师|教师|老师|校区|教学班|班级|课程代码|课程号|考核方式)\\s*[:：]");
    private static final Pattern TITLE_MARKER = Pattern.compile("(?:^课程(?:名称)?\\s*[:：]|[★☆●○◆■]$)");
    private static final Pattern WEEK = Pattern.compile("(?:第\\s*)?\\d{1,2}(?:\\s*[-~～至到—–－,，、]\\s*\\d{1,2})*\\s*周(?:\\s*[（(]?[单双]周?[）)]?)?");
    private static final Pattern ROOM = Pattern.compile("^(?:\\d+[-－][\\p{L}\\d-－]+|.+(?:实验室|机房|田径场|体育馆|教室)[\\d号]*)$");

    private PdfTimetable() {}
    private static final String DAY_NAMES = "一二三四五六日";

    /** 星期文字转 1-7，无法识别返回 0（与主应用 Importer.day 对应的精简版）。 */
    private static int day(String raw) {
        String value = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFKC)
            .trim().replaceFirst("^(星期|周|礼拜)\\s*", "");
        if (value.matches("[1-7]")) return Integer.parseInt(value);
        if (value.equals("天") || value.equals("日")) return 7;
        int index = value.length() == 1 ? DAY_NAMES.indexOf(value) : -1;
        return index < 0 ? 0 : index + 1;
    }

    /** 取节次文字里的第一个数字作为起始节，找不到返回 {0, 0}（只用于排序和有效性判断）。 */
    private static int[] firstPeriod(String raw) {
        Matcher m = Pattern.compile("\\d{1,2}").matcher(java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFKC));
        int n = m.find() ? Integer.parseInt(m.group()) : 0;
        return new int[]{n, n};
    }

    static JSONObject read(Context context, InputStream input) throws Exception {
        PDFBoxResourceLoader.init(context.getApplicationContext());
        try (PDDocument document = PDDocument.load(input,
                MemoryUsageSetting.setupMainMemoryOnly(24L * 1024 * 1024))) {
            if (document.isEncrypted() || document.getNumberOfPages() > 25) {
                throw new IOException("PDF 已加密或页数过多");
            }
            Reader reader = new Reader();
            reader.getText(document);
            return parse(reader.pages);
        }
    }

    private static JSONObject parse(List<List<Line>> pages) throws Exception {
        JSONArray rows = new JSONArray().put(new JSONArray(
            java.util.Arrays.asList("节次", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")));
        String term = "";
        Columns columns = null;
        int gridSkipped = 0;
        List<Block> blocks = new ArrayList<>();
        Block block = null;
        int day = 0;
        boolean grouped = false;
        for (List<Line> page : pages) {
            int gridHeader = -1;
            WeekColumns grid = null;
            for (int i = 0; i < page.size(); i++) {
                grid = WeekColumns.find(page.get(i));
                if (grid != null) {
                    gridHeader = i;
                    break;
                }
            }
            if (grid != null) {
                gridSkipped += appendGrid(rows, page.subList(gridHeader + 1, page.size()), grid);
                columns = null;
            }
            for (Line line : page) {
                Matcher termMatch = TERM.matcher(line.text(Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY));
                if (termMatch.find()) {
                    String found = termMatch.group(1) + ("1一".contains(termMatch.group(2)) ? "-1" : "-2");
                    if (!term.isEmpty() && !term.equals(found)) throw new IOException("PDF 含多个学期");
                    term = found;
                }
                if (grid != null) continue;
                Columns header = Columns.find(line);
                if (header != null) {
                    columns = header;
                    continue;
                }
                if (columns == null) continue;
                String full = line.text(columns.dayStart, Float.POSITIVE_INFINITY).replaceAll("\\s+", "");
                if (full.matches("(?:星期|周|礼拜)[一二三四五六日天]")) {
                    grouped = true;
                    day = day(full);
                    block = null;
                    continue;
                }
                String dayText = line.text(columns.dayStart, columns.periodStart);
                int nextDay = dayText.matches("(?:星期|周|礼拜).*") ? day(dayText) : 0;
                if (nextDay > 0 && nextDay != day) {
                    day = nextDay;
                    grouped = false;
                    block = null;
                }
                float periodStart = grouped ? columns.dayStart : columns.periodStart;
                float courseStart = grouped ? columns.periodStart : columns.courseStart;
                Matcher nextPeriod = PERIOD.matcher(line.text(periodStart, courseStart).replaceAll("\\s+", ""));
                if (nextPeriod.matches() && day > 0) {
                    block = new Block(day, nextPeriod.group(1));
                    blocks.add(block);
                }
                String content = line.text(courseStart, Float.POSITIVE_INFINITY);
                if (!content.isEmpty() && block != null) block.lines.add(content);
            }
        }
        int skipped = gridSkipped;
        for (Block item : blocks) {
            if (item.lines.isEmpty()) continue;
            int first = firstPeriod(item.period)[0];
            if (first == 0) continue;
            List<String> courses = new ArrayList<>();
            List<String> buffer = new ArrayList<>();
            for (String line : item.lines) {
                // An explicit course label starts a new record in the same slot.
                if (line.matches("^课程(?:名称)?\\s*[:：].*") && !buffer.isEmpty()) {
                    addCourse(courses, buffer, item.period);
                    buffer.clear();
                }
                buffer.add(line);
            }
            addCourse(courses, buffer, item.period);
            if (courses.isEmpty()) {
                skipped++;
                continue;
            }
            appendRow(rows, item.day, Integer.toString(first), courses);
        }
        return new JSONObject().put("rows", rows).put("term", term).put("skipped", skipped);
    }

    private static void appendRow(JSONArray rows, int day, String period, List<String> courses) {
        JSONArray row = new JSONArray().put(period);
        for (int slot = 1; slot <= 7; slot++) row.put(slot == day ? String.join("\n\n", courses) : "");
        rows.put(row);
    }

    private static int appendGrid(JSONArray rows, List<Line> lines, WeekColumns columns) {
        int skipped = 0;
        for (int day = 1; day <= 7; day++) {
            List<String> courses = new ArrayList<>();
            List<String> current = new ArrayList<>();
            float previous = 0;
            boolean hasWeek = false;
            for (Line line : lines) {
                String text = line.text(columns.edges[day - 1], columns.edges[day]).trim();
                if (text.isEmpty()) continue;
                if (hasWeek && (line.baseline - previous > 24 || TITLE_MARKER.matcher(text).find())) {
                    if (!addCourse(courses, current, null)) skipped++;
                    current.clear();
                    hasWeek = false;
                }
                current.add(text);
                if (!hasWeek) hasWeek = WEEK.matcher(String.join("\n", current)).find();
                previous = line.baseline;
            }
            if (!current.isEmpty() && !addCourse(courses, current, null)) skipped++;
            if (!courses.isEmpty()) appendRow(rows, day, "", courses);
        }
        return skipped;
    }

    private static boolean addCourse(List<String> courses, List<String> lines, String period) {
        String text = String.join("\n", lines).replaceAll("\\p{Co}", "");
        Matcher week = WEEK.matcher(text);
        if (!week.find()) return false;
        String prefix = text.substring(0, week.start()).trim();
        Matcher times = INLINE_PERIOD.matcher(prefix);
        boolean hasPeriod = times.find();
        if (hasPeriod) period = times.group(1).replaceAll("\\s+", "");
        if (period == null || firstPeriod(period)[0] == 0) return false;
        String title = (hasPeriod ? prefix.substring(0, times.start()) : prefix)
            .replaceFirst("(?s)\\s*(?:上课)?周[次数]\\s*[:：]\\s*$", "")
            .replace("\n", "").trim().replaceAll("[★☆●○◆■]+$", "").trim();
        if (title.isEmpty() || title.length() > 130) return false;
        StringBuilder record = new StringBuilder(title).append('\n').append(week.group().replaceAll("\\s+", ""))
            .append('\n').append(period).append("节");
        String details = text.substring(week.end());
        Matcher metadata = METADATA.matcher(details);
        int valueStart = 0;
        String field = "";
        while (metadata.find()) {
            appendDetail(record, field, details.substring(valueStart, metadata.start()));
            field = metadata.group(1);
            valueStart = metadata.end();
        }
        appendDetail(record, field, details.substring(valueStart));
        courses.add(record.toString());
        return true;
    }

    private static void appendDetail(StringBuilder record, String field, String raw) {
        String value = raw.trim().replaceAll("\\s*([-–—－])\\s*", "$1");
        if (value.isEmpty()) return;
        if (field.endsWith("地点") || field.endsWith("教室") || field.endsWith("场地")) {
            record.append("\n教室：").append(value.split("\\R", 2)[0]);
        } else if (field.endsWith("教师") || field.equals("老师") || field.equals("校区")) {
            record.append('\n').append(field).append('：').append(value.split("\\R", 2)[0]);
        } else if (field.isEmpty()) {
            for (String line : value.split("\\R")) {
                if (ROOM.matcher(line.trim()).matches()) {
                    record.append("\n教室：").append(line.trim());
                    break;
                }
            }
        }
    }

    private static final class WeekColumns {
        final float[] edges = new float[8];

        static WeekColumns find(Line line) {
            float[] headers = new float[7];
            String days = "一二三四五六日";
            for (int index = 0; index < headers.length; index++) {
                String weekday = days.substring(index, index + 1);
                float center = line.label("星期" + weekday);
                if (center < 0) center = line.label("周" + weekday);
                if (center < 0 && index == 6) center = line.label("星期天");
                if (center < 0 || (index > 0 && center - headers[index - 1] < 12)) return null;
                headers[index] = center;
            }
            WeekColumns columns = new WeekColumns();
            for (int i = 1; i < headers.length; i++) {
                columns.edges[i] = (headers[i - 1] + headers[i]) / 2;
            }
            columns.edges[0] = 2 * headers[0] - columns.edges[1];
            columns.edges[7] = 2 * headers[6] - columns.edges[6];
            return columns;
        }
    }

    private static final class Block {
        final int day;
        final String period;
        final List<String> lines = new ArrayList<>();

        Block(int day, String period) {
            this.day = day;
            this.period = period;
        }
    }

    private static final class Columns {
        final float dayStart;
        final float periodStart;
        final float courseStart;

        Columns(float day, float period, float course) {
            dayStart = day - 45;
            periodStart = (day + period) / 2;
            courseStart = (period + course) / 2;
        }

        static Columns find(Line line) {
            float day = line.label("星期"), period = line.label("节次"), course = line.label("课表信息");
            if (day >= 0 && period > day && course > period) {
                return new Columns(day, period, course);
            }
            return null;
        }
    }

    private static final class Line {
        final float baseline;
        final List<TextPosition> glyphs = new ArrayList<>();

        Line(float baseline) {
            this.baseline = baseline;
        }

        String text(float start, float end) {
            StringBuilder out = new StringBuilder();
            float right = Float.NEGATIVE_INFINITY;
            for (TextPosition glyph : glyphs) {
                float x = glyph.getXDirAdj();
                if (x < start || x >= end) continue;
                if (out.length() > 0 && x - right > 5) out.append(' ');
                out.append(glyph.getUnicode());
                right = x + glyph.getWidthDirAdj();
            }
            return out.toString().trim();
        }

        float label(String label) {
            StringBuilder joined = new StringBuilder();
            List<Float> positions = new ArrayList<>();
            for (TextPosition glyph : glyphs) {
                String text = glyph.getUnicode();
                for (int i = 0; i < text.length(); i++) {
                    char character = text.charAt(i);
                    if (Character.isWhitespace(character)) continue;
                    joined.append(character);
                    positions.add(glyph.getXDirAdj() + glyph.getWidthDirAdj() * (i + 0.5f) / text.length());
                }
            }
            int index = joined.indexOf(label);
            return index < 0 ? -1 : (positions.get(index) + positions.get(index + label.length() - 1)) / 2;
        }
    }

    private static final class Reader extends PDFTextStripper {
        final List<List<Line>> pages = new ArrayList<>();
        final List<TextPosition> glyphs = new ArrayList<>();
        int count;

        Reader() throws IOException {}

        @Override protected void processTextPosition(TextPosition glyph) {
            if (++count <= 80_000 && !glyph.getUnicode().isEmpty()) glyphs.add(glyph);
        }

        @Override protected void endPage(com.tom_roush.pdfbox.pdmodel.PDPage page) throws IOException {
            if (count > 80_000) throw new IOException("PDF 文本过多");
            glyphs.sort(Comparator.comparingDouble(TextPosition::getYDirAdj));
            List<Line> lines = new ArrayList<>();
            Line line = null;
            for (TextPosition glyph : glyphs) {
                if (line == null || glyph.getYDirAdj() - line.baseline > 2) {
                    line = new Line(glyph.getYDirAdj());
                    lines.add(line);
                }
                line.glyphs.add(glyph);
            }
            for (Line row : lines) row.glyphs.sort(Comparator.comparingDouble(TextPosition::getXDirAdj));
            pages.add(lines);
            glyphs.clear();
            super.endPage(page);
        }
    }
}

