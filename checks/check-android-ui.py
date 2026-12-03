"""UI regression test. Run only on a disposable Android emulator; it resets this app."""
import argparse
from datetime import datetime, timedelta, timezone
import json
from pathlib import Path
import re
import subprocess
import tempfile
import time
import xml.etree.ElementTree as ET

APP = "cn.sanmajiao.xustschedule"
ACTIVITY = APP + "/.MainActivity"
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--adb", default="adb")
parser.add_argument("--serial", required=True, help="emulator serial, e.g. emulator-5554")
parser.add_argument("--apk", required=True)
parser.add_argument("--evidence", required=True, type=Path)
parser.add_argument("--reset-test-app", action="store_true", required=True)
parser.add_argument("--check-upgrade", action="store_true",
                    help="Verify previously imported test data before the clean-install scenario resets it.")
args = parser.parse_args()
if not re.fullmatch(r"emulator-\d+|127\.0\.0\.1:\d+", args.serial):
    parser.error("Use an isolated Android emulator.")
args.evidence.mkdir(parents=True, exist_ok=True)

def adb(*args_, raw=False):
    result = subprocess.run([args.adb, "-s", args.serial, *map(str, args_)],
                            capture_output=True, check=True, timeout=60)
    return result.stdout if raw else result.stdout.decode("utf-8", "replace").strip()

def shell(*args_):
    return adb("shell", *args_)

if shell("getprop", "ro.kernel.qemu") != "1":
    parser.error("The selected device is not an Android emulator.")

def snapshot():
    remote = "/sdcard/window-xust-qa.xml"
    shell("uiautomator", "dump", remote)
    xml = adb("exec-out", "cat", remote, raw=True)
    (args.evidence / "last-window.xml").write_bytes(xml)
    return list(ET.fromstring(xml).iter("node"))

def find(value, *, attribute="text", exact=True, tries=4):
    for _ in range(tries):
        try:
            for node in snapshot():
                seen = node.attrib.get(attribute, "")
                if seen == value or (not exact and value in seen):
                    return node.attrib
        except (ET.ParseError, subprocess.CalledProcessError):
            pass
        time.sleep(0.3)
    raise AssertionError(f"Missing {attribute}: {value}; see last-window.xml")

