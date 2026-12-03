package cn.sanmajiao.xustschedule;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.json.JSONException;
import org.json.JSONObject;

import static cn.sanmajiao.xustschedule.Schedule.*;

public final class ImporterChecks {
    private static int checks;
    private static final String CSV_FIXTURE = "课程名称,星期,节次,周次,教室\n"
                + "测试课程甲,星期一,1-2,1-16周(单),QA-101\n"
                + "测试课程乙,星期三,3-4,2-16周(双),QA-102\n"
                + "测试课程丙,星期五,5-6,1-16周,QA-103\n";

    public static void main(String[] args) throws Exception {
        csv();
        json();
        wakeup();
        xlsx();
        weekAndTerm();
        calendarAndClocks();
        checkClassQuiet();
        checkDirectPortal();
        checkPortalCapture();
        checkPortalJson();
        checkAppReleases();
        checkExams();
        checkExamGrid();
        checkExporter();
        checkWidgets();
        checkBrowserCaptureFixture();
        invalidInputs();
        System.out.println(checks + " importer and schedule assertions passed.");
    }

    private static void csv() throws Exception {
        Importer.Result sample = Importer.file(CSV_FIXTURE.getBytes(StandardCharsets.UTF_8));
        List<Course> courses = sample.courses();
        check(courses.size() == 3 && sample.skipped == 0, "sample CSV entries");
        check(courses.get(0).active(1) && !courses.get(0).active(2), "sample odd weeks");
        check(!courses.get(1).active(1) && courses.get(1).active(2), "sample even weeks");
        check(courses.get(2).room.equals("QA-103") && courses.get(2).first == 5, "sample course details");

        String source = "课程名称,星期,节次,周次,教室\r\n\"英语,实验\",星期二,\"1、3、4\",\"2,4,6\",\"2-2-305\"\r\n";
        courses = Importer.file(source.getBytes(Charset.forName("GB18030"))).courses();
        check(courses.size() == 2 && courses.get(0).name.equals("英语,实验"), "quoted GB18030 CSV");
        check(courses.get(0).first == 1 && courses.get(0).last == 1
                && courses.get(1).first == 3 && courses.get(1).last == 4, "non-contiguous periods");
        check(courses.get(0).active(4) && !courses.get(0).active(3), "quoted week list");

        String tsv = "课程\t星期\t开始节次\t结束节次\t教室\n工程制图\t五\t5\t6\t实训室";
        Course explicit = Importer.file(tsv.getBytes(StandardCharsets.UTF_16)).courses().get(0);
        check(explicit.day == 5 && explicit.first == 5 && explicit.last == 6, "UTF-16 tab-separated explicit range");
    }

    private static void json() throws Exception {
        String good = "{\"kcmc\":\"测试正方课程\",\"xqj\":\"3\",\"jcs\":\"03,04\",\"zcd\":\"1-13周(单)\","
                + "\"cdmc\":\"QA-201\",\"xm\":\"示例教师\",\"xqmc\":\"示例校区\"}";
        String bad = "{\"kcmc\":\"星期无效\",\"xqj\":\"9\",\"jcs\":\"03-04\"}";
        Importer.Result result = parse("{\"xnm\":\"2025\",\"xqm\":\"3\",\"kbList\":[" + good + "," + good + "," + bad + "]}");
        check(result.id.equals("2025-1") && result.courses().size() == 1 && result.skipped == 1, "Zhengfang JSON term, dedup and skipped");
        Course course = result.courses().get(0);
        check(course.day == 3 && course.first == 3 && course.last == 4, "Zhengfang JSON span");
        check(course.room.equals("QA-201") && course.teacher.equals("示例教师") && course.campus.equals("示例校区"),
                "Zhengfang JSON details");
        check(course.active(9) && !course.active(10), "Zhengfang JSON odd weeks");
        check(parse("[" + good + "]").courses().size() == 1, "top-level record array");

        result = parse("{\"rows\":[[\"节次\",\"星期一\",\"星期二\",\"星期三\",\"星期四\",\"星期五\"],"
                + "[\"1-2节\",\"课程：课程甲\\n1-16周（单）\\n教师：示例教师\\n教室：示例实验室\\n校区：示例校区\","
                + "null,\"无\",\"未知布局\",\"\"]]}");
        course = result.courses().get(0);
        check(result.courses().size() == 1 && result.skipped == 1, "rows-only WebView grid");
        check(course.name.equals("课程甲") && course.last == 2 && course.room.equals("示例实验室")
                && course.teacher.equals("示例教师") && course.campus.equals("示例校区"), "grid course details and span");
        check(course.active(3) && !course.active(4), "grid week parity");
    }

