package cn.sanmajiao.xustschedule;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

final class TimetableView extends HorizontalScrollView {
    interface Listener { void open(Schedule.Course course); }
    interface DayListener { void open(int day); }
    interface OverlapListener { void open(List<Schedule.Course> courses); }

    static final int INK = 0xff182740, MUTED = 0xff52617b, ACCENT = 0xff274dc6, GRID = 0xffe0e6f1;
    private static final int TODAY_GRID = 0xff9ab3ea;
    private static final int[] PALETTE = {0xff174fbe, 0xffa51661, 0xff00755e, 0xff974600,
        0xff6924bf, 0xff00679b, 0xffb2232d, 0xff536707, 0xffa73721, 0xff154d83,
        0xff6436a2, 0xff941c48, 0xff127749, 0xff9c5520, 0xff195f77, 0xff7b3d33};
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M/d", Locale.ROOT);

    private final ScrollView vertical;
    private final LinearLayout axis;
    private final View[] slots;
    private final int[] axisMinimum;
    private final boolean[] shown;
    private final int[] separators;
    private final int visiblePeriods;
    private final DayColumn[] days = new DayColumn[7];
    private final int headerHeight, cardGap, gridLine;
    private final IntConsumer turnWeek;
    private final int touchSlop, swipeDistance;
    private float downX, downY;
    private boolean trackingSwipe, paging, multiplePointers, canPanLeft, canPanRight;
    private int bodyViewport = -1;
    private boolean restorePending;
    private int restoreX, restoreY;

    private static final class DayColumn {
        final FrameLayout view;
        final View[] cells;
        final View[] dividers;
        final List<Block> blocks;
        final List<ExamGrid.Entry> exams;
        final List<ExamCard> examCards = new ArrayList<>();
        final int width;

