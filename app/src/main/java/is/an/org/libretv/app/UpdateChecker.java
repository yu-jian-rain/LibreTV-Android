package is.an.org.libretv.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 云更新：从 GitHub Releases 检查新版本。
 *
 * 流程：
 *   1. GET https://api.github.com/repos/<owner>/<repo>/releases/latest
 *   2. 比较 tag_name 与当前 versionName
 *   3. 有新版则弹窗，展示更新说明，点「前往下载」打开浏览器
 *
 * 不自动下载安装（避免 Android 安装未知来源权限的麻烦），
 * 由用户点击跳转到 Release 页面下载 APK。
 */
public final class UpdateChecker {

    private static final String TAG = "LibreTVUpdate";

    /** 仓库地址，形如 yu-jian-rain/LibreTV-Android */
    public static final String REPO = "yu-jian-rain/LibreTV-Android";

    private static final String API =
            "https://api.github.com/repos/" + REPO + "/releases/latest";

    // 与公告页一致的主题色
    private static final int C_BG     = 0xFF0B101A;
    private static final int C_CARD   = 0xFF0D141F;
    private static final int C_LINE   = 0xFF223045;
    private static final int C_CONTENT= 0xFFE6F2FF;
    private static final int C_MUTED  = 0xFF8599B2;
    private static final int C_ACCENT = 0xFF00B8E6;
    private static final int C_FAINT  = 0xFF7A8CA6;

    private static boolean sChecked = false;

    private UpdateChecker() { }

    /** App 启动后调用一次（静默检查，失败不打扰用户）。 */
    public static void checkQuietly(final Context ctx) {
        if (sChecked) return;
        sChecked = true;

        new Thread(new Runnable() {
            public void run() {
                try {
                    String cur = currentVersion(ctx);
                    Release rel = fetchLatest();
                    if (rel == null) return;
                    if (!isNewer(rel.tag, cur)) return;

                    // 必须用 Activity 的 context 弹窗；application context 无窗口 token
                    final String curF = cur;
                    new Handler(Looper.getMainLooper()).post(new Runnable() {
                        public void run() {
                            if (ctx instanceof android.app.Activity) {
                                android.app.Activity a = (android.app.Activity) ctx;
                                if (a.isFinishing() || a.isDestroyed()) return;
                            }
                            showDialog(ctx, curF, rel);
                        }
                    });
                } catch (Throwable t) {
                    // 网络失败静默忽略
                    android.util.Log.i(TAG, "检查更新失败: " + t);
                }
            }
        }, "update-check").start();
    }

