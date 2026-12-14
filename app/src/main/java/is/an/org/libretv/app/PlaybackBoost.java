package is.an.org.libretv.app;

/**
 * 直播播放修复：检测「有声音无画面」并自动处理。
 *
 * 根因：设备 HEVC 软解只支持 ProfileMain，
 *      而大量国内直播源用 Main10（10bit）/ High profile，
 *      解码器拒绝视频轨 → 音频正常播放，画面全黑。
 *
 * 处理策略（三级）：
 *  1) 播放 6 秒仍 videoWidth===0 → 判定视频轨解码失败
 *  2) 自动点击页面上的「换源 / 下一个源」按钮切到其他源
 *  3) 找不到换源按钮时，给出明确提示让用户手动换
 *
 * 同时修掉上一版误伤播放器的隐患：绝不动页面元素的 display。
 */
public final class PlaybackBoost {

    private PlaybackBoost() { }

    public static String script() {
        StringBuilder s = new StringBuilder();
        s.append("(function(){");
        s.append("if(window.__ltvPlayFix2)return;window.__ltvPlayFix2=1;");

        // ===== 1. 探测设备 HEVC 支持级别 =====
        s.append("var hevcMain=false,hevcMain10=false;");
        s.append("try{");
        s.append("var v=document.createElement('video');");
        s.append("hevcMain=v.canPlayType('video/mp4; codecs=\"hvc1.1.6.L93.B0\"')!=='';");
        s.append("hevcMain10=v.canPlayType('video/mp4; codecs=\"hvc1.2.4.L93.B0\"')!=='';");
        s.append("}catch(e){}");
        s.append("console.log('[fix] HEVC Main=',hevcMain,'Main10=',hevcMain10);");

        // ===== 2. 找「换源」按钮 =====
        s.append("function findSwitchBtn(){");
        s.append("var cands=document.querySelectorAll('button,a,div[role=button],span');");
        s.append("var keys=['换源','切换源','下一个源','下个源','其他源','换一个'];");
        s.append("for(var i=0;i<cands.length;i++){");
        s.append("  var el=cands[i];");
        s.append("  var t=(el.textContent||'').trim();");
        s.append("  if(t.length>10)continue;");
        s.append("  for(var k=0;k<keys.length;k++){");
        s.append("    if(t.indexOf(keys[k])>=0){");
        s.append("      var r=el.getBoundingClientRect();");
        s.append("      if(r.width>0&&r.height>0)return el;");
        s.append("    }");
        s.append("  }");
        s.append("}");
        s.append("return null;");
        s.append("}");

        // ===== 3. 提示浮层（不碰页面元素） =====
        s.append("function tip(msg){");
        s.append("try{");
        s.append("var old=document.getElementById('__ltvTip');if(old)old.remove();");
        s.append("var d=document.createElement('div');");
        s.append("d.id='__ltvTip';");
        s.append("d.textContent=msg;");
        s.append("d.style.cssText='position:fixed;left:50%;top:18%;transform:translateX(-50%);'");
        s.append("+'background:rgba(13,20,31,.97);color:#E6F2FF;padding:14px 18px;border-radius:12px;'");
        s.append("+'font-size:14px;z-index:2147483647;max-width:84%;line-height:1.6;'");
        s.append("+'border:1px solid #223045;text-align:center;box-shadow:0 6px 24px rgba(0,0,0,.6)';");
        s.append("document.body.appendChild(d);");
        s.append("setTimeout(function(){try{d.remove()}catch(e){};},6000);");
        s.append("}catch(e){}");
        s.append("}");

        // ===== 4. 监控每个 video =====
        s.append("function watch(v){");
        s.append("if(!v||v.__ltvFix)return;v.__ltvFix=1;");
        s.append("var checked=false;");
        s.append("var timer=setInterval(function(){");
        s.append("  if(!v.isConnected){clearInterval(timer);return}");
        // 未播放时不计时
        s.append("  if(v.paused){return}");
        // 已在出帧 → 正常
        s.append("  if(v.videoWidth>0&&v.videoHeight>0){if(!checked){checked=true;console.log('[fix] 画面正常',v.videoWidth+'x'+v.videoHeight)}return}");
        // 播放超过 6 秒仍无画面 → 判定视频轨挂了
        s.append("  if(v.currentTime>6&&!checked){");
        s.append("    checked=true;clearInterval(timer);");
        s.append("    console.warn('[fix] 有声音无画面 currentTime=',v.currentTime,'w=',v.videoWidth);");
        // 先尝试自动换源
        s.append("    var btn=findSwitchBtn();");
        s.append("    if(btn){");
        s.append("      tip('当前源无法解码，正在切换其他源…');");
        s.append("      try{btn.click();}catch(e){}");
        s.append("    }else{");
        s.append("      var why=(!hevcMain10)?'（设备不支持 10bit HEVC）':'';");
        s.append("      tip('该频道只有声音没有画面'+why+'，请换一个频道或换源。');");
        s.append("    }");
        s.append("  }");
        s.append("},1000);");
        s.append("}");

        // ===== 5. 捕获媒体错误 =====
        s.append("document.addEventListener('error',function(ev){");
        s.append("var t=ev.target;");
        s.append("if(!t||t.tagName!=='VIDEO')return;");
        s.append("var e=t.error,msg='';");
        s.append("if(e){");
        s.append("  if(e.code===3)msg='视频解码失败：该流编码设备不支持';");
        s.append("  else if(e.code===4)msg='源地址已失效或格式不支持';");
        s.append("  else if(e.code===2)msg='网络中断，正在重试';");
        s.append("}");
        s.append("if(msg){");
        s.append("  console.warn('[fix]',msg);");
        s.append("  if(e&&e.code===3)tip(msg+'，可尝试换源。');");
        s.append("}");
        s.append("},true);");

        // ===== 6. 监听新增 video =====
        s.append("try{");
        s.append("var mo=new MutationObserver(function(ms){");
        s.append("  for(var i=0;i<ms.length;i++){");
        s.append("    var ns=ms[i].addedNodes;");
        s.append("    if(!ns)continue;");
        s.append("    for(var j=0;j<ns.length;j++){");
        s.append("      var n=ns[j];");
        s.append("      if(n.tagName==='VIDEO'){watch(n)}");
        s.append("      else if(n.querySelectorAll){");
        s.append("        var vs=n.querySelectorAll('video');");
        s.append("        for(var k=0;k<vs.length;k++)watch(vs[k]);");
        s.append("      }");
        s.append("    }");
        s.append("  }");
        s.append("});");
        s.append("mo.observe(document.documentElement||document.body,{childList:true,subtree:true});");
        s.append("}catch(e){}");

        // ===== 7. 已有 video 也挂上 =====
        s.append("try{");
        s.append("var ex=document.querySelectorAll('video');");
        s.append("for(var i=0;i<ex.length;i++)watch(ex[i]);");
        s.append("}catch(e){}");

        s.append("console.log('[fix] 播放修复 v2 已注入');");
        s.append("})();");
        return s.toString();
    }
}