    private static void wakeup() throws Exception {
        String backup = "{\"name\":\"默认作息\",\"sameLen\":true}\n"
                + "[{\"node\":1,\"startTime\":\"8:10\",\"endTime\":\"09:00\"}]\n"
                + "{\"tableName\":\"2026-2027学年第1学期\",\"startDate\":\"2026-09-07\"}\n"
                + "[{\"id\":0,\"courseName\":\"示例高数\"}]\n"
                + "[{\"id\":0,\"day\":2,\"startNode\":3,\"step\":2,\"startWeek\":1,"
                + "\"endWeek\":16,\"type\":2,\"room\":\"2-3-201\",\"teacher\":null}]";
        Importer.Result result = parse(backup);
        check(result.id.equals("2026-1") && result.start.equals(LocalDate.of(2026, 9, 7)), "WakeUp term and start date");
        check(result.times[0].equals("08:10–09:00") && result.times[1].isEmpty(), "WakeUp sparse clock overrides");
        Course course = result.courses().get(0);
        check(course.name.equals("示例高数") && course.teacher.isEmpty() && course.day == 2
                && course.first == 3 && course.last == 4 && course.room.equals("2-3-201"), "WakeUp course join");
        check(!course.active(1) && course.active(2) && course.active(16) && !course.active(17), "WakeUp even weeks");
    }

