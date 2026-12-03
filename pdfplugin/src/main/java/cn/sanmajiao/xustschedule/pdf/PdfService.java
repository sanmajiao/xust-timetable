package cn.sanmajiao.xustschedule.pdf;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.ParcelFileDescriptor;

import java.io.InputStream;

/** Parses a local PDF for the same-signer app that binds this service. */
public final class PdfService extends Service {
    private HandlerThread worker;
    private Messenger messenger;

    @Override public void onCreate() {
        super.onCreate();
        worker = new HandlerThread("pdf-parse");
        worker.start();
        messenger = new Messenger(new Handler(worker.getLooper(), this::parse));
    }

    private boolean parse(Message request) {
        if (request.what != 1 || request.replyTo == null) return true;
        Message reply = Message.obtain(null, 1);
        Bundle result = reply.getData();
        ParcelFileDescriptor file = request.getData().getParcelable("pdf");
        if (file != null) {
            long length = file.getStatSize();
            try (InputStream input = new ParcelFileDescriptor.AutoCloseInputStream(file)) {
                if (length > 0 && length <= 8 * 1024 * 1024) {
                    String json = PdfTimetable.read(getApplicationContext(), input).toString();
                    if (json.length() <= 180_000) result.putString("json", json);
                }
            } catch (Exception invalidPdf) {
                // An empty result reports a parse error without forwarding file contents.
            }
        }
        try { request.replyTo.send(reply); } catch (android.os.RemoteException ignored) {}
        return true;
    }

    @Override public IBinder onBind(Intent intent) { return messenger.getBinder(); }

    @Override public void onDestroy() {
        worker.quit();
        super.onDestroy();
    }
}

