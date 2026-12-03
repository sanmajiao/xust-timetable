package cn.sanmajiao.xustschedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class XustSchoolProfile implements SchoolProfile {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    // XUST registrar, 2026–2027 semester 1 calendar, p. 2 (临潼校区作息时间表).
    // https://jwc.xust.edu.cn/info/1031/6206.htm
    private static final List<PeriodPreset> PERIODS = Collections.unmodifiableList(Arrays.asList(
        new PeriodPreset("骊山东区／秦汉校园",
            "08:05–08:55", "09:00–09:50", "10:05–10:55", "11:00–11:50",
            "14:10–15:00", "15:05–15:55", "16:05–16:55", "17:00–17:50",
            "19:00–19:50", "19:55–20:45"),
        new PeriodPreset("骊山西区",
            "08:05–08:55", "09:00–09:50", "10:25–11:15", "11:20–12:10",
            "14:10–15:00", "15:05–15:55", "16:05–16:55", "17:00–17:50",
            "19:00–19:50", "19:55–20:45")
    ));

    private static final Portal PORTAL = new Portal(
        "https://webvpn.xust.edu.cn/",
        // Public address decoded from Teaching Portal → Course Schedule → Open on Mobile.
        "http://59.74.174.150/jwglxt/auth/auth_casAuthLogin.html"
            + "?url=%2fkbcx%2fxskbcx_cxXskbcxIndex.html%3fgnmkdm%3dN2151%26layout%3ddefault",
        "xust.edu.cn", "ids.xust.edu.cn",
        "https://jwsso.xust.edu.cn/app.php/portal_v3/home/",
        "http://jwsso.xust.edu.cn/app.php/portal_v3/home/",
        "portal-shortcut.js", "ywtb.xust.edu.cn",
        "http://59.74.174.150/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N2151&layout=default",
        "/jwglxt/xtgl/login_slogin.html",
        "portal-extractor.js",
        "通过校方课程表入口登录。个人课表显示后可直接导入。",
        "请在学校统一身份认证网页内登录。"
    );

    @Override public String id() { return "xust"; }
    @Override public String displayName() { return "西安科技大学"; }
    @Override public ZoneId zone() { return ZONE; }
    @Override public List<PeriodPreset> periodPresets() { return PERIODS; }
    @Override public Portal portal() { return PORTAL; }

    @Override public LocalDate suggestedStart(String termId) {
        int academicYear = Integer.parseInt(termId.substring(0, 4));
        LocalDate target = termId.endsWith("-1")
            ? LocalDate.of(academicYear, 9, 1)
            : LocalDate.of(academicYear + 1, 3, 1);
        return target.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}

