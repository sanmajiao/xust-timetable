package cn.sanmajiao.xustschedule;

import android.content.Context;
import android.webkit.CookieManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

final class PortalDownload {
    private static final String TEMP_PREFIX = "timetable-export-";
    private static final AtomicBoolean SWEPT = new AtomicBoolean();

    static final class UnreadableFile extends IOException {
        UnreadableFile(Exception cause) {
            super("无法读取已下载的课表", cause);
        }
    }

    interface Progress {
        void update(long bytes, long total);
    }

    private final Context context;
    private final URL page;
    private final String userAgent;
    private volatile HttpURLConnection connection;
    private volatile boolean cancelled;

    PortalDownload(Context context, String page, String userAgent) throws IOException {
        this.context = context.getApplicationContext();
        this.page = new URL(page);
        this.userAgent = userAgent;
    }

    static void clearInterruptedExports(Context context) {
        if (!SWEPT.compareAndSet(false, true)) return;
        File[] stale = context.getCacheDir().listFiles((directory, name) ->
            name.startsWith(TEMP_PREFIX) && name.endsWith(".tmp"));
        if (stale != null) for (File file : stale) file.delete();
    }

    void cancel() {
        cancelled = true;
        HttpURLConnection active = connection;
        if (active != null) new Thread(active::disconnect, "cancel-timetable-export").start();
    }

    static boolean accepts(String page, String target) {
        try { return sameOrigin(new URL(page), new URL(target)); }
        catch (IOException invalid) { return false; }
    }

    private static boolean sameOrigin(URL page, URL target) {
        String scheme = target.getProtocol();
        return (scheme.equals("http") || scheme.equals("https"))
            && page.getProtocol().equals(scheme) && page.getHost().equalsIgnoreCase(target.getHost())
            && port(page) == port(target) && target.getUserInfo() == null;
    }

    private static int port(URL url) {
        return url.getPort() < 0 ? url.getDefaultPort() : url.getPort();
    }

    Importer.Result read(String address, PortalBlob blob, Progress progress) throws Exception {
        clearInterruptedExports(context);
        File temporary = File.createTempFile(TEMP_PREFIX, ".tmp", context.getCacheDir());
        try {
            if (blob == null) download(new URL(address), temporary, progress);
            else try (FileOutputStream output = new FileOutputStream(temporary)) {
                long total = blob.size();
                progress.update(0, total);
                for (int bytes = 0; bytes < total;) {
                    checkCancellation();
                    byte[] chunk = blob.chunk(bytes);
                    if (chunk.length == 0 || bytes + chunk.length > total) throw new IOException("导出文件不完整");
                    output.write(chunk);
                    bytes += chunk.length;
                    progress.update(bytes, total);
                }
            }
            checkCancellation();
            try (InputStream input = new FileInputStream(temporary)) {
                try {
                    return CourseFile.read(context, input);
                } catch (Exception invalidFile) {
                    throw new UnreadableFile(invalidFile);
                }
            }
        } finally {
            if (!temporary.delete() && temporary.exists()) {
                throw new IOException("无法清理临时课表文件");
            }
        }
    }

    private void download(URL target, File file, Progress progress) throws IOException {
        for (int redirects = 0; redirects <= 5; redirects++) {
            checkCancellation();
            if (!sameOrigin(page, target)) throw new IOException("导出链接离开当前教务站点");
            HttpURLConnection request = (HttpURLConnection) target.openConnection();
            connection = request;
            try {
                checkCancellation();
                request.setInstanceFollowRedirects(false);
                request.setConnectTimeout(12_000);
                request.setReadTimeout(15_000);
                request.setUseCaches(false);
                if (userAgent != null && !userAgent.isEmpty()) request.setRequestProperty("User-Agent", userAgent);
                request.setRequestProperty("Referer", page.getProtocol() + "://" + page.getAuthority() + page.getPath());
                String cookies = CookieManager.getInstance().getCookie(target.toString());
                if (cookies != null && !cookies.isEmpty()) request.setRequestProperty("Cookie", cookies);
                int status = request.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = request.getHeaderField("Location");
                    if (location == null) throw new IOException("导出链接无效");
                    target = new URL(target, location);
                    continue;
                }
                if (status != HttpURLConnection.HTTP_OK) throw new IOException("教务导出请求失败");
                long total = request.getContentLengthLong();
                if (total > Importer.LIMIT) throw new IOException("导出文件过大");
                progress.update(0, total);
                try (InputStream input = request.getInputStream(); FileOutputStream output = new FileOutputStream(file)) {
                    byte[] chunk = new byte[16 * 1024];
                    long bytes = 0;
                    long reportedAt = 0;
                    for (int count; (count = input.read(chunk)) != -1;) {
                        checkCancellation();
                        bytes += count;
                        if (bytes > Importer.LIMIT) throw new IOException("导出文件过大");
                        output.write(chunk, 0, count);
                        long now = android.os.SystemClock.elapsedRealtime();
                        if (now - reportedAt >= 120) {
                            progress.update(bytes, total);
                            reportedAt = now;
                        }
                    }
                    if (bytes == 0 || (total > 0 && bytes != total)) throw new IOException("导出文件不完整");
                    progress.update(bytes, bytes);
                }
                return;
            } finally {
                connection = null;
                request.disconnect();
            }
        }
        throw new IOException("教务导出跳转过多");
    }

    private void checkCancellation() {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new CancellationException();
    }
}

