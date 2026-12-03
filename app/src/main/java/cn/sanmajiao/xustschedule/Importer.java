package cn.sanmajiao.xustschedule;

import org.json.*;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import static cn.sanmajiao.xustschedule.Schedule.*;

final class Importer {
    private static final Pattern PERIOD = Pattern.compile("(\\d{1,2})(?:\\s*[-~～至到—–－]\\s*(\\d{1,2}))?");
    private static final Pattern GRID_PERIOD = Pattern.compile("(?:第[ \\t]*)?(\\d{1,2}(?:[ \\t]*[-~～至到—–－,，、][ \\t]*\\d{1,2})*)[ \\t]*节");
    private static final Pattern GRID_WEEK = Pattern.compile("(?:第\\s*)?([0-9][0-9 \\t,，、;；\\-~～至到—–－单双周()（）]*周(?:[ \\t]*[（(]?[单双]周?[）)]?)?)");
    private static final Pattern ROOM = Pattern.compile("(?:上课地点|上课教室|上课场地|教学场地|地点|教室|场地)\\s*[：:]\\s*(.+)|[@＠]\\s*(.+)");
    private static final Pattern TEACHER = Pattern.compile("(?:任课教师|授课教师|教师|老师)\\s*[：:]\\s*(.+)");
    private static final Pattern CAMPUS = Pattern.compile("校区\\s*[：:]\\s*(.+)");
    private static final Charset UTF8 = StandardCharsets.UTF_8;
    static final int LIMIT = 8 * 1024 * 1024;
    private static final int MAX_ROWS = 5000;
    private static final int MAX_COLUMNS = 64;
    private static final int MAX_ENTRIES = 3000;
    private static final int MAX_FIELD = 300;
    private static final int MAX_CELL = 8192;

    static final class Result {
        final Map<String, Course> entries = new LinkedHashMap<>();
        String id = "";
        LocalDate start;
        String[] times;
        int skipped;
        void add(Course course) {
            if (!course.valid() || course.name.length() > MAX_FIELD || course.room.length() > MAX_FIELD
                    || course.teacher.length() > MAX_FIELD || course.campus.length() > MAX_FIELD
                    || entries.size() >= MAX_ENTRIES) {
                skipped++;
                return;
            }
            String key = String.join("\u0001", course.name, course.room, course.teacher, course.campus,
                ""+course.day, ""+course.first, ""+course.last, ""+course.weeks);
            entries.putIfAbsent(key, course);
        }
        List<Course> courses() { return new ArrayList<>(entries.values()); }
    }

    static String pick(JSONObject obj, String... keys) {
        for (String key : keys) {
            String value = obj.optString(key, "").trim();
            if (!value.isEmpty() && !value.equals("null")) return value;
        }
        return "";
    }

    static int day(String raw) {
        if (raw.length() > MAX_FIELD) return 0;
        String value = Normalizer.normalize(raw, Normalizer.Form.NFKC)
            .trim().replaceFirst("^(星期|周|礼拜)\\s*", "");
        if (value.matches("[1-7]")) return Integer.parseInt(value);
        if (value.equals("天") || value.equals("日")) return 7;
        for (int i=0;i<DAYS.length;i++) if (DAYS[i].equals(value)) return i+1;
        return 0;
    }

    static int[] period(String raw) {
        List<int[]> ranges = periods(raw);
        return ranges.isEmpty() ? new int[]{0, 0} : ranges.get(0);
    }

    private static List<int[]> periods(String raw) {
        if (raw.length() > MAX_FIELD) return Collections.emptyList();
        String value = Normalizer.normalize(raw, Normalizer.Form.NFKC).replaceAll("[第节()]", "").trim();
        if (value.isEmpty()) return Collections.emptyList();
        boolean[] present = new boolean[MAX_PERIODS + 1];
        for (String item : value.split("[,，、;；]", -1)) {
            Matcher matcher = PERIOD.matcher(item.trim());
            if (!matcher.matches()) return Collections.emptyList();
            int first = Integer.parseInt(matcher.group(1));
            int last = matcher.group(2) == null ? first : Integer.parseInt(matcher.group(2));
            if (first < 1 || last < first || last > MAX_PERIODS) return Collections.emptyList();
            for (int period = first; period <= last; period++) present[period] = true;
        }
        List<int[]> ranges = new ArrayList<>();
        for (int first = 1; first <= MAX_PERIODS; first++) {
            if (!present[first]) continue;
            int last = first;
            while (last < MAX_PERIODS && present[last + 1]) last++;
            ranges.add(new int[]{first, last});
            first = last;
        }
        return ranges;
    }

