package cn.sanmajiao.xustschedule;

import android.os.Handler;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.Objects;
import java.util.function.Consumer;

final class PortalExam {
    private final WebView browser;
    private final Handler ui;
    private final String script;
    private final Consumer<String> complete, status;
    private int attempt;
    private String activePage;
    private boolean popup;
    private final Runnable closePopup = () -> setPopup(false);

    PortalExam(WebView browser, Handler ui, String script, Consumer<String> complete, Consumer<String> status) {
        this.browser = browser;
        this.ui = ui;
        this.script = script;
        this.complete = complete;
        this.status = status;
    }

    void start(String url, boolean manual) {
        if (!manual && Objects.equals(url, activePage)) return;
        cancel();
        activePage = url;
        status.accept("正在账号中查找考试安排…");
        probe(url, attempt, 38, false, manual);
    }

    void cancel() {
        attempt++;
        activePage = null;
        ui.removeCallbacks(closePopup);
        setPopup(false);
    }

    private void probe(String url, int ticket, int remaining, boolean click, boolean retry) {
        if (ticket != attempt || !Objects.equals(url, browser.getUrl())) return;
        browser.evaluateJavascript(script + "(" + click + "," + retry + ")", value -> {
            if (ticket != attempt || !Objects.equals(url, browser.getUrl())) return;
            if (value != null && value.startsWith("[") && value.length() <= 100_000) {
                try {
                    if (!ExamSchedule.read(new JSONArray(value)).isEmpty()) {
                        cancel();
                        complete.accept(value);
                        return;
                    }
                } catch (JSONException invalid) {
                    stop(invalid.getMessage());
                    return;
                }
            }
            if ("\"partial\"".equals(value) || "\"multiple\"".equals(value)) {
                stop("请在考试信息查询页展示完整的考试列表，再点「重新查找」。");
            } else if (remaining <= 0) {
                stop("请打开教务系统，切到底部「考试」并点「查找」，也可从「信息查询 → 考试信息查询」进入。");
            } else if ("\"ready\"".equals(value)) {
                setPopup(true);
                ui.removeCallbacks(closePopup);
                ui.postDelayed(closePopup, 2000);
                probe(url, ticket, remaining - 1, true, false);
            } else {
                if ("\"exam\"".equals(value)) status.accept("正在读取考试时间…");
                ui.postDelayed(() -> probe(url, ticket, remaining - 1, false, false), 400);
            }
        });
    }

    private void stop(String message) {
        setPopup(false);
        status.accept(message);
    }

    private void setPopup(boolean enabled) {
        if (popup == enabled) return;
        popup = enabled;
        browser.getSettings().setJavaScriptCanOpenWindowsAutomatically(enabled);
    }
}