        DayColumn(Context context, boolean[] shown, int[] separators, boolean today, int width,
                List<Block> blocks, List<ExamGrid.Entry> exams) {
            this.width = width;
            this.blocks = blocks;
            this.exams = exams;
            view = new FrameLayout(context);
            view.setBackgroundColor(today ? TODAY_GRID : GRID);
            cells = new View[shown.length];
            dividers = new View[shown.length];
            for (int row = 0; row < shown.length; row++) {
                if (!shown[row]) continue;
                if (separators[row] > 0) {
                    dividers[row] = divider(context, row == 4);
                    view.addView(dividers[row], new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, separators[row]));
                }
                View cell = new View(context);
                cell.setBackgroundColor(today
                        ? (row < 4 ? 0xffedf3ff : row < 8 ? 0xffeaf0ff : 0xffe5edff)
                        : (row < 4 ? Color.WHITE : row < 8 ? 0xfffafcff : 0xfff4f7fd));
                cells[row] = cell;
                view.addView(cell, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0));
            }
        }
    }

    private static final class Block extends ExamGrid.Span {
        final List<Schedule.Course> courses = new ArrayList<>();
        CourseCard card;

        Block(Schedule.Course course) {
            super(course.first, course.last);
            add(course);
        }

        void add(Schedule.Course course) {
            courses.add(course);
            last = Math.max(last, course.last);
        }
    }

    TimetableView(Context context, Schedule.Term term, int week, int availableWidth, boolean showInactive,
            List<ExamSchedule.Exam> exams, Consumer<ExamSchedule.Exam> openExam,
            Listener listener, DayListener dayListener, OverlapListener overlaps, IntConsumer turnWeek) {
        super(context);
        this.turnWeek = turnWeek;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        swipeDistance = Math.max(dp(context, 48), 3 * touchSlop);
        setFillViewport(true);
        float font = Math.max(1f, context.getResources().getConfiguration().fontScale);
        int timeWidth = dp(context, Math.round(36 * font));
        int baseDayWidth = dp(context, Math.round(42 * font));
        List<List<Block>> courses = courseBlocks(term, week, showInactive);
        List<List<ExamGrid.Entry>> examDays = ExamGrid.week(exams, term, week);
        int[] dayWidths = new int[days.length];
        int minimumWidth = timeWidth;
        for (int i = 0; i < days.length; i++) {
            int lanes = 1;
            if (!examDays.get(i).isEmpty()) {
                List<ExamGrid.Span> spans = new ArrayList<>(courses.get(i));
                spans.addAll(examDays.get(i));
                lanes = ExamGrid.place(spans);
            }
            dayWidths[i] = lanes * baseDayWidth;
            minimumWidth += dayWidths[i];
        }
        // Give crowded days only the room their lanes need before sharing the remaining width.
        int width = Math.max(minimumWidth, availableWidth);
        int extra = width - minimumWidth;
        for (int i = 0; i < days.length; i++) {
            dayWidths[i] += extra * (i + 1) / days.length - extra * i / days.length;
        }
        setHorizontalScrollBarEnabled(width > availableWidth);
        LocalDate firstDay = term.start.plusWeeks(week - 1L);
        headerHeight = dp(context, Math.round(38 * font));
        cardGap = dp(context, 2);
        gridLine = dp(context, 1);
        int periods = term.periods();
        slots = new View[periods];
        axisMinimum = new int[periods];
        shown = shownPeriods(term, week, showInactive);
        for (List<ExamGrid.Entry> entries : examDays) {
            for (ExamGrid.Entry entry : entries) {
                for (int row = entry.first - 1; row < entry.last; row++) shown[row] = true;
            }
        }
        separators = new int[periods];
        if (periods > 4) separators[4] = dp(context, 5);
        if (periods > 8 && shown[8]) separators[8] = dp(context, 3);
        int count = 0;
        for (boolean visible : shown) if (visible) count++;
        visiblePeriods = count;

        LinearLayout sheet = column(context);
        addView(sheet, new FrameLayout.LayoutParams(width, LayoutParams.MATCH_PARENT));
        LinearLayout header = new LinearLayout(context);
        header.setBackgroundColor(0xffe9effb);
        sheet.addView(header, new LinearLayout.LayoutParams(width, headerHeight));
        TextView indexHeader = label(context, "节次", 10, MUTED, true);
        indexHeader.setGravity(Gravity.CENTER);
        header.addView(indexHeader, new LinearLayout.LayoutParams(timeWidth, LayoutParams.MATCH_PARENT));
        vertical = new ScrollView(context);
        vertical.setVerticalScrollBarEnabled(true);
        sheet.addView(vertical, new LinearLayout.LayoutParams(width, 0, 1));
        LinearLayout body = new LinearLayout(context);
        body.setBaselineAligned(false);
        vertical.addView(body, new ScrollView.LayoutParams(width, LayoutParams.WRAP_CONTENT));

        axis = column(context);
        body.addView(axis, new LinearLayout.LayoutParams(timeWidth, 0));
        for (int i = 0; i < periods; i++) {
            if (!shown[i]) continue;
            if (separators[i] > 0) {
                axis.addView(divider(context, i == 4), new LinearLayout.LayoutParams(-1, separators[i]));
            }
            LinearLayout slot = column(context);
            slot.setGravity(Gravity.CENTER);
            slot.setPadding(0, cardGap, 0, cardGap);
            slot.setBackgroundColor(0xfff3f6fc);
            TextView index = label(context, Integer.toString(i + 1), 12, INK, true);
            index.setGravity(Gravity.CENTER);
            slot.addView(index);
            String timing = term.time(i + 1);
            if (!timing.isEmpty()) {
                TextView time = label(context, timing.replace('–', '\n').replace('—', '\n').replace('-', '\n'),
                        9, MUTED, false);
                time.setGravity(Gravity.CENTER);
                slot.addView(time);
            }
            slot.measure(MeasureSpec.makeMeasureSpec(timeWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            axisMinimum[i] = Math.max(dp(context, Math.round(28 * font)), slot.getMeasuredHeight());
            slots[i] = slot;
            axis.addView(slot, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0));
        }

        Map<String, Integer> colors = courseColors(term);
        LocalDate today = Schedule.today();
        for (int i = 0; i < days.length; i++) {
            int dayWidth = dayWidths[i];
            LocalDate date = firstDay.plusDays(i);
            boolean isToday = date.equals(today);
            int day = i + 1;
            addDayHeader(context, header, i, dayWidth, date, isToday, () -> dayListener.open(day));

            DayColumn column = new DayColumn(context, shown, separators, isToday, dayWidth,
                    courses.get(i), examDays.get(i));
            days[i] = column;
            body.addView(column.view, new LinearLayout.LayoutParams(dayWidth, 0));
            for (Block block : column.blocks) {
                Schedule.Course representative = block.courses.get(0);
                for (Schedule.Course course : block.courses) {
                    if (course.active(week)) {
                        representative = course;
                        break;
                    }
                }
                int additional = block.courses.size() - 1;
                Schedule.Course primary = representative;
                Runnable open = additional == 0 ? () -> listener.open(primary) : () -> overlaps.open(block.courses);
                block.card = new CourseCard(context, primary, week, colors.get(primary.name), additional,
                        isToday, laneWidth(dayWidth, block) - 2 * cardGap, open);
                column.view.addView(block.card, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0));
            }
            for (ExamGrid.Entry entry : column.exams) {
                ExamCard card = new ExamCard(context, entry.exam, laneWidth(dayWidth, entry) - 2 * cardGap,
                        () -> openExam.accept(entry.exam));
                column.examCards.add(card);
                column.view.addView(card, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0));
            }
        }
        applySizing(0);
    }

    private static List<List<Block>> courseBlocks(Schedule.Term term, int week, boolean showInactive) {
        List<List<Block>> days = new ArrayList<>(7);
        int cursor = 0;
        for (int day = 1; day <= 7; day++) {
            List<Block> blocks = new ArrayList<>();
            days.add(blocks);
            Block current = null;
            while (cursor < term.courses.size() && term.courses.get(cursor).day == day) {
                Schedule.Course course = term.courses.get(cursor++);
                if (!showInactive && !course.active(week)) continue;
                if (current == null || course.first > current.last) {
                    current = new Block(course);
                    blocks.add(current);
                } else {
                    current.add(course);
                }
            }
        }
        return days;
    }

    private static int laneWidth(int dayWidth, ExamGrid.Span span) {
        return dayWidth * (span.lane + 1) / span.laneCount - dayWidth * span.lane / span.laneCount;
    }

    private static boolean[] shownPeriods(Schedule.Term term, int week, boolean showInactive) {
        boolean[] shown = new boolean[term.periods()];
        for (int i = 0; i < shown.length; i++) shown[i] = i != 7 && i != 8;
        for (Schedule.Course course : term.courses) {
            if (!showInactive && !course.active(week)) continue;
            for (int i = course.first - 1; i < course.last; i++) shown[i] = true;
        }
        return shown;
    }

    private static View divider(Context context, boolean doubleLine) {
        LinearLayout stripe = column(context);
        stripe.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        stripe.setGravity(doubleLine ? Gravity.TOP : Gravity.CENTER_VERTICAL);
        stripe.setBackgroundColor(0xfff0f3f9);
        for (int i = 0; i < (doubleLine ? 2 : 1); i++) {
            View line = new View(context);
            line.setBackgroundColor(0xff8b9db8);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(context, 1));
            if (i > 0) p.topMargin = dp(context, 2);
            stripe.addView(line, p);
        }
        return stripe;
    }

    private static void addDayHeader(Context context, LinearLayout header, int day, int width,
            LocalDate date, boolean today, Runnable open) {
        LinearLayout cell = column(context);
        cell.setGravity(Gravity.CENTER);
        GradientDrawable background = rounded(context, today ? ACCENT : 0xffeaf0fd, 0);
        cell.setBackground(new RippleDrawable(ColorStateList.valueOf(today ? 0x40ffffff : 0x30274dc6),
                background, null));
        cell.setContentDescription((today ? "今天，" : "") + "周" + Schedule.DAYS[day] + "，"
                + DAY.format(date) + "，查看当天课程");
        cell.setFocusable(true);
        cell.setOnClickListener(v -> open.run());
        int textColor = today ? Color.WHITE : INK;
        TextView name = label(context, "周" + Schedule.DAYS[day] + (today ? " 今" : ""), 12, textColor, true);
        TextView dateLabel = label(context, DAY.format(date), 10, today ? 0xffe6edff : MUTED, false);
        name.setGravity(Gravity.CENTER);
        dateLabel.setGravity(Gravity.CENTER);
        cell.addView(name);
        cell.addView(dateLabel);
        header.addView(cell, new LinearLayout.LayoutParams(width, LayoutParams.MATCH_PARENT));
    }

    static Map<String, Integer> courseColors(Schedule.Term term) {
        Map<String, Integer> colors = new HashMap<>();
        Set<Integer> used = new HashSet<>();
        for (Schedule.Course course : term.courses) {
            if (colors.containsKey(course.name)) continue;
            int n = colors.size();
            int color;
            if (n < PALETTE.length) {
                color = PALETTE[n];
            } else {
                do {
                    color = Color.HSVToColor(new float[]{(n * 137.508f) % 360f,
                            0.55f + 0.08f * (n % 4), 0.43f + 0.025f * (n % 4)});
                    n++;
                } while (used.contains(color));
            }
            used.add(color);
            colors.put(course.name, color);
        }
        return colors;
    }

    private int[] minimumPositions(boolean compact, int rowFloor) {
        int[] positions = new int[slots.length + 1];
        for (int end = 1; end < positions.length; end++) {
            int row = end - 1;
            positions[end] = positions[row];
            if (!shown[row]) continue;
            positions[end] += separators[row] + Math.max(axisMinimum[row], rowFloor);
            for (DayColumn day : days) {
                for (Block block : day.blocks) {
                    if (block.last != end) continue;
                    int minimum = (compact ? block.card.compactHeight : block.card.regularHeight) + 2 * cardGap;
                    int start = block.first - 1;
                    positions[end] = Math.max(positions[end], positions[start] + separators[start] + minimum);
                }
                for (int i = 0; i < day.exams.size(); i++) {
                    ExamGrid.Entry entry = day.exams.get(i);
                    if (entry.last != end) continue;
                    int start = entry.first - 1;
                    int minimum = day.examCards.get(i).minimumHeight + 2 * cardGap;
                    positions[end] = Math.max(positions[end], positions[start] + separators[start] + minimum);
                }
            }
        }
        return positions;
    }

    private void applySizing(int viewport) {
        bodyViewport = viewport;
        int periods = slots.length;
        int[] positions = minimumPositions(false, 0);
        boolean compact = positions[periods] > viewport;
        if (compact) positions = minimumPositions(true, 0);
        if (positions[periods] < viewport) {
            // Keep rows as even as possible while leaving every class room for its content.
            int lower = 0;
            int upper = viewport / visiblePeriods;
            while (lower < upper) {
                int middle = (lower + upper + 1) / 2;
                int[] candidate = minimumPositions(compact, middle);
                if (candidate[periods] <= viewport) {
                    lower = middle;
                    positions = candidate;
                } else {
                    upper = middle - 1;
                }
            }
            int spare = viewport - positions[periods];
            int visible = 0;
            for (int i = 1; i <= periods; i++) {
                if (shown[i - 1]) visible++;
                positions[i] += (spare * visible) / visiblePeriods;
            }
        }

        int gridHeight = positions[periods];
        updateHeight(axis, gridHeight);
        for (int i = 0; i < periods; i++) {
            if (shown[i]) updateHeight(slots[i], positions[i + 1] - positions[i] - separators[i]);
        }
        for (DayColumn day : days) {
            updateHeight(day.view, gridHeight);
            for (int i = 0; i < periods; i++) {
                if (!shown[i]) continue;
                if (day.dividers[i] != null) {
                    FrameLayout.LayoutParams divider = (FrameLayout.LayoutParams) day.dividers[i].getLayoutParams();
                    divider.topMargin = positions[i];
                    day.dividers[i].setLayoutParams(divider);
                }
                FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) day.cells[i].getLayoutParams();
                p.height = Math.max(1, positions[i + 1] - positions[i] - separators[i] - gridLine);
                p.topMargin = positions[i] + separators[i];
                p.leftMargin = gridLine;
                day.cells[i].setLayoutParams(p);
            }
            for (Block block : day.blocks) {
                int start = block.first - 1;
                int y = positions[start] + separators[start];
                CourseCard card = block.card;
                card.title.setMaxLines(compact ? 1 : 2);
                placeCard(day, block, card, y, positions[block.last]);
            }
            for (int i = 0; i < day.exams.size(); i++) {
                ExamGrid.Entry entry = day.exams.get(i);
                ExamCard card = day.examCards.get(i);
                int start = entry.first - 1, end = entry.last - 1;
                int firstTop = positions[start] + separators[start];
                int lastTop = positions[end] + separators[end];
                int bottomLimit = positions[end + 1];
                int minimum = card.minimumHeight + 2 * cardGap;
                // Anchor to clock times within the first and last rows, with room for all labels.
                int y = firstTop + Math.round(entry.startOffset * (positions[start + 1] - firstTop));
                y = Math.min(y, bottomLimit - minimum);
                int bottom = lastTop + Math.round(entry.endOffset * (bottomLimit - lastTop));
                placeCard(day, entry, card, y, Math.max(bottom, y + minimum));
            }
        }
    }

    private void placeCard(DayColumn day, ExamGrid.Span span, View card, int top, int bottom) {
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) card.getLayoutParams();
        int left = day.width * span.lane / span.laneCount;
        p.setMargins(left + cardGap, top + cardGap, 0, 0);
        p.width = laneWidth(day.width, span) - 2 * cardGap;
        p.height = bottom - top - 2 * cardGap;
        card.setLayoutParams(p);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            trackingSwipe = true;
            paging = false;
            multiplePointers = false;
            canPanLeft = canScrollHorizontally(-1);
            canPanRight = canScrollHorizontally(1);
        }
        float dx = event.getX() - downX;
        float dy = event.getY() - downY;
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            trackingSwipe = false;
            multiplePointers = true;
        }
        if (action == MotionEvent.ACTION_MOVE && trackingSwipe && !paging) {
            float x = Math.abs(dx), y = Math.abs(dy);
            if (y > touchSlop && y >= x) trackingSwipe = false;
            if (x > touchSlop && x > y * 1.4f) {
                trackingSwipe = false;
                if (!(dx > 0 ? canPanLeft : canPanRight)) {
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    paging = true;
                }
            }
        }
        if (paging) {
            if (action == MotionEvent.ACTION_UP && !multiplePointers && Math.abs(dx) >= swipeDistance
                    && Math.abs(dx) > Math.abs(dy) * 1.35f) {
                int direction = dx < 0 ? 1 : -1;
                post(() -> turnWeek.accept(direction));
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) paging = false;
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private static void updateHeight(View view, int height) {
        if (view.getLayoutParams().height == height) return;
        view.getLayoutParams().height = height;
        view.requestLayout();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (height == oldHeight) return;
        post(() -> {
            int viewport = Math.max(0, height - headerHeight);
            if (getHeight() != height || bodyViewport == viewport) return;
            if (!restorePending) {
                restoreX = getScrollX();
                restoreY = vertical.getScrollY();
                restorePending = true;
            }
            applySizing(viewport);
            requestLayout();
        });
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (restorePending && bodyViewport == Math.max(0, bottom - top - headerHeight)) {
            scrollTo(restoreX, 0);
            vertical.scrollTo(0, restoreY);
            restorePending = false;
        }
    }

    int horizontalOffset() { return restorePending ? restoreX : getScrollX(); }
    int verticalOffset() { return restorePending ? restoreY : vertical.getScrollY(); }

    void restoreOffset(int horizontal, int y) {
        restoreX = horizontal;
        restoreY = y;
        restorePending = true;
        requestLayout();
    }

    private static final class CourseCard extends LinearLayout {
        final TextView title;
        final int compactHeight;
        final int regularHeight;

        CourseCard(Context context, Schedule.Course course, int week, int color, int additional,
                boolean today, int width, Runnable open) {
            super(context);
            setOrientation(VERTICAL);
            boolean active = course.active(week);
            int hue = active ? color : 0xff526070;
            setGravity(Gravity.CENTER_VERTICAL);
            int padding = dp(context, 2);
            setPadding(padding, padding, padding, padding);
            int fill = active ? tint(hue) : 0xffedf0f3;
            GradientDrawable shape = rounded(context, fill, 8);
            if (active) shape.setStroke(dp(context, today ? 2 : 1), hue);
            else shape.setStroke(dp(context, 1), 0xffaab4c2, dp(context, 3), dp(context, 2));
            setBackground(new RippleDrawable(ColorStateList.valueOf(0x24000000), shape, null));
            if (additional > 0) addMarker(context, "+" + additional, active ? hue : 0xff586678,
                    active ? Color.WHITE : 0xffdce2e9);
            title = label(context, course.name, 11, hue, true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            addView(title);
            TextView room = label(context, course.location(), 10, active ? INK : 0xff596574, true);
            room.setMaxLines(2);
            if (course.location().matches("[0-9A-Za-z–－-]+")) {
                float measured = room.getPaint().measureText(course.location());
                if (measured > width - 2 * padding) {
                    room.setTextScaleX(Math.max(0.82f, (width - 2 * padding) / measured));
                }
            }
            room.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams roomParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT,
                    LayoutParams.WRAP_CONTENT);
            roomParams.topMargin = dp(context, 1);
            addView(room, roomParams);
            String status = !active ? "非本周" : course.weeks == Schedule.UNKNOWN ? "周次未知" : "";
            if (!status.isEmpty()) {
                addMarker(context, active ? "周次？" : status, hue, active ? Color.WHITE : 0xffdce2e9);
            }
            setContentDescription(course.name + "，" + course.location() + "，周" + Schedule.DAYS[course.day - 1]
                    + "，" + course.period() + (status.isEmpty() ? "，本周" : "，" + status)
                    + (additional == 0 ? "" : "，另有" + additional + "条重叠课程，点按展开"));
            setFocusable(true);
            setOnClickListener(view -> open.run());
            compactHeight = measureHeight(1, width);
            regularHeight = measureHeight(2, width);
        }

        private void addMarker(Context context, String text, int color, int fill) {
            TextView marker = label(context, text, 9, color, true);
            marker.setSingleLine(true);
            marker.setEllipsize(TextUtils.TruncateAt.END);
            marker.setPadding(dp(context, 2), dp(context, 1), dp(context, 2), dp(context, 1));
            marker.setBackground(rounded(context, fill, 3));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.bottomMargin = dp(context, 1);
            addView(marker, p);
        }

        private int measureHeight(int titleLines, int width) {
            title.setMaxLines(titleLines);
            measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            return getMeasuredHeight();
        }
    }

    private static int tint(int color) {
        return Color.rgb((Color.red(color) + 3 * 255) / 4, (Color.green(color) + 3 * 255) / 4,
                (Color.blue(color) + 3 * 255) / 4);
    }

    static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    static TextView label(Context context, String text, int sp, int color, boolean bold) {
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextSize(sp);
        label.setTextColor(color);
        label.setIncludeFontPadding(false);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    static GradientDrawable rounded(Context context, int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radius));
        return drawable;
    }

    static int dp(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}