    static void fromRecord(Result result, JSONObject o) {
        String name = pick(o,"kcmc","name","courseName");
        int weekday = day(pick(o,"xqj","xqjmc","day","weekday"));
        String weeks = pick(o,"zcd","weeks","week");
        if (weeks.length() > MAX_FIELD) {
            result.skipped++;
            return;
        }
        int bits = mask(weeks);
        if (o.has("startWeek")) {
            int begin = o.optInt("startWeek");
            int end = o.optInt("endWeek", begin);
            int type = o.optInt("type");
            if (begin < 1 || end < begin || end > MAX_WEEKS || type < 0 || type > 2) {
                result.skipped++;
                return;
            }
            weeks = begin+"-"+end+(type == 1 ? " 单" : type == 2 ? " 双" : "");
            bits = mask(weeks);
        }
        if (!weeks.isEmpty() && bits == UNKNOWN && !unknownWeeks(weeks)) {
            result.skipped++;
            return;
        }
        List<int[]> ranges = periods(pick(o,"jcs","jc","period"));
        if (o.has("first") || o.has("last") || o.has("startNode") || o.has("step")) {
            int[] parsed = ranges.isEmpty() ? new int[]{0, 0} : ranges.get(0);
            int first = o.optInt("first", o.optInt("startNode", parsed[0]));
            int last = o.optInt("last", first == parsed[0] ? parsed[1] : first);
            if (o.has("step")) {
                int step = o.optInt("step");
                if (step < 1 || step > MAX_PERIODS) {
                    result.skipped++;
                    return;
                }
                last = first + step - 1;
            }
            ranges = Collections.singletonList(new int[]{first, last});
        }
        if (ranges.isEmpty()) {
            result.skipped++;
            return;
        }
        for (int[] range : ranges) {
            result.add(new Course(name, pick(o,"cdmc","jxcdmc","room","classroom","position","location"),
                pick(o,"xm","jsxm","teacher"), pick(o,"xqmc","campus"), weekday, range[0], range[1], bits));
        }
    }

    private static boolean unknownWeeks(String text) {
        return text.matches("[-—–]|待定|未定|未知|未标注|周次未标注");
    }

    static Result json(JSONObject object) throws JSONException {
        Result result = new Result();
        JSONArray records = object.optJSONArray("kbList");
        if (records == null) records = object.optJSONArray("records");
        JSONArray rows = object.optJSONArray("rows");
        if (records == null && rows == null) throw new JSONException("找不到课表记录");
        result.id = jsonTerm(object);
        result.start = startDate(pick(object, "startDate"));
        result.skipped = Math.max(0, Math.min(MAX_ROWS, object.optInt("skipped")));
        JSONArray times = object.optJSONArray("times");
        if (times != null) {
            String[] imported = new String[MAX_PERIODS];
            for (int i = 0; i < Math.min(times.length(), MAX_PERIODS); i++) {
                if (!times.isNull(i)) imported[i] = times.optString(i, "");
            }
            result.times = PeriodTimes.forImport(null, imported);
        }
        if (records != null) {
            checkLength(records);
            String inferred = "";
            boolean mixed = false;
            for (int i=0;i<records.length();i++) {
                JSONObject record = records.optJSONObject(i);
                if (record == null) {
                    result.skipped++;
                    continue;
                }
                fromRecord(result,record);
                String term = jsonTerm(record);
                if (!term.isEmpty()) {
                    if (inferred.isEmpty()) inferred = term;
                    else if (!inferred.equals(term)) mixed = true;
                }
            }
            if (mixed || (!result.id.isEmpty() && !inferred.isEmpty() && !result.id.equals(inferred))) {
                throw new JSONException("文件含多个学期，请按学期分别导入");
            }
            if (result.id.isEmpty()) result.id = inferred;
        }
        if (result.entries.isEmpty() && rows != null) {
            checkLength(rows);
            List<List<String>> table = new ArrayList<>();
            for (int i=0;i<rows.length();i++) {
                JSONArray row = rows.optJSONArray(i);
                if (row == null) continue;
                List<String> cells = new ArrayList<>();
                for (int j=0;j<Math.min(row.length(), MAX_COLUMNS);j++) {
                    cells.add(row.isNull(j) ? "" : row.optString(j,""));
                }
                table.add(cells);
            }
            tabular(result,table);
        }
        return result;
    }

