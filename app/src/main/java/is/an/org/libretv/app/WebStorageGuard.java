package is.an.org.libretv.app;

import android.webkit.WebView;

/**
 * 退出清理：只删片源留下的数据，其余一律保留。
 *
 * ┌─ 清理（片源产生） ────────────────────────────┐
 * │ localStorage  libretv-video-v1   分片缓存      │
 * │ localStorage  libretv-dl-v1      下载缓存      │
 * │ IndexedDB     segmentMeta        分片元数据    │
 * │ IndexedDB     downloads          已下载剧集    │
 * └──────────────────────────────────────────────┘
 *
 * ┌─ 保留（用户数据） ────────────────────────────┐
 * │ IndexedDB     history            观看历史      │
 * │ IndexedDB     progress           播放进度      │
 * │ IndexedDB     searchHistory      搜索记录      │
 * │ IndexedDB     liveProbe          直播探测      │
 * │ localStorage  libretv-settings   用户配置      │
 * │ localStorage  libretv-theme      主题          │
 * │ localStorage  header-search-history-*  搜索历史│
 * │ localStorage  其他所有键                       │
 * └──────────────────────────────────────────────┘
 */
public final class WebStorageGuard {

    private static final String TAG = "LibreTVStorage";

    /** localStorage 里属于片源缓存的键 */
    private static final String[] LOCAL_PLAY_KEYS = {
        "libretv-video-v1",
        "libretv-dl-v1"
    };

    /** IndexedDB 里属于片源缓存的表 */
    private static final String[] IDB_PLAY_STORES = {
        "segmentMeta",
        "downloads"
    };

    private WebStorageGuard() { }

    public static String clearScript() {
        StringBuilder sb = new StringBuilder();
        sb.append("(function(){");
        sb.append("var freed=0;");

        // --- 1. localStorage：只删指定键 ---
        sb.append("var lk=[");
        for (int i = 0; i < LOCAL_PLAY_KEYS.length; i++) {
            if (i > 0) sb.append(',');
            sb.append("'").append(LOCAL_PLAY_KEYS[i]).append("'");
        }
        sb.append("];");
        sb.append("try{for(var i=0;i<lk.length;i++){");
        sb.append("var v=localStorage.getItem(lk[i]);");
        sb.append("if(v){freed+=v.length*2;localStorage.removeItem(lk[i]);}");
        sb.append("}}catch(e){}");

        // --- 2. IndexedDB：只清指定表，不动 history/progress/searchHistory ---
        sb.append("var stores=[");
        for (int i = 0; i < IDB_PLAY_STORES.length; i++) {
            if (i > 0) sb.append(',');
            sb.append("'").append(IDB_PLAY_STORES[i]).append("'");
        }
        sb.append("];");
        sb.append("try{");
        sb.append("if(window.indexedDB&&indexedDB.databases){");
        sb.append("  indexedDB.databases().then(function(dbs){");
        sb.append("    dbs.forEach(function(d){");
        sb.append("      try{");
        sb.append("        var req=indexedDB.open(d.name);");
        sb.append("        req.onsuccess=function(ev){");
        sb.append("          var db=ev.target.result;");
        sb.append("          var names=Array.prototype.slice.call(db.objectStoreNames);");
        sb.append("          var hit=names.filter(function(n){return stores.indexOf(n)>=0});");
        sb.append("          if(!hit.length){db.close();return}");
        sb.append("          var tx=db.transaction(hit,'readwrite');");
        sb.append("          hit.forEach(function(n){try{tx.objectStore(n).clear()}catch(e){}});");
        sb.append("          tx.oncomplete=function(){db.close()};");
        sb.append("          tx.onerror=function(){db.close()};");
        sb.append("        };");
        sb.append("        req.onerror=function(){};");
        sb.append("      }catch(e){}");
        sb.append("    });");
        sb.append("  }).catch(function(){});");
        sb.append("}");
        sb.append("}catch(e){}");

        // --- 3. CacheStorage：m3u8/ts 分片 ---
        sb.append("try{");
        sb.append("if(window.caches&&caches.keys){");
        sb.append("  caches.keys().then(function(ns){");
        sb.append("    ns.forEach(function(n){caches.delete(n)});");
        sb.append("  });");
        sb.append("}");
        sb.append("}catch(e){}");

        sb.append("return freed;");
        sb.append("})();");
        return sb.toString();
    }

    /** 退出时调用。只删片源数据，搜索记录与观看历史不动。 */
    public static void clearOnExit(WebView web) {
        if (web == null) return;
        try {
            web.evaluateJavascript(clearScript(), null);
        } catch (Throwable ignored) {
        }
    }
}
