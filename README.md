# 西科课表 1.5.0

西安科技大学原生 Android 课表应用，最低 Android 8.0（API 26），包名 `cn.sanmajiao.xustschedule`。同一签名的 APK 可覆盖安装，课表按学期保存在本机，可断网查看、编辑与导出。

## 下载

| 文件 | 用途 |
| --- | --- |
| [西科课表 1.5.0 APK](https://github.com/sanmajiao/xust-timetable/releases/download/v1.5.0/xust-timetable-1.5.0.apk) | 安装主应用（含桌面小组件与多格式导出） |
| [PDF 支持组件 1.0.0](https://github.com/sanmajiao/xust-timetable/releases/tag/pdf-v1.0.0) | 导入文字 PDF 时按需安装 |

[查看全部发布版本](https://github.com/sanmajiao/xust-timetable/releases)

## 查看和修改

- 点周课表顶部的星期或日期，查看当天的课程、时间和完整教室。查看其他周时可点「回到本周」。默认灰色显示非本周课程，「仅看上课」可暂时隐藏这些课程，选择会保留。
- 首页的学期选择器列出已保存的学期，包括往期。没有课表时可导入，也可点「手动建课表」。已有课表时可从学期选择器或设置里新建学期。
- 第一学期默认取 9 月 1 日所在周的周一，建表和导入时都可调整；之后也可在设置中改日期。导入识别到的起始日期和已保存的学期日期可作为该学期的建议值。
- 点「加课」新增。点课表中的课程再选「编辑课程」，可修改课程名、星期、节次、教室、教师、校区和上课周，也可确认删除。上课周可批量选单周或双周，再逐周调整。
- 今天所在列高亮。在当前学期跨到下一周时自动更新。手动翻周只对当次查看有效，重新打开时回到当前学期本周；如果仅有往期课表，打开上次选定的学期第 1 周。
- 课表尽量放在一屏，优先显示教室，空间不足时缩短课名。小屏、大字体或密集课表可滚动，完整内容在课程详情里。
- 「设置」→「校正每节课时间」可逐节填写或套用校区作息。新学期默认骊山东区／秦汉校园，可换骊山西区。预设来自[西安科技大学 2026–2027 学年第一学期校历](https://jwc.xust.edu.cn/info/1031/6206.htm)第 2 页。覆盖安装会读取原有学期设置。重新导入同一学期时，确认替换会覆盖该学期原有课程及手动修改，保留该学期的课时设置和其他学期。

左右滑动课表或点周次旁的箭头可翻周。应用打开后会检查 GitHub 的主应用发布，也可从「设置 → 检查更新」发起检查。发现新版后，可打开 GitHub 下载 APK，由 Android 确认安装。

「设置 → 上课免打扰」默认关闭。开启后按实际日期、上课周与该学期的节次时间运行，即使正在浏览其他周也按当天课表执行。首次需授予免打扰访问权限，Android 12 及以上还需允许设置精确闹钟。上课时手机已开启免打扰，应用会跳过该段时间。下课或关闭开关时，应用只撤销自己的免打扰规则。考试与缺少起止时间的课程不会触发。

## 桌面小组件

长按桌面空白处添加小组件，或**长按应用图标 → 点击「添加小组件」**（也可进入应用内「设置 → 添加桌面小组件」）一键添加，在「西科课表」下提供 4 种规格，均支持按钮翻页且可点击进入主应用：

- `1×2（下节课）`、`2×1（下节课）`：聚焦展示当前正在上或下一节课程/考试，点击 `‹` / `›` 前后切课，点击日期或状态可一键回到当前课程。
- `2×2（今日课表）`、`4×2（今日全览）`：展示当日课程与考试安排（`2×2` 每页 3 条，`4×2` 四格展示每页 4 条）；点击 `›` 先翻至当天下一页，翻完后自动切换到下一天，点击顶部日期可一键回到今天。

## 导出课表

进入「设置 → 导出课表」，可导出当前选中学期并选择「保存到本地文件」或「直接分享（微信 / QQ 等）」：

- **PDF 课表（整学期）**：A4 横版矢量文字课表，标注每门课的上课周次、教室与教师。
- **PDF 课表（仅当前周）**：只保留当前周课程及对应周的考试卡片，并附每周真实日期。
- **JSON 备份**：完整保存课表与作息时间，可用「从文件导入」无损恢复。
- **CSV 表格**：带 UTF-8 BOM，Excel / WPS 直接打开不乱码，也支持重新导入。
- **ICS 日历**：按实际周次展开日程（含考试），可直接导入手机系统日历。

## 导入

- 「导入」→「从教务网页导入」使用教学服务综合平台「课程表 → 移动端打开」二维码对应的公开地址。应用内网页默认用桌面模式打开。二维码入口和现行校方 CAS 跳转可能使用 HTTP，因此打开前会提示确认。
- 登录后在同一应用内网页进入正方个人课表。选好学年和学期，点「查询」。课表显示后点应用的「导入」进入学期确认。应用支持表格和「星期／节次／课表信息」列表。也可在「网页选项」点「按电脑版打开教学平台（HTTP）」，从「教务应用 → 课程表 → 直接打开」进入。[西安科技大学教务处](https://jwc.xust.edu.cn/)
- 「网页选项」还提供学校 HTTPS WebVPN 和教务账号备用地址。手机系统浏览器与应用内浏览器使用各自的登录会话。
- 表格读取失败时，应用会用当前校方会话查询你选中的学年和学期。接口也未读取到课程时，可选择「下载 PDF 支持」，在 GitHub 安装后回到应用重试。应用确认插件与主包同签名后，再把校方导出的文字 PDF 交给插件在本机解析。
- 主应用支持正方课表 JSON、兼容的旧版 WakeUp 备份、带标题的 CSV，以及部分 XLSX。有 PDF 支持组件时，还可手动选择文字版课表 PDF。确认窗口显示识别数量、学期和日期。

## 考试安排

首页点「考试 → 更新考试」。在校方统一身份认证页面用学号登录，应用会查找「信息查询 → 考试信息查询」，读取当前账号已公布的考试时间。核对后保存到本机，可离线查看。每场考试在当天课表网格中单独显示，位置按本学期作息对齐，卡片上显示起止时间、科目和考场。点卡片可查看完整信息和座位号。考试和课程挤在同一节时会并排显示，可以横滑。课表顶部显示最近一场未开始考试的倒计时。若校方页面未自动跳转，可手动打开教务系统，切到底部「考试」并点击「查找」，再点应用顶部的「重新查找」。

## 构建

需要 JDK 17、Android SDK Platform 35、Build Tools 35.0.0 和 Gradle 8.14.3（或项目自带的 Gradle Wrapper）。构建脚本通过环境变量或参数读取工具链路径：

- `ANDROID_HOME`（或 `ANDROID_SDK_ROOT`）：Android SDK 目录（也可传 `-SdkHome`）
- `JAVA_HOME`：JDK 17 目录（也可传 `-JdkHome`）
- `GRADLE_EXE`：可选，自定义 Gradle 可执行文件路径，默认使用仓库内的 `gradlew.bat`（也可传 `-GradleExe`）
- `ANDROID_USER_HOME` / `GRADLE_USER_HOME`：可选，自定义签名密钥目录与 Gradle 缓存目录

Windows PowerShell 示例：

```powershell
$env:ANDROID_HOME = '<你的 Android SDK 路径>'
$env:JAVA_HOME = '<你的 JDK 17 路径>'
.\build-apk.ps1 -OutputPath '.\xust-timetable.apk'
```

传入 `-PdfPluginOutputPath '.\xust-timetable-pdf.apk'` 可同时构建 PDF 插件（`:pdfplugin:assemblePreview`），传入 `-Offline` 可离线构建。两包使用构建机的同一 Android 签名。

## 模块

| 模块 | 职责 |
| --- | --- |
| `SchoolProfile`、`XustSchoolProfile` | 学校时区、开学周、节次预设、教务入口和提取器配置。新增学校可从实现此接口开始，当前版本使用西科配置。 |
| `Schedule`、`TimetableStore` | 课程和学期模型，以及本机持久化。 |
| `ImportFlow`、`Importer`、`PortalActivity`、`PortalTimetableShortcut`、`PortalCapture` | 导入入口、文件解析和校方网页读取。 |
| `PortalJson`、`portal-json.js` | 在当前校方会话内读取个人课表 JSON。 |
| `PdfPlugin`、`pdfplugin` | 可选的本机 PDF 解析服务与下载入口。 |
| `TimetableExporter`、`TimetablePdfWriter`、`ExportShareProvider`、`ExportFlow` | 多格式课表导出、原生矢量 PDF 生成与安全临时分享；从设置菜单移除即可独立停用。 |
| `ScheduleWidgetModel`、`ScheduleWidgetStore`、`ScheduleWidgetProvider`、`Widget1x2`/`2x1`/`2x2`/`4x2`、`WidgetSystemReceiver`、`WidgetPinFlow` | 桌面小组件状态计算、翻页、定时刷新与长按/设置一键添加入口；移除清单 Receiver 与快捷方式即可独立停用。 |
| `TermEditor`、`PeriodEditor` | 学期日期和节次时间。 |
| `CourseEditor`、`CourseWeekSelection`、`CourseDetails` | 课程编辑、上课周选择和详情。 |
| `TimetableWeek`、`CalendarRefresh`、`TimetableView` | 当前周计算、日期变更刷新和课表布局。 |
| `ExamSchedule`、`ExamGrid`、`ExamCard` | 考试数据、按学期作息定位及考试卡绘制。没有考试记录时直接显示课程网格。 |
| `ClassQuiet`、`ClassQuietSchedule`、`ClassQuietRule`、`ClassQuietSettings` | 从课表计算免打扰时段，由定时广播管理应用自己的系统规则。关闭设置开关即停用。 |
| `MainActivity` | 连接各模块、切换页面和保存用户操作。 |

JVM 回归测试可用 `checks/check-importer.ps1` 运行（需传入或设置 `JAVA_HOME`、`ANDROID_HOME` 及 `XUST_JSON_JAR` 路径）：

```powershell
.\checks\check-importer.ps1 -Jdk '<JDK 17 路径>' -Sdk '<Android SDK 路径>' -JsonJar '<org.json JAR 路径>'
```

网页提取器可用 `checks/check-portal.js` 在可解析 `playwright-core` 的 Node.js 环境下运行模拟页面测试，`XUST_QA_BROWSER` 可指定 Chromium 路径。Android UI 检查只用于独立模拟器。

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。
