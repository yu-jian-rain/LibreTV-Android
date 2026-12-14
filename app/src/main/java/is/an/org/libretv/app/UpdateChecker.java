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
    private static final int C_CARD   = 0xFF0D141F;
    private static final int C_LINE   = 0xFF223045;
    private static final int C_CONTENT= 0xFFE6F2FF;
    private static final int C_MUTED  = 0xFF8599B2;
    private static final int C_ACCENT = 0xFF00B8E6;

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

                    final Context app = ctx.getApplicationContext();
                    final String curF = cur;
                    new Handler(Looper.getMainLooper()).post(new Runnable() {
                        public void run() {
                            showDialog(app, curF, rel);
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

    private static void showDialog(final Context ctx, String cur, final Release rel) {
        try {
            LinearLayout box = new LinearLayout(ctx);
            box.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(C_CARD);
            bg.setCornerRadius(dp(ctx, 14));
            box.setBackground(bg);
            int p = dp(ctx, 18);
            box.setPadding(p, p, p, p);

            TextView title = new TextView(ctx);
            title.setText("发现新版本");
            title.setTextColor(C_CONTENT);
            title.setTextSize(17);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            box.addView(title);

            TextView ver = new TextView(ctx);
            ver.setText(cur + "  →  " + rel.tag);
            ver.setTextColor(C_ACCENT);
            ver.setTextSize(14);
            ver.setPadding(0, dp(ctx, 6), 0, dp(ctx, 12));
            box.addView(ver);

            TextView notes = new TextView(ctx);
            String body = rel.notes == null ? "" : rel.notes.trim();
            if (body.length() > 600) body = body.substring(0, 600) + "…";
            notes.setText(body.length() == 0 ? "（无更新说明）" : body);
            notes.setTextColor(C_MUTED);
            notes.setTextSize(13);
            notes.setLineSpacing(dp(ctx, 2), 1f);
            box.addView(notes);

            if (rel.apkSize > 0) {
                TextView sz = new TextView(ctx);
                sz.setText("安装包大小：" + (rel.apkSize / 1024 / 1024) + " MB");
                sz.setTextColor(C_MUTED);
                sz.setTextSize(12);
                sz.setPadding(0, dp(ctx, 10), 0, 0);
                box.addView(sz);
            }

            new AlertDialog.Builder(ctx)
                    .setView(box)
                    .setPositiveButton("前往下载", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            openUrl(ctx, rel.apkUrl.length() > 0 ? rel.apkUrl : rel.htmlUrl);
                        }
                    })
                    .setNeutralButton("查看发布页", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            openUrl(ctx, rel.htmlUrl);
                        }
                    })
                    .setNegativeButton("暂不更新", null)
                    .show();
        } catch (Throwable t) {
            android.util.Log.i(TAG, "弹窗失败: " + t);
        }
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
