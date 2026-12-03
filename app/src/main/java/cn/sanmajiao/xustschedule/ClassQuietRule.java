package cn.sanmajiao.xustschedule;

import android.app.AutomaticZenRule;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.service.notification.Condition;
import android.service.notification.ConditionProviderService;

import java.util.Map;

/**
 * Publishes the app's timed DND rule. Android 8/9 read its condition through the
 * bound service. Android 10+ also accept a state update from the scheduling worker.
 */
public final class ClassQuietRule extends ConditionProviderService {
    private static final String TITLE = "西科课表 · 上课免打扰";
    static final Uri ID = Uri.parse("condition://cn.sanmajiao.xustschedule/class-quiet");

    static void add(Context context, NotificationManager notifications) {
        ComponentName provider = new ComponentName(context, ClassQuietRule.class);
        AutomaticZenRule rule = Build.VERSION.SDK_INT >= 35
                ? new AutomaticZenRule.Builder(TITLE, ID).setOwner(provider)
                        .setType(AutomaticZenRule.TYPE_SCHEDULE_TIME)
                        .setEnabled(true)
                        .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY).build()
                : new AutomaticZenRule(TITLE, provider, ID,
                        NotificationManager.INTERRUPTION_FILTER_PRIORITY, true);
        String ruleId = notifications.addAutomaticZenRule(rule);
        if (Build.VERSION.SDK_INT >= 29 && ruleId != null) {
            notifications.setAutomaticZenRuleState(ruleId, condition(true));
        }
    }

    static boolean remove(NotificationManager notifications) {
        boolean removed = false;
        for (Map.Entry<String, AutomaticZenRule> entry : notifications.getAutomaticZenRules().entrySet()) {
            if (ID.equals(entry.getValue().getConditionId())) {
                removed |= notifications.removeAutomaticZenRule(entry.getKey());
            }
        }
        return removed;
    }

    @Override public void onSubscribe(Uri id) {
        if (ID.equals(id)) notifyCondition(condition(ClassQuiet.ruleActive(this)));
    }

    @Override public void onConnected() {}

    @Override public void onUnsubscribe(Uri id) {}

    private static Condition condition(boolean active) {
        return new Condition(ID, TITLE, "", "", 0, active ? Condition.STATE_TRUE : Condition.STATE_FALSE,
                Condition.FLAG_RELEVANT_NOW);
    }
}