    private static String jsonTerm(JSONObject object) {
        String year = pick(object,"xnm","year");
        String code = pick(object,"xqm","termCode");
        if (year.matches("20\\d\\d(?:[-–—]20\\d\\d)?")) {
            if (code.matches("3|1")) return year.substring(0,4)+"-1";
            if (code.matches("12|2")) return year.substring(0,4)+"-2";
        }
        return termId(pick(object,"term","title"));
    }

    private static LocalDate startDate(String value) {
        try { return LocalDate.parse(value); }
        catch (RuntimeException ignored) { return null; }
    }

    private static void checkLength(JSONArray values) throws JSONException {
        if (values.length() > MAX_ROWS) throw new JSONException("课表记录过多");
    }

    static Result wakeup(String text) throws JSONException {
        JSONArray names = null, meetings = null;
        JSONObject settings = null;
        JSONArray clocks = null;
        for (String line : text.split("\\R")) {
            line = line.trim();
            if (line.startsWith("{")) {
                JSONObject o = new JSONObject(line);
                if (o.has("startDate") || o.has("tableName")) settings = o;
                continue;
            }
            if (!line.startsWith("[") || !line.endsWith("]")) continue;
            JSONArray list = new JSONArray(line);
            checkLength(list);
            JSONObject first = list.optJSONObject(0);
            if (first == null) continue;
            if (first.has("courseName")) names = list;
            else if (first.has("startNode") && first.has("day")) meetings = list;
            else if (first.has("startTime") && first.has("endTime")) clocks = list;
        }
        if (names == null || meetings == null) throw new JSONException("无法识别 WakeUp 备份");
        Map<Integer,String> lookup = new HashMap<>();
        for (int i=0;i<names.length();i++) {
            JSONObject o = names.optJSONObject(i);
            if (o != null && o.has("id")) lookup.put(o.optInt("id", -1),pick(o,"courseName"));
        }
        Result result = new Result();
        if (settings != null) {
            result.id = termId(pick(settings,"tableName","name"));
            result.start = startDate(pick(settings,"startDate"));
        }
        if (clocks != null) {
            result.times = new String[MAX_PERIODS];
            Arrays.fill(result.times, "");
            for (int i=0;i<clocks.length();i++) {
                JSONObject o = clocks.optJSONObject(i);
                if (o == null) continue;
                int node = o.optInt("node",i+1);
                String start = pick(o,"startTime"), end = pick(o,"endTime");
                if (node >= 1 && node <= MAX_PERIODS && clock(start) && clock(end)) {
                    if (start.length() == 4) start = "0"+start;
                    if (end.length() == 4) end = "0"+end;
                    if (start.compareTo(end) < 0) result.times[node-1] = start+"–"+end;
                }
            }
        }
        for (int i=0;i<meetings.length();i++) {
            JSONObject o = meetings.optJSONObject(i);
            if (o == null) {
                result.skipped++;
                continue;
            }
            o.put("name",lookup.getOrDefault(o.optInt("id", -2),""));
            fromRecord(result,o);
        }
        return result;
    }

    static boolean clock(String s) { return s.matches("(?:[01]?\\d|2[0-3]):[0-5]\\d"); }

