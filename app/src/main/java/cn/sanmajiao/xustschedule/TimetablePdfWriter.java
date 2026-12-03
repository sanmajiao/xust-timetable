package cn.sanmajiao.xustschedule;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 原生矢量课表 PDF 生成器（基于 {@link android.graphics.pdf.PdfDocument}，零外部库依赖）。
 *
 * <p>调用方：{@link ExportFlow}。
 * 输入：{@link Schedule.Term}、{@code onlyWeek}（{@code <= 0} 表示导出整学期课表，{@code >= 1} 表示仅导出指定周）
 * 与可选的考试列表；输出：A4 横版（842×595 pt）矢量文字 PDF 字节数组。
 *
 * <p>排版策略：
 * 1. 复用 {@link TimetableView#courseColors(Schedule.Term)} 为同一课程分配统一主题色；
 * 2. 同天同节次存在多门课程（如单双周或重叠课程）时，参照网格规则合并为重叠区块并在区块内垂直均分子块，互不遮挡；
 * 3. 单周模式在列头展示对应日期并渲染该周的 {@link ExamGrid} 考试卡片；整学期模式在每门课内标注上课周次。
 *
 * <p>停用方式：从 {@link ExportFlow} 移除 PDF 选项即可独立停用，不影响应用体积和其余功能。
 */
final class TimetablePdfWriter {
    private static final int PAGE_WIDTH = 842;
    private static final int PAGE_HEIGHT = 595;
    private static final int MARGIN = 24;
    private static final float AXIS_WIDTH = 56f;
    private static final float TITLE_HEIGHT = 36f;
    private static final float HEADER_HEIGHT = 28f;
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("M/d", Locale.ROOT);

    private TimetablePdfWriter() {}

    static byte[] render(Schedule.Term term, int onlyWeek, List<ExamSchedule.Exam> exams) throws IOException {
        boolean singleWeek = onlyWeek > 0;
        int periods = Math.max(8, term.periods());
        PdfDocument document = new PdfDocument();
        PdfDocument.Page page = document.startPage(new PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create());
        try {
            Canvas canvas = page.getCanvas();
            drawPage(canvas, term, onlyWeek, singleWeek, periods, exams);
            document.finishPage(page);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.writeTo(out);
            return out.toByteArray();
        } finally {
            document.close();
        }
    }

    private static void drawPage(Canvas canvas, Schedule.Term term, int onlyWeek, boolean singleWeek,
            int periods, List<ExamSchedule.Exam> exams) {
        canvas.drawColor(Color.WHITE);

        float tableLeft = MARGIN;
        float tableTop = MARGIN + TITLE_HEIGHT;
        float tableRight = PAGE_WIDTH - MARGIN;
        float tableBottom = PAGE_HEIGHT - MARGIN;
        float dayWidth = (tableRight - tableLeft - AXIS_WIDTH) / 7f;
        float bodyTop = tableTop + HEADER_HEIGHT;
        float rowHeight = (tableBottom - bodyTop) / periods;

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0xffd5deee);
        line.setStrokeWidth(0.8f);
        line.setStyle(Paint.Style.STROKE);

        TextPaint titlePaint = textPaint(15f, TimetableView.INK, true);
        TextPaint subPaint = textPaint(9.5f, TimetableView.MUTED, false);
        String heading = Schedule.label(term.id) + (singleWeek ? " · 第 " + onlyWeek + " 周课表" : " · 整学期总课表");
        canvas.drawText(heading, tableLeft, MARGIN + 16f, titlePaint);

        String subtitle;
        if (singleWeek) {
            LocalDate mon = term.start.plusWeeks(onlyWeek - 1L);
            subtitle = SHORT_DATE.format(mon) + " – " + SHORT_DATE.format(mon.plusDays(6)) + "  |  西科课表";
        } else {
            subtitle = "第 1 周周一：" + term.start + "  |  共 " + term.courses.size() + " 条排课  |  西科课表";
        }
        float subWidth = subPaint.measureText(subtitle);
        canvas.drawText(subtitle, tableRight - subWidth, MARGIN + 16f, subPaint);

        // 表头背景与单元格
        fill.setColor(0xffeaf0fd);
        canvas.drawRect(tableLeft, tableTop, tableRight, bodyTop, fill);
        TextPaint headerPaint = textPaint(10f, TimetableView.INK, true);
        TextPaint headerDatePaint = textPaint(8f, TimetableView.MUTED, false);
        drawCentered(canvas, "节次", tableLeft, tableTop, AXIS_WIDTH, HEADER_HEIGHT, headerPaint);

        LocalDate weekMonday = singleWeek ? term.start.plusWeeks(onlyWeek - 1L) : null;
        for (int d = 0; d < 7; d++) {
            float x = tableLeft + AXIS_WIDTH + d * dayWidth;
            String dayTitle = "星期" + Schedule.DAYS[d];
            if (weekMonday != null) {
                drawCentered(canvas, dayTitle, x, tableTop + 2f, dayWidth, 14f, headerPaint);
                drawCentered(canvas, SHORT_DATE.format(weekMonday.plusDays(d)), x, tableTop + 15f, dayWidth, 11f, headerDatePaint);
            } else {
                drawCentered(canvas, dayTitle, x, tableTop, dayWidth, HEADER_HEIGHT, headerPaint);
            }
        }

        // 节次轴与网格底纹
        TextPaint axisNumPaint = textPaint(9.5f, TimetableView.INK, true);
        TextPaint axisTimePaint = textPaint(6.8f, TimetableView.MUTED, false);
        for (int r = 0; r < periods; r++) {
            float y = bodyTop + r * rowHeight;
            fill.setColor(0xfff3f6fc);
            canvas.drawRect(tableLeft, y, tableLeft + AXIS_WIDTH, y + rowHeight, fill);
            if (r >= 4 && r < 8) {
                fill.setColor(0xfffafcff);
                canvas.drawRect(tableLeft + AXIS_WIDTH, y, tableRight, y + rowHeight, fill);
            } else if (r >= 8) {
                fill.setColor(0xfff4f7fd);
                canvas.drawRect(tableLeft + AXIS_WIDTH, y, tableRight, y + rowHeight, fill);
            }
            String timing = term.time(r + 1);
            if (timing.isEmpty()) {
                drawCentered(canvas, Integer.toString(r + 1), tableLeft, y, AXIS_WIDTH, rowHeight, axisNumPaint);
            } else {
                drawCentered(canvas, Integer.toString(r + 1), tableLeft, y + 3f, AXIS_WIDTH, rowHeight * 0.42f, axisNumPaint);
                drawCentered(canvas, timing, tableLeft, y + rowHeight * 0.44f, AXIS_WIDTH, rowHeight * 0.50f, axisTimePaint);
            }
        }

        // 网格线（午休与晚间加粗分隔）
        canvas.drawRect(tableLeft, tableTop, tableRight, tableBottom, line);
        canvas.drawLine(tableLeft, bodyTop, tableRight, bodyTop, line);
        canvas.drawLine(tableLeft + AXIS_WIDTH, tableTop, tableLeft + AXIS_WIDTH, tableBottom, line);
        for (int d = 1; d < 7; d++) {
            float x = tableLeft + AXIS_WIDTH + d * dayWidth;
            canvas.drawLine(x, tableTop, x, tableBottom, line);
        }
        Paint groupLine = new Paint(line);
        groupLine.setColor(0xff9eb0cc);
        groupLine.setStrokeWidth(1.3f);
        for (int r = 1; r < periods; r++) {
            float y = bodyTop + r * rowHeight;
            canvas.drawLine(tableLeft, y, tableRight, y, (r == 4 || r == 8) ? groupLine : line);
        }

        // 按天分组课程并绘制卡片
        Map<String, Integer> colors = TimetableView.courseColors(term);
        List<List<ExamGrid.Entry>> examDays = (singleWeek && exams != null && !exams.isEmpty())
                ? ExamGrid.week(exams, term, onlyWeek) : null;

        for (int d = 0; d < 7; d++) {
            int day = d + 1;
            List<Schedule.Course> dayCourses = new ArrayList<>();
            for (Schedule.Course c : term.courses) {
                if (c.day != day) continue;
                if (singleWeek && !c.active(onlyWeek)) continue;
                dayCourses.add(c);
            }
            List<List<Schedule.Course>> groups = mergeOverlaps(dayCourses);
            float colX = tableLeft + AXIS_WIDTH + d * dayWidth;

            for (List<Schedule.Course> group : groups) {
                int minFirst = periods;
                int maxLast = 1;
                for (Schedule.Course c : group) {
                    minFirst = Math.min(minFirst, c.first);
                    maxLast = Math.max(maxLast, Math.min(c.last, periods));
                }
                if (maxLast < minFirst) continue;
                float top = bodyTop + (minFirst - 1) * rowHeight + 2f;
                float bottom = bodyTop + maxLast * rowHeight - 2f;
                float sliceHeight = (bottom - top) / group.size();
                for (int i = 0; i < group.size(); i++) {
                    Schedule.Course c = group.get(i);
                    float itemTop = top + i * sliceHeight + (i > 0 ? 1f : 0f);
                    float itemBottom = top + (i + 1) * sliceHeight - (i + 1 < group.size() ? 1f : 0f);
                    Integer colorVal = colors.get(c.name);
                    int accent = colorVal != null ? colorVal : TimetableView.ACCENT;
                    drawCourseCard(canvas, colX + 2.5f, itemTop, colX + dayWidth - 2.5f, itemBottom,
                            c, singleWeek, accent);
                }
            }

            if (examDays != null) {
                for (ExamGrid.Entry entry : examDays.get(d)) {
                    int r1 = Math.max(1, Math.min(periods, entry.first));
                    int r2 = Math.max(r1, Math.min(periods, entry.last));
                    float top = bodyTop + (r1 - 1 + entry.startOffset * 0.4f) * rowHeight + 2f;
                    float bottom = bodyTop + (r2 - 1 + Math.max(0.6f, entry.endOffset)) * rowHeight - 2f;
                    drawExamCard(canvas, colX + 2.5f, top, colX + dayWidth - 2.5f, bottom, entry.exam);
                }
            }
        }
    }

    private static List<List<Schedule.Course>> mergeOverlaps(List<Schedule.Course> courses) {
        List<List<Schedule.Course>> groups = new ArrayList<>();
        List<Schedule.Course> current = null;
        int currentEnd = 0;
        for (Schedule.Course c : courses) {
            if (current == null || c.first > currentEnd) {
                current = new ArrayList<>();
                current.add(c);
                currentEnd = c.last;
                groups.add(current);
            } else {
                current.add(c);
                currentEnd = Math.max(currentEnd, c.last);
            }
        }
        return groups;
    }

    private static void drawCourseCard(Canvas canvas, float left, float top, float right, float bottom,
            Schedule.Course course, boolean singleWeek, int accent) {
        if (bottom - top < 8f || right - left < 12f) return;
        Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        cardPaint.setColor(blendLight(accent, 0.14f));
        RectF rect = new RectF(left, top, right, bottom);
        canvas.drawRoundRect(rect, 4f, 4f, cardPaint);

        Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        barPaint.setColor(accent);
        canvas.drawRoundRect(new RectF(left, top, left + 2.6f, bottom), 2f, 2f, barPaint);

        StringBuilder body = new StringBuilder(course.name);
        if (!course.room.isEmpty()) body.append('\n').append('@').append(course.room);
        if (!singleWeek && course.weeks != Schedule.UNKNOWN) {
            body.append('\n').append(Schedule.weekLabel(course.weeks));
        }
        if (!course.teacher.isEmpty() && (bottom - top) >= 34f) {
            body.append('\n').append(course.teacher);
        }

        float textLeft = left + 4.5f;
        float textWidth = Math.max(4f, right - textLeft - 2.5f);
        float textHeight = Math.max(4f, bottom - top - 4f);
        float size = textHeight < 24f ? 6.2f : textHeight < 42f ? 7.0f : 7.8f;

        TextPaint tp = textPaint(size, darken(accent), false);
        StaticLayout layout = StaticLayout.Builder
                .obtain(body.toString(), 0, body.length(), tp, Math.round(textWidth))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.05f)
                .build();

        canvas.save();
        canvas.clipRect(left + 3f, top + 2f, right - 2f, bottom - 2f);
        canvas.translate(textLeft, top + 2f);
        layout.draw(canvas);
        canvas.restore();
    }

    private static void drawExamCard(Canvas canvas, float left, float top, float right, float bottom,
            ExamSchedule.Exam exam) {
        if (bottom - top < 8f || right - left < 12f) return;
        int examColor = 0xffb2232d;
        Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        cardPaint.setColor(0xfffff0f1);
        canvas.drawRoundRect(new RectF(left, top, right, bottom), 4f, 4f, cardPaint);

        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setColor(examColor);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(0.9f);
        canvas.drawRoundRect(new RectF(left, top, right, bottom), 4f, 4f, border);

        StringBuilder body = new StringBuilder("[考试] ").append(exam.course)
                .append('\n').append(exam.start).append(exam.end == null ? "" : "–" + exam.end);
        if (!exam.room.isEmpty()) body.append('\n').append(exam.room);
        if (!exam.seat.isEmpty()) body.append(" 座").append(exam.seat);

        float textWidth = Math.max(4f, right - left - 6f);
        TextPaint tp = textPaint(6.8f, 0xff7e141c, true);
        StaticLayout layout = StaticLayout.Builder
                .obtain(body.toString(), 0, body.length(), tp, Math.round(textWidth))
                .setIncludePad(false)
                .build();
        canvas.save();
        canvas.clipRect(left + 2f, top + 2f, right - 2f, bottom - 2f);
        canvas.translate(left + 3f, top + 2f);
        layout.draw(canvas);
        canvas.restore();
    }

    private static void drawCentered(Canvas canvas, String text, float x, float y, float w, float h, TextPaint paint) {
        float textW = paint.measureText(text);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float baseline = y + (h - (fm.bottom - fm.top)) / 2f - fm.top;
        canvas.drawText(text, x + (w - textW) / 2f, baseline, paint);
    }

    private static TextPaint textPaint(float size, int color, boolean bold) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(size);
        paint.setColor(color);
        if (bold) paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        return paint;
    }

    private static int blendLight(int color, float ratio) {
        int r = Math.round(255 * (1f - ratio) + Color.red(color) * ratio);
        int g = Math.round(255 * (1f - ratio) + Color.green(color) * ratio);
        int b = Math.round(255 * (1f - ratio) + Color.blue(color) * ratio);
        return Color.rgb(r, g, b);
    }

    private static int darken(int color) {
        int r = Math.round(Color.red(color) * 0.72f);
        int g = Math.round(Color.green(color) * 0.72f);
        int b = Math.round(Color.blue(color) * 0.72f);
        return Color.rgb(r, g, b);
    }
}
