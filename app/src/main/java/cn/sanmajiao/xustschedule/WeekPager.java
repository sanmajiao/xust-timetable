package cn.sanmajiao.xustschedule;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import static cn.sanmajiao.xustschedule.TimetableUi.*;

final class WeekPager extends FrameLayout {
    private static final int ANIMATION_MS = 190;
    private View current;
    private View outgoing;

    WeekPager(Context context) {
        super(context);
        setBackground(rounded(context, WHITE, 12));
        setClipToOutline(true);
    }

    void show(View page, int direction) {
        finishTransition();
        View previous = current;
        current = page;
        addView(page, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        if (previous == null) return;
        if (direction == 0 || getWidth() <= 0 || !ValueAnimator.areAnimatorsEnabled()) {
            removeView(previous);
            return;
        }

        outgoing = previous;
        previous.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        float distance = direction * getWidth();
        page.setTranslationX(distance);
        DecelerateInterpolator ease = new DecelerateInterpolator(1.5f);
        previous.animate().translationX(-distance).setDuration(ANIMATION_MS).setInterpolator(ease).start();
        page.animate().translationX(0).setDuration(ANIMATION_MS).setInterpolator(ease)
            .withEndAction(() -> {
                if (current == page && outgoing == previous) {
                    removeView(previous);
                    outgoing = null;
                }
            }).start();
    }

    private void finishTransition() {
        if (current != null) {
            current.animate().cancel();
            current.setTranslationX(0);
        }
        if (outgoing != null) {
            outgoing.animate().cancel();
            removeView(outgoing);
            outgoing = null;
        }
    }

    @Override protected void onDetachedFromWindow() {
        finishTransition();
        super.onDetachedFromWindow();
    }
}