    static byte[] read(InputStream in, int limit) throws IOException {
        if (in == null) throw new IOException("无法读取课表文件");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int len; (len=in.read(buffer))!=-1;) {
            if (out.size()+len > limit) throw new IOException("课表文件过大");
            out.write(buffer,0,len);
        }
        return out.toByteArray();
    }

    static String decode(byte[] data) throws CharacterCodingException {
        if (data.length >= 2 && ((data[0] == (byte)0xff && data[1] == (byte)0xfe)
                || (data[0] == (byte)0xfe && data[1] == (byte)0xff))) {
            return StandardCharsets.UTF_16.newDecoder().decode(ByteBuffer.wrap(data)).toString();
        }
        try {
            String utf = UTF8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
            return utf.startsWith("\uFEFF") ? utf.substring(1) : utf;
        } catch (CharacterCodingException invalidUtf8) {
            return Charset.forName("GB18030").newDecoder().decode(ByteBuffer.wrap(data)).toString();
        }
    }

    static Result file(byte[] data) throws Exception {
        if (data.length > LIMIT) throw new IOException("课表文件过大");
        if (data.length >= 4 && data[0]=='P' && data[1]=='K' && data[2]==3 && data[3]==4) return xlsx(data);
        String text = decode(data).trim();
        if (text.startsWith("{") || text.startsWith("[")) {
            checkJsonDepth(text);
            Object value = readSingleJson(text);
            if (value instanceof JSONObject) return json((JSONObject) value);
            if (value instanceof JSONArray) return json(new JSONObject().put("records", value));
            return wakeup(text);
        }
        Result result = new Result();
        tabular(result, csv(text, text.split("\\R",2)[0].contains("\t") ? '\t' : ','));
        return result;
    }

    private static void checkJsonDepth(String text) throws JSONException {
        char quote = 0;
        int depth = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quote != 0) {
                if (ch == '\\') i++;
                else if (ch == quote) quote = 0;
            } else if (ch == '"' || ch == '\'') quote = ch;
            else if (ch == '{' || ch == '[') {
                if (++depth > 64) throw new JSONException("课表 JSON 嵌套过深");
            } else if (ch == '}' || ch == ']') depth = Math.max(0, depth - 1);
        }
    }

    private static Object readSingleJson(String text) {
        try {
            JSONTokener tokenizer = new JSONTokener(text);
            Object value = tokenizer.nextValue();
            return tokenizer.nextClean() == 0 ? value : null;
        } catch (JSONException malformed) {
            return null;
        }
    }

    static List<List<String>> csv(String source, char separator) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        for (int i=0;i<source.length();i++) {
            char ch = source.charAt(i);
            if (ch == '"' && quoted && i+1<source.length() && source.charAt(i+1)=='"') {
                value.append('"'); i++;
            } else if (ch == '"' && (quoted || value.length()==0)) {
                quoted = !quoted;
            } else if (!quoted && (ch == separator || ch == '\n' || ch == '\r')) {
                if (row.size() >= MAX_COLUMNS) throw new IOException("课表表格列数过多");
                row.add(value.toString()); value.setLength(0);
                if (ch != separator) {
                    if (rows.size() >= MAX_ROWS) throw new IOException("课表表格行数过多");
                    rows.add(row); row = new ArrayList<>();
                    if (ch == '\r' && i+1<source.length() && source.charAt(i+1)=='\n') i++;
                }
            } else value.append(ch);
            if (value.length() > MAX_CELL) throw new IOException("课表单元格内容过长");
        }
        if (quoted) throw new IOException("CSV 有未闭合的引号");
        if (rows.size() >= MAX_ROWS || row.size() >= MAX_COLUMNS) throw new IOException("课表表格过大");
        row.add(value.toString());
        rows.add(row);
        return rows;
    }

    static String at(List<String> row, int index) {
        return index >= 0 && index < row.size() ? row.get(index).trim() : "";
    }

    static int field(List<String> row, String... names) {
        for (int i=0;i<row.size();i++) {
            String cell = row.get(i);
            if (cell.length() > MAX_FIELD) continue;
            String value = cell.replaceAll("\\s+","").toLowerCase(Locale.ROOT);
            for (String name : names) if (value.equals(name)) return i;
        }
        return -1;
    }

    static void tabular(Result result, List<List<String>> rows) {
        int[] weekdays = null;
        int nextSection = 1;
        for (int i=0;i<rows.size();i++) {
            List<String> row = rows.get(i);
            if (i < 8 && result.id.isEmpty()) for (String cell : row) {
                if (cell.length() <= MAX_FIELD) result.id = termId(cell);
                if (!result.id.isEmpty()) break;
            }
            int name = field(row,"课程","课程名称","课程名","kcmc","name");
            int dayCol = field(row,"星期","星期几","上课星期","周几","xqj","day","weekday");
            int periodCol = field(row,"节次","上课节次","jcs","period");
            int firstCol = field(row,"开始节次","起始节次","开始节数","first");
            if (name >= 0 && dayCol >= 0 && (periodCol >= 0 || firstCol >= 0)) {
                int lastCol = field(row,"结束节次","结束节数","last");
                int room = field(row,"教室","上课教室","上课地点","地点","场地","教室名称","cdmc","room");
                int teacher = field(row,"教师","授课教师","任课教师","老师","xm","teacher");
                int campus = field(row,"校区","xqmc","campus");
                int week = field(row,"周次","周数","上课周次","上课周数","教学周","zcd","weeks");
                for (int j=i+1;j<rows.size();j++) {
                    List<String> values = rows.get(j);
                    if (at(values,name).isEmpty() || at(values,name).startsWith("备注")) continue;
                    List<int[]> ranges = periods(at(values,periodCol));
                    if (firstCol >= 0) {
                        int first = period(at(values,firstCol))[0];
                        int last = lastCol >= 0 && !at(values,lastCol).isEmpty()
                            ? period(at(values,lastCol))[0]
                            : ranges.isEmpty() ? first : ranges.get(0)[1];
                        ranges = Collections.singletonList(new int[]{first, last});
                    }
                    String weekText = at(values,week);
                    if (weekText.length() > MAX_FIELD) {
                        result.skipped++;
                        continue;
                    }
                    int bits = mask(weekText);
                    if (ranges.isEmpty() || (bits == UNKNOWN && !weekText.isEmpty() && !unknownWeeks(weekText))) {
                        result.skipped++;
                        continue;
                    }
                    for (int[] span : ranges) {
                        result.add(new Course(at(values,name),at(values,room),at(values,teacher),at(values,campus),
                            day(at(values,dayCol)),span[0],span[1],bits));
                    }
                }
                return;
            }
            int found = 0;
            int[] guess = new int[row.size()];
            for (int j=0;j<row.size();j++) {
                String cell = at(row,j);
                if (cell.matches("(星期|周|礼拜)[一二三四五六日天1-7]")) {
                    guess[j] = day(cell);
                    found++;
                }
            }
            if (found >= 5) { weekdays = guess; continue; }
            if (weekdays == null) continue;
            int[] rowSections = {0, 0};
            for (int j=0;j<Math.min(3,row.size());j++) {
                if (j < weekdays.length && weekdays[j] > 0) break;
                String value = at(row,j);
                if (value.matches("(?:第\\s*)?\\d{1,2}(?:\\s*[-~～至到—–－]\\s*\\d{1,2})?(?:\\s*节)?"))
                    rowSections = period(value);
            }
            if (rowSections[0] == 0) rowSections = new int[]{nextSection, nextSection};
            nextSection = rowSections[1] + 1;
            for (int j=0;j<weekdays.length;j++) {
                String cell = at(row,j);
                if (weekdays[j] > 0 && !cell.isEmpty() && !cell.matches("[-—–]+"))
                    gridCell(result,cell,weekdays[j],rowSections);
            }
        }
    }

    private static void gridCell(Result out, String value, int day, int[] rowSections) {
        if (value.length() > MAX_CELL) {
            out.skipped++;
            return;
        }
        value = value.replace("\r\n", "\n").replace('\r', '\n');
        for (String block : value.split("\\n[ \\t]*\\n|\\n[-—]{3,}\\n")) {
            String[] lines = block.split("\\R");
            String name = at(Arrays.asList(lines),0)
                .replaceFirst("^(课程名称|课程)\\s*[：:]\\s*", "")
                .replaceFirst("\\s*[@＠].*$","")
                .replaceFirst("\\s*[（(]?\\d{1,2}(?:\\s*[-~～至到—–－,，、]\\s*\\d{1,2})*\\s*(?:节|周).*$","").trim();
            if (name.isEmpty() || name.startsWith("备注") || name.equals("无")) continue;
            Matcher p = GRID_PERIOD.matcher(block), w = GRID_WEEK.matcher(block);
            boolean hasPeriod = p.find(), hasWeek = w.find();
            if (!hasPeriod && !hasWeek) {
                out.skipped++;
                continue;
            }
            List<int[]> ranges = hasPeriod ? periods(p.group(1)) : Collections.singletonList(rowSections);
            int bits = hasWeek ? mask(w.group(1)) : UNKNOWN;
            if (ranges.isEmpty() || (hasWeek && bits == UNKNOWN)) {
                out.skipped++;
                continue;
            }
            String room = match(ROOM,block), teacher = match(TEACHER,block), campus = match(CAMPUS,block);
            if (room.isEmpty()) for (int i=lines.length-1;i>0;i--) {
                String line = lines[i].trim();
                if (line.matches("(?:\\d+[-－][\\p{L}\\d-－]+|[^：:]*?(?:实验室|机房|田径场|体育馆|教室)[\\d号]*)")) {
                    room = line;
                    break;
                }
            }
            for (int[] range : ranges) {
                out.add(new Course(name,room,teacher,campus,day,range[0],range[1],bits));
            }
        }
    }

    private static String match(Pattern pattern, String value) {
        Matcher m = pattern.matcher(value);
        if (!m.find()) return "";
        for (int i=1;i<=m.groupCount();i++) if (m.group(i)!=null) return m.group(i).trim();
        return "";
    }

    private static Result xlsx(byte[] data) throws Exception {
        Map<String,byte[]> parts = new TreeMap<>();
        int expanded = 0;
        int zipEntries = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            for (ZipEntry e; (e=zip.getNextEntry())!=null;) {
                if (++zipEntries > 250) throw new IOException("表格文件含有过多组件");
                String name = e.getName();
                boolean used = name.equals("xl/sharedStrings.xml") || name.matches("xl/worksheets/sheet\\d+\\.xml");
                byte[] bytes = read(zip, LIMIT-expanded);
                expanded += bytes.length;
                if (used && parts.put(name,bytes) != null) throw new IOException("表格组件重复");
            }
        }
        List<String> strings = new ArrayList<>();
        if (parts.containsKey("xl/sharedStrings.xml")) {
            XmlPullParser xml = xml(parts.remove("xl/sharedStrings.xml"));
            StringBuilder item = new StringBuilder();
            for (int event=xml.next();event!=XmlPullParser.END_DOCUMENT;event=xml.next()) {
                if (event==XmlPullParser.START_TAG && xml.getName().equals("si")) item.setLength(0);
                if (event==XmlPullParser.START_TAG && xml.getName().equals("t")) item.append(xml.nextText());
                if (event==XmlPullParser.END_TAG && xml.getName().equals("si")) strings.add(item.toString());
            }
        }
        Result best = new Result();
        for (byte[] sheet : parts.values()) {
            Result candidate = new Result();
            tabular(candidate, worksheet(sheet,strings));
            if (candidate.entries.size() > best.entries.size()) best = candidate;
        }
        return best;
    }

    private static XmlPullParser xml(byte[] data) throws Exception {
        XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
        factory.setNamespaceAware(true);
        XmlPullParser xml = factory.newPullParser();
        if (xml.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) {
            xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
        }
        xml.setInput(new ByteArrayInputStream(data),null);
        return xml;
    }

    private static List<List<String>> worksheet(byte[] data, List<String> strings) throws Exception {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = null;
        int col = -1;
        String type = "";
        StringBuilder value = new StringBuilder();
        XmlPullParser xml = xml(data);
        for (int event=xml.next();event!=XmlPullParser.END_DOCUMENT;event=xml.next()) {
            String tag = xml.getName();
            if (event == XmlPullParser.START_TAG) {
                if ("row".equals(tag)) {
                    row = new ArrayList<>();
                    col = -1;
                }
                if ("c".equals(tag) && row != null) {
                    String ref = xml.getAttributeValue(null,"r");
                    col = ref == null ? col + 1 : column(ref);
                    type = xml.getAttributeValue(null,"t");
                    value.setLength(0);
                }
                if ("v".equals(tag) || "t".equals(tag)) value.append(xml.nextText());
            }
            if (event == XmlPullParser.END_TAG && row != null) {
                if ("c".equals(tag) && col >= 0 && col < MAX_COLUMNS) {
                    while (row.size() <= col) row.add("");
                    String text = value.toString();
                    if ("s".equals(type) && text.matches("\\d{1,8}")) {
                        int index = Integer.parseInt(text);
                        text = index < strings.size() ? strings.get(index) : "";
                    }
                    row.set(col,text);
                }
                if ("row".equals(tag)) {
                    if (rows.size() >= MAX_ROWS) throw new IOException("课表表格行数过多");
                    if (!row.isEmpty()) rows.add(row);
                    row = null;
                }
            }
        }
        return rows;
    }

    private static int column(String ref) {
        if (ref == null) return -1;
        int col = 0;
        for (int i=0;i<Math.min(3,ref.length());i++) {
            char ch = ref.charAt(i);
            if (ch < 'A' || ch > 'Z') break;
            col = col*26 + ch-'A'+1;
        }
        return col-1;
    }
}
