package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Toast;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import static cn.sanmajiao.xustschedule.TimetableUi.*;

final class TermEditor {
    private final Activity activity;
    private final Function<String, Schedule.Term> findTerm;
    private final Predicate<Schedule.Term> saveTerm;

    TermEditor(Activity activity, Function<String, Schedule.Term> findTerm, Predicate<Schedule.Term> saveTerm) {
        this.activity = activity;
        this.findTerm = findTerm;
        this.saveTerm = saveTerm;
    }

    void create() {
        show(Schedule.currentId(), null);
    }

    void confirmImport(Importer.Result parsed, String selectedId) {
        String initial = parsed.id.matches("20\\d{2}-[12]") ? parsed.id
                : selectedId.isEmpty() ? Schedule.currentId() : selectedId;
        show(initial, parsed);
    }

    private void show(String initial, Importer.Result imported) {
        boolean isImport = imported != null;
        List<Schedule.Course> courses = isImport ? imported.courses() : Collections.emptyList();
        LinearLayout body = dialogBody(activity);
        if (isImport) {
            body.addView(label(activity, "已识别 " + courses.size() + " 条课程记录"
                    + (imported.skipped > 0 ? "，另有 " + imported.skipped + " 条未能识别" : ""), 15, INK, true));
            int unknown = 0;
            for (Schedule.Course course : courses) if (course.weeks == Schedule.UNKNOWN) unknown++;
            if (unknown > 0) addLine(body, unknown + " 条记录未标注周次，将暂按每周显示。", 13, MUTED);
        }

        addLine(body, "学年起始年份（如 2026 表示 2026–2027 学年）", 13, INK);
        EditText year = edit(activity, initial.substring(0, 4), InputType.TYPE_CLASS_NUMBER, 4);
        year.setContentDescription("学年起始年份");
        body.addView(year);
        Spinner half = new Spinner(activity);
        ArrayAdapter<String> options = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item,
                new String[]{"第 1 学期", "第 2 学期"});
        options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        half.setAdapter(options);
        half.setSelection(initial.endsWith("-2") ? 1 : 0);
        half.setContentDescription("选择第几学期");
        body.addView(half, new LinearLayout.LayoutParams(-1, dp(activity, 48)));

        String[] overrideId = {""};
        LocalDate[] overrideDate = {null};
        Button date = button(activity, "", ACCENT, BLUE_PALE, () -> {});
        Function<String, LocalDate> chosen = id -> id.equals(overrideId[0]) && overrideDate[0] != null
                ? overrideDate[0] : suggestedDate(id, initial, imported);
        Runnable refreshDate = () -> {
            String id = inputId(year, half);
            date.setText(id.isEmpty() ? "选择第 1 周日期" : "第 1 周周一：" + chosen.apply(id));
        };
        date.setOnClickListener(v -> {
            String id = validatedId(year, half);
            if (id.isEmpty()) return;
            pickMonday(chosen.apply(id), start -> {
                overrideId[0] = id;
                overrideDate[0] = start;
                refreshDate.run();
            });
        });
        body.addView(date, new LinearLayout.LayoutParams(-1, -2));
        Button suggested = button(activity, "使用所选学期的建议日期", ACCENT, WHITE, () -> {
            if (validatedId(year, half).isEmpty()) return;
            overrideId[0] = "";
            overrideDate[0] = null;
            refreshDate.run();
        });
        body.addView(suggested, new LinearLayout.LayoutParams(-1, -2));
        addLine(body, "第一学期默认取 9 月 1 日所在周的周一，可按校历修改。", 13, MUTED);
        year.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { refreshDate.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        half.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { refreshDate.run(); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        refreshDate.run();

        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(isImport ? "确认导入" : "新建学期")
                .setView(scroll(body)).setNegativeButton("取消", null).setPositiveButton("保存", null).create();
        dialog.setOnShowListener(ignored -> {
            fitKeyboard(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String id = validatedId(year, half);
                if (id.isEmpty()) return;
                LocalDate start = chosen.apply(id);
                if (!validYear(id, start)) return;
                Schedule.Term existing = findTerm.apply(id);
                if (!isImport && existing != null) {
                    message(activity, "该学期已存在", "请从学期列表切换到这个学期。");
                    return;
                }
                Runnable save = () -> {
                    String[] times = isImport ? PeriodTimes.forImport(existing, imported.times) : PeriodTimes.defaults();
                    if (saveTerm.test(new Schedule.Term(id, start, courses, times))) {
                        dialog.dismiss();
                        Toast.makeText(activity, "已保存在本机", Toast.LENGTH_SHORT).show();
                    }
                };
                if (isImport && existing != null && !existing.courses.isEmpty()) {
                    new AlertDialog.Builder(activity).setTitle("替换本学期课表？")
                            .setMessage(Schedule.label(id) + " 的课程和手动修改将被本次导入替换，其他学期保留。")
                            .setPositiveButton("替换", (d, w) -> save.run()).setNegativeButton("取消", null).show();
                } else save.run();
            });
        });
        dialog.show();
    }

    void editStart(Schedule.Term term) {
        pickMonday(term.start, start -> {
            if (validYear(term.id, start)) saveTerm.test(new Schedule.Term(term.id, start, term.courses, term.times));
        });
    }

    private LocalDate suggestedDate(String id, String initial, Importer.Result imported) {
        Schedule.Term existing = findTerm.apply(id);
        if (existing != null) return existing.start;
        if (imported != null && imported.start != null && id.equals(initial)) return Schedule.monday(imported.start);
        return SchoolProfile.DEFAULT.suggestedStart(id);
    }

    private static String inputId(EditText year, Spinner half) {
        String value = year.getText().toString().trim();
        return value.matches("20\\d{2}") ? value + "-" + (half.getSelectedItemPosition() + 1) : "";
    }

    private static String validatedId(EditText year, Spinner half) {
        String id = inputId(year, half);
        if (id.isEmpty()) year.setError("请输入 2000 到 2099 年");
        return id;
    }

    private boolean validYear(String id, LocalDate start) {
        int year = Integer.parseInt(id.substring(0, 4));
        if (start.getYear() >= year && start.getYear() <= year + 1) return true;
        message(activity, "请核对第 1 周日期", "日期和所选学年不一致。");
        return false;
    }

    private void pickMonday(LocalDate initial, Consumer<LocalDate> chosen) {
        DatePickerDialog dialog = new DatePickerDialog(activity, (view, year, month, day) -> {
            LocalDate date = LocalDate.of(year, month + 1, day);
            LocalDate monday = Schedule.monday(date);
            if (date.equals(monday)) chosen.accept(date);
            else new AlertDialog.Builder(activity).setTitle("使用所在周的周一？")
                    .setMessage(date + " 所在周从 " + monday + " 开始。")
                    .setPositiveButton("使用周一", (d, w) -> chosen.accept(monday)).setNegativeButton("取消", null).show();
        }, initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
        dialog.setTitle("选择第 1 周日期");
        dialog.show();
    }
}

