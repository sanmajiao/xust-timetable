package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import static cn.sanmajiao.xustschedule.TimetableUi.message;

/**
 * 桌面小组件一键固定入口（配合长按应用图标静态快捷方式与「设置 → 添加桌面小组件」使用）。
 *
 * <p>调用方：{@link MainActivity}（收到 {@link #ACTION_PIN_WIDGET} 或用户点击设置菜单项）。
 * 流程：弹窗展示 4 种小组件规格，用户选择后通过 {@link AppWidgetManager#requestPinAppWidget}
 * 调起系统桌面“添加到桌面”确认弹窗并传入 {@link WidgetSystemReceiver#ACTION_PINNED} 成功回调。
 * 若 750ms 后应用仍保有前台焦点且未收到成功回调（如 HyperOS/MIUI 默认拦截「桌面快捷方式」权限），
 * 自动弹出开启权限引导弹窗与系统应用设置跳转入口。
 *
 * <p>停用方式：从 {@code res/xml/shortcuts.xml} 与 {@link MainActivity} 设置菜单移除入口即可，
 * 不影响用户在桌面小组件库手动添加小组件。
 */
final class WidgetPinFlow {
    static final String ACTION_PIN_WIDGET = "cn.sanmajiao.xustschedule.ACTION_PIN_WIDGET";

    private WidgetPinFlow() {}

    static void show(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        String[] labels = {
                "1×2（竖向 · 下节课）",
                "2×1（横向 · 下节课）",
                "2×2（方形 · 今日课表）",
                "4×2（宽版 · 今日全览）"
        };
        Class<?>[] providers = {
                Widget1x2.class,
                Widget2x1.class,
                Widget2x2.class,
                Widget4x2.class
        };
        new AlertDialog.Builder(activity)
                .setTitle("添加桌面小组件")
                .setItems(labels, (dialog, which) -> pin(activity, providers[which]))
                .setNegativeButton("取消", null)
                .show();
    }

    private static void pin(Activity activity, Class<?> provider) {
        AppWidgetManager manager = AppWidgetManager.getInstance(activity);
        if (manager == null || !manager.isRequestPinAppWidgetSupported()) {
            showManualGuide(activity);
            return;
        }
        long requestedAt = System.currentTimeMillis();
        PendingIntent callback = PendingIntent.getBroadcast(
                activity,
                701,
                new Intent(activity, WidgetSystemReceiver.class).setAction(WidgetSystemReceiver.ACTION_PINNED),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            boolean requested = manager.requestPinAppWidget(new ComponentName(activity, provider), null, callback);
            if (!requested) {
                showManualGuide(activity);
                return;
            }
        } catch (RuntimeException unsupported) {
            showManualGuide(activity);
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            if (activity.hasWindowFocus() && WidgetSystemReceiver.lastPinnedAt < requestedAt) {
                showPermissionGuide(activity);
            }
        }, 750L);
    }

    private static void showPermissionGuide(Activity activity) {
        new AlertDialog.Builder(activity)
                .setTitle("需要开启「桌面快捷方式」权限")
                .setMessage("系统拦截了应用内添加小组件的请求，因此桌面没有反应。\n\n"
                        + "请点下方「去开启权限」→ 权限管理 → 将「桌面快捷方式」设为允许后重试；"
                        + "若当前桌面空间不足，开启后系统桌面会自动寻找空位或新开一页。\n\n"
                        + "也可以直接返回桌面双指捏合 → 添加小部件 → 滑到底部「安卓小部件」→ 选择「西科课表」，拖到最右侧新页面。")
                .setPositiveButton("去开启权限", (d, w) -> openAppSettings(activity))
                .setNegativeButton("知道了", null)
                .show();
    }

    private static void openAppSettings(Activity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", activity.getPackageName(), null)));
        } catch (ActivityNotFoundException unavailable) {
            showManualGuide(activity);
        }
    }

    private static void showManualGuide(Activity activity) {
        message(activity, "手动添加桌面小组件",
                "当前桌面不支持应用内直接固定，请返回桌面双指捏合 → 添加小部件 → 滑到底部进入「安卓小部件」→ 选择「西科课表」。");
    }
}
