"""Exercise manual timetable editing on an isolated emulator with synthetic courses."""
import argparse
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

APP = "cn.sanmajiao.xustschedule"
ACTIVITY = APP + "/.MainActivity"
DAYS = "一二三四五六日"

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--adb", default="adb")
parser.add_argument("--serial", required=True, help="Serial of a disposable Android emulator.")
parser.add_argument("--apk", required=True)
parser.add_argument("--evidence", required=True, type=Path)
parser.add_argument("--reset-test-app", action="store_true", required=True,
                    help="Explicitly allow clearing this application's data on the test emulator.")
args = parser.parse_args()
if not re.fullmatch(r"emulator-\d+|127\.0\.0\.1:\d+", args.serial):
    parser.error("Use an isolated Android emulator.")
args.evidence.mkdir(parents=True, exist_ok=True)


def adb(*parts, raw=False):
    result = subprocess.run([args.adb, "-s", args.serial, *map(str, parts)], capture_output=True,
                            check=True, timeout=50)
    return result.stdout if raw else result.stdout.decode("utf-8", "replace").strip()


def shell(*parts):
    return adb("shell", *parts)


if shell("getprop", "ro.kernel.qemu") != "1":
    parser.error("The selected device is not an Android emulator.")

def window():
    remote = "/sdcard/window-xust-editor.xml"
    shell("uiautomator", "dump", remote)
    xml = adb("exec-out", "cat", remote, raw=True)
    (args.evidence / "last-window.xml").write_bytes(xml)
    return [node.attrib for node in ET.fromstring(xml).iter("node")]


def find(value, *, attribute="text", exact=True, tries=4):
    for _ in range(tries):
        try:
            for node in window():
                seen = node.get(attribute, "")
                if seen == value or (not exact and value in seen):
                    return node
        except (ET.ParseError, subprocess.CalledProcessError):
            pass
        time.sleep(0.3)
    raise AssertionError(f"Missing {attribute}: {value}; see last-window.xml")


def tap(value, **kwargs):
    node = find(value, **kwargs)
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node["bounds"]))
    assert x2 > x1 and y2 > y1, node
    shell("input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)
    return node


def tap_description(value, *, exact=True):
    return tap(value, attribute="content-desc", exact=exact)


def open_app():
    shell("am", "start", "-W", "-n", ACTIVITY)
    find("西科课表")


def open_tools():
    if any(node.get("content-desc") == "展开课表操作" for node in window()):
        tap_description("展开课表操作")


def edit_field(label, replacement):
    node = tap_description(label)
    assert node["class"] == "android.widget.EditText", node
    shell("input", "keyevent", "123")
    previous = node["text"]
    if previous:
        shell("input", "keyevent", *("67" for _ in previous))
    shell("input", "text", replacement)
    if "mInputShown=true" in shell("dumpsys", "input_method"):
        shell("input", "keyevent", "4")


def set_first_semester():
    if any(node.get("text") == "第 1 学期" for node in window()):
        return
    tap_description("选择第几学期")
    tap("第 1 学期")


def set_year(year):
    field = find("学年起始年份", attribute="content-desc")
    if field["text"] != str(year):
        edit_field("学年起始年份", str(year))


def add_course(name, room, teacher):
    open_tools()
    tap_description("添加课程")
    find("添加课程")
    edit_field("课程名称", name)
    edit_field("教室", room)
    edit_field("任课老师", teacher)
    tap("保存")
    find("切换周次", attribute="content-desc", exact=False)
    find(name, attribute="content-desc", exact=False)


def open_course(name):
    tap_description(name, exact=False)
    find("课程详情")


def assert_details(*values):
    shown = {node.get("text") for node in window()}
    assert set(values).issubset(shown), f"Missing course details: {set(values) - shown}"


def select_term(year):
    open_tools()
    tap_description("切换学期", exact=False)
    tap(f"{year}–{year + 1}  第1学期")
    find(f"切换学期，当前为{year}–{year + 1}  第1学期", attribute="content-desc")


def first_monday(year):
    september = date(year, 9, 1)
    return september - timedelta(days=september.weekday())


def show_week(week):
    find(f"切换周次，当前第{week}周", attribute="content-desc")


print(adb("install", "-r", args.apk), flush=True)
assert shell("pm", "clear", APP) == "Success"
shell("wm", "dismiss-keyguard")
today = datetime.fromtimestamp(int(shell("date", "+%s")), timezone(timedelta(hours=8))).date()
year = today.year if today >= first_monday(today.year) else today.year - 1
start = first_monday(year)
week = (today - start).days // 7 + 1
today_header = f"今天，周{DAYS[today.weekday()]}，{today.month}/{today.day}"

open_app()
tap("手动建课表")
find("新建学期")
set_year(year)
set_first_semester()
find(f"第 1 周周一：{start.isoformat()}")
tap("保存")
open_tools()
find(f"切换学期，当前为{year}–{year + 1}  第1学期", attribute="content-desc")
print("PASS manually creating an autumn term with the September 1 week as the default", flush=True)

add_course("QA-Local-Course", "QA-Room-A", "QA-Teacher-A")
open_course("QA-Local-Course")
assert_details("QA-Room-A", "QA-Teacher-A", "1–16周")
tap("编辑课程")
edit_field("教室", "QA-Room-B")
edit_field("任课老师", "QA-Teacher-B")
tap("选择上课周")
tap("双周")
tap_description("第 1 周")
tap("确定")
tap("保存")
open_course("QA-Local-Course")
updated_weeks = "1–2、4、6、8、10、12、14、16周"
assert_details("QA-Room-B", "QA-Teacher-B", updated_weeks)
tap("关闭")
print("PASS adding a course and editing its room, teacher and exact teaching weeks", flush=True)

if 1 <= week < 20:
    show_week(week)
    find(today_header, attribute="content-desc")
    tap_description("下一周")
    show_week(week + 1)
    assert all(node.get("content-desc") != today_header for node in window())
    shell("input", "keyevent", "3")
    open_app()
    show_week(week)
    find(today_header, attribute="content-desc")
    print("PASS today's header and returning to the current week after reopening", flush=True)
else:
    print("SKIP current-week UI check because the emulator date is outside the autumn term", flush=True)

previous_year = year - 1
open_tools()
tap_description("切换学期", exact=False)
tap("新建学期")
set_year(previous_year)
set_first_semester()
find(f"第 1 周周一：{first_monday(previous_year).isoformat()}")
tap("保存")
find(f"切换学期，当前为{previous_year}–{year}  第1学期", attribute="content-desc")
add_course("QA-Past-Course", "QA-Past-Room", "QA-Past-Teacher")
shell("am", "force-stop", APP)
open_app()
select_term(previous_year)
open_course("QA-Past-Course")
assert_details("QA-Past-Room", "QA-Past-Teacher")
tap("关闭")
select_term(year)
open_course("QA-Local-Course")
assert_details("QA-Room-B", "QA-Teacher-B", updated_weeks)
print("PASS separate historical and current timetables retain their manual edits after restart", flush=True)

