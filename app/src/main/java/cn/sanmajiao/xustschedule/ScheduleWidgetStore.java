package cn.sanmajiao.xustschedule;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.LocalDate;

/**
 * 桌面小组件各实例翻页状态持久化存储（基于 {@link SharedPreferences}）。
 *
 * <p>调用方：{@link ScheduleWidgetProvider}。
 * 存储每个 {@code appWidgetId} 的聚焦偏移 {@code itemOffset}、单日偏移 {@code dayOffset}、
 * 页内页码 {@code pageIndex} 与最后保存日期；若跨天读取，自动把翻页偏移归零回到今天。
 */
final class ScheduleWidgetStore {
    private static final String PREFS = "schedule-widgets";

    static final class Cursor {
        final int itemOffset, dayOffset, pageIndex;

        Cursor(int itemOffset, int dayOffset, int pageIndex) {
            this.itemOffset = itemOffset;
            this.dayOffset = dayOffset;
            this.pageIndex = pageIndex;
        }
    }

    private ScheduleWidgetStore() {}

    static Cursor read(Context context, int widgetId, LocalDate today) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String savedDate = prefs.getString("date_" + widgetId, "");
        if (!today.toString().equals(savedDate)) {
            return new Cursor(0, 0, 0);
        }
        return new Cursor(
                prefs.getInt("item_" + widgetId, 0),
                prefs.getInt("day_" + widgetId, 0),
                prefs.getInt("page_" + widgetId, 0));
    }

    static void writeFocus(Context context, int widgetId, LocalDate today, int itemOffset) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("date_" + widgetId, today.toString())
                .putInt("item_" + widgetId, itemOffset)
                .apply();
    }

    static void writeDay(Context context, int widgetId, LocalDate today, int dayOffset, int pageIndex) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("date_" + widgetId, today.toString())
                .putInt("day_" + widgetId, dayOffset)
                .putInt("page_" + widgetId, pageIndex)
                .apply();
    }

    static void reset(Context context, int widgetId, LocalDate today) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("date_" + widgetId, today.toString())
                .putInt("item_" + widgetId, 0)
                .putInt("day_" + widgetId, 0)
                .putInt("page_" + widgetId, 0)
                .apply();
    }

    static void remove(Context context, int[] widgetIds) {
        if (widgetIds == null || widgetIds.length == 0) return;
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        for (int id : widgetIds) {
            editor.remove("date_" + id).remove("item_" + id).remove("day_" + id).remove("page_" + id);
        }
        editor.apply();
    }
}
