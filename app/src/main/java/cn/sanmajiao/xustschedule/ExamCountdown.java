package cn.sanmajiao.xustschedule;

import android.content.Context;
import android.text.TextUtils;
import android.widget.TextView;

import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Consumer;

import static cn.sanmajiao.xustschedule.TimetableUi.*;

final class ExamCountdown extends TextView {
    private final List<ExamSchedule.Exam> exams;
    private final Runnable tick = this::refresh;
    private ExamSchedule.Exam next;

    ExamCountdown(Context context, List<ExamSchedule.Exam> exams, Consumer<ExamSchedule.Exam> open) {
        super(context);
        this.exams = exams;
        setTextSize(12);
        setTextColor(0xff8a3b15);
        setBackground(rounded(context, 0xfffff0e4, 9));
        setPadding(dp(context, 9), dp(context, 7), dp(context, 9), dp(context, 7));
        setSingleLine(true);
        setEllipsize(TextUtils.TruncateAt.END);
        setOnClickListener(view -> { if (next != null) open.accept(next); });
        refresh();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refresh();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (exams != null) refresh();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    void refresh() {
        removeCallbacks(tick);
        LocalDateTime now = LocalDateTime.now(SchoolProfile.DEFAULT.zone());
        next = ExamSchedule.nearest(exams, now);
        setVisibility(next == null ? GONE : VISIBLE);
        if (next == null) return;
        setText("距考试 " + ExamSchedule.countdown(next, now) + " · " + next.course);
        if (isAttachedToWindow() && getWindowVisibility() == VISIBLE) {
            postDelayed(tick, 60_000 - System.currentTimeMillis() % 60_000);
        }
    }
}

