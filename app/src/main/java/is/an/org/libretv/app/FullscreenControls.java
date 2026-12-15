package is.an.org.libretv.app;

/**
 * 全屏播放：控制条 3 秒无操作自动隐藏。
 *
 * ArtPlayer 在移动端默认点一下才显示控制条，但全屏时不会自动收。
 * 这里监听：
 *   - 屏幕触摸 → 显示控制条 + 重置 3 秒倒计时
 *   - 3 秒无触摸 → 给控制条加隐藏 class
 *
 * 只在全屏时生效（由 Java 侧传入 fullscreen 标志控制）。
 */
public final class FullscreenControls {

    private FullscreenControls() { }

    /** 开启全屏自动隐藏（进入全屏时调用） */
    public static String enableScript() {
        StringBuilder s = new StringBuilder();
        s.append("(function(){");
        s.append("if(window.__ltvFullHide)return;window.__ltvFullHide=1;");

        s.append("var HIDE_MS=3000;");
        s.append("var timer=null;");

        // 控制条元素（ArtPlayer 的 .art-bottom / .art-controls）
        s.append("function bar(){return document.querySelector('.art-bottom,.art-controls');}");

        s.append("function show(){");
        s.append("  var b=bar();if(!b)return;");
        s.append("  b.style.opacity='1';");
        s.append("  b.style.transition='opacity .25s';");
        s.append("  b.style.pointerEvents='auto';");
        s.append("}");

        s.append("function hide(){");
        s.append("  var b=bar();if(!b)return;");
        s.append("  b.style.opacity='0';");
        s.append("  b.style.pointerEvents='none';");
        s.append("}");

        s.append("function reset(){");
        s.append("  show();");
        s.append("  if(timer)clearTimeout(timer);");
        s.append("  timer=setTimeout(hide,HIDE_MS);");
        s.append("}");

        // 任意触摸 → 显示 + 重新计时
        s.append("document.addEventListener('touchstart',function(){reset()},true);");
        s.append("document.addEventListener('mousedown',function(){reset()},true);");
        s.append("document.addEventListener('mousemove',function(){reset()},true);");
        s.append("document.addEventListener('click',function(){reset()},true);");

        // 进入时先显示 3 秒
        s.append("setTimeout(reset,300);");

        s.append("console.log('[full] 控制条 3 秒自动隐藏已启用');");
        s.append("})();");
        return s.toString();
    }

    /** 关闭（退出全屏时调用，恢复控制条常显） */
    public static String disableScript() {
        return "(function(){"
             + "window.__ltvFullHide=0;"
             + "var b=document.querySelector('.art-bottom,.art-controls');"
             + "if(b){b.style.opacity='1';b.style.pointerEvents='auto';}"
             + "})();";
    }
}
