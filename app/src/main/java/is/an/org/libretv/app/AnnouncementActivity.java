package is.an.org.libretv.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 公告页。
 *
 * 配色完全对齐 LibreTV 原版深色主题（从 .next/static/css 提取）：
 *   bg      linear-gradient(180deg, #0B101A, #141C29)
 *   card    #0D141F
 *   chip    #16202E
 *   line    #223045
 *   content #E6F2FF
 *   muted   #8599B2
 *   faint   #7A8CA6
 *   accent  #00B8E6
 *   danger  #DC2626
 */
public class AnnouncementActivity extends Activity {

    // ---- 原版主题色 ----
    private static final int C_BG_TOP   = 0xFF0B101A;
    private static final int C_BG_BOT   = 0xFF141C29;
    private static final int C_CARD     = 0xFF0D141F;
    private static final int C_CHIP     = 0xFF16202E;
    private static final int C_LINE     = 0xFF223045;
    private static final int C_CONTENT  = 0xFFE6F2FF;
    private static final int C_MUTED    = 0xFF8599B2;
    private static final int C_FAINT    = 0xFF7A8CA6;
    private static final int C_ACCENT   = 0xFF00B8E6;
    private static final int C_DANGER   = 0xFFDC2626;

    private static final String REPO_URL = "https://github.com/LibreSpark/LibreTV";

    /** 由启动流程拉起时为 true，关闭后直接进主界面 */
    public static final String EXTRA_FROM_LAUNCH = "from_launch";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{ C_BG_TOP, C_BG_BOT });
        root.setBackground(bg);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        // 平板适配：内容最大宽度限制在 720dp，居中显示
        int pad = dp(20);
        col.setPadding(pad, dp(28), pad, dp(28));
        int maxW = dp(720);
        if (getResources().getDisplayMetrics().widthPixels > maxW) {
            col.setMinimumWidth(maxW);
        }

        // ===== 标题行 =====
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("LibreTV");
        title.setTextColor(C_CONTENT);
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleRow.addView(title);

        TextView ver = new TextView(this);
        ver.setText("  v1.0");
        ver.setTextColor(C_ACCENT);
        ver.setTextSize(15);
        ver.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lpVer = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpVer.leftMargin = dp(4);
        titleRow.addView(ver, lpVer);
        col.addView(titleRow);

        TextView sub = new TextView(this);
        sub.setText("本地版 · 更新公告");
        sub.setTextColor(C_FAINT);
        sub.setTextSize(13);
        LinearLayout.LayoutParams lpSub = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpSub.topMargin = dp(4);
        lpSub.bottomMargin = dp(20);
        col.addView(sub, lpSub);

        // ===== 卡片：本版亮点 =====
        col.addView(card("本版更新内容 v1.0",
                new String[]{
                        "内置运行环境，无需服务器即可使用",
                        "底部「点播 / 直播」一键切换",
                        "视频播放支持全屏（横屏沉浸式）",
                        "适配平板：界面按屏幕宽度自动缩放",
                        "适配 Android 15 / 16（含全面屏手势区）",
                        "优化直播播放：修复部分频道有声音无画面",
                        "内置 7 条点播源，开箱即可搜索",
                        "内置 2 条直播源，支持 HLS / FLV 播放",
                        "支持片源测速换源、自动连播、片头片尾跳过",
                        "观看进度、搜索记录本地保存",
                        "退出 App 时自动清理片源缓存，不占用空间"
                }, true));

        // ===== 卡片：怎么看直播 =====
        col.addView(card("怎么看直播",
                new String[]{
                        "打开 App 后，点底部中间的「直播」标签",
                        "按分组标签筛选频道，或直接搜索台名",
                        "点频道即播，支持 HLS 与 HTTP-FLV",
                        "点播放器右下角全屏按钮可横屏放大",
                        "直连失败会自动走代理通道重试",
                        "频道可收藏，订阅可导出为 M3U 给 VLC 用"
                }, false));

        // ===== 卡片：内置源清单 =====
        col.addView(card("内置点播源",
                new String[]{
                        "暴风资源", "量子资源", "红牛资源", "光速资源",
                        "非凡资源", "魔都资源", "极速资源"
                }, false));

        col.addView(card("内置直播源",
                new String[]{
                        "IPTV-中国（iptv-org，约 160 个频道）",
                        "中国IPTV（ChinaIPTV，约 70 个频道）"
                }, false));

        // ===== 卡片：说明 =====
        col.addView(card("使用说明",
                new String[]{
                        "打开即用，无需填写任何服务器地址",
                        "首页可切换豆瓣 / Bangumi / 热榜推荐",
                        "设置 → 源管理 可自行增删点播源与直播源",
                        "源失效时可在 App 内删除，或换用其他源"
                }, false));

        // ===== 原版仓库 =====
        col.addView(originCard());

        // ===== 反馈渠道 =====
        col.addView(feedbackCard());

        // ===== 免责 =====
        TextView disc = new TextView(this);
        disc.setText("本应用仅聚合第三方公开接口，不存储、不制作任何视频内容。\n内容合法性由对应数据源负责。");
        disc.setTextColor(C_FAINT);
        disc.setTextSize(11);
        disc.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams lpDisc = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpDisc.topMargin = dp(18);
        col.addView(disc, lpDisc);

        // ===== 按钮 =====
        TextView btn = new TextView(this);
        btn.setText("开始使用");
        btn.setTextColor(0xFF03131A);
        btn.setTextSize(16);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(0, dp(14), 0, dp(14));
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(C_ACCENT);
        btnBg.setCornerRadius(dp(12));
        btn.setBackground(btnBg);
        btn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setResult(RESULT_OK);
                finish();
            }
        });
        LinearLayout.LayoutParams lpBtn = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpBtn.topMargin = dp(24);
        col.addView(btn, lpBtn);

        sv.addView(col);
        root.addView(sv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    /** 标题 + 条目列表的卡片 */
    private View card(String head, String[] items, boolean emphasize) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(C_CARD);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), C_LINE);
        box.setBackground(bg);
        int p = dp(16);
        box.setPadding(p, p, p, p);

        LinearLayout.LayoutParams lpBox = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpBox.bottomMargin = dp(14);
        box.setLayoutParams(lpBox);

        TextView h = new TextView(this);
        h.setText(head);
        h.setTextColor(C_CONTENT);
        h.setTextSize(16);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lpH = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpH.bottomMargin = dp(12);
        box.addView(h, lpH);

        for (String it : items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lpRow = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lpRow.bottomMargin = dp(9);
            row.setLayoutParams(lpRow);

            // 强调项用小圆点，普通项用短横线
            TextView bullet = new TextView(this);
            bullet.setText(emphasize ? "●" : "·");
            bullet.setTextColor(emphasize ? C_ACCENT : C_MUTED);
            bullet.setTextSize(emphasize ? 9 : 14);
            LinearLayout.LayoutParams lpB = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lpB.rightMargin = dp(9);
            lpB.topMargin = emphasize ? dp(4) : 0;
            row.addView(bullet, lpB);

            TextView t = new TextView(this);
            t.setText(it);
            t.setTextColor(emphasize ? C_CONTENT : C_MUTED);
            t.setTextSize(14);
            t.setLineSpacing(dp(2), 1f);
            row.addView(t, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            box.addView(row);
        }
        return box;
    }

    /** 原版仓库信息卡：可点击复制 */
    /** 反馈渠道卡片：点击跳到 GitHub Issues */
    private View feedbackCard() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(C_CHIP);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), C_LINE);
        box.setBackground(bg);
        int p = dp(16);
        box.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        box.setLayoutParams(lp);

        TextView h = new TextView(this);
        h.setText("反馈渠道");
        h.setTextColor(C_ACCENT);
        h.setTextSize(14);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lpH = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpH.bottomMargin = dp(10);
        box.addView(h, lpH);

        TextView line1 = new TextView(this);
        line1.setText("GitHub Issues");
        line1.setTextColor(C_CONTENT);
        line1.setTextSize(15);
        box.addView(line1);

        TextView url = new TextView(this);
        url.setText("github.com/yu-jian-rain/LibreTV-Android/issues");
        url.setTextColor(C_ACCENT);
        url.setTextSize(12);
        url.setPadding(0, dp(6), 0, dp(10));
        box.addView(url);

        TextView note = new TextView(this);
        note.setText("遇到 Bug、源失效或有功能建议，欢迎提交 Issue。\n点击此行打开反馈页面");
        note.setTextColor(C_FAINT);
        note.setTextSize(11);
        note.setLineSpacing(dp(2), 1f);
        box.addView(note);

        box.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    android.content.Intent i = new android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(
                                    "https://github.com/yu-jian-rain/LibreTV-Android/issues"));
                    i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Throwable ignored) {
                }
            }
        });
        return box;
    }

    private View originCard() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(C_CHIP);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), C_LINE);
        box.setBackground(bg);
        int p = dp(16);
        box.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        box.setLayoutParams(lp);

        TextView h = new TextView(this);
        h.setText("原版项目");
        h.setTextColor(C_ACCENT);
        h.setTextSize(14);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lpH = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpH.bottomMargin = dp(10);
        box.addView(h, lpH);

        TextView name = new TextView(this);
        name.setText("LibreSpark / LibreTV");
        name.setTextColor(C_CONTENT);
        name.setTextSize(15);
        box.addView(name);

        TextView url = new TextView(this);
        url.setText(REPO_URL);
        url.setTextColor(C_ACCENT);
        url.setTextSize(12);
        url.setPadding(0, dp(6), 0, dp(10));
        box.addView(url);

        TextView note = new TextView(this);
        note.setText("本项目基于原版重构，遵循 AGPL-3.0 协议。\n点按此行复制仓库地址");
        note.setTextColor(C_FAINT);
        note.setTextSize(11);
        note.setLineSpacing(dp(2), 1f);
        box.addView(note);

        box.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    ClipboardManager cm =
                            (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("LibreTV", REPO_URL));
                    Toast.makeText(AnnouncementActivity.this,
                            "仓库地址已复制", Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                }
            }
        });
        return box;
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    @Override
    public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            // 启动流程中的公告：返回键等同于「开始使用」
            setResult(RESULT_OK);
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
