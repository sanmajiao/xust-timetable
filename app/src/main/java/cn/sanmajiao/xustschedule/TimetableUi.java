package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class TimetableUi {
    static final int INK = 0xff182740;
    static final int MUTED = 0xff52617b;
    static final int ACCENT = 0xff274dc6;
    static final int PAGE = 0xfff5f7fc;
    static final int BLUE_PALE = 0xffe9efff;
    static final int WHITE = Color.WHITE;

    private TimetableUi() {}

    static int dp(Context context, int size) {
        return Math.round(size * context.getResources().getDisplayMetrics().density);
    }

    static LinearLayout row(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setBaselineAligned(false);
        return row;
    }

    static LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    static TextView label(Context context, String value, int size, int color, boolean bold) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setIncludeFontPadding(false);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    static GradientDrawable rounded(Context context, int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, radius));
        return background;
    }

    static Button button(Context context, String value, int color, int fill, Runnable action) {
        Button button = new Button(context);
        button.setText(value);
        button.setTextColor(color);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(context, 42));
        button.setMinimumHeight(dp(context, 42));
        button.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4));
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2b274dc6),
                rounded(context, fill, 8), null));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    static void addLine(LinearLayout parent, String text, int size, int color) {
        Context context = parent.getContext();
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(context, 7);
        parent.addView(label(context, text, size, color, false), p);
    }

    static ScrollView scroll(LinearLayout body) {
        ScrollView scroll = new ScrollView(body.getContext());
        scroll.setClipToPadding(false);
        scroll.addView(body);
        return scroll;
    }

    static LinearLayout dialogBody(Context context) {
        LinearLayout body = column(context);
        body.setPadding(dp(context, 23), dp(context, 9), dp(context, 23), dp(context, 12));
        body.setFocusableInTouchMode(true);
        return body;
    }

    static EditText edit(Context context, String text, int inputType, int limit) {
        EditText edit = new EditText(context);
        edit.setSingleLine(true);
        edit.setTextSize(16);
        edit.setInputType(inputType);
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        edit.setText(text);
        return edit;
    }

    static void fitKeyboard(AlertDialog dialog) {
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    static void message(Activity activity, String title, String body) {
        new AlertDialog.Builder(activity).setTitle(title).setMessage(body).setPositiveButton("关闭", null).show();
    }
}

