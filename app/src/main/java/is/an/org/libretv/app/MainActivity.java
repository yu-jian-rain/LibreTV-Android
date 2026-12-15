package is.an.org.libretv.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 内置服务端版主界面。
 *
 * v1.5 变更：
 *  - 实现 onShowCustomView / onHideCustomView，视频全屏可用
 *  - 全屏时进入沉浸式（隐藏状态栏与导航栏），适配刘海屏
 *  - 适配平板：底部栏高度、字号按屏幕宽度比例缩放
 *  - 适配 Android 15/16：targetSdk 35，处理 edge-to-edge 强制启用的 insets
 */
public class MainActivity extends Activity {

    private static final String TAG = "LibreTVMain";
    private static final int REQ_ANNOUNCE = 1001;

    // 原版主题色
    private static final int C_BG       = 0xFF0B101A;
    private static final int C_CARD     = 0xFF0D141F;
    private static final int C_ACCENT   = 0xFF00B8E6;
    private static final int C_MUTED    = 0xFF8599B2;

    private FrameLayout root;
    private WebView web;
    private View splash;
    private TextView splashText;
    private TextView tabVod;
    private TextView tabLive;
    private boolean isLive = false;
    private boolean booting = false;

    /** 全屏视频容器与当前全屏视图 */
    private FrameLayout fullscreenContainer;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private boolean isFullscreen = false;

    private final Handler ui = new Handler(Looper.getMainLooper());

    // ---------------------------------------------------------------- 生命周期

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // Android 15+ (API 35) 强制 edge-to-edge，需自行处理 insets
        applyEdgeToEdge();

        try {
            if (Build.VERSION.SDK_INT >= 19) {
                WebView.setWebContentsDebuggingEnabled(true);
            }
        } catch (Throwable ignored) { }

        Intent ann = new Intent(this, AnnouncementActivity.class);
        ann.putExtra(AnnouncementActivity.EXTRA_FROM_LAUNCH, true);
        startActivityForResult(ann, REQ_ANNOUNCE);