    private static String currentVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName;
        } catch (Throwable t) {
            return "1.0";
        }
    }

    private static class Release {
        String tag;
        String name;
        String notes;
        String htmlUrl;
        String apkUrl;
        long apkSize;
    }

    private static Release fetchLatest() {
        HttpURLConnection c = null;
        try {
            URL u = new URL(API);
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "LibreTVApp");
            int code = c.getResponseCode();
            if (code != 200) return null;

            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();

            JSONObject j = new JSONObject(sb.toString());
            Release rel = new Release();
            rel.tag = j.optString("tag_name", "");
            rel.name = j.optString("name", rel.tag);
            rel.notes = j.optString("body", "");
            rel.htmlUrl = j.optString("html_url", "");

            // 找 APK 资产
            JSONArray assets = j.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    String name = a.optString("name", "");
                    if (name.endsWith(".apk")) {
                        rel.apkUrl = a.optString("browser_download_url", "");
                        rel.apkSize = a.optLong("size", 0);
                        break;
                    }
                }
            }
            return rel;
        } catch (Throwable t) {
            android.util.Log.i(TAG, "fetch 失败: " + t);
            return null;
        } finally {
            if (c != null) try { c.disconnect(); } catch (Throwable ignored) { }
        }
    }

    /** 语义化比较：1.2 > 1.0 */
    private static boolean isNewer(String remote, String local) {
        if (remote == null || local == null) return false;
        int[] a = parse(remote);
        int[] b = parse(local);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static int[] parse(String v) {
        String s = v.replaceAll("^[vV]", "");
        String[] parts = s.split("\\.");
        int[] r = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try { r[i] = Integer.parseInt(parts[i].replaceAll("[^0-9].*$", "")); }
            catch (Throwable t) { r[i] = 0; }
        }
        return r;
    }

    // ---------------------------------------------------------------- 弹窗

    /**
     * 自绘深色弹窗（不使用 AlertDialog 的默认浅色背景），
     * 配色与原版一致：bg #0B101A / card #0D141F / line #223045 / accent #00B8E6。
     */
    private static void showDialog(final Context ctx, String cur, final Release rel) {
        try {
            final android.app.Dialog dlg = new android.app.Dialog(ctx);
            dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

            // 根容器：18dp 圆角深色卡片
            LinearLayout box = new LinearLayout(ctx);
            box.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(C_BG);
            bg.setCornerRadius(dp(ctx, 14));
            bg.setStroke(dp(ctx, 1), C_LINE);
            box.setBackground(bg);
            int p = dp(ctx, 20);
            box.setPadding(p, p, p, p);

            // 标题
            TextView title = new TextView(ctx);
            title.setText("发现新版本");
            title.setTextColor(C_CONTENT);
            title.setTextSize(17);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            box.addView(title);

            // 版本号
            TextView ver = new TextView(ctx);
            ver.setText(cur + "  →  " + rel.tag);
            ver.setTextColor(C_ACCENT);
            ver.setTextSize(14);
            ver.setPadding(0, dp(ctx, 6), 0, dp(ctx, 12));
            box.addView(ver);

            // 分隔线
            View line = new View(ctx);
            line.setBackgroundColor(C_LINE);
            LinearLayout.LayoutParams lpLine = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1) / 2));
            box.addView(line, lpLine);

            // 更新内容
            TextView notes = new TextView(ctx);
            String body = rel.notes == null ? "" : rel.notes.trim();
            if (body.length() > 600) body = body.substring(0, 600) + "…";
            notes.setText(body.length() == 0 ? "（无更新说明）" : body);
            notes.setTextColor(C_CONTENT);
            notes.setTextSize(13);
            notes.setLineSpacing(dp(ctx, 2), 1f);
            LinearLayout.LayoutParams lpNotes = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lpNotes.topMargin = dp(ctx, 12);
            lpNotes.bottomMargin = dp(ctx, 4);
            box.addView(notes, lpNotes);

            // 安装包大小
            if (rel.apkSize > 0) {
                TextView sz = new TextView(ctx);
                sz.setText("安装包大小：" + (rel.apkSize / 1024 / 1024) + " MB");
                sz.setTextColor(C_MUTED);
                sz.setTextSize(11);
                LinearLayout.LayoutParams lpSz = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                lpSz.topMargin = dp(ctx, 6);
                box.addView(sz, lpSz);
            }

            // 按钮行
            LinearLayout bar = new LinearLayout(ctx);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(0, dp(ctx, 18), 0, 0);

            TextView btnLater = makeButton(ctx, "暂不更新", false);
            btnLater.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { dlg.dismiss(); }
            });

            TextView btnDown = makeButton(ctx, "前往下载", true);
            btnDown.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    dlg.dismiss();
                    openUrl(ctx, rel.apkUrl.length() > 0 ? rel.apkUrl : rel.htmlUrl);
                }
            });

            LinearLayout.LayoutParams lpBtn = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            bar.addView(btnLater, lpBtn);
            LinearLayout.LayoutParams lpBtn2 = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lpBtn2.leftMargin = dp(ctx, 10);
            bar.addView(btnDown, lpBtn2);

            box.addView(bar);

            dlg.setContentView(box);
            // 窗口：去圆角阴影、深色背景，宽度约 90%
            android.view.Window w = dlg.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
                w.setLayout((int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.88),
                        ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            dlg.show();
        } catch (Throwable t) {
            android.util.Log.i(TAG, "弹窗失败: " + t);
        }
    }

    /** 深色弹窗内的按钮：主按钮实心 accent，副按钮描边 */
    private static TextView makeButton(Context ctx, String text, boolean primary) {
        TextView b = new TextView(ctx);
        b.setText(text);
        b.setTextSize(14);
        b.setGravity(Gravity.CENTER);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(dp(ctx, 8), dp(ctx, 11), dp(ctx, 8), dp(ctx, 11));

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(ctx, 10));
        if (primary) {
            bg.setColor(C_ACCENT);
            b.setTextColor(0xFF03131A);
        } else {
            bg.setColor(0x00000000);
            bg.setStroke(dp(ctx, 1), C_LINE);
            b.setTextColor(C_CONTENT);
        }
        b.setBackground(bg);
        return b;
    }

    private static void openUrl(Context ctx, String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable ignored) { }
    }

    private static int dp(Context ctx, int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                ctx.getResources().getDisplayMetrics());
    }
}
