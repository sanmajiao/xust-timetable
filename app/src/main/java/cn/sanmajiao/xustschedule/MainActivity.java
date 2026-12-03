package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static cn.sanmajiao.xustschedule.TimetableUi.*;

public final class MainActivity extends Activity {
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("M月d日", Locale.ROOT);
    private static final DateTimeFormatter HEADER_DATE = DateTimeFormatter.ofPattern("M/d", Locale.ROOT);
    private static final String SHOW_INACTIVE = "showInactive";

    private TimetableStore disk;
    private TimetableStore.State state;
    private TermEditor termEditor;
    private ImportFlow importFlow;
    private ExportFlow exportFlow;
    private CalendarRefresh calendarRefresh;
    private AppUpdates updates;
    private ExamFlow exams;
    private ExamCountdown countdown;
    private ClassQuietSettings quietSettings;
    private LocalDate visibleDate;
    private boolean storageReadable = true;
    private boolean showInactive;
    private boolean toolsExpanded;
    private boolean pendingPinWidget;
    private int week;
    private LinearLayout root;
    private LinearLayout headerPanel;
    private WeekPager pager;
    private TimetableView sheet;
    private int insetLeft;
    private int insetRight;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        showInactive = getPreferences(MODE_PRIVATE).getBoolean(SHOW_INACTIVE, true);
        disk = new TimetableStore(getNoBackupFilesDir());
        try {
            state = disk.read();
        } catch (Exception error) {
            storageReadable = false;
            state = new TimetableStore.State();
        }
        termEditor = new TermEditor(this, id -> state.terms.get(id), this::saveTerm);
        importFlow = new ImportFlow(this, termEditor);
        exportFlow = new ExportFlow(this);
        updates = new AppUpdates(this);
        exams = new ExamFlow(this, () -> { ScheduleWidgetProvider.refreshAll(this); render(true); });
        quietSettings = new ClassQuietSettings(this);
        calendarRefresh = new CalendarRefresh(this, SchoolProfile.DEFAULT.zone(), this::onCalendarChanged);
        consumePinIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        consumePinIntent(intent);
    }

    private void consumePinIntent(Intent intent) {
        if (intent != null && WidgetPinFlow.ACTION_PIN_WIDGET.equals(intent.getAction())) {
            pendingPinWidget = true;
            setIntent(new Intent(intent).setAction(null));
        }
    }

    @Override protected void onStart() {
        super.onStart();
        visibleDate = Schedule.today();
        state.selected = TimetableWeek.openingTerm(state.terms.values(), state.selected, visibleDate);
        week = TimetableWeek.openingWeek(term(), visibleDate);
        render(false);
        calendarRefresh.start();
        updates.start();
    }

    @Override protected void onStop() {
        calendarRefresh.stop();
        updates.stop();
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        quietSettings.refresh();
        ClassQuiet.refresh(this);
        ScheduleWidgetProvider.refreshAll(this);
        if (pendingPinWidget) {
            pendingPinWidget = false;
            WidgetPinFlow.show(this);
        }
    }

    @Override protected void onDestroy() {
        importFlow.close();
        exportFlow.close();
        super.onDestroy();
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (visibleDate != null) render(true);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == ExamFlow.REQUEST) exams.receive(result, data);
        else if (request == ExportFlow.REQUEST_CREATE) exportFlow.onResult(result, data);
        else if (storageReadable) importFlow.onResult(request, result, data);
    }

    private Schedule.Term term() { return state.terms.get(state.selected); }

    private void onCalendarChanged(LocalDate today) {
        if (countdown != null) countdown.refresh();
        if (visibleDate.equals(today)) return;
        boolean newWeek = TimetableWeek.weekChanged(visibleDate, today);
        Schedule.Term shown = term();
        boolean wasCurrent = shown != null && TimetableWeek.contains(shown, visibleDate);
        boolean isCurrent = shown != null && TimetableWeek.contains(shown, today);
        visibleDate = today;
        if (newWeek && (wasCurrent || isCurrent)) {
            state.selected = TimetableWeek.openingTerm(state.terms.values(), state.selected, today);
            week = TimetableWeek.openingWeek(term(), today);
        }
        render(!newWeek);
    }

    private void render(boolean keepScroll) {
        int x = keepScroll && sheet != null ? sheet.horizontalOffset() : 0;
        int y = keepScroll && sheet != null ? sheet.verticalOffset() : 0;
        Schedule.Term term = term();
        root = column(this);
        root.setBackgroundColor(PAGE);
        if (Build.VERSION.SDK_INT >= 35) getWindow().setDecorFitsSystemWindows(false);
        root.setPadding(dp(this, 10), dp(this, 6), dp(this, 10), dp(this, 8));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 35) {
                Insets p = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                boolean widthChanged = p.left != insetLeft || p.right != insetRight;
                insetLeft = p.left;
                insetRight = p.right;
                view.setPadding(dp(this, 10) + p.left, dp(this, 6) + p.top,
                        dp(this, 10) + p.right, dp(this, 8) + p.bottom);
                if (widthChanged && view == root) view.post(() -> {
                    if (view == root && !isDestroyed()) render(true);
                });
            }
            return insets;
        });
        headerPanel = column(this);
        place(headerPanel, 0, 5);
        refreshHeader(term);
        if (term == null) {
            sheet = null;
            pager = null;
            renderEmptyState();
        } else {
            pager = new WeekPager(this);
            root.addView(pager, new LinearLayout.LayoutParams(-1, 0, 1));
            showSheet(term, x, y, 0);
        }
        setContentView(root);
        root.requestApplyInsets();
    }

    private void refreshHeader(Schedule.Term term) {
        headerPanel.removeAllViews();
        headerPanel.addView(compactHeader(term));
        countdown = null;
        if (term != null && toolsExpanded) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.topMargin = dp(this, 5);
            headerPanel.addView(expandedTools(term), params);
        }
        if (!exams.items().isEmpty()) {
            countdown = new ExamCountdown(this, exams.items(), this::openExam);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.topMargin = dp(this, 5);
            headerPanel.addView(countdown, params);
        }
    }

    private void openExam(ExamSchedule.Exam exam) {
        Schedule.Term term = term();
        if (term != null && TimetableWeek.contains(term, exam.date)) switchWeek(term.weekOn(exam.date));
        List<ExamSchedule.Exam> sameDay = new ArrayList<>();
        for (ExamSchedule.Exam item : exams.items()) if (item.date.equals(exam.date)) sameDay.add(item);
        if (!sameDay.isEmpty()) exams.showDay(sameDay);
    }

    private boolean isShown(Schedule.Term term, int shownWeek) {
        return term() == term && week == shownWeek;
    }

    private void showSheet(Schedule.Term term, int x, int y, int direction) {
        int screen = getResources().getDisplayMetrics().widthPixels;
        int shownWeek = week;
        sheet = new TimetableView(this, term, shownWeek, screen - dp(this, 20) - insetLeft - insetRight,
                showInactive, exams.items(), exam -> { if (isShown(term, shownWeek)) exams.showExam(exam); },
                course -> { if (isShown(term, shownWeek)) showCourse(term, shownWeek, course); },
                day -> {
                    if (isShown(term, shownWeek)) DayAgenda.show(this, term, shownWeek, day, showInactive,
                            course -> showCourse(term, shownWeek, course));
                },
                courses -> {
                    if (isShown(term, shownWeek)) DayAgenda.showOverlap(this, term, shownWeek, courses,
                            course -> showCourse(term, shownWeek, course));
                },
                delta -> { if (isShown(term, shownWeek)) switchWeek(shownWeek + delta); });
        sheet.restoreOffset(x, y);
        pager.show(sheet, direction);
    }

    private LinearLayout compactHeader(Schedule.Term term) {
        LinearLayout header = row(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleBlock = column(this);
        TextView title = label(this, "西科课表", 17, INK, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titleBlock.addView(title);
        if (term != null) {
            LocalDate first = term.start.plusWeeks(week - 1L);
            String range = HEADER_DATE.format(first) + " – " + HEADER_DATE.format(first.plusDays(6));
            if (term.weekOn(visibleDate) == week) range += " · 本周";
            TextView date = label(this, range, 10, MUTED, false);
            date.setSingleLine(true);
            date.setEllipsize(TextUtils.TruncateAt.END);
            titleBlock.addView(date);
        }
        header.addView(titleBlock, new LinearLayout.LayoutParams(0, -2, 1));
        if (term == null) {
            addAction(header, compactButton("考试", ACCENT, BLUE_PALE, exams::show), 4);
            addAction(header, compactButton("设置", MUTED, WHITE, this::settings), 4);
            addAction(header, compactButton("导入", WHITE, ACCENT, this::showImport), 4);
            return header;
        }
        LinearLayout controls = row(this);
        controls.setBackground(rounded(this, BLUE_PALE, 11));
        addAction(header, controls, 4);
        Button previous = compactButton("‹", ACCENT, BLUE_PALE, () -> switchWeek(week - 1));
        previous.setTextSize(17);
        previous.setContentDescription("上一周");
        previous.setEnabled(week > 1);
        controls.addView(previous);
        Button weeks = compactButton("第" + week + "周 ▾", INK, BLUE_PALE, this::chooseWeek);
        weeks.setContentDescription("切换周次，当前第" + week + "周");
        controls.addView(weeks);
        Button next = compactButton("›", ACCENT, BLUE_PALE, () -> switchWeek(week + 1));
        next.setTextSize(17);
        next.setContentDescription("下一周");
        next.setEnabled(week < term.weeks());
        controls.addView(next);
        Button tools = compactButton(toolsExpanded ? "收起" : "展开", ACCENT, WHITE, () -> {
            toolsExpanded = !toolsExpanded;
            refreshHeader(term());
        });
        tools.setContentDescription(toolsExpanded ? "收起课表操作" : "展开课表操作");
        addAction(header, compactButton("考试", ACCENT, WHITE, exams::show), 5);
        addAction(header, tools, 4);
        return header;
    }

    private LinearLayout expandedTools(Schedule.Term term) {
        LinearLayout panel = column(this);
        LinearLayout filters = row(this);
        filters.setGravity(Gravity.CENTER_VERTICAL);
        Button termPicker = compactButton(Schedule.label(term.id) + " ▾", ACCENT, BLUE_PALE, this::chooseTerm);
        termPicker.setContentDescription("切换学期，当前为" + Schedule.label(term.id));
        filters.addView(termPicker, new LinearLayout.LayoutParams(0, -2, 1));
        int currentWeek = term.weekOn(visibleDate);
        if (currentWeek >= 1 && currentWeek <= term.weeks() && week != currentWeek) {
            addAction(filters, compactButton("回到本周", ACCENT, WHITE, () -> switchWeek(currentWeek)), 4);
        }
        addAction(filters, compactButton(showInactive ? "仅看上课" : "显示非本周", ACCENT,
                showInactive ? WHITE : BLUE_PALE, this::toggleInactive), 4);
        panel.addView(filters);

        LinearLayout actions = row(this);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        Button add = compactButton("加课", ACCENT, BLUE_PALE, () -> editCourse(term, null));
        add.setContentDescription("添加课程");
        addAction(actions, add, 4);
        addAction(actions, compactButton("设置", MUTED, WHITE, this::settings), 4);
        addAction(actions, compactButton("导入", WHITE, ACCENT, this::showImport), 4);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(this, 3);
        panel.addView(actions, layout);
        return panel;
    }

    private Button compactButton(String value, int color, int fill, Runnable action) {
        Button button = button(this, value, color, fill, action);
        button.setTextSize(12);
        button.setSingleLine(true);
        button.setIncludeFontPadding(false);
        button.setStateListAnimator(null);
        button.setMinimumHeight(dp(this, 40));
        button.setMinHeight(dp(this, 40));
        button.setMinimumWidth(dp(this, 34));
        button.setMinWidth(dp(this, 34));
        button.setPadding(dp(this, 6), 0, dp(this, 6), 0);
        return button;
    }

    private void renderEmptyState() {
        LinearLayout card = column(this);
        int pad = dp(this, 18);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(rounded(this, WHITE, 12));
        place(card, 20, 0);
        if (!storageReadable) {
            card.addView(label(this, "暂时无法读取课表", 19, INK, true));
            addLine(card, "已保存的课表文件仍在本机。", 14, MUTED);
            return;
        }
        card.addView(label(this, "还没有课表", 19, INK, true));
        addLine(card, "可导入个人课表，也可手动建表。", 14, MUTED);
        addEmptyAction(card, button(this, "选择导入方式", WHITE, ACCENT, this::showImport), 16);
        addEmptyAction(card, button(this, "手动建课表", ACCENT, BLUE_PALE, this::createTerm), 8);
    }

    private void addEmptyAction(LinearLayout card, Button action, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(this, margin);
        card.addView(action, params);
    }

    private void chooseTerm() {
        List<String> ids = new ArrayList<>(state.terms.descendingKeySet());
        String[] labels = new String[ids.size()];
        for (int i = 0; i < ids.size(); i++) labels[i] = Schedule.label(ids.get(i));
        new AlertDialog.Builder(this).setTitle("切换学期")
                .setSingleChoiceItems(labels, ids.indexOf(state.selected), (dialog, index) -> {
                    dialog.dismiss();
                    String id = ids.get(index);
                    if (id.equals(state.selected)) return;
                    TimetableStore.State candidate = copyState();
                    candidate.selected = id;
                    if (!commit(candidate)) return;
                    state = candidate;
                    ScheduleWidgetProvider.refreshAll(this);
                    week = TimetableWeek.openingWeek(term(), visibleDate);
                    render(false);
                }).setNeutralButton("新建学期", (dialog, which) -> createTerm())
                .setNegativeButton("取消", null).show();
    }

    private void chooseWeek() {
        Schedule.Term term = term();
        String[] choices = new String[term.weeks()];
        int current = term.weekOn(visibleDate);
        for (int i = 0; i < choices.length; i++) {
            LocalDate start = term.start.plusWeeks(i);
            choices[i] = "第 " + (i + 1) + " 周  ·  " + SHORT_DATE.format(start)
                    + (i + 1 == current ? "（本周）" : "");
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("切换周次")
                .setSingleChoiceItems(choices, week - 1, (d, index) -> {
                    d.dismiss();
                    switchWeek(index + 1);
                }).setNegativeButton("取消", null);
        if (current >= 1 && current <= choices.length) {
            dialog.setNeutralButton("回到本周", (d, index) -> switchWeek(current));
        }
        dialog.show();
    }

    private void switchWeek(int requested) {
        int next = TimetableWeek.clamp(term(), requested);
        if (week == next) return;
        int direction = Integer.compare(next, week);
        int x = sheet.horizontalOffset();
        int y = sheet.verticalOffset();
        week = next;
        refreshHeader(term());
        showSheet(term(), x, y, direction);
    }

    private void toggleInactive() {
        showInactive = !showInactive;
        getPreferences(MODE_PRIVATE).edit().putBoolean(SHOW_INACTIVE, showInactive).apply();
        render(true);
    }

    private void showCourse(Schedule.Term term, int shownWeek, Schedule.Course course) {
        CourseDetails.show(this, term, course, shownWeek, () -> editCourse(term, course));
    }

    private void settings() {
        Schedule.Term term = term();
        String[] items = term == null
                ? new String[]{"添加桌面小组件", "上课免打扰", "新建学期", "检查更新"}
                : new String[]{"导出课表", "添加桌面小组件", "校正第 1 周周一", "校正每节课时间", "上课免打扰", "新建学期", "检查更新"};
        new AlertDialog.Builder(this).setTitle("设置")
                .setItems(items, (dialog, selected) -> {
                    switch (items[selected]) {
                        case "导出课表": exportFlow.show(term, week, exams.items()); break;
                        case "添加桌面小组件": WidgetPinFlow.show(this); break;
                        case "校正第 1 周周一": termEditor.editStart(term); break;
                        case "校正每节课时间": PeriodEditor.show(this, term, this::saveTerm); break;
                        case "上课免打扰": quietSettings.show(); break;
                        case "新建学期": createTerm(); break;
                        case "检查更新": updates.manual(); break;
                    }
                }).setNegativeButton("关闭", null).show();
    }

    private void editCourse(Schedule.Term term, Schedule.Course existing) {
        CourseEditor.show(this, existing, replacement -> {
            Schedule.Term current = state.terms.get(term.id);
            if (current == null) return false;
            List<Schedule.Course> courses = new ArrayList<>(current.courses);
            if (existing == null) {
                if (replacement == null) return false;
                if (courses.size() >= 500) {
                    message(this, "课表课程过多", "每学期最多保存 500 条课程。");
                    return false;
                }
                courses.add(replacement);
            } else {
                int index = courses.indexOf(existing);
                if (index < 0) {
                    message(this, "课程已变更", "请关闭编辑窗口后重新打开这门课程。");
                    return false;
                }
                if (replacement == null) courses.remove(index);
                else courses.set(index, replacement);
            }
            return saveTerm(new Schedule.Term(current.id, current.start, courses, current.times));
        });
    }

    private void showImport() {
        if (canWrite()) importFlow.show(state.selected);
    }

    private void createTerm() {
        if (canWrite()) termEditor.create();
    }

    private boolean canWrite() {
        if (storageReadable) return true;
        message(this, "无法写入课表", "现有课表文件暂时无法读取。");
        return false;
    }

    private TimetableStore.State copyState() {
        TimetableStore.State candidate = new TimetableStore.State();
        candidate.terms.putAll(state.terms);
        candidate.selected = state.selected;
        return candidate;
    }

    private boolean saveTerm(Schedule.Term term) {
        TimetableStore.State candidate = copyState();
        Schedule.Term old = candidate.terms.put(term.id, term);
        candidate.selected = term.id;
        if (!commit(candidate)) return false;
        boolean sameCalendar = old != null && old.start.equals(term.start) && state.selected.equals(term.id);
        state = candidate;
        ClassQuiet.refresh(this);
        ScheduleWidgetProvider.refreshAll(this);
        week = sameCalendar ? TimetableWeek.clamp(term, week) : TimetableWeek.openingWeek(term, visibleDate);
        render(sameCalendar);
        return true;
    }

    private boolean commit(TimetableStore.State candidate) {
        if (!canWrite()) return false;
        try {
            disk.write(candidate);
            return true;
        } catch (Exception failure) {
            message(this, "保存失败", "请检查设备存储空间后重试。现有课表已保留。");
            return false;
        }
    }

    private void place(View view, int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(this, top);
        p.bottomMargin = dp(this, bottom);
        root.addView(view, p);
    }

    private void addAction(LinearLayout group, View action, int margin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.leftMargin = dp(this, margin);
        group.addView(action, p);
    }
}