        // 云更新：启动后静默检查 GitHub Releases
        UpdateChecker.checkQuietly(this);
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == REQ_ANNOUNCE && root == null) {
            buildUi();
            boot();
        }
    }

    /** Android 15+ 全屏内容延伸到状态栏下面，需要手动留出安全区 */
    private void applyEdgeToEdge() {
        if (Build.VERSION.SDK_INT >= 35) {
            try {
                getWindow().setDecorFitsSystemWindows(false);
            } catch (Throwable ignored) { }
        }
    }

    // ---------------------------------------------------------------- UI 构建

    /** 平板判定：最短边 >= 600dp */
    private boolean isTablet() {
        int sw = getResources().getConfiguration().smallestScreenWidthDp;
        return sw >= 600;
    }

    private int barHeightDp() {
        return isTablet() ? 64 : 56;
    }

    private int tabTextSizeSp() {
        return isTablet() ? 17 : 15;
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(C_BG);

        web = new WebView(this);
        web.setBackgroundColor(C_BG);
        web.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams lpWeb = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lpWeb.bottomMargin = dp(barHeightDp());
        root.addView(web, lpWeb);

        FrameLayout.LayoutParams lpBar = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(barHeightDp()));
        lpBar.gravity = Gravity.BOTTOM;
        root.addView(buildBottomBar(), lpBar);

        splash = buildSplash();
        root.addView(splash, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        applySystemBarInsets();
        configureWeb();
    }

    /** 适配 Android 15/16 的 edge-to-edge：底部栏避开导航手势区 */
    private void applySystemBarInsets() {
        if (Build.VERSION.SDK_INT < 21) return;
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bi =
                            insets.getInsets(WindowInsets.Type.systemBars()
                                    | WindowInsets.Type.displayCutout());
                    bottom = bi.bottom;
                    // 顶部状态栏只在非全屏时留白
                    if (!isFullscreen && root.getPaddingTop() != bi.top) {
                        root.setPadding(0, bi.top, 0, 0);
                    } else if (isFullscreen) {
                        root.setPadding(0, 0, 0, 0);
                    }
                } else {
                    bottom = insets.getSystemWindowInsetBottom();
                }
                // 底部栏抬到导航区之上
                View bar = root.getChildAt(1);
                if (bar != null && !isFullscreen) {
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) bar.getLayoutParams();
                    if (lp.bottomMargin != bottom) {
                        lp.bottomMargin = bottom;
                        lp.height = dp(barHeightDp());
                        bar.setLayoutParams(lp);
                    }
                }
                return insets;
            }
        });
    }

    private View buildBottomBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(C_CARD);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        tabVod = buildTab("点播", true);
        tabLive = buildTab("直播", false);

        LinearLayout.LayoutParams lpTab = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        bar.addView(tabVod, lpTab);
        bar.addView(tabLive, lpTab);

        tabVod.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { switchTab(false); }
        });
        tabLive.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { switchTab(true); }
        });
        return bar;
    }

    private TextView buildTab(String label, boolean active) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(tabTextSizeSp());
        t.setGravity(Gravity.CENTER);
        t.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setTextColor(active ? C_ACCENT : C_MUTED);
        return t;
    }

    private void switchTab(boolean toLive) {
        if (isLive == toLive) return;
        isLive = toLive;
        applyTabStyle(tabVod, !toLive);
        applyTabStyle(tabLive, toLive);
        if (splash != null) splash.setVisibility(View.GONE);
        if (web != null) {
            web.setVisibility(View.VISIBLE);
            web.loadUrl(NodeService.BASE_URL + (toLive ? "/live" : "/"));
        }
    }

    private void applyTabStyle(TextView t, boolean active) {
        if (t == null) return;
        t.setTextColor(active ? C_ACCENT : C_MUTED);
        t.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private View buildSplash() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setBackgroundColor(C_BG);
        ll.setGravity(Gravity.CENTER);

        TextView logo = new TextView(this);
        logo.setText("LibreTV");
        logo.setTextColor(0xFFE6F2FF);
        logo.setTextSize(isTablet() ? 40 : 30);
        logo.setGravity(Gravity.CENTER);
        ll.addView(logo);

        splashText = new TextView(this);
        splashText.setText("正在启动本地服务…");
        splashText.setTextColor(C_MUTED);
        splashText.setTextSize(isTablet() ? 15 : 13);
        splashText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        ll.addView(splashText, lp);

        ProgressBar pb = new ProgressBar(this);
        LinearLayout.LayoutParams lpPb = new LinearLayout.LayoutParams(dp(36), dp(36));
        lpPb.topMargin = dp(20);
        ll.addView(pb, lpPb);
        return ll;
    }

    // ---------------------------------------------------------------- WebView

    private void configureWeb() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "")
                + " LibreTVApp/1.0");

        // 播放相关
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        web.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        if (Build.VERSION.SDK_INT >= 26) {
            try { s.setSafeBrowsingEnabled(false); } catch (Throwable ignored) { }
        }

        if (Build.VERSION.SDK_INT >= 21) {
            CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        }
        CookieManager.getInstance().setAcceptCookie(true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (u.startsWith("http://") || u.startsWith("https://")) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
                } catch (Exception ignored) { }
                return true;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (web.getVisibility() != View.VISIBLE) {
                    web.setVisibility(View.VISIBLE);
                    if (splash != null) splash.setVisibility(View.GONE);
                }
                web.evaluateJavascript(PlaybackBoost.script(), null);
                // 主页精简：只留搜索
                web.evaluateJavascript(HomeSlim.script(), null);

                boolean nowLive = url != null && url.contains("/live");
                if (nowLive != isLive) {
                    isLive = nowLive;
                    applyTabStyle(tabVod, !nowLive);
                    applyTabStyle(tabLive, nowLive);
                }
            }

            @Override
            public void onReceivedSslError(WebView v, SslErrorHandler h,
                                           android.net.http.SslError e) {
                h.proceed();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest req) {
                runOnUiThread(new Runnable() {
                    public void run() { req.grant(req.getResources()); }
                });
            }

            // ===== 全屏视频：核心实现 =====
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                Log.i(TAG, "onShowCustomView 进入全屏");
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                isFullscreen = true;

                // 全屏容器盖住一切（含底部栏）
                if (fullscreenContainer == null) {
                    fullscreenContainer = new FrameLayout(MainActivity.this);
                    fullscreenContainer.setBackgroundColor(0xFF000000);
                }
                fullscreenContainer.removeAllViews();
                fullscreenContainer.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

                root.addView(fullscreenContainer, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

                // 隐藏底部栏与系统栏
                View bar = root.getChildAt(1);
                if (bar != null) bar.setVisibility(View.GONE);
                applyImmersive(true);
                // 全屏：强制横屏（无视系统方向锁定）
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
                // 添加全屏锁定按钮
                showLockButton(true);
                // 控制条 3 秒自动隐藏
                web.evaluateJavascript(FullscreenControls.enableScript(), null);
            }

            @Override
            public void onHideCustomView() {
                Log.i(TAG, "onHideCustomView 退出全屏");
                exitFullscreenInternal();
            }

            @Override
            public Bitmap getDefaultVideoPoster() {
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }

            @Override
            public View getVideoLoadingProgressView() {
                ProgressBar pb = new ProgressBar(MainActivity.this);
                FrameLayout wrap = new FrameLayout(MainActivity.this);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(48), dp(48));
                lp.gravity = Gravity.CENTER;
                wrap.addView(pb, lp);
                return wrap;
            }
        });

        web.setDownloadListener(new DownloadListener() {
            public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    Toast.makeText(MainActivity.this, "已交给系统下载", Toast.LENGTH_SHORT).show();
                } catch (Exception ex) {
                    Toast.makeText(MainActivity.this, "无法下载: " + ex, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    // ---------------------------------------------------------------- 全屏

    private void exitFullscreenInternal() {
        isFullscreen = false;
        showLockButton(false);
        if (fullscreenContainer != null) {
            fullscreenContainer.removeAllViews();
            try { root.removeView(fullscreenContainer); } catch (Throwable ignored) { }
        }
        customView = null;
        if (customViewCallback != null) {
            try { customViewCallback.onCustomViewHidden(); } catch (Throwable ignored) { }
            customViewCallback = null;
        }
        View bar = root.getChildAt(1);
        if (bar != null) bar.setVisibility(View.VISIBLE);
        applyImmersive(false);
        // 退出全屏：恢复竖屏（固定竖屏，不随传感器乱转）
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        // 恢复控制条常显
        if (web != null) {
            try { web.evaluateJavascript(FullscreenControls.disableScript(), null); }
            catch (Throwable ignored) { }
        }
    }

    // ---------------------------------------------------------------- 全屏锁定

    /** 全屏锁定按钮：屏幕中间偏右，锁住后屏蔽触摸防误触进度条 */
    private TextView lockBtn;
    private boolean screenLocked = false;

    private void showLockButton(boolean show) {
        if (fullscreenContainer == null) return;
        if (!show) {
            if (lockBtn != null) {
                try { fullscreenContainer.removeView(lockBtn); } catch (Throwable ignored) { }
            }
            screenLocked = false;
            return;
        }
        if (lockBtn == null) {
            lockBtn = new TextView(this);
            lockBtn.setText("锁");
            lockBtn.setTextColor(0xFFFFFFFF);
            lockBtn.setTextSize(16);
            lockBtn.setGravity(Gravity.CENTER);
            lockBtn.setTypeface(Typeface.DEFAULT_BOLD);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(0x99000000);
            lockBtn.setBackground(bg);
            lockBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { toggleScreenLock(); }
            });
        }
        // 位置：屏幕中间偏右
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(44), dp(44));
        lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        lp.rightMargin = dp(12);
        fullscreenContainer.addView(lockBtn, lp);
    }

    private void toggleScreenLock() {
        screenLocked = !screenLocked;
        if (screenLocked) {
            lockBtn.setText("已锁");
            lockBtn.setTextSize(11);
            // 全屏透明遮罩：吃掉所有触摸，防止误触进度条
            if (touchShield == null) {
                touchShield = new View(this);
                touchShield.setBackgroundColor(0x00000000);
                touchShield.setOnTouchListener(new View.OnTouchListener() {
                    public boolean onTouch(View v, android.view.MotionEvent ev) {
                        return true;   // 消费掉，不透传
                    }
                });
            }
            // 加到按钮下面一层（index 0），否则会盖住解锁按钮
            fullscreenContainer.addView(touchShield, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            // 按钮提到最上层
            if (lockBtn != null) {
                try {
                    fullscreenContainer.removeView(lockBtn);
                    fullscreenContainer.addView(lockBtn);
                } catch (Throwable ignored) { }
            }
            Toast.makeText(this, "已锁定屏幕，点右侧按钮解锁", Toast.LENGTH_SHORT).show();
        } else {
            lockBtn.setText("锁");
            if (touchShield != null) {
                try { fullscreenContainer.removeView(touchShield); } catch (Throwable ignored) { }
            }
        }
    }

    private View touchShield;

    /** 沉浸式：隐藏/恢复状态栏与导航栏（兼容 Android 15/16） */
    private void applyImmersive(boolean on) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                WindowInsetsController c = getWindow().getInsetsController();
                if (c != null) {
                    if (on) {
                        c.hide(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                        c.setSystemBarsBehavior(
                                WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    } else {
                        c.show(WindowInsets.Type.systemBars());
                        c.setSystemBarsBehavior(
                                WindowInsetsController.BEHAVIOR_DEFAULT);
                    }
                }
                return;
            } catch (Throwable ignored) { }
        }
        // 老版本兜底
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                  | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                  | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                  | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                  | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                  | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
    }

    // ---------------------------------------------------------------- 启动

    private void boot() {
        if (booting) return;
        booting = true;

        if (!isNetworkAvailable()) {
            Toast.makeText(this, R.string.err_no_net, Toast.LENGTH_LONG).show();
        }

        new Thread(new Runnable() {
            public void run() {
                try {
                    NodeService.startService(MainActivity.this);
                } catch (Throwable t) {
                    ui.post(new Runnable() {
                        public void run() { showFailure("无法启动本地服务进程"); }
                    });
                    return;
                }

                long deadline = System.currentTimeMillis() + 120000;
                boolean ok = false;
                while (System.currentTimeMillis() < deadline) {
                    if (NodeService.probe(500)) { ok = true; break; }
                    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
                }

                final boolean ready = ok;
                ui.post(new Runnable() {
                    public void run() {
                        booting = false;
                        if (ready) onServerReady();
                        else showFailure("本地服务 2 分钟内未就绪");
                    }
                });
            }
        }, "wait-server").start();
    }

    private void onServerReady() {
        if (splashText != null) splashText.setText("正在进入…");
        injectSessionThenLoad(new Runnable() {
            public void run() { web.loadUrl(NodeService.BASE_URL + "/"); }
        });
    }

    private void injectSessionThenLoad(final Runnable then) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    java.net.URL u = new java.net.URL(NodeService.BASE_URL + "/api/auth");
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) u.openConnection();
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    c.setRequestProperty("Content-Type", "application/json");
                    String body = "{\"password\":\"" + NodeService.LOCAL_PASSWORD + "\"}";
                    c.getOutputStream().write(body.getBytes("UTF-8"));
                    c.getOutputStream().close();
                    String setCookie = c.getHeaderField("Set-Cookie");
                    c.disconnect();
                    if (setCookie != null) {
                        String pair = setCookie.split(";")[0];
                        if (pair.startsWith("ltv_session=")) {
                            CookieManager.getInstance().setCookie(NodeService.BASE_URL, pair);
                        }
                    }
                } catch (Throwable ignored) { }
                CookieManager.getInstance().flush();
                ui.post(then);
            }
        }).start();
    }

    private void showFailure(String reason) {
        if (splash != null) splash.setVisibility(View.GONE);
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setBackgroundColor(C_BG);
        ll.setGravity(Gravity.CENTER);
        ll.setPadding(dp(28), dp(28), dp(28), dp(28));

        TextView t = new TextView(this);
        t.setText("本地服务启动失败");
        t.setTextColor(0xFFE6F2FF);
        t.setTextSize(isTablet() ? 22 : 18);
        t.setGravity(Gravity.CENTER);
        ll.addView(t);

        TextView d = new TextView(this);
        d.setText(reason);
        d.setTextColor(C_MUTED);
        d.setTextSize(12);
        d.setGravity(Gravity.CENTER);
        d.setPadding(dp(24), dp(12), dp(24), dp(20));
        ll.addView(d);

        TextView btn = new TextView(this);
        btn.setText("重试");
        btn.setTextColor(0xFF03131A);
        btn.setTextSize(16);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(32), dp(12), dp(32), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(C_ACCENT);
        bg.setCornerRadius(dp(10));
        btn.setBackground(bg);
        btn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { recreate(); }
        });
        ll.addView(btn);

        root.removeAllViews();
        root.addView(ll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private boolean isNetworkAvailable() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Exception e) {
            return true;
        }
    }

    // ---------------------------------------------------------------- 按键

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            // 全屏时先退出全屏
            if (isFullscreen) {
                exitFullscreenInternal();
                return true;
            }
            if (web != null && web.canGoBack()) {
                web.goBack();
                return true;
            }
            showExitDialog();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void showExitDialog() {
        new AlertDialog.Builder(this)
                .setTitle("LibreTV")
                .setItems(new String[]{ "刷新", "关于 / 更新公告", "反馈问题", "退出" },
                        new android.content.DialogInterface.OnClickListener() {
                            public void onClick(android.content.DialogInterface d, int w) {
                                if (w == 0) {
                                    web.loadUrl(NodeService.BASE_URL + "/");
                                } else if (w == 1) {
                                    startActivity(new Intent(MainActivity.this,
                                            AnnouncementActivity.class));
                                } else if (w == 2) {
                                    openFeedback();
                                } else {
                                    finish();
                                }
                            }
                        })
                .show();
    }

    /** 反馈问题：跳到 GitHub Issues 列表 */
    private void openFeedback() {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/yu-jian-rain/LibreTV-Android/issues"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开浏览器", Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------- 旋转与销毁

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // 全屏状态下不重建，避免播放中断
        Log.i(TAG, "配置变化: orientation=" + newConfig.orientation
                + " sw=" + newConfig.smallestScreenWidthDp);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            try { WebStorageGuard.clearOnExit(web); } catch (Throwable ignored) { }
        }
        final WebView w = web;
        web = null;
        if (w != null) {
            new Thread(new Runnable() {
                public void run() {
                    try { Thread.sleep(500); } catch (InterruptedException ignored) { }
                    ui.post(new Runnable() {
                        public void run() {
                            try {
                                root.removeView(w);
                                w.destroy();
                            } catch (Throwable ignored) { }
                        }
                    });
                }
            }, "exit-cleanup").start();
        }
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }
}
