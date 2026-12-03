package cn.sanmajiao.xustschedule;

import android.os.Handler;
import android.util.Base64;
import android.webkit.WebView;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.IOException;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Streams a browser-created export without adding a JavaScript bridge. */
final class PortalBlob {
    private final PortalActivity activity;
    private final WebView browser;
    private final Handler ui;
    private final String page;
    private final String url;
    private final String property = "[" + JSONObject.quote("xustExport" + UUID.randomUUID()) + "]";

    PortalBlob(PortalActivity activity, WebView browser, Handler ui, String page, String url) {
        this.activity = activity;
        this.browser = browser;
        this.ui = ui;
        this.page = page;
        this.url = url;
    }

    static boolean accepts(String page, String target) {
        return target != null && target.startsWith("blob:") && PortalDownload.accepts(page, target.substring(5));
    }

    long size() throws Exception {
        String state = "window" + property;
        evaluate("(() => { " + state + " = {size:0}; const s=" + state + "; fetch(" + JSONObject.quote(url)
            + ").then(r=>r.blob()).then(b=>{s.size=b.size;s.blob=b;}).catch(()=>{s.size=-1;}); return true; })()");
        for (int i = 0; i < 30; i++) {
            Object value = evaluate(state + "?.size");
            if (!(value instanceof Number)) break;
            long size = ((Number) value).longValue();
            if (size > Importer.LIMIT || size < 0) break;
            if (size > 0) return size;
            Thread.sleep(150);
        }
        throw new IOException("网页生成的文件大小无效");
    }

    byte[] chunk(int offset) throws Exception {
        String state = "window" + property;
        evaluate("(() => { const s=" + state + "; if (!s || !s.blob) return false; s.chunk=null;"
            + "const r=new FileReader(); r.onload=()=>{s.chunk=r.result.split(',')[1];};"
            + "r.onerror=()=>{s.chunk='';}; r.readAsDataURL(s.blob.slice(" + offset + "," + (offset + 96 * 1024)
            + ")); return true; })()");
        for (int i = 0; i < 40; i++) {
            Object value = evaluate(state + "?.chunk");
            if (value instanceof String) return Base64.decode((String) value, Base64.DEFAULT);
            Thread.sleep(40);
        }
        throw new IOException("等待网页导出文件的内容超时");
    }

    private Object evaluate(String script) throws Exception {
        CompletableFuture<String> response = new CompletableFuture<>();
        ui.post(() -> {
            if (activity.isDestroyed() || !Objects.equals(browser.getUrl(), page)) {
                response.completeExceptionally(new IOException("教务网页已切换"));
                return;
            }
            browser.evaluateJavascript(script, response::complete);
        });
        String value = response.get(3, TimeUnit.SECONDS);
        return new JSONTokener(value == null ? "null" : value).nextValue();
    }

    void close() {
        ui.post(() -> {
            if (!activity.isDestroyed() && Objects.equals(browser.getUrl(), page)) {
                browser.evaluateJavascript("delete window" + property, null);
            }
        });
    }
}

