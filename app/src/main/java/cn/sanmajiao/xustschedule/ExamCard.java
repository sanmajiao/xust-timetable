package cn.sanmajiao.xustschedule;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import static cn.sanmajiao.xustschedule.TimetableView.*;

/** One tappable exam in a timetable day column. Times stay visible on narrow screens. */
final class ExamCard extends LinearLayout {
    private static final int BROWN = 0xff7b3513;
    final int minimumHeight;

    ExamCard(Context context, ExamSchedule.Exam exam, int width, Runnable open) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(context, 2);
        setPadding(pad, pad, pad, pad);
        GradientDrawable background = rounded(context, 0xffffead7, 7);
        background.setStroke(dp(context, 1), 0xffca743e);
        setBackground(new RippleDrawable(ColorStateList.valueOf(0x24a34213), background, null));
        TextView time = label(context, exam.start.toString(), 9, BROWN, true);
        if (exam.end != null) {
            String range = exam.start + "–" + exam.end;
            time.setText(time.getPaint().measureText(range) <= width - 2 * pad
                    ? range : exam.start + "\n–" + exam.end);
        }
        addView(time);
        TextView course = label(context, exam.course, 11, BROWN, true);
        course.setMaxLines(2);
        course.setEllipsize(TextUtils.TruncateAt.END);
        addView(course);
        if (!exam.room.isEmpty()) {
            TextView room = label(context, exam.room, 10, INK, true);
            room.setMaxLines(2);
            room.setEllipsize(TextUtils.TruncateAt.END);
            if (exam.room.matches("[A-Za-z0-9–－-]+")) {
                float measured = room.getPaint().measureText(exam.room);
                room.setTextScaleX(Math.max(0.82f, Math.min(1f, (width - 2 * pad) / measured)));
            }
            addView(room);
        }
        setContentDescription("考试，" + exam.course + "，" + exam.timeLabel() + "，" + exam.room);
        setFocusable(true);
        setOnClickListener(view -> open.run());
        measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        minimumHeight = getMeasuredHeight();
    }
}
