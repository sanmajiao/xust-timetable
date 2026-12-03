package cn.sanmajiao.xustschedule;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.util.function.Consumer;

final class CalendarRefresh {
    private final Context context;
    private final ZoneId zone;
    private final Consumer<LocalDate> changed;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::refresh;
    private final BroadcastReceiver dateEvents = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refresh(); }
    };
    private boolean listening;

    CalendarRefresh(Context context, ZoneId zone, Consumer<LocalDate> changed) {
        this.context = context;
        this.zone = zone;
        this.changed = changed;
    }

    void start() {
        if (listening) return;
        listening = true;
        IntentFilter filter = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(dateEvents, filter, Context.RECEIVER_NOT_EXPORTED);
        else context.registerReceiver(dateEvents, filter);
        scheduleNext();
    }

    void stop() {
        if (!listening) return;
        listening = false;
        handler.removeCallbacks(tick);
        context.unregisterReceiver(dateEvents);
    }

    private void refresh() {
        if (!listening) return;
        changed.accept(LocalDate.now(zone));
        scheduleNext();
    }

    private void scheduleNext() {
        ZonedDateTime now = ZonedDateTime.now(zone);
        ZonedDateTime tomorrow = now.toLocalDate().plusDays(1).atStartOfDay(zone);
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, Math.max(1000, Duration.between(now, tomorrow).toMillis() + 150));
    }
}

