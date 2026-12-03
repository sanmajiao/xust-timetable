package cn.sanmajiao.xustschedule;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import java.io.IOException;
import java.time.ZonedDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs the opt-in automation from app lifecycle, timetable writes and OS events.
 * Persists the current lesson window before handing its transitions to AlarmManager.
 * Rule changes are serialized so repeated wakes cannot silently take over an existing DND mode.
 */
public final class ClassQuiet extends BroadcastReceiver {
    private static final String PREFS = "class-quiet", ENABLED = "enabled";
    private static final String START = "start", END = "end", OWNS_RULE = "owns-rule";
    private static final String RELEASE_CHECK = "cn.sanmajiao.xustschedule.QUIET_RELEASE_CHECK";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    static boolean enabled(Context context) { return prefs(context).getBoolean(ENABLED, false); }

    static boolean hasDndAccess(Context context) {
        return context.getSystemService(NotificationManager.class).isNotificationPolicyAccessGranted();
    }

    static boolean hasExactAlarms(Context context) {
        return Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    static void setEnabled(Context context, boolean enabled) {
        Context app = context.getApplicationContext();
        prefs(app).edit().putBoolean(ENABLED, enabled).apply();
        WORKER.execute(() -> reconcile(app, false));
    }

    static boolean ruleActive(Context context) {
        SharedPreferences state = prefs(context);
        long now = System.currentTimeMillis();
        return state.getBoolean(ENABLED, false) && state.getBoolean(OWNS_RULE, false)
                && now >= state.getLong(START, 0) && now < state.getLong(END, 0);
    }

    static void refresh(Context context) {
        Context app = context.getApplicationContext();
        if (hasWork(app)) WORKER.execute(() -> reconcile(app, false));
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!hasWork(context)) return;
        PendingResult result = goAsync();
        Context app = context.getApplicationContext();
        boolean releaseOnly = RELEASE_CHECK.equals(intent.getAction());
        WORKER.execute(() -> {
            try {
                reconcile(app, releaseOnly);
            } finally {
                result.finish();
            }
        });
    }

    private static void reconcile(Context context, boolean releaseOnly) {
        SharedPreferences state = prefs(context);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        PendingIntent transition = alarm(context, 0, null);
        PendingIntent releaseCheck = alarm(context, 1, RELEASE_CHECK);
        try {
            ZonedDateTime now = ZonedDateTime.now(SchoolProfile.DEFAULT.zone());
            long clock = now.toInstant().toEpochMilli();
            boolean ownsRule = state.getBoolean(OWNS_RULE, false);
            boolean permitted = hasDndAccess(context) && hasExactAlarms(context);
            if (releaseOnly) {
                // If Android revoked exact alarms, this independent inexact wake can still release our rule.
                if (ownsRule && (!permitted || clock >= state.getLong(END, 0))) {
                    clear(context, notifications, state);
                }
                return;
            }

            ClassQuietSchedule.Window window = null;
            if (enabled(context) && permitted) {
                TimetableStore.State timetable = new TimetableStore(context.getNoBackupFilesDir()).read();
                window = ClassQuietSchedule.next(timetable.terms.values(), now);
            }
            if (window == null || clock < window.start) {
                clear(context, notifications, state);
                alarms.cancel(releaseCheck);
                if (window == null) alarms.cancel(transition);
                else alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, window.start, transition);
                return;
            }

            // Register release before taking ownership. Avoid starting an indefinite quiet mode.
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, window.end, transition);
            if (Build.VERSION.SDK_INT >= 31) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, window.end + 60_000, releaseCheck);
            }
            if (clock >= state.getLong(START, 0) && clock < state.getLong(END, 0)) {
                // A pre-existing DND mode or manual override is respected for this whole window.
                record(state, window, ownsRule);
                return;
            }
            if (clear(context, notifications, state)) {
                // A delayed wake can cross the next class start. Read global DND after the OS
                // has had time to apply removal of our previous rule.
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                        Math.min(window.end, clock + 1500), transition);
                return;
            }
            boolean activate = notifications.getCurrentInterruptionFilter()
                    == NotificationManager.INTERRUPTION_FILTER_ALL;
            if (record(state, window, activate) && activate) ClassQuietRule.add(context, notifications);
        } catch (IOException | org.json.JSONException | RuntimeException failure) {
            Log.w("ClassQuiet", "Could not apply class quiet schedule", failure);
            // A broken schedule or revoked permission must never leave a rule we can still remove active.
            try {
                clear(context, notifications, state);
            } catch (RuntimeException denied) {
                Log.w("ClassQuiet", "Could not release class quiet rule", denied);
            }
        }
    }

    private static boolean record(SharedPreferences prefs, ClassQuietSchedule.Window window, boolean ownsRule) {
        return prefs.edit().putLong(START, window.start).putLong(END, window.end)
                .putBoolean(OWNS_RULE, ownsRule).commit();
    }

    private static boolean clear(Context context, NotificationManager notifications, SharedPreferences state) {
        boolean owned = state.getBoolean(OWNS_RULE, false);
        boolean canClear = !owned || hasDndAccess(context);
        boolean removed = owned && canClear && ClassQuietRule.remove(notifications);
        // Keep ownership recorded if Android currently denies access. We can retry on the next grant.
        if (canClear && (owned || state.contains(END))) {
            state.edit().remove(START).remove(END).remove(OWNS_RULE).commit();
        }
        return removed;
    }

    private static boolean hasWork(Context context) {
        SharedPreferences state = prefs(context);
        return state.getBoolean(ENABLED, false) || state.contains(END);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static PendingIntent alarm(Context context, int request, String action) {
        return PendingIntent.getBroadcast(context, request, new Intent(context, ClassQuiet.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }
}
