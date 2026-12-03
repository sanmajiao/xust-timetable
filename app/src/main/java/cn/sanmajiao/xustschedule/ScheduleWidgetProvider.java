package cn.sanmajiao.xustschedule;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 桌面小组件统一控制器（支持 1×2、2×1、2×2、4×2 四种尺寸及按钮翻页）。
 *
 * <p>调用方：系统桌面 {@link AppWidgetProvider} 生命周期、翻页点击广播、{@link WidgetSystemReceiver}
 * 以及 {@link MainActivity}（导入/编辑/切学期/保存考试后调用 {@link #refreshAll(Context)}）。
 *
 * <p>异步与刷新策略：
 * 1. 所有文件读取与 {@link RemoteViews} 构建都在单线程后台 {@link ExecutorService} 中配合 {@code goAsync()} 完成，
 *    避免在主线程解析课表 JSON；
 * 2. 存在活跃小组件时，根据 {@link ScheduleWidgetModel#nextRefreshMillis} 调度下一次自动刷新（未授予精确闹钟时自动降级，绝不崩溃）；
 * 3. 无活跃小组件时自动取消定时闹钟，零后台唤醒消耗。
 *
 * <p>停用方式：从清单中删除对应 {@code <receiver>} 即可独立下线小组件，不影响主程序功能。
 */
public abstract class ScheduleWidgetProvider extends AppWidgetProvider {
    static final int SIZE_1X2 = 1;
    static final int SIZE_2X1 = 2;
    static final int SIZE_2X2 = 3;
    static final int SIZE_4X2 = 4;

    static final String ACTION_PREV = "cn.sanmajiao.xustschedule.WIDGET_PREV";
    static final String ACTION_NEXT = "cn.sanmajiao.xustschedule.WIDGET_NEXT";
    static final String ACTION_HOME = "cn.sanmajiao.xustschedule.WIDGET_HOME";
    static final String ACTION_REFRESH = "cn.sanmajiao.xustschedule.WIDGET_REFRESH";
    private static final String EXTRA_WIDGET_ID = "widget_id";

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private static final int[] SLOT_BOX_2X2 = {R.id.item_0, R.id.item_1, R.id.item_2};
    private static final int[] SLOT_TIME_2X2 = {R.id.item_0_time, R.id.item_1_time, R.id.item_2_time};
    private static final int[] SLOT_TITLE_2X2 = {R.id.item_0_title, R.id.item_1_title, R.id.item_2_title};
    private static final int[] SLOT_ROOM_2X2 = {R.id.item_0_room, R.id.item_1_room, R.id.item_2_room};

    private static final int[] SLOT_BOX_4X2 = {R.id.item_0, R.id.item_1, R.id.item_2, R.id.item_3};
    private static final int[] SLOT_TIME_4X2 = {R.id.item_0_time, R.id.item_1_time, R.id.item_2_time, R.id.item_3_time};
    private static final int[] SLOT_TITLE_4X2 = {R.id.item_0_title, R.id.item_1_title, R.id.item_2_title, R.id.item_3_title};
    private static final int[] SLOT_ROOM_4X2 = {R.id.item_0_room, R.id.item_1_room, R.id.item_2_room, R.id.item_3_room};

    protected abstract int sizeMode();

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        PendingResult async = goAsync();
        Context app = context.getApplicationContext();
        int mode = sizeMode();
        Class<? extends ScheduleWidgetProvider> cls = getClass();
        WORKER.execute(() -> {
            try {
                renderWidgets(app, manager, cls, mode, widgetIds);
                scheduleNext(app);
            } finally {
                async.finish();
            }
        });
    }

    @Override public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_PREV.equals(action) || ACTION_NEXT.equals(action) || ACTION_HOME.equals(action)) {
            int widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return;
            PendingResult async = goAsync();
            Context app = context.getApplicationContext();
            int mode = sizeMode();
            Class<? extends ScheduleWidgetProvider> cls = getClass();
            WORKER.execute(() -> {
                try {
                    handleAction(app, cls, mode, widgetId, action);
                } finally {
                    async.finish();
                }
            });
            return;
        }
        super.onReceive(context, intent);
    }

    @Override public void onDeleted(Context context, int[] widgetIds) {
        Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            ScheduleWidgetStore.remove(app, widgetIds);
            scheduleNext(app);
        });
    }

    @Override public void onDisabled(Context context) {
        Context app = context.getApplicationContext();
        WORKER.execute(() -> scheduleNext(app));
    }

    /** 刷新当前已添加到桌面的全部尺寸小组件，并更新下次自动刷新闹钟。 */
    static void refreshAll(Context context) {
        Context app = context.getApplicationContext();
        WORKER.execute(() -> refreshAllSync(app));
    }

    static void refreshAllSync(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return;
        renderProvider(context, manager, Widget1x2.class, SIZE_1X2);
        renderProvider(context, manager, Widget2x1.class, SIZE_2X1);
        renderProvider(context, manager, Widget2x2.class, SIZE_2X2);
        renderProvider(context, manager, Widget4x2.class, SIZE_4X2);
        scheduleNext(context);
    }

    private static void renderProvider(Context context, AppWidgetManager manager,
            Class<? extends ScheduleWidgetProvider> cls, int mode) {
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, cls));
        if (ids != null && ids.length > 0) renderWidgets(context, manager, cls, mode, ids);
    }

    private static void handleAction(Context context, Class<? extends ScheduleWidgetProvider> cls,
            int mode, int widgetId, String action) {
        Snapshot snap = loadSnapshot(context);
        ZonedDateTime now = ZonedDateTime.now(SchoolProfile.DEFAULT.zone());
        LocalDate today = now.toLocalDate();
        ScheduleWidgetStore.Cursor cursor = ScheduleWidgetStore.read(context, widgetId, today);

        if (ACTION_HOME.equals(action)) {
            ScheduleWidgetStore.reset(context, widgetId, today);
        } else if (mode == SIZE_1X2 || mode == SIZE_2X1) {
            int delta = ACTION_NEXT.equals(action) ? 1 : -1;
            ScheduleWidgetModel.FocusPage page = ScheduleWidgetModel.focus(
                    snap.state.terms.values(), snap.state.selected, snap.exams, now.toLocalDateTime(),
                    cursor.itemOffset + delta);
            ScheduleWidgetStore.writeFocus(context, widgetId, today, page.clampedOffset);
        } else {
            int pageSize = mode == SIZE_4X2 ? 4 : 3;
            int[] next = ACTION_NEXT.equals(action)
                    ? ScheduleWidgetModel.stepNext(snap.state.terms.values(), snap.state.selected,
                            snap.exams, now.toLocalDateTime(), cursor.dayOffset, cursor.pageIndex, pageSize)
                    : ScheduleWidgetModel.stepPrev(snap.state.terms.values(), snap.state.selected,
                            snap.exams, now.toLocalDateTime(), cursor.dayOffset, cursor.pageIndex, pageSize);
            ScheduleWidgetStore.writeDay(context, widgetId, today, next[0], next[1]);
        }

        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager != null) {
            renderOne(context, manager, cls, mode, widgetId, snap, now);
        }
    }

    private static void renderWidgets(Context context, AppWidgetManager manager,
            Class<? extends ScheduleWidgetProvider> cls, int mode, int[] widgetIds) {
        if (widgetIds == null || widgetIds.length == 0) return;
        Snapshot snap = loadSnapshot(context);
        ZonedDateTime now = ZonedDateTime.now(SchoolProfile.DEFAULT.zone());
        for (int widgetId : widgetIds) {
            renderOne(context, manager, cls, mode, widgetId, snap, now);
        }
    }

    private static void renderOne(Context context, AppWidgetManager manager,
            Class<? extends ScheduleWidgetProvider> cls, int mode, int widgetId,
            Snapshot snap, ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        ScheduleWidgetStore.Cursor cursor = ScheduleWidgetStore.read(context, widgetId, today);
        RemoteViews views;
        if (mode == SIZE_1X2 || mode == SIZE_2X1) {
            views = buildFocusViews(context, cls, mode, widgetId, snap, now, cursor.itemOffset);
        } else {
            views = buildDayViews(context, cls, mode, widgetId, snap, now, cursor.dayOffset, cursor.pageIndex);
        }
        manager.updateAppWidget(widgetId, views);
    }

    private static RemoteViews buildFocusViews(Context context, Class<? extends ScheduleWidgetProvider> cls,
            int mode, int widgetId, Snapshot snap, ZonedDateTime now, int itemOffset) {
        int layout = mode == SIZE_1X2 ? R.layout.widget_1x2 : R.layout.widget_2x1;
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        ScheduleWidgetModel.FocusPage page = ScheduleWidgetModel.focus(
                snap.state.terms.values(), snap.state.selected, snap.exams, now.toLocalDateTime(), itemOffset);

        views.setTextViewText(R.id.widget_status, page.statusTag);
        views.setTextColor(R.id.widget_status, page.ongoing ? 0xff274dc6 : 0xff52617b);

        if (page.entry == null) {
            String emptyTitle = snap.state.terms.isEmpty() ? "未导入课表" : "近期无课程";
            String emptySub = snap.state.terms.isEmpty() ? "点击打开应用导入" : "好好休息或点此查看";
            views.setTextViewText(R.id.widget_title, emptyTitle);
            views.setTextViewText(R.id.widget_room, emptySub);
            views.setTextViewText(R.id.widget_time, page.pageHint.isEmpty() ? "西科课表" : page.pageHint);
        } else {
            ScheduleWidgetModel.Entry e = page.entry;
            views.setTextViewText(R.id.widget_title, e.title);
            views.setTextViewText(R.id.widget_room, e.location);
            String timeText = e.timeRange.isEmpty() ? e.periodLabel : e.timeRange + " · " + e.periodLabel;
            if (mode == SIZE_2X1 && !page.isHome) {
                timeText = page.pageHint + " " + timeText;
            }
            views.setTextViewText(R.id.widget_time, timeText);
        }

        if (mode == SIZE_1X2) {
            views.setTextViewText(R.id.widget_date, page.isHome ? "今" : page.pageHint);
            views.setOnClickPendingIntent(R.id.widget_date, actionIntent(context, cls, widgetId, ACTION_HOME, 3));
        } else {
            views.setOnClickPendingIntent(R.id.widget_status, actionIntent(context, cls, widgetId, ACTION_HOME, 3));
        }

        views.setOnClickPendingIntent(R.id.widget_content, launchAppIntent(context, widgetId));
        views.setOnClickPendingIntent(R.id.widget_prev, actionIntent(context, cls, widgetId, ACTION_PREV, 1));
        views.setOnClickPendingIntent(R.id.widget_next, actionIntent(context, cls, widgetId, ACTION_NEXT, 2));
        views.setTextColor(R.id.widget_prev, page.canPrev ? 0xff274dc6 : 0xffa6b3cc);
        views.setTextColor(R.id.widget_next, page.canNext ? 0xff274dc6 : 0xffa6b3cc);
        return views;
    }

    private static RemoteViews buildDayViews(Context context, Class<? extends ScheduleWidgetProvider> cls,
            int mode, int widgetId, Snapshot snap, ZonedDateTime now, int dayOffset, int pageIndex) {
        boolean wide = mode == SIZE_4X2;
        int layout = wide ? R.layout.widget_4x2 : R.layout.widget_2x2;
        int pageSize = wide ? 4 : 3;
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);

        ScheduleWidgetModel.DayPage page = ScheduleWidgetModel.dayPage(
                snap.state.terms.values(), snap.state.selected, snap.exams,
                now.toLocalDateTime(), dayOffset, pageIndex, pageSize);

        views.setTextViewText(R.id.widget_day, page.dayLabel);
        views.setTextViewText(R.id.widget_week, page.weekLabel);
        views.setTextViewText(R.id.widget_page, page.pageLabel);
        views.setOnClickPendingIntent(R.id.widget_header_info, actionIntent(context, cls, widgetId, ACTION_HOME, 3));
        views.setOnClickPendingIntent(R.id.widget_prev, actionIntent(context, cls, widgetId, ACTION_PREV, 1));
        views.setOnClickPendingIntent(R.id.widget_next, actionIntent(context, cls, widgetId, ACTION_NEXT, 2));
        views.setTextColor(R.id.widget_prev, page.canPrev ? 0xff274dc6 : 0xffa6b3cc);
        views.setTextColor(R.id.widget_next, page.canNext ? 0xff274dc6 : 0xffa6b3cc);

        int[] boxIds = wide ? SLOT_BOX_4X2 : SLOT_BOX_2X2;
        int[] timeIds = wide ? SLOT_TIME_4X2 : SLOT_TIME_2X2;
        int[] titleIds = wide ? SLOT_TITLE_4X2 : SLOT_TITLE_2X2;
        int[] roomIds = wide ? SLOT_ROOM_4X2 : SLOT_ROOM_2X2;

        if (page.items.isEmpty()) {
            views.setViewVisibility(R.id.widget_empty, View.VISIBLE);
            views.setTextViewText(R.id.widget_empty, page.hasTerm ? "这一天没有课程" : "尚未导入课表，点此打开");
            views.setOnClickPendingIntent(R.id.widget_empty, launchAppIntent(context, widgetId));
        } else {
            views.setViewVisibility(R.id.widget_empty, View.GONE);
        }

        PendingIntent openApp = launchAppIntent(context, widgetId);
        for (int i = 0; i < boxIds.length; i++) {
            if (i < page.items.size()) {
                ScheduleWidgetModel.Entry item = page.items.get(i);
                boolean active = i == page.highlightIndex;
                views.setViewVisibility(boxIds[i], View.VISIBLE);
                views.setInt(boxIds[i], "setBackgroundResource",
                        active ? R.drawable.widget_card_active_bg : R.drawable.widget_card_bg);
                String timeText = item.timeRange.isEmpty() ? item.periodLabel
                        : (wide ? item.timeRange + " · " + item.periodLabel : item.timeRange);
                views.setTextViewText(timeIds[i], timeText);
                views.setTextColor(timeIds[i], active ? 0xff274dc6 : 0xff52617b);
                views.setTextViewText(titleIds[i], item.title);
                views.setTextViewText(roomIds[i], item.location);
                views.setOnClickPendingIntent(boxIds[i], openApp);
            } else {
                views.setViewVisibility(boxIds[i], View.GONE);
            }
        }
        return views;
    }

    private static void scheduleNext(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (manager == null || alarms == null) return;

        PendingIntent wake = PendingIntent.getBroadcast(context, 700,
                new Intent(context, WidgetSystemReceiver.class).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        if (!hasAnyWidget(context, manager)) {
            alarms.cancel(wake);
            return;
        }
        Snapshot snap = loadSnapshot(context);
        ZonedDateTime now = ZonedDateTime.now(SchoolProfile.DEFAULT.zone());
        long triggerAt = ScheduleWidgetModel.nextRefreshMillis(
                snap.state.terms.values(), snap.state.selected, snap.exams, now);
        try {
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC, triggerAt, wake);
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC, triggerAt, wake);
            }
        } catch (SecurityException ignored) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC, triggerAt, wake);
        }
    }

    private static boolean hasAnyWidget(Context context, AppWidgetManager manager) {
        Class<?>[] providers = {Widget1x2.class, Widget2x1.class, Widget2x2.class, Widget4x2.class};
        for (Class<?> cls : providers) {
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, cls));
            if (ids != null && ids.length > 0) return true;
        }
        return false;
    }

    private static PendingIntent actionIntent(Context context, Class<? extends ScheduleWidgetProvider> cls,
            int widgetId, String action, int kind) {
        Intent intent = new Intent(context, cls).setAction(action).putExtra(EXTRA_WIDGET_ID, widgetId);
        return PendingIntent.getBroadcast(context, widgetId * 8 + kind, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent launchAppIntent(Context context, int widgetId) {
        Intent intent = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, widgetId * 8 + 4, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static Snapshot loadSnapshot(Context context) {
        TimetableStore.State state;
        try {
            state = new TimetableStore(context.getNoBackupFilesDir()).read();
        } catch (Exception failure) {
            Log.w("ScheduleWidget", "Failed to read timetable store", failure);
            state = new TimetableStore.State();
        }
        List<ExamSchedule.Exam> exams = Collections.emptyList();
        try {
            String raw = context.getSharedPreferences("exam-schedule", Context.MODE_PRIVATE)
                    .getString("exams", "[]");
            exams = ExamSchedule.read(new JSONArray(raw));
        } catch (Exception ignored) {
        }
        return new Snapshot(state, exams);
    }

    private static final class Snapshot {
        final TimetableStore.State state;
        final List<ExamSchedule.Exam> exams;

        Snapshot(TimetableStore.State state, List<ExamSchedule.Exam> exams) {
            this.state = state;
            this.exams = exams;
        }
    }
}
