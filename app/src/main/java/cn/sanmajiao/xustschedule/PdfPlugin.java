package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.ParcelFileDescriptor;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Uses the separately installed, same-signer PDF parser. */
final class PdfPlugin {
    private static final String PACKAGE = "cn.sanmajiao.xustschedule.pdf";
    private static final String DOWNLOAD_URL =
        "https://github.com/sanmajiao/xust-timetable/releases/download/pdf-v1.0.0/xust-timetable-pdf-1.0.0.apk";

    private PdfPlugin() {}

    static final class Missing extends IOException {}

    static boolean isMissing(Throwable failure) {
        for (int depth = 0; failure != null && depth < 6; depth++, failure = failure.getCause()) {
            if (failure instanceof Missing) return true;
        }
        return false;
    }

    static boolean isAvailable(Context context) {
        return context.getPackageManager().checkSignatures(context.getPackageName(), PACKAGE)
            == PackageManager.SIGNATURE_MATCH;
    }

    static void offerInstall(Activity activity) {
        new AlertDialog.Builder(activity).setTitle("安装 PDF 支持")
            .setMessage("在 GitHub 下载并安装同签名的 PDF 支持组件。装好后回到应用重新导入。")
            .setPositiveButton("去 GitHub 下载", (dialog, which) -> {
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(DOWNLOAD_URL)));
                } catch (ActivityNotFoundException noBrowser) {
                    new AlertDialog.Builder(activity).setTitle("无法打开浏览器")
                        .setMessage(DOWNLOAD_URL).setPositiveButton("关闭", null).show();
                }
            }).setNegativeButton("取消", null).show();
    }

    static Importer.Result read(Context context, byte[] pdf) throws Exception {
        if (!isAvailable(context)) throw new Missing();
        File input = File.createTempFile("timetable-export-", ".tmp", context.getCacheDir());
        try {
            try (FileOutputStream output = new FileOutputStream(input)) {
                output.write(pdf);
            }
            try (ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY)) {
                return parse(context, descriptor);
            }
        } finally {
            input.delete();
        }
    }

    private static Importer.Result parse(Context context, ParcelFileDescriptor input) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        String[] result = new String[1];
        Messenger receiver = new Messenger(new Handler(Looper.getMainLooper(), message -> {
            result[0] = message.getData().getString("json");
            done.countDown();
            return true;
        }));
        ServiceConnection connection = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder service) {
                Message request = Message.obtain(null, 1);
                request.replyTo = receiver;
                request.getData().putParcelable("pdf", input);
                try {
                    new Messenger(service).send(request);
                } catch (android.os.RemoteException failure) {
                    done.countDown();
                }
            }

            @Override public void onServiceDisconnected(ComponentName name) { done.countDown(); }
            @Override public void onBindingDied(ComponentName name) { done.countDown(); }
            @Override public void onNullBinding(ComponentName name) { done.countDown(); }
        };
        Intent target = new Intent().setClassName(PACKAGE, PACKAGE + ".PdfService");
        if (!context.bindService(target, connection, Context.BIND_AUTO_CREATE)) throw new Missing();
        try {
            if (!done.await(30, TimeUnit.SECONDS)) throw new IOException("PDF 解析超时");
        } finally {
            context.unbindService(connection);
        }
        if (result[0] == null) throw new IOException("无法读取 PDF 课表");
        return Importer.json(new JSONObject(result[0]));
    }
}

