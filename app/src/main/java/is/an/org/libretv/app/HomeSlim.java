package is.an.org.libretv.app;

/**
 * 主页精简：只保留搜索框，隐藏推荐 / 榜单 / 分类等所有区块。
 *
 * 目标：打开 App 只有「搜索」一个入口；
 *      输入关键词后才触发片源请求（点搜索时拉起）。
 *
 * 做法：在首页 DOM 上定位搜索框，保留它和它的容器，
 *      把其余同级区块隐藏。不修改 Next.js 打包产物。
 */
public final class HomeSlim {

    private HomeSlim() { }

    public static String script() {
        StringBuilder s = new StringBuilder();
        s.append("(function(){");
        s.append("if(window.__ltvHomeSlim)return;window.__ltvHomeSlim=1;");

        // 只处理首页（/），其他页面不动
        s.append("if(location.pathname!=='/')return;");

        // 找搜索框 input
        s.append("function findSearch(){");
        s.append("  var ins=document.querySelectorAll('input');");
        s.append("  for(var i=0;i<ins.length;i++){");
        s.append("    var p=(ins[i].placeholder||'')+(ins[i].getAttribute('aria-label')||'');");
        s.append("    if(/搜索|search/i.test(p))return ins[i];");
        s.append("  }");
        s.append("  return null;");
        s.append("}");

        s.append("function slim(){");
        s.append("  var inp=findSearch();");
        s.append("  if(!inp)return false;");

        // 往上找到承载搜索的容器（最多 4 层）
        s.append("  var box=inp;");
        s.append("  for(var k=0;k<4;k++){");
        s.append("    if(box.parentElement&&box.parentElement.children.length>=1)box=box.parentElement;");
        s.append("  }");
        s.append("  var holder=box;");

        // 找到主内容区，隐藏除搜索容器外的所有同级
        s.append("  var parent=holder.parentElement;");
        s.append("  while(parent&&parent.children.length<2)parent=parent.parentElement;");
        s.append("  if(!parent)return false;");

        s.append("  var kids=parent.children;");
        s.append("  for(var i=0;i<kids.length;i++){");
        s.append("    var el=kids[i];");
        s.append("    if(el===holder||el.contains(holder)||holder.contains(el))continue;");
        s.append("    el.style.display='none';");
        s.append("  }");

        // 搜索容器本身：只留输入框与按钮，去掉容器内的其它内容
        s.append("  var all=holder.querySelectorAll('h1,h2,h3,h4,section,aside');");
        s.append("  for(var j=0;j<all.length;j++){");
        s.append("    if(!all[j].contains(inp)&&all[j].querySelector('input')!==inp){");
        s.append("      all[j].style.display='none';");
        s.append("    }");
        s.append("  }");

        s.append("  return true;");
        s.append("}");

        // 多次尝试（内容异步渲染）
        s.append("var tries=0;");
        s.append("var t=setInterval(function(){");
        s.append("  if(slim()||++tries>20)clearInterval(t);");
        s.append("},300);");

        // DOM 变化后再精简
        s.append("try{");
        s.append("  var mo=new MutationObserver(function(){slim()});");
        s.append("  mo.observe(document.body,{childList:true,subtree:true});");
        s.append("}catch(e){}");

        s.append("console.log('[home] 主页精简已启用');");
        s.append("})();");
        return s.toString();
    }
}
