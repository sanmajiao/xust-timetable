package cn.sanmajiao.xustschedule;

import android.os.Handler;
import android.os.SystemClock;
import android.webkit.WebView;

import org.json.JSONObject;

import java.util.Objects;
import java.util.function.Consumer;

final class PortalTimetableShortcut {
    enum Outcome { DENIED, MANUAL_HALL, MANUAL_NAVIGATION }

    private static final long TIMEOUT_MS = 15_000;
    private static final long OPEN_GRACE_MS = 4_000;

    private final WebView browser;
    private final Handler handler;
    private final String script;
    private int attempt;
    private boolean allowPopup;
    private long hallOpenedAt;
    private boolean retriedHall;
    private final Runnable resetPopup = () -> setPopup(false);

    PortalTimetableShortcut(WebView browser, Handler handler, String script) {
        this.browser = browser;
        this.handler = handler;
        this.script = script;
    }

    void start(String url, boolean campusFlow, Consumer<Outcome> onFinished) {
        cancel();
        hallOpenedAt = 0;
        retriedHall = false;
        int request = attempt;
        long deadline = SystemClock.uptimeMillis() + TIMEOUT_MS;
        handler.postDelayed(() -> advance(url, campusFlow, "start", request, deadline, onFinished),
                campusFlow ? 750 : 0);
    }

    void cancel() {
        attempt++;
        handler.removeCallbacks(resetPopup);
        setPopup(false);
    }

    private void advance(String url, boolean campusFlow, String phase, int request, long deadline,
            Consumer<Outcome> onFinished) {
        if (request != attempt || !Objects.equals(url, browser.getUrl())) return;
        if (SystemClock.uptimeMillis() >= deadline) {
            finish(onFinished, hallOpenedAt != 0 ? Outcome.MANUAL_HALL : Outcome.MANUAL_NAVIGATION);
            return;
        }
        String arguments = "(" + JSONObject.quote(phase) + "," + campusFlow + ")";
        browser.evaluateJavascript(script + arguments, value -> {
            if (request != attempt || !Objects.equals(url, browser.getUrl())) return;
            String result = value == null ? "" : value.replace("\"", "");
            if (result.equals("denied") || result.equals("unavailable")) {
                finish(onFinished, result.equals("denied") ? Outcome.DENIED : Outcome.MANUAL_NAVIGATION);
                return;
            }
            if (result.startsWith("ready-")) {
                setPopup(true);
                handler.removeCallbacks(resetPopup);
                handler.postDelayed(resetPopup, OPEN_GRACE_MS);
                advance(url, campusFlow, "open-" + result.substring(6), request, deadline, onFinished);
                return;
            }
            if (result.equals("done-hall")) hallOpenedAt = SystemClock.uptimeMillis();
            if (phase.equals("hall") && hallOpenedAt != 0 && !retriedHall
                    && SystemClock.uptimeMillis() - hallOpenedAt >= 2_200) {
                // The station may still be establishing its own session when its detail card first appears.
                retriedHall = true;
                handler.postDelayed(() -> advance(url, campusFlow, "start", request, deadline, onFinished), 550);
                return;
            }
            String next = result.startsWith("done-") ? result.substring(5) : phase;
            long pause = campusFlow && result.startsWith("done-") ? 1_050 : 300;
            handler.postDelayed(() -> advance(url, campusFlow, next, request, deadline, onFinished), pause);
        });
    }

    private void setPopup(boolean enabled) {
        if (allowPopup != enabled) {
            allowPopup = enabled;
            browser.getSettings().setJavaScriptCanOpenWindowsAutomatically(enabled);
        }
    }

    private void finish(Consumer<Outcome> onFinished, Outcome outcome) {
        cancel();
        onFinished.accept(outcome);
    }
}
