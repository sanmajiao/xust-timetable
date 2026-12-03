package cn.sanmajiao.xustschedule;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

public final class PortalActivity extends Activity {
    static final String EXTRA_EXAM = "cn.sanmajiao.xustschedule.PORTAL_EXAM";
    static final String EXTRA_PAYLOAD = "cn.sanmajiao.xustschedule.PORTAL_PAYLOAD";
    static final String EXTRA_FILE_FALLBACK = "cn.sanmajiao.xustschedule.PORTAL_FILE";
    private static final SchoolProfile SCHOOL = SchoolProfile.DEFAULT;
    private static final SchoolProfile.Portal PORTAL = SCHOOL.portal();
    private static final String DIRECT = PORTAL.directTimetableUrl;
    private static final long LOAD_TIMEOUT_MS = 20_000L;
    private static final int INK = 0xff182546;
    private static final int ACCENT = 0xff274dc6;
    private static final int MUTED = 0xff475673;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebView browser;
    private TextView address;
    private TextView status;
    private ProgressBar progress;
    private Button importButton;
    private LinearLayout options;
    private ScrollView errorScreen;
    private TextView errorTitle;
    private TextView errorText;
    private Button retryButton;
    private Button timetableButton;
    private Button legacyTeachingButton;
    private PortalTimetableShortcut shortcut;
    private boolean examMode;
    private PortalExam exams;
    private boolean shortcutRequested = PORTAL.shortcutAsset != null;
    private String shortcutPage;
    private int pageProbe;
    private int httpFailure;
    private boolean readingPage;
    private boolean cleartextAccepted;
    private boolean desktop;
    private String mobileUserAgent;
    private String entry = PORTAL.entryUrl();
    private String navigationUrl;
    private String extractor;
    private PortalExport exporter;
    private String jsonScript;
    private int navigation;
    private boolean initializing = true;
    private boolean loading;
    private boolean failed;
    private final Runnable loadTimeout = () -> {
        if (browser != null && loading) {
            showLoadError("连接等待时间过长。可重试、选择另一个登录入口或从文件导入。");
            browser.stopLoading();
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        examMode = getIntent().getBooleanExtra(EXTRA_EXAM, false);
        if (examMode) entry = PORTAL.legacyTeachingPortalUrl != null ? PORTAL.legacyTeachingPortalUrl : PORTAL.teachingPortalUrl;
        boolean usesHttp = isHttpEntry(entry);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xfff5f7fc);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets padding = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(padding.left, padding.top, padding.right, padding.bottom);
                return WindowInsets.CONSUMED;
            }
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        setContentView(root);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), 0, dp(8), 0);
        top.addView(button("返回", v -> finish()));
        TextView title = new TextView(this);
        title.setText(examMode ? "更新考试" : "教务导入（试用）");
        title.setTextColor(INK);
        title.setTextSize(18);
        title.setGravity(android.view.Gravity.CENTER);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        importButton = button(examMode ? "重新查找" : "导入", v -> extract());
        importButton.setEnabled(false);
        top.addView(importButton);
        root.addView(top);

        address = label(12, ACCENT);
        showAddress(entry);
        status = label(13, MUTED);
        status.setText(examMode ? "请在学校统一身份认证页用学号登录。" : PORTAL.instructions);
        root.addView(address);
        root.addView(status);

        options = new LinearLayout(this);
        options.setPadding(dp(12), dp(4), dp(12), dp(6));
        timetableButton = outlinedButton("一键打开课表", true, v -> openTimetable());
        timetableButton.setEnabled(false);
        if (!examMode && (PORTAL.teachingPortalUrl != null || DIRECT != null)) addOption(timetableButton);
        addOption(outlinedButton("网页选项", false, v -> showBrowserOptions()));
        if (!examMode) addOption(outlinedButton("文件导入", false, v -> useFile()));
        root.addView(options);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));
        addErrorPanel(root);

        try {
            browser = new WebView(this);
            browser.setBackgroundColor(Color.WHITE);
            configureBrowser();
        } catch (RuntimeException | LinkageError unavailable) {
            if (browser != null) {
                try { browser.destroy(); } catch (RuntimeException | LinkageError ignored) {}
                browser = null;
            }
            initializing = false;
            showLoadError("可在系统浏览器打开教务入口。已有课表文件时，可直接导入。");
            if (usesHttp) confirmEntry(entry, true);
            return;
        }
        root.addView(browser, new LinearLayout.LayoutParams(-1, 0, 1));

        if (examMode) loadExamScript();
        else loadTimetableScripts();
        WebStorage.getInstance().deleteAllData();
        CookieManager.getInstance().removeAllCookies(removed -> {
            if (browser == null || isFinishing() || isDestroyed()) return;
            initializing = false;
            if (usesHttp) confirmEntry(entry, true);
            else openEntry(entry);
        });
    }

    private void loadExamScript() {
        try (InputStream file = getAssets().open("portal-exam.js")) {
            String script = new String(Importer.read(file, 16_000), StandardCharsets.UTF_8);
            exams = new PortalExam(browser, ui, script, value -> {
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_PAYLOAD, value));
                finish();
            }, status::setText);
        } catch (Exception unavailable) {
            status.setText("无法加载考试查询组件。");
        }
    }

    private void loadTimetableScripts() {
        try (InputStream file = getAssets().open(PORTAL.extractorAsset)) {
            extractor = new String(Importer.read(file, 64_000), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            extractor = null;
        }
        try (InputStream file = getAssets().open("portal-json.js")) {
            jsonScript = new String(Importer.read(file, 8_000), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            jsonScript = null;
        }
        try (InputStream file = getAssets().open("portal-export.js")) {
            String script = new String(Importer.read(file, 16_000), StandardCharsets.UTF_8);
            exporter = new PortalExport(this, browser, ui, script, this::useFile, this::finishImport);
            browser.setDownloadListener((url, userAgent, disposition, mime, length) ->
                exporter.onDownload(url, userAgent));
        } catch (Exception ignored) {
            exporter = null;
        }
        if (PORTAL.shortcutAsset != null) {
            try (InputStream file = getAssets().open(PORTAL.shortcutAsset)) {
                String script = new String(Importer.read(file, 32_000), StandardCharsets.UTF_8);
                shortcut = new PortalTimetableShortcut(browser, ui, script);
            } catch (Exception ignored) {
                shortcut = null;
            }
        }
    }

    private void addOption(Button action) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        if (options.getChildCount() > 0) p.leftMargin = dp(8);
        options.addView(action, p);
    }

    private void addErrorPanel(LinearLayout root) {
        errorScreen = new ScrollView(this);
        errorScreen.setVisibility(View.GONE);
        errorScreen.setFillViewport(false);
        root.addView(errorScreen, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(frame(Color.WHITE, 0xffbbc9e9));
        ScrollView.LayoutParams cardLayout = new ScrollView.LayoutParams(-1, -2);
        cardLayout.setMargins(dp(16), dp(12), dp(16), dp(16));
        errorScreen.addView(card, cardLayout);

        errorTitle = new TextView(this);
        errorTitle.setTextColor(INK);
        errorTitle.setTextSize(18);
        errorTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) errorTitle.setAccessibilityHeading(true);
        card.addView(errorTitle);
        errorText = new TextView(this);
        errorText.setTextColor(MUTED);
        errorText.setTextSize(14);
        errorText.setPadding(0, dp(7), 0, dp(8));
        card.addView(errorText);

        retryButton = outlinedButton("重试当前入口", false, v -> openEntry(entry));
        addErrorAction(card, retryButton);
        legacyTeachingButton = outlinedButton("按电脑版打开教学平台", false,
                v -> openTeaching(PORTAL.legacyTeachingPortalUrl));
        addErrorAction(card, legacyTeachingButton);
        if (DIRECT != null || PORTAL.teachingPortalUrl != null) {
            addErrorAction(card, outlinedButton("选择登录入口", false, v -> showBrowserOptions()));
        }
        addErrorAction(card, outlinedButton("在浏览器打开", false, v -> openEntryInBrowser()));
        if (!examMode) addErrorAction(card, outlinedButton("文件导入", true, v -> useFile()));
    }

    private void addErrorAction(LinearLayout card, Button action) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(8);
        card.addView(action, p);
    }

    private void openEntry(String url) {
        if (navigableHost(url) == null) return;
        entry = url;
        if (browser == null) {
            showAddress(entry);
            openEntryInBrowser();
        } else {
            if (PORTAL.isMobileCasEntry(url) || PORTAL.isTeachingPage(url)) useDesktopLayout();
            loadPage(url);
        }
    }

    private void useDesktopLayout() {
        if (browser == null || desktop) return;
        browser.stopLoading();
        desktop = true;
        browser.getSettings().setUserAgentString(desktopUserAgent(mobileUserAgent));
    }

    private void loadPage(String url) {
        if (initializing || browser == null || navigableHost(url) == null) return;
        browser.stopLoading();
        showAddress(url);
        showLoading(url);
        browser.loadUrl(url);
    }

    private void showLoading(String url) {
        if (shortcut != null) shortcut.cancel();
        if (exams != null) exams.cancel();
        shortcutPage = null;
        navigationUrl = url;
        navigation++;
        pageProbe++;
        httpFailure = 0;
        readingPage = false;
        failed = false;
        loading = true;
        importButton.setEnabled(false);
        errorScreen.setVisibility(View.GONE);
        browser.setVisibility(View.VISIBLE);
        status.setVisibility(View.VISIBLE);
        updateTimetableButton(url);
        if (examMode) {
            status.setText("请用学校统一身份认证登录，登录后查找考试安排。");
        } else if (PORTAL.isDirectLogin(url)) {
            status.setText("当前是教务账号登录页。可点「登录帮助」切换学校认证入口。");
        } else if (PORTAL.isLoginPage(url)) {
            status.setText(PORTAL.loginInstructions);
        } else if (PORTAL.isTimetablePage(url)) {
            status.setText("选好学年和学期后点「查询」。课表显示后点「导入」，也可切到「列表」再试。");
        } else if (PORTAL.isTeachingPage(url)) {
            status.setText("点「一键打开课表」，从教学平台进入个人课表。");
        } else {
            status.setText(PORTAL.instructions);
        }
        options.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        progress.setVisibility(View.VISIBLE);
        ui.removeCallbacks(loadTimeout);
        ui.postDelayed(loadTimeout, LOAD_TIMEOUT_MS);
    }

    private void configureBrowser() {
        WebSettings settings = browser.getSettings();
        mobileUserAgent = settings.getUserAgentString();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setGeolocationEnabled(false);
        settings.setSaveFormData(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        browser.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        CookieManager.getInstance().setAcceptThirdPartyCookies(browser, false);

        browser.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int percent) {
                progress.setProgress(percent);
                progress.setVisibility(loading && !failed && percent < 100 ? View.VISIBLE : View.GONE);
            }
        });
        browser.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String target = request.getUrl().toString();
                if (navigableHost(target) != null) return false;
                if (!request.isForMainFrame()) return !"https".equalsIgnoreCase(request.getUrl().getScheme());
                if (isHttpEntry(target) && !cleartextAccepted && "GET".equals(request.getMethod())) {
                    showLoadError("学校提供的下一页使用 HTTP。确认后可继续打开该页。");
                    confirmCleartext(() -> loadPage(target), false);
                } else {
                    showLoadError("当前跳转不在允许的教务入口内。可尝试使用系统浏览器。");
                }
                return true;
            }

            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (failed) return;
                String host = navigableHost(url);
                if (host == null) {
                    view.stopLoading();
                    showLoadError("当前页面不在允许的教务入口内。可尝试使用系统浏览器。");
                    return;
                }
                showAddress(url);
                showLoading(url);
            }

            @Override public void onPageCommitVisible(WebView view, String url) {
                int page = navigation;
                ui.postDelayed(() -> { if (page == navigation) pageVisible(url); }, 900);
            }

            @Override public void onPageFinished(WebView view, String url) {
                pageVisible(url);
            }

            @Override public void doUpdateVisitedHistory(WebView view, String url, boolean reload) {
                if (!loading && !failed && navigableHost(url) != null) {
                    updateTimetableButton(url);
                    inspectPage(url);
                    maybeOpenTimetable(url);
                }
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (!request.isForMainFrame() || !isCurrentPage(request.getUrl().toString())) return;
                String message = error.getErrorCode() == WebViewClient.ERROR_CONNECT && Objects.equals(navigationUrl, entry)
                        ? "连接失败，尚未到达校方登录页面。可重试、选择另一个登录入口或从文件导入。"
                        : "无法加载当前教务入口。可重试，或导入已有课表文件。";
                showLoadError(message);
            }

            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame() && isCurrentPage(request.getUrl().toString())) {
                    httpFailure = response.getStatusCode();
                    if (shortcut != null) shortcut.cancel();
                    pageProbe++;
                    importButton.setEnabled(false);
                    status.setText("校方页面返回 HTTP " + httpFailure + "。可查看下方提示，或使用文件导入。");
                }
            }

            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, android.net.http.SslError error) {
                handler.cancel();
                if (isCurrentPage(error.getUrl())) {
                    showLoadError("无法验证校方页面证书。可重试、选择另一个登录入口或从文件导入。");
                }
            }
        });

    }

    private void pageVisible(String url) {
        if (browser == null || !loading || failed || navigableHost(url) == null || !Objects.equals(url, browser.getUrl())) return;
        loading = false;
        ui.removeCallbacks(loadTimeout);
        progress.setVisibility(View.GONE);
        updateTimetableButton(url);
        inspectPage(url);
        maybeOpenTimetable(url);
    }

    private boolean isCurrentPage(String url) {
        return !failed && Objects.equals(url, navigationUrl);
    }

    private void showLoadError(String message) {
        ui.removeCallbacks(loadTimeout);
        if (exams != null) exams.cancel();
        if (shortcut != null) shortcut.cancel();
        navigation++;
        pageProbe++;
        failed = true;
        loading = false;
        importButton.setEnabled(false);
        progress.setVisibility(View.GONE);
        status.setVisibility(View.GONE);
        options.setVisibility(View.GONE);
        if (browser != null) browser.setVisibility(View.GONE);
        errorTitle.setText(browser == null ? "设备网页组件不可用" : "无法打开教务页面");
        errorText.setText(examMode ? "可重试当前入口，或从网页选项切换学校认证入口。" : message);
        retryButton.setVisibility(browser == null ? View.GONE : View.VISIBLE);
        legacyTeachingButton.setVisibility(PORTAL.legacyTeachingPortalUrl != null
                && (PORTAL.isMobileCasEntry(entry) || Objects.equals(entry, PORTAL.teachingPortalUrl))
                ? View.VISIBLE : View.GONE);
        errorScreen.setVisibility(View.VISIBLE);
        errorScreen.scrollTo(0, 0);
    }

    private void updateTimetableButton(String url) {
        boolean directLogin = PORTAL.isDirectLogin(url);
        timetableButton.setEnabled(!loading && httpFailure == 0 && (!PORTAL.isLoginPage(url) || directLogin)
                && !PORTAL.isTimetablePage(url));
        timetableButton.setText(directLogin ? "登录帮助" : "一键打开课表");
        timetableButton.setAlpha(timetableButton.isEnabled() ? 1f : 0.5f);
    }

    private void openTimetable() {
        if (browser == null || loading || failed) return;
        String url = browser.getUrl();
        if (PORTAL.isDirectLogin(url)) {
            showLoginHelp();
        } else if (PORTAL.isCampusPage(url) || PORTAL.isTeachingPage(url)) {
            shortcutRequested = true;
            shortcutPage = null;
            maybeOpenTimetable(url);
        } else if (PORTAL.directHost(url) != null && DIRECT != null) {
            confirmEntry(DIRECT, false);
        } else if (PORTAL.teachingPortalUrl != null) {
            openTeaching(PORTAL.teachingPortalUrl);
        }
    }

    private void openTeaching(String url) {
        if (url == null) return;
        Runnable open = () -> {
            shortcutRequested = true;
            openEntry(url);
        };
        if (isHttpEntry(url) && !cleartextAccepted) confirmCleartext(open, false);
        else open.run();
    }

    private void maybeOpenTimetable(String url) {
        if (!shortcutRequested || readingPage || shortcut == null || httpFailure != 0
                || PORTAL.isLoginPage(url) || PORTAL.isTimetablePage(url) || Objects.equals(shortcutPage, url)) return;
        boolean teaching = PORTAL.isTeachingPage(url);
        if (!teaching && !PORTAL.isCampusPage(url)) return;
        shortcutPage = url;
        status.setText("正在打开校方的学生课表…");
        shortcut.start(url, !teaching, outcome -> {
            if (readingPage || isFinishing() || isDestroyed()) return;
            if (outcome == PortalTimetableShortcut.Outcome.MANUAL_HALL) {
                status.setText("请点校方网页的「立即办理」，随后会继续查找学生课表。");
                return;
            }
            shortcutRequested = false;
            if (outcome == PortalTimetableShortcut.Outcome.DENIED) {
                status.setText("校方提示没有权限访问或不在服务时段。已有课表文件可直接导入。");
            } else if (teaching) {
                status.setText("请在网页点「教务应用」→「课程表」→「直接打开」。");
            } else {
                status.setText("可在西科 E 站打开「教务一站式服务大厅」→「立即办理」→「学生」→「A-学生课表」。");
            }
        });
    }

    private void copyTeachingAddress() {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("教学服务综合平台", PORTAL.legacyTeachingPortalUrl));
        }
        shortcutRequested = true;
        if (failed || browser == null || !PORTAL.isWebVpn(browser.getUrl())) openEntry(PORTAL.primaryUrl);
        new AlertDialog.Builder(this).setTitle("通过 WebVPN 打开教学平台")
                .setMessage("已复制学校的教学平台地址。如果 WebVPN 提供「快速跳转」，请在那里粘贴并打开。"
                        + "教学平台加载后，应用会尝试打开课表。")
                .setPositiveButton("知道了", null).show();
    }

    private void inspectPage(String url) {
        if (examMode) {
            boolean ready = exams != null && httpFailure == 0 && PORTAL.canReadExams(url, cleartextAccepted);
            importButton.setEnabled(ready);
            if (ready) exams.start(url, false);
            return;
        }
        int probe = ++pageProbe;
        boolean readable = extractor != null && httpFailure == 0 && canExtract(url);
        importButton.setEnabled(readable && PORTAL.isTimetablePage(url) && !readingPage);
        if (readable && !PORTAL.isTimetablePage(url)) checkTimetable(url, probe, 12);
    }

    private void checkTimetable(String url, int probe, int remaining) {
        if (browser == null || probe != pageProbe || readingPage || failed || httpFailure != 0
                || !Objects.equals(url, browser.getUrl())) return;
        browser.evaluateJavascript(extractor + "(true)", result -> {
            if (browser == null || probe != pageProbe || failed || httpFailure != 0
                    || !Objects.equals(url, browser.getUrl())) return;
            if ("true".equals(result)) {
                importButton.setEnabled(true);
            } else if (remaining > 0) {
                ui.postDelayed(() -> checkTimetable(url, probe, Math.max(remaining - 1, 0)), 900);
            }
        });
    }

    private void extract() {
        if (browser == null || readingPage) return;
        String url = browser.getUrl();
        if (examMode) {
            if (exams != null && !loading && !failed && httpFailure == 0 && PORTAL.canReadExams(url, cleartextAccepted)) {
                exams.start(url, true);
            }
            return;
        }
        if (!canExtract(url) || extractor == null || loading || failed || httpFailure != 0) return;
        int page = navigation;
        if (shortcut != null) shortcut.cancel();
        shortcutRequested = false;
        readingPage = true;
        importButton.setEnabled(false);
        status.setText("正在读取当前页面的课表…");
        browser.evaluateJavascript(extractor + "(false)", value -> {
            if (isFinishing() || isDestroyed() || page != navigation || !Objects.equals(url, browser.getUrl())) return;
            String message = "没有识别到课程。请确认已选好学年、学期并点过校方「查询」。";
            try {
                JSONObject payload = PortalCapture.select(value);
                if (payload != null) {
                    finishImport(payload);
                    return;
                }
            } catch (JSONException invalid) {
                message = invalid.getMessage();
            }
            readInterface(url, page, ++pageProbe, message);
        });
    }

    private void finishImport(JSONObject payload) {
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_PAYLOAD, payload.toString()));
        finish();
    }

    private void showImportFailure(String url, String message) {
        readingPage = false;
        inspectPage(url);
        status.setText(message);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("无法读取课表").setMessage(message)
            .setNeutralButton("文件导入", (prompt, which) -> useFile())
            .setNegativeButton("返回网页", null);
        if (exporter != null && canExtract(url)) {
            if (PdfPlugin.isAvailable(this)) {
                dialog.setPositiveButton("下载课表并导入", (prompt, which) -> exporter.start(url));
            } else {
                dialog.setPositiveButton("下载 PDF 支持", (prompt, which) -> PdfPlugin.offerInstall(this));
            }
        }
        dialog.show();
    }

    private void readInterface(String url, int page, int ticket, String message) {
        if (jsonScript == null || !PORTAL.isTimetablePage(url)) {
            showImportFailure(url, message);
            return;
        }
        status.setText("正在读取校方课表数据…");
        browser.evaluateJavascript(jsonScript + "(" + ticket + ",false)", value -> {
            if (!currentImport(url, page)) return;
            if ("true".equals(value)) pollInterface(url, page, ticket, 35, message);
            else showImportFailure(url, message);
        });
    }

    private void pollInterface(String url, int page, int ticket, int remaining, String message) {
        if (!currentImport(url, page)) return;
        browser.evaluateJavascript(jsonScript + "(" + ticket + ",true)", value -> {
            if (!currentImport(url, page)) return;
            if ("null".equals(value) && remaining > 0) {
                ui.postDelayed(() -> pollInterface(url, page, ticket, remaining - 1, message), 300);
                return;
            }
            try {
                finishImport(PortalCapture.encode(PortalJson.decode(value)));
            } catch (JSONException unavailable) {
                showImportFailure(url, message);
            }
        });
    }

    private boolean currentImport(String url, int page) {
        return browser != null && !isFinishing() && !isDestroyed() && page == navigation
            && Objects.equals(url, browser.getUrl());
    }

    private void showLoginHelp() {
        new AlertDialog.Builder(this).setTitle("登录遇到问题")
                .setMessage("如果教务账号登录失败，可从「网页选项」换到「学校统一身份认证（WebVPN）」。"
                        + "若电脑能登录并导出课表，可将文件传到手机再导入。")
                .setPositiveButton("在浏览器打开", (dialog, which) -> openEntryInBrowser())
                .setNeutralButton("文件导入", (dialog, which) -> useFile())
                .setNegativeButton("返回网页", null).show();
    }

    private void showBrowserOptions() {
        java.util.List<String> labels = new java.util.ArrayList<>();
        java.util.List<Runnable> actions = new java.util.ArrayList<>();
        if (!examMode && PORTAL.mobileCasUrl != null) {
            labels.add("校方二维码同款入口");
            actions.add(() -> { shortcutRequested = true; confirmEntry(PORTAL.mobileCasUrl, false); });
        }
        if (PORTAL.primaryUrl != null) {
            labels.add("学校统一身份认证（WebVPN）");
            actions.add(() -> { shortcutRequested = true; confirmEntry(PORTAL.primaryUrl, false); });
        }
        if (PORTAL.teachingPortalUrl != null) {
            labels.add("教学服务综合平台（HTTPS）");
            actions.add(() -> openTeaching(PORTAL.teachingPortalUrl));
        }
        if (PORTAL.legacyTeachingPortalUrl != null) {
            labels.add("按电脑版打开教学平台（HTTP）");
            actions.add(() -> openTeaching(PORTAL.legacyTeachingPortalUrl));
            if (PORTAL.primaryUrl != null && browser != null) {
                labels.add("复制教学平台地址给 WebVPN");
                actions.add(this::copyTeachingAddress);
            }
        }
        if (!examMode && DIRECT != null) {
            labels.add("教务账号登录（备用）");
            actions.add(() -> { shortcutRequested = false; confirmEntry(DIRECT, false); });
        }
        if (browser != null) {
            labels.add(desktop ? "切回手机版并刷新" : "以电脑版刷新");
            actions.add(this::toggleDesktop);
        }
        labels.add("在系统浏览器打开");
        actions.add(this::openEntryInBrowser);
        new AlertDialog.Builder(this).setTitle("网页选项")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> actions.get(which).run()).show();
    }

    private boolean isHttpEntry(String url) {
        return PORTAL.httpHost(url) != null;
    }

    private void confirmEntry(String url, boolean finishOnCancel) {
        if (isHttpEntry(url) && !cleartextAccepted) confirmCleartext(() -> openEntry(url), finishOnCancel);
        else openEntry(url);
    }

    private void confirmCleartext(Runnable continuation, boolean finishOnCancel) {
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("打开学校 HTTP 页面")
                .setMessage("学校的教务入口使用未加密的 HTTP。登录和课表数据会经过未加密连接。")
                .setPositiveButton("继续打开", (box, which) -> {
                    cleartextAccepted = true;
                    continuation.run();
                })
                .setNegativeButton("取消", (box, which) -> { if (finishOnCancel) finish(); })
                .setOnCancelListener(box -> { if (finishOnCancel) finish(); });
        if (finishOnCancel && PORTAL.primaryUrl != null) {
            dialog.setNeutralButton("选择其他方式", (box, which) -> showBrowserOptions());
        }
        dialog.show();
    }

    private void toggleDesktop() {
        if (browser == null) return;
        desktop = !desktop;
        browser.getSettings().setUserAgentString(desktop ? desktopUserAgent(mobileUserAgent) : mobileUserAgent);
        String current = browser.getUrl();
        if (failed || navigableHost(current) == null) openEntry(entry);
        else {
            browser.stopLoading();
            showLoading(current);
            // A fresh GET avoids replaying the login form when switching layouts.
            browser.loadUrl(current);
        }
    }

    static String desktopUserAgent(String mobile) {
        java.util.regex.Matcher chrome = java.util.regex.Pattern.compile("Chrome/[0-9.]+").matcher(mobile);
        if (!chrome.find()) return mobile;
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                + chrome.group() + " Safari/537.36";
    }

    private void showAddress(String value) {
        String http = PORTAL.httpHost(value);
        address.setText(http == null ? "HTTPS · " + schoolHost(value) : "HTTP（未加密） · " + http);
    }

    private String navigableHost(String value) {
        return PORTAL.navigationHost(value, cleartextAccepted);
    }

    private boolean canExtract(String value) {
        return PORTAL.canReadTimetable(value, cleartextAccepted);
    }

    private void openEntryInBrowser() {
        if (!cleartextAccepted && isHttpEntry(entry)) {
            confirmEntry(entry, false);
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(entry)).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException ignored) {
            if (failed) errorText.setText("未找到可打开教务入口的浏览器。可选择已有课表文件导入。");
            else status.setText("未找到可打开教务入口的浏览器。可选择已有课表文件导入。");
        }
    }

    private void useFile() {
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_FILE_FALLBACK, true));
        finish();
    }

    static String schoolHost(String value) {
        return PORTAL.allowedHost(value);
    }

    private TextView label(int size, int color) {
        TextView text = new TextView(this);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setPadding(dp(16), dp(3), dp(16), dp(3));
        return text;
    }

    private Button button(String text, View.OnClickListener action) {
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        button.setText(text);
        button.setMinHeight(dp(48));
        button.setMinWidth(dp(56));
        button.setTextColor(new ColorStateList(
                new int[][] {new int[] {-android.R.attr.state_enabled}, new int[0]},
                new int[] {0xff6f7b90, ACCENT}));
        button.setOnClickListener(action);
        return button;
    }

    private Button outlinedButton(String text, boolean primary, View.OnClickListener action) {
        Button button = button(text, action);
        button.setAllCaps(false);
        button.setTextColor(primary ? Color.WHITE : ACCENT);
        button.setPadding(dp(6), dp(8), dp(6), dp(8));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(primary ? 0x30ffffff : 0x25274dc6),
                frame(primary ? ACCENT : Color.WHITE, primary ? ACCENT : 0xff91a7da), null));
        return button;
    }

    private GradientDrawable frame(int fill, int border) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(9));
        shape.setStroke(dp(1), border);
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override public void onBackPressed() {
        if (browser != null && !failed && browser.canGoBack()) {
            shortcutRequested = false;
            browser.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override protected void onDestroy() {
        pageProbe++;
        ui.removeCallbacks(loadTimeout);
        if (shortcut != null) shortcut.cancel();
        if (exporter != null) exporter.close();
        if (exams != null) exams.cancel();
        if (browser != null) {
            browser.stopLoading();
            browser.clearHistory();
            browser.clearCache(true);
            ((LinearLayout) browser.getParent()).removeView(browser);
            browser.destroy();
            browser = null;
            if (!isChangingConfigurations()) {
                CookieManager cookies = CookieManager.getInstance();
                cookies.removeAllCookies(removed -> cookies.flush());
                WebStorage.getInstance().deleteAllData();
            }
        }
        super.onDestroy();
    }
}