def tap_attr(attrs):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", attrs["bounds"]))
    assert x2 > x1 and y2 > y1, attrs
    shell("input", "tap", (x1+x2)//2, (y1+y2)//2)

def tap(value, **kwargs):
    tap_attr(find(value, **kwargs))

def shot(name):
    (args.evidence / (name + ".png")).write_bytes(adb("exec-out", "screencap", "-p", raw=True))

def app_open():
    shell("am", "start", "-W", "-n", ACTIVITY)
    find("西科课表")

def open_tools():
    for node in snapshot():
        if node.get("content-desc") == "展开课表操作":
            tap_attr(node.attrib)
            break


def assert_no_course_details(*values):
    window = snapshot()
    for value in values:
        assert not any(value in node.attrib.get(key, "")
                       for node in window for key in ("text", "content-desc")), (
                           f"Unexpected timetable detail in confirmation: {value}")


def import_file(name, count, details, replacing=False, use_suggested=False):
    open_tools()
    tap("导入")
    tap("从文件导入", exact=False)
    try:
        tap(name, tries=1)
    except AssertionError:
        try:
            tap("Show roots", attribute="content-desc", tries=1)
        except AssertionError:
            tap("显示根目录", attribute="content-desc", exact=False)
        try:
            tap("Downloads", tries=1)
        except AssertionError:
            tap("下载")
        tap(name)
    find("确认导入")
    find(f"已识别 {count} 条课程记录", exact=False)
    assert_no_course_details(*details)
    if use_suggested:
        tap("使用所选学期的建议日期")
    tap("保存")
    if replacing:
        find("替换本学期课表？")
        tap("替换")
    find("西科课表")

def course(value):
    return find(value, attribute="content-desc", exact=False)

def expect_inactive(value, expected):
    info = course(value)
    assert ("非本周" in info["content-desc"]) == expected, info

def fixture(name, term, start, courses, folder):
    data = {"term": term, "startDate": start.isoformat(), "records": [
        {"name": n, "room": room, "teacher": "合成教师", "campus": "合成校区",
         "day": i+1, "period": "1-2", "weeks": weeks}
        for i, (n, room, weeks) in enumerate(courses)
    ]}
    path = folder / name
    path.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
    adb("push", path, "/sdcard/Download/" + name)

def select_term(label):
    open_tools()
    tap("切换学期", attribute="content-desc", exact=False)
    tap(label, exact=False)

def wifi_mode(mode):
    enabled = mode == "enable"
    try:
        shell("cmd", "connectivity", "airplane-mode", mode)
    except subprocess.CalledProcessError:
        pass
    desired = "1" if enabled else "0"
    if shell("settings", "get", "global", "airplane_mode_on") != desired:
        # Older Android releases expose the toggle only through Settings.
        shell("am", "start", "-W", "-a", "android.settings.AIRPLANE_MODE_SETTINGS")
        try:
            tap("Airplane mode", tries=3)
        except AssertionError:
            tap("飞行模式")
    if enabled:
        for _ in range(12):
            network = shell("dumpsys", "connectivity")
            if re.search(r"Active default network: (?:none|null)\b", network, flags=re.I):
                break
            time.sleep(0.6)
        else:
            raise AssertionError("The emulator still has a default network.")

if args.check_upgrade:
    before = shell("dumpsys", "package", APP)
    assert re.search(r"versionName=1\.0\.1(?:\s|$)", before), "The emulator must have version 1.0.1 and its synthetic test data."
    print(adb("install", "-r", args.apk), flush=True)
    after = shell("dumpsys", "package", APP)
    assert re.search(r"versionName=1\.1\.0(?:\s|$)", after), "Expected installed version 1.1.0."
    app_open()
    select_term("第1学期")
    tap("验收替换课", attribute="content-desc", exact=False)
    find("08:20–09:55")
    tap("关闭")
    select_term("第2学期")
    course("验收另一学期")
    print("PASS signed upgrade, preserving two terms and adjusted period time", flush=True)

with tempfile.TemporaryDirectory() as temp:
    folder = Path(temp)
    today = datetime.fromtimestamp(int(shell("date", "+%s")), timezone(timedelta(hours=8))).date()
    monday = today - timedelta(days=today.weekday())
    year = monday.year
    odd, even = "验收单周课", "验收双周课"
    latest, other = "验收替换课", "验收另一学期"
    fixture("xust-qa-a.json", f"{year}-1", monday,
            [(odd, "QA-101", "1-16周(单)"), (even, "QA-202", "2-16周(双)")], folder)
    fixture("xust-qa-b.json", f"{year}-2", monday, [(other, "QA-303", "1-16周")], folder)
    fixture("xust-qa-replace.json", f"{year}-1", monday, [(latest, "QA-404", "1-16周")], folder)
    csv_name, csv_course = "xust-qa-local.csv", "验收文件课"
    csv_file = folder / csv_name
    csv_file.write_text("课程名称,星期,节次,周次,教室,教师,校区\n"
                        f"{csv_course},星期一,1-2,1-16周,QA-505,合成教师,合成校区\n",
                        encoding="utf-8")
    adb("push", csv_file, "/sdcard/Download/" + csv_name)
    if not args.check_upgrade:
        print(adb("install", "-r", args.apk), flush=True)
    assert shell("pm", "clear", APP) == "Success"
    shell("wm", "dismiss-keyguard")
    app_open()
    find("还没有课表")
    assert_no_course_details("示例课表", "仅用于预览")
    shot("01-empty")
    tap("选择导入方式")
    for label in ("从教务网页导入", "从文件导入"):
        option = find(label)
        assert option["class"] == "android.widget.Button" and option["clickable"] == "true", option
    shot("02-import-options")
    shell("input", "keyevent", "4")
    # The CSV has no semester metadata; it is saved to the proposed term.
    import_file(csv_name, 1, (csv_course, "QA-505", "合成教师", "合成校区"),
                use_suggested=True)
    course(csv_course)
    print("PASS empty state, import chooser, CSV import and confirmation without course details", flush=True)
    # The proposed academic term depends on today, so replacement may not be needed.
    suggested_term = f"{today.year}-1" if today.month >= 8 else f"{today.year-1}-{1 if today.month == 1 else 2}"
    import_file("xust-qa-a.json", 2, (odd, even, "QA-101", "QA-202", "合成教师", "合成校区"),
                replacing=(suggested_term == f"{year}-1"))
    expect_inactive(odd, False)
    expect_inactive(even, True)
    tap("周二，", attribute="content-desc", exact=False)
    find("当天没有课")
    find("QA-202")
    tap("关闭")
    open_tools()
    tap("仅看上课")
    find("显示非本周")
    assert_no_course_details(even, "QA-202")
    shell("am", "force-stop", APP)
    app_open()
    open_tools()
    find("显示非本周")
    assert_no_course_details(even, "QA-202")
    tap("显示非本周")
    expect_inactive(even, True)
    shot("03-week-one")
    tap("下一周", attribute="content-desc")
    expect_inactive(odd, True)
    expect_inactive(even, False)
    shot("04-week-two")
    tap(even, attribute="content-desc", exact=False)
    find("QA-202")
    find("合成教师")
    tap("关闭")
    tap("回到本周")
    expect_inactive(odd, False)
    expect_inactive(even, True)
    tap("周一，", attribute="content-desc", exact=False)
    find("QA-101")
    tap("关闭")
    print("PASS day agenda, persistent inactive filter and return to current week", flush=True)
    print("PASS alternating-week badges, course detail", flush=True)

    import_file("xust-qa-b.json", 1, (other, "QA-303"))
    course(other)
    select_term("第1学期")
    course(odd)
    tap("设置")
    tap("校正每节课时间")
    tap("第 1 节开始时间", attribute="content-desc")
    shell("input", "keyevent", "123")
    shell("input", "keyevent", "67", "67", "67", "67", "67")
    shell("input", "text", "08:15")
    tap("保存")
    course(odd)
    import_file("xust-qa-replace.json", 1, (latest, "QA-404"), replacing=True)
    course(latest)
    tap(latest, attribute="content-desc", exact=False)
    find("08:15–09:50")
    tap("关闭")
    print("PASS editing period time and retaining it across reimport", flush=True)
    select_term("第2学期")
    course(other)
    print("PASS switching and replacing one semester without erasing the other", flush=True)

    try:
        wifi_mode("enable")
        assert shell("settings", "get", "global", "airplane_mode_on") == "1"
        shell("am", "force-stop", APP)
        app_open()
        course(other)
        select_term("第1学期")
        course(latest)
        shot("05-offline-reopen")
        print("PASS offline force-stop and reopen, both semesters retained", flush=True)
        tap("导入")
        tap("从教务网页导入")
        find("学校的教务入口使用未加密的 HTTP", exact=False)
        tap("选择其他方式")
        find("学校统一身份认证（WebVPN）")
        find("校方二维码同款入口")
        tap("按电脑版打开教学平台（HTTP）")
        find("学校的教务入口使用未加密的 HTTP", exact=False)
        shot("06-direct-consent")
        tap("取消")
        tap("文件导入")
        find("xust-qa-replace.json")
        print("PASS consent on direct entry and fallback to the Android file picker", flush=True)
    finally:
        wifi_mode("disable")



