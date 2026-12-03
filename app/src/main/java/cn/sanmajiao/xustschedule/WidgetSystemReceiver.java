package cn.sanmajiao.xustschedule;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 桌面小组件系统广播接收器。
 *
 * <p>接收课程切换定时闹钟、开机完成、应用覆盖安装、系统日期/时间/时区变更，
 * 以及 {@link #ACTION_PINNED} 固定成功回调，统一触发 {@link ScheduleWidgetProvider#refreshAllSync(Context)}
 * 刷新全部尺寸小组件。
 */
public final class WidgetSystemReceiver extends BroadcastReceiver {
    static final String ACTION_PINNED = "cn.sanmajiao.xustschedule.WIDGET_PINNED";
    static volatile long lastPinnedAt;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    @Override public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        Context app = context.getApplicationContext();
        if (ACTION_PINNED.equals(action)) {
            lastPinnedAt = System.currentTimeMillis();
            new Handler(Looper.getMainLooper()).post(() ->
                    Toast.makeText(app, "小组件已添加到桌面", Toast.LENGTH_SHORT).show());
        }
        PendingResult async = goAsync();
        WORKER.execute(() -> {
            try {
                ScheduleWidgetProvider.refreshAllSync(app);
            } finally {
                async.finish();
            }
        });
    }
}
