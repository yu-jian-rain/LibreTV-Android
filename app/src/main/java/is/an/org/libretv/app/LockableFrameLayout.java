package is.an.org.libretv.app;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.FrameLayout;

/**
 * 全屏容器：锁屏时在 dispatchTouchEvent 层截住所有触摸事件。
 *
 * 为什么不靠遮罩 View：
 *   Android 的触摸分发是「从最上层子 View 往下找」，遮罩放哪一层都可能
 *   被 WebView 的 SurfaceView 抢走触摸（SurfaceView 有独立的 surface）。
 *   唯一可靠的做法是在 ViewGroup 分发的入口直接返回 true，根本不分发下去。
 *
 * 锁定时：
 *   - 触摸落在「解锁按钮」上 → 正常交给按钮处理（能解锁）
 *   - 其他任何位置 → 直接消费掉，不往下分发
 */
public class LockableFrameLayout extends FrameLayout {

    private boolean locked = false;
    private android.view.View unlockBtn;
    private Runnable onLockedTouch;   // 锁定时点击其他位置的提示回调

    public LockableFrameLayout(Context c) {
        super(c);
    }

    public void setLocked(boolean v) { this.locked = v; }
    public boolean isLocked() { return locked; }

    /** 指定解锁按钮（锁定时只有它能收到触摸） */
    public void setUnlockButton(android.view.View b) { this.unlockBtn = b; }

    /** 锁定时点到其他位置的回调（用来弹提示） */
    public void setOnLockedTouch(Runnable r) { this.onLockedTouch = r; }

    private boolean hitUnlock(float x, float y) {
        if (unlockBtn == null) return false;
        int[] loc = new int[2];
        unlockBtn.getLocationOnScreen(loc);
        float bx = loc[0], by = loc[1];
        float br = bx + unlockBtn.getWidth(), bb = by + unlockBtn.getHeight();
        // 用屏幕坐标换算：本 View 也在屏幕坐标里
        int[] myLoc = new int[2];
        getLocationOnScreen(myLoc);
        float sx = x + myLoc[0], sy = y + myLoc[1];
        return sx >= bx - 8 && sx <= br + 8 && sy >= by - 8 && sy <= bb + 8;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (!locked) {
            return super.dispatchTouchEvent(ev);
        }
        // 锁定时：只有解锁按钮能收到触摸
        if (hitUnlock(ev.getX(), ev.getY())) {
            return unlockBtn.dispatchTouchEvent(ev);
        }
        if (ev.getAction() == MotionEvent.ACTION_DOWN && onLockedTouch != null) {
            onLockedTouch.run();
        }
        return true;   // 消费掉，绝对不往下传
    }
}
