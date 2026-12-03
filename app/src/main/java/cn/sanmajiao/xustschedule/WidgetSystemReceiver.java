package cn.sanmajiao.xustschedule;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 桌面小组件系统广播接收器。
 *
 * <p>接收课程切换定时闹钟、开机完成、应用覆盖安装、系统日期/时间/时区变更，
 * 统一触发 {@link ScheduleWidgetProvider#refreshAllSync(Context)} 刷新全部尺寸小组件。
 */
public final class WidgetSystemReceiver extends BroadcastReceiver {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    @Override public void onReceive(Context context, Intent intent) {
        PendingResult async = goAsync();
        Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            try {
                ScheduleWidgetProvider.refreshAllSync(app);
            } finally {
                async.finish();
            }
        });
    }
}