    private static void xlsx() throws Exception {
        String ns = " xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"";
        String strings = "<sst" + ns + "><si><t>课程</t></si><si><t>星期</t></si><si><t>节次</t></si>"
                + "<si><r><t>实验</t></r><r><t>课</t></r></si></sst>";
        String sheet = "<worksheet" + ns + "><sheetData>"
                + "<row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c>"
                + "<c r=\"C1\" t=\"s\"><v>2</v></c><c r=\"E1\" t=\"inlineStr\"><is><t>教室</t></is></c></row>"
                + "<row r=\"2\"><c r=\"A2\" t=\"s\"><v>3</v></c><c r=\"B2\"><v>5</v></c>"
                + "<c r=\"C2\" t=\"inlineStr\"><is><t>5-6</t></is></c>"
                + "<c r=\"E2\" t=\"inlineStr\"><is><t>QA-401</t></is></c></row></sheetData></worksheet>";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zipEntry(zip, "xl/sharedStrings.xml", strings.getBytes(StandardCharsets.UTF_8));
            zipEntry(zip, "xl/worksheets/sheet1.xml", sheet.getBytes(StandardCharsets.UTF_8));
        }
        Importer.Result result = Importer.file(bytes.toByteArray());
        check(result.courses().size() == 1 && result.skipped == 0, "XLSX worksheet and strings");
        Course course = result.courses().get(0);
        check(course.name.equals("实验课") && course.room.equals("QA-401") && course.day == 5
                && course.first == 5 && course.last == 6, "XLSX rich and inline text, sparse columns and numeric weekday");
    }

    private static void weekAndTerm() throws Exception {
        check(mask("1-16周(单),2-16周(双)") == mask("1-16"), "separate parity groups");
        check(mask("1-3,5-9周(单)") == mask("1,3,5,7,9"), "parity applies to shared range list");
        check(mask("1-4周,6-8周(双)") == mask("1,2,3,4,6,8"), "parity stays within explicitly qualified group");
        check(mask("1－5周（单），6～10周（双）；13周") == mask("1,3,5,6,8,10,13"), "Chinese punctuation and parity");
        List<Course> courses = Importer.file(CSV_FIXTURE.getBytes(StandardCharsets.UTF_8)).courses();
        LocalDate wednesday = LocalDate.of(2026, 9, 9);
        String[] times = {"08:15–09:05", "09:10–10:00"};
        Term restored = Term.load(new JSONObject(new Term("2026-1", wednesday, courses, times).json().toString()));
        check(restored.start.equals(LocalDate.of(2026, 9, 7)) && restored.id.equals("2026-1")
                && restored.time(2).equals(times[1]) && restored.courses.size() == 3, "offline term JSON round trip");
        check(restored.courses.get(0).active(1) && !restored.courses.get(0).active(2)
                && !restored.courses.get(1).active(1) && restored.courses.get(1).active(2), "round trip preserves parity");
    }

    private static void calendarAndClocks() {
        LocalDate start = LocalDate.of(2026, 8, 31);
        LocalDate sunday = LocalDate.of(2026, 9, 6);
        LocalDate monday = sunday.plusDays(1);
        check(Schedule.suggestedStart("2026-1").equals(start), "fall term begins Monday in September 1 week");
        check(Schedule.suggestedStart("2024-1").equals(LocalDate.of(2024, 8, 26)),
                "fall term with Sunday September 1");
        Term current = new Term("2026-1", start, java.util.Collections.emptyList(), PeriodTimes.defaults());
        Term previous = new Term("2025-1", start.minusYears(1), java.util.Collections.emptyList(), PeriodTimes.defaults());
        check(!TimetableWeek.weekChanged(sunday.minusDays(1), sunday)
                && TimetableWeek.weekChanged(sunday, monday), "calendar rolls over only at the start of a week");
        check(TimetableWeek.openingWeek(current, sunday) == 1 && TimetableWeek.openingWeek(current, monday) == 2,
                "live week advances Monday");
        check(TimetableWeek.openingWeek(previous, monday) == 1, "archived terms open at week one");
        check(TimetableWeek.openingTerm(java.util.Arrays.asList(previous, current), previous.id, monday).equals(current.id),
                "reopen prioritizes the active term over archived browsing");
        check(current.time(1).equals("08:05–08:55") && current.time(2).equals("09:00–09:50"),
                "published default campus times");
        check(SchoolProfile.DEFAULT.periodPresets().get(1).times()[2].equals("10:25–11:15"),
                "West campus third period");
        check(PeriodTimes.range("8:00", "09:00").equals("08:00–09:00")
                && PeriodTimes.range("09:00", "08:00") == null, "custom period time normalization");
        check(PeriodTimes.forImport(current, new String[]{"08:00–09:00"})[0].equals("08:05–08:55"),
                "reimport preserves the term's settings");
    }

    private static void checkDirectPortal() throws JSONException {
        SchoolProfile.Portal portal = SchoolProfile.DEFAULT.portal();
        check(portal.isMobileCasEntry(portal.entryUrl())
                && portal.navigationHost(portal.entryUrl(), false) == null
                && "59.74.174.150".equals(portal.navigationHost(portal.entryUrl(), true)),
                "the school QR entry is the default after HTTP consent");
        String cas = "http://jwsso.xust.edu.cn/auth/cas/login";
        check("jwsso.xust.edu.cn".equals(portal.navigationHost(cas, true))
                && portal.navigationHost(cas, false) == null && portal.isLoginPage(cas)
                && !portal.canReadTimetable(cas, true), "allow the QR CAS redirect only after consent");
        check(!portal.canReadTimetable(portal.entryUrl(), true)
                && "webvpn.xust.edu.cn".equals(portal.navigationHost(portal.primaryUrl, false)),
                "never inspect the QR login handoff and keep the HTTPS alternative");
        String loginPage = "https://ids.xust.edu.cn/authserver/login";
        String vpn = "https://webvpn.xust.edu.cn";
        check("ids.xust.edu.cn".equals(portal.navigationHost(loginPage, false))
                && !portal.canReadTimetable("https://ids.xust.edu.cn/jwglxt/kbcx/mock", false),
                "allow school sign-in without injecting timetable extraction");
        check(!portal.canReadTimetable(portal.entryUrl(), false)
                && !portal.canReadTimetable(vpn + "/rump_frontend/login/", false)
                && !portal.canReadTimetable(vpn + "/rump_frontend/home/", false),
                "never read WebVPN sign-in or dashboard");
        String proxiedLogin = vpn + "/webvpn/fixture/origin/authserver/login";
        check(portal.isLoginPage(proxiedLogin) && !portal.canReadTimetable(proxiedLogin, false),
                "treat the WebVPN-proxied account page as sign-in");
        check(portal.canReadTimetable(vpn + "/webvpn/fixture/origin/jwglxt/kbcx/mock", false)
                && portal.canReadTimetable(vpn + "/webvpn/fixture/origin/personal", false),
                "allow WebVPN resource recognition");
        check(portal.navigationHost("https://webvpn.xust.edu.cn.other.invalid/", false) == null
                && portal.navigationHost("http://jwsso.xust.edu.cn/other/", true) == null,
                "reject impersonated hosts and unrelated HTTP paths");
        String teachingLogin = "http://jwsso.xust.edu.cn/auth/oauth/authorize";
        check(portal.navigationHost(teachingLogin, false) == null
                && "jwsso.xust.edu.cn".equals(portal.navigationHost(teachingLogin, true))
                && portal.isLoginPage(teachingLogin), "official legacy sign-in requires HTTP consent");
        String proxiedTeaching = vpn + "/webvpn/fixture/origin/app.php/portal_v3/home/";
        check(portal.isTeachingPage(portal.teachingPortalUrl)
                && portal.isTeachingPage(portal.legacyTeachingPortalUrl)
                && portal.isTeachingPage(proxiedTeaching)
                && !portal.canReadTimetable(proxiedTeaching, false), "recognize teaching portal without reading it");
        check(!portal.isTeachingPage("https://jwsso.xust.edu.cn.other.invalid/app.php/portal_v3/home/")
                && !portal.isTeachingPage(vpn + "/webvpn/fixture/app.php/portal_v3/home/other"),
                "limit shortcut to the official teaching home");
        check(portal.isTimetablePage(vpn + "/webvpn/fixture/origin/jwglxt/kbcx/mock"),
                "recognize a personal timetable opened through the school VPN");
        String direct = portal.directTimetableUrl;
        String base = "http://" + java.net.URI.create(direct).getHost();
        String login = base + "/jwglxt/xtgl/login_slogin.html";
        check(portal.allowedHost(direct) == null && portal.directHost(direct) != null,
                "cleartext route is separate from the existing HTTPS list");
        check(portal.isDirectTimetable(direct) && portal.isDirectLogin(login) && !portal.isDirectTimetable(login),
                "allow login navigation without allowing timetable extraction there");
        check(portal.directHost(base + ":8080/jwglxt/") == null
                && portal.directHost(base + "/jwglxt/../elsewhere") == null
                && portal.directHost(base + "/jwglxt/%2e%2e/elsewhere") == null,
                "reject unexpected ports and noncanonical paths");
        check(portal.directHost("http://other.invalid/jwglxt/") == null
                && portal.directHost(base + "/elsewhere") == null, "restrict direct navigation to the school host and path");
    }

    private static void checkClassQuiet() {
        LocalDate monday = LocalDate.of(2026, 11, 23);
        java.time.ZonedDateTime day = monday.atStartOfDay(SchoolProfile.DEFAULT.zone());
        String[] times = {"08:00–09:00", "09:00–09:55", "", "10:30–11:20", "14:00–14:55"};
        Term term = new Term("current", monday, List.of(
                new Course("甲", "", "", "", 1, 1, 1, 1),
                new Course("乙", "", "", "", 1, 2, 2, 1),
                new Course("缺时间", "", "", "", 1, 3, 3, 1),
                new Course("丙", "", "", "", 1, 4, 5, 1),
                new Course("双周", "", "", "", 1, 1, 1, 2)), times);
        ClassQuietSchedule.Window morning = ClassQuietSchedule.next(List.of(term), day.plusHours(8));
        check(morning.start == day.plusHours(8).toInstant().toEpochMilli()
                && morning.end == day.plusHours(9).plusMinutes(55).toInstant().toEpochMilli(),
                "DND follows custom period times and merges touching classes");
        ClassQuietSchedule.Window later = ClassQuietSchedule.next(List.of(term), day.plusHours(9).plusMinutes(55));
        check(later.start == day.plusHours(10).plusMinutes(30).toInstant().toEpochMilli()
                && later.end == day.plusHours(14).plusMinutes(55).toInstant().toEpochMilli(),
                "DND ends between classes, covers a multi-period class and skips blank periods");
        ClassQuietSchedule.Window nextWeek = ClassQuietSchedule.next(List.of(term), day.plusHours(15));
        check(nextWeek.start == day.plusWeeks(1).plusHours(8).toInstant().toEpochMilli()
                && nextWeek.end == day.plusWeeks(1).plusHours(9).toInstant().toEpochMilli(),
                "DND honors schedule weeks and finds the next class across weekdays");
        check(ClassQuietSchedule.next(List.of(term), day.plusWeeks(2)) == null,
                "DND schedules nothing when there are no remaining courses");
        Term overlappingOldTerm = new Term("old", monday.minusWeeks(1),
                List.of(new Course("之前的课", "", "", "", 1, 1, 5, 2)), times);
        check(ClassQuietSchedule.next(List.of(overlappingOldTerm, term), day.plusHours(8)).end == morning.end,
                "the newer term supplies automation when term calendars overlap");
    }

    private static void checkExamGrid() throws JSONException {
        java.time.LocalDate monday = java.time.LocalDate.of(2026, 12, 21);
        Schedule.Term term = new Schedule.Term("test", monday, java.util.Collections.emptyList(), PeriodTimes.defaults());
        org.json.JSONArray rows = new org.json.JSONArray()
            .put(new org.json.JSONArray().put("上午考试").put("2026-12-23 09:30–11:30"))
            .put(new org.json.JSONArray().put("下午考试").put("2026-12-23 14:00–16:05"))
            .put(new org.json.JSONArray().put("晚上考试").put("2026-12-23 19:00–20:30"));
        java.util.List<ExamSchedule.Exam> exams = ExamSchedule.read(rows);
        java.util.List<java.util.List<ExamGrid.Entry>> week = ExamGrid.week(exams, term, 1);
        java.util.List<ExamGrid.Entry> day = week.get(2);
        check(day.size() == 3 && week.get(1).isEmpty() && ExamGrid.week(exams, term, 2).get(2).isEmpty(),
            "exam grid keeps one card per exam on its weekday and week");
        check(day.get(0).first == 2 && day.get(0).last == 4 && day.get(0).startOffset == .6f,
            "morning exam anchors to actual time inside the correct periods");
        check(day.get(1).first == 5 && day.get(1).last == 6 && day.get(1).startOffset == 0,
            "14:00 goes after lunch and an exclusive end does not enter the next period");
        check(day.get(2).first == 9 && day.get(2).last == 10,
            "evening exams use the evening periods even on days without classes");
        java.util.List<ExamGrid.Span> spans = new java.util.ArrayList<>(day);
        check(ExamGrid.place(spans) == 1, "three exams on one day do not widen the grid unless they conflict");
        ExamGrid.Span classBlock = new ExamGrid.Span(3, 4);
        spans.add(classBlock);
        check(ExamGrid.place(spans) == 2 && day.get(0).lane != classBlock.lane && day.get(1).laneCount == 1,
            "an overlapping class gets its own lane and the later exam uses the full column");
        spans.add(new ExamGrid.Span(2, 4));
        check(ExamGrid.place(spans) == 3, "simultaneous exams and class keep separate lanes");
        String[] edited = {"07:00–08:00", "08:00–09:00", "09:00–10:00", "10:00–11:00", "11:00–12:00"};
        Schedule.Term custom = new Schedule.Term("test", monday, java.util.Collections.emptyList(), edited);
        check(ExamGrid.week(exams, custom, 1).get(2).get(0).first == 3,
            "exam placement follows manually edited period times");
        Schedule.Term unset = new Schedule.Term("test", monday, java.util.Collections.emptyList(), new String[0]);
        check(ExamGrid.week(exams, unset, 1).get(2).get(0).first == 2,
            "exam placement falls back to school times when the term has no bell times");
    }

    private static void checkExams() throws JSONException {
        org.json.JSONArray exams = new org.json.JSONArray();
        org.json.JSONArray first = new org.json.JSONArray()
            .put("模拟考试一").put("第17周 2026-12-22（09:30—11:30）").put("A101").put("03");
        exams.put(new org.json.JSONArray().put("模拟考试二").put("2026年12月24日 14：00").put("B301"));
        exams.put(first).put(first);
        exams.put(new org.json.JSONArray().put("未出时间").put("待定"));
        java.util.List<ExamSchedule.Exam> imported = ExamSchedule.read(exams);
        check(imported.size() == 2 && imported.get(0).course.equals("模拟考试一")
            && imported.get(0).timeLabel().equals("2026-12-22  09:30–11:30")
            && imported.get(0).seat.equals("03"), "exam import sorts, deduplicates and keeps seat numbers");
        check(imported.get(1).end == null && imported.get(1).timeLabel().equals("2026-12-24  14:00"),
            "exam import preserves start-only times and supports Chinese dates");
        java.time.LocalDateTime now = java.time.LocalDateTime.of(2026, 12, 20, 8, 28);
        check(ExamSchedule.nearest(imported, now) == imported.get(0)
            && ExamSchedule.countdown(imported.get(0), now).equals("2 天 1 小时 2 分钟"),
            "exam countdown chooses the next exam and shows time remaining");
        check(ExamSchedule.nearest(imported, imported.get(0).startsAt().plusSeconds(1)) == imported.get(1)
            && ExamSchedule.nearest(imported, imported.get(1).startsAt().plusSeconds(1)) == null,
            "countdown advances past exams that have started");
        java.util.List<java.util.List<ExamSchedule.Exam>> days =
            ExamSchedule.week(imported, java.time.LocalDate.of(2026, 12, 21));
        check(days.get(1).size() == 1 && days.get(3).size() == 1 && days.get(0).isEmpty()
            && ExamSchedule.week(imported, java.time.LocalDate.of(2026, 12, 28)).get(1).isEmpty(),
            "exam row places each exam under its actual weekday in the selected week");
        try {
            ExamSchedule.read(new org.json.JSONArray().put(
                new org.json.JSONArray().put("无效考试").put("2026-02-30 09:00-11:00")));
            throw new AssertionError("Invalid exam date accepted");
        } catch (JSONException expected) {
            check(true, "invalid exam date rejected");
        }
    }

    private static JSONObject appRelease(String tag, String file, String host) throws JSONException {
        JSONObject asset = new JSONObject().put("name", file).put("state", "uploaded")
            .put("browser_download_url", host + "/sanmajiao/xust-timetable/releases/download/" + tag + "/" + file);
        return new JSONObject().put("tag_name", tag).put("assets", new org.json.JSONArray().put(asset));
    }

    private static void checkAppReleases() throws JSONException {
        String github = "https://github.com";
        org.json.JSONArray releases = new org.json.JSONArray()
            .put(appRelease("pdf-v8.9.0", "xust-timetable-pdf-8.9.0.apk", github))
            .put(appRelease("v1.5.0", "xust-timetable-1.5.0.apk", github))
            .put(appRelease("v1.10.0", "xust-timetable-1.10.0.apk", github))
            .put(appRelease("v2.0.0", "xust-timetable-2.0.0.apk", github).put("prerelease", true))
            .put(appRelease("v3.0.0", "xust-timetable-3.0.0.apk", github).put("draft", true))
            .put(appRelease("v4.0.0", "xust-timetable-4.0.0.apk", "https://example.invalid"));
        AppRelease found = AppRelease.find(releases.toString(), "1.4.1");
        check(found != null && found.version.equals("1.10.0") && found.download.endsWith("/xust-timetable-1.10.0.apk"),
            "update check selects the numerically newest stable app APK from GitHub");
        check(AppRelease.find(releases.toString(), "1.10.0") == null,
            "update check ignores PDF releases, prereleases, drafts, and other hosts");
    }

    private static void checkPortalJson() throws JSONException {
        JSONObject source = new JSONObject().put("xnm", "2025").put("xqm", "12");
        JSONObject course = new JSONObject().put("kcmc", "Fixture").put("xqj", "3").put("jcs", "5-6")
                .put("zcd", "2-16周(双)").put("cdmc", "A-301");
        source.put("kbList", new org.json.JSONArray().put(course));
        Importer.Result result = PortalJson.decode(JSONObject.quote(source.toString()));
        Schedule.Course found = result.courses().get(0);
        check(result.id.equals("2025-2") && found.day == 3 && found.first == 5 && found.last == 6
                && found.active(2) && !found.active(1) && found.room.equals("A-301"),
                "school JSON fallback preserves term, periods, room and week parity");
    }

    private static void checkPortalCapture() throws JSONException {
        String first = "{\"records\":[{\"name\":\"Test course\",\"day\":1,\"first\":1}]}";
        String second = first.replace("Test course", "Another course");
        try {
            PortalCapture.select("[synthetic string not for display");
            throw new AssertionError("malformed capture accepted");
        } catch (JSONException expected) {
            check(!expected.getMessage().contains("synthetic string"), "malformed capture does not disclose its contents");
        }
        check(PortalCapture.select("[]") == null && PortalCapture.select("null") == null,
                "empty capture has no import payload");
        String ranked = "{\"rank\":3,\"term\":\"2026-2\"," + second.substring(1);
        Importer.Result active = PortalCapture.decode(PortalCapture.select(
                "[{\"rank\":4}," + first + "," + ranked + "]"));
        check(active.id.equals("2026-2") && active.courses().get(0).name.equals("Another course"),
                "selected view wins over alternate or malformed tables");
        check(PortalCapture.select("[" + first + "," + first + "]") != null,
                "the same timetable in two elements is deduplicated");
        try {
            PortalCapture.select("[" + first + "," + second + "]");
            throw new AssertionError("conflicting timetables accepted");
        } catch (JSONException expected) {
            check(true, "conflicting timetables require a single displayed schedule");
        }
    }

    private static void checkExporter() throws Exception {
        LocalDate monday = LocalDate.of(2026, 8, 31);
        String[] times = PeriodTimes.defaults();
        times[0] = "08:10–08:55";
        List<Course> courses = List.of(
                new Course("高等数学(上)", "2-1-301", "张老师", "骊山东区", 1, 1, 2, 0b10101),
                new Course("大学英语,听说", "3-2-\"A\"", "", "", 2, 3, 4, 0b1111),
                new Course("体育(待定)", "操场", "", "", 5, 5, 6, UNKNOWN)
        );
        Term term = new Term("2026-1", monday, courses, times);
        check(TimetableExporter.fileName(term, 0, "pdf").equals("西科课表-2026-2027第1学期.pdf"), "term export filename");
        check(TimetableExporter.fileName(term, 14, "pdf").equals("西科课表-2026-2027第1学期-第14周.pdf"), "week export filename");

        byte[] jsonBytes = TimetableExporter.toJson(term);
        Importer.Result fromJson = Importer.file(jsonBytes);
        check(fromJson.id.equals("2026-1") && fromJson.start.equals(monday)
                && fromJson.courses().size() == 3
                && "08:10–08:55".equals(fromJson.times[0]), "JSON export round-trips term, startDate, courses and times");
        check(fromJson.courses().get(0).weeks == 0b10101 && fromJson.courses().get(2).weeks == UNKNOWN,
                "JSON export preserves sparse weeks and UNKNOWN");

        byte[] csvBytes = TimetableExporter.toCsv(term);
        check(csvBytes.length > 3 && (csvBytes[0] & 0xFF) == 0xEF && (csvBytes[1] & 0xFF) == 0xBB
                && (csvBytes[2] & 0xFF) == 0xBF, "CSV export starts with UTF-8 BOM");
        Importer.Result fromCsv = Importer.file(csvBytes);
        check(fromCsv.courses().size() == 3 && fromCsv.courses().get(1).name.equals("大学英语,听说")
                && fromCsv.courses().get(1).room.equals("3-2-\"A\""), "CSV export escapes quotes/commas and round-trips");

        List<ExamSchedule.Exam> exams = List.of(
                new ExamSchedule.Exam("高等数学", monday.plusWeeks(16), java.time.LocalTime.of(9, 0),
                        java.time.LocalTime.of(11, 0), "临潼2-101", "18"));
        String ics = new String(TimetableExporter.toIcs(term, exams, SchoolProfile.DEFAULT.zone()), StandardCharsets.UTF_8);
        check(ics.startsWith("BEGIN:VCALENDAR\r\n") && ics.endsWith("END:VCALENDAR\r\n"), "ICS calendar delimiters");
        // 3 active weeks for math + 4 active weeks for English + 0 for UNKNOWN + 1 exam = 8 events
        int events = ics.split("BEGIN:VEVENT\\r\\n", -1).length - 1;
        check(events == 8 && ics.contains("SUMMARY:[考试] 高等数学") && ics.contains("大学英语\\,听说"),
                "ICS expands active weeks, skips UNKNOWN weeks, escapes commas and includes exams");
    }

    private static void checkWidgets() {
        LocalDate monday = LocalDate.of(2026, 11, 23);
        String[] times = PeriodTimes.defaults();
        List<Course> courses = List.of(
                new Course("第1节英语", "1-101", "", "", 1, 1, 2, 1),
                new Course("第2节高数", "1-202", "", "", 1, 3, 4, 1),
                new Course("第3节物理", "1-303", "", "", 1, 5, 6, 1),
                new Course("第4节编程", "1-404", "", "", 1, 7, 8, 1),
                new Course("周二大物", "2-101", "", "", 2, 1, 2, 1)
        );
        Term term = new Term("2026-1", monday, courses, times);
        List<Term> terms = List.of(term);
        List<ExamSchedule.Exam> exams = List.of(
                new ExamSchedule.Exam("离散数学", monday, java.time.LocalTime.of(19, 0),
                        java.time.LocalTime.of(21, 0), "教2-201", "08"));

        // Focus widget: at 08:30 on Monday, 08:00-09:40 course is ongoing; next is 第2节高数; prev is clamped at start.
        java.time.LocalDateTime morning = monday.atTime(8, 30);
        ScheduleWidgetModel.FocusPage cur = ScheduleWidgetModel.focus(terms, term.id, exams, morning, 0);
        check(cur.entry != null && cur.ongoing && cur.statusTag.equals("进行中")
                && cur.entry.title.equals("第1节英语") && !cur.canPrev && cur.canNext, "focus ongoing course");
        ScheduleWidgetModel.FocusPage next = ScheduleWidgetModel.focus(terms, term.id, exams, morning, 4);
        check(next.entry != null && next.entry.exam && next.entry.title.contains("离散数学"),
                "focus steps into today's exam");
        ScheduleWidgetModel.FocusPage afterDay = ScheduleWidgetModel.focus(terms, term.id, exams, monday.atTime(22, 0), 0);
        check(afterDay.entry != null && afterDay.entry.title.equals("周二大物") && afterDay.statusTag.equals("明天"),
                "focus advances to tomorrow when today is finished");

        // 2x2 DayPage (pageSize=3): Monday has 4 courses + 1 exam = 5 items -> 2 pages (3 + 2)
        ScheduleWidgetModel.DayPage p0 = ScheduleWidgetModel.dayPage(terms, term.id, exams, morning, 0, 0, 3);
        check(p0.items.size() == 3 && p0.highlightIndex == 0 && p0.pageLabel.equals("1/2")
                && p0.dayLabel.equals("今天 周一") && p0.weekLabel.equals("第1周"), "2x2 first page");
        int[] step1 = ScheduleWidgetModel.stepNext(terms, term.id, exams, morning, 0, 0, 3);
        check(step1[0] == 0 && step1[1] == 1, "2x2 stepNext stays on same day page 2 first");
        ScheduleWidgetModel.DayPage p1 = ScheduleWidgetModel.dayPage(terms, term.id, exams, morning, step1[0], step1[1], 3);
        check(p1.items.size() == 2 && p1.pageLabel.equals("2/2"), "2x2 second page shows remaining items");
        int[] step2 = ScheduleWidgetModel.stepNext(terms, term.id, exams, morning, step1[0], step1[1], 3);
        check(step2[0] == 1 && step2[1] == 0, "2x2 stepNext advances to tomorrow after last page of today");
        int[] back1 = ScheduleWidgetModel.stepPrev(terms, term.id, exams, morning, step2[0], step2[1], 3);
        check(back1[0] == 0 && back1[1] == 1, "2x2 stepPrev from tomorrow lands on today's last page");

        // 4x2 DayPage (pageSize=4): 5 items -> 2 pages (4 + 1)
        ScheduleWidgetModel.DayPage w1 = ScheduleWidgetModel.dayPage(terms, term.id, exams, morning, 0, 1, 4);
        check(w1.items.size() == 1 && w1.pageLabel.equals("2/2"), "4x2 second page");

        long wake = ScheduleWidgetModel.nextRefreshMillis(terms, term.id, exams,
                morning.atZone(SchoolProfile.DEFAULT.zone()));
        long expectedEnd = monday.atTime(9, 50).atZone(SchoolProfile.DEFAULT.zone()).toInstant().toEpochMilli() + 1000L;
        check(wake == expectedEnd, "nextRefreshMillis targets end of current class");
    }

    private static void checkBrowserCaptureFixture() throws Exception {
        String fixture = System.getenv("XUST_QA_PAYLOAD");
        if (fixture == null) return;
        org.json.JSONArray capture = new org.json.JSONArray(java.nio.file.Files.readString(java.nio.file.Path.of(fixture)));
        Importer.Result list = PortalCapture.decode(PortalCapture.select(
                new org.json.JSONArray().put(capture.getJSONObject(0)).toString()));
        check(list.id.equals("2026-1") && list.skipped == 0 && list.courses().size() == 4,
                "mobile list reaches native import confirmation with every record");
        Schedule.Course odd = list.courses().get(1), even = list.courses().get(2);
        check(odd.first == 5 && odd.last == 6 && odd.active(1) && !odd.active(2)
                && odd.room.equals("B-2-601") && odd.teacher.equals("模拟教师"), "native import retains wrapped odd course");
        check(even.day == 1 && even.first == 5 && even.last == 6 && !even.active(1) && even.active(2)
                && even.room.equals("B-3-304"), "native import retains concurrent even course");
        Importer.Result grid = PortalCapture.decode(PortalCapture.select(
                new org.json.JSONArray().put(capture.getJSONObject(1)).toString()));
        Schedule.Course course = grid.courses().get(0);
        check(grid.courses().size() == 1 && course.day == 3 && course.first == 1 && course.last == 2
                && course.room.equals("C-2-212"), "mobile grid reaches native import with its full span");
    }

    private static void invalidInputs() throws Exception {
        check(parse("任意文本").courses().isEmpty(), "unknown file produces no courses");
        check(parse("{\"records\":[{\"name\":\"坏节次\",\"day\":2,\"period\":\"301\"}]}")
                .skipped == 1, "invalid period is skipped");
        expectFailure(IOException.class, () -> parse("课程,星期\n\"未闭合"), "malformed CSV quote");
        expectFailure(IOException.class, () -> Importer.read(new ByteArrayInputStream(new byte[5]), 4), "stream size limit");
        expectFailure(IOException.class, () -> Importer.file(new byte[Importer.LIMIT+1]), "file size limit");
        expectFailure(JSONException.class, () -> parse("[".repeat(65) + "]".repeat(65)), "JSON depth limit");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zipEntry(zip, "xl/worksheets/sheet1.xml", new byte[Importer.LIMIT+1]);
        }
        expectFailure(IOException.class, () -> Importer.file(bytes.toByteArray()), "XLSX expanded size limit");
    }

    private static Importer.Result parse(String source) throws Exception {
        return Importer.file(source.getBytes(StandardCharsets.UTF_8));
    }

    private static void zipEntry(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        checks++;
    }

    private interface ThrowingAction { void run() throws Exception; }

    private static void expectFailure(Class<? extends Exception> type, ThrowingAction action, String name) throws Exception {
        try {
            action.run();
        } catch (Exception ex) {
            check(type.isInstance(ex), name + " threw " + ex.getClass().getSimpleName());
            return;
        }
        throw new AssertionError(name + " did not throw");
    }
}
