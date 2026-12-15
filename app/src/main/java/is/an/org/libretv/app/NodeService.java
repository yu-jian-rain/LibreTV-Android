package is.an.org.libretv.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetManager;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * 内置 LibreTV 服务端。
 *
 * 运行时结构（全部在 App 私有目录，无需 root）：
 *   files/server/          ← assets/libretv-server.tar 解出（Next.js standalone）
 *   nativeLibraryDir/      ← libnodejs.so + 依赖（系统已解压，可执行）
 *
 * node 通过 ProcessBuilder 拉起成独立子进程，父进程不会被接管，
 * 因此可以正常维持 Service 生命周期。
 */
public class NodeService extends Service {

    private static final String TAG = "LibreTVNodeSvc";

    public static final int PORT = 18080;
    public static final String BASE_URL = "http://127.0.0.1:" + PORT;
    public static final String LOCAL_PASSWORD = "libretv-local";

    private static final String SERVER_DIR = "server";
    private static final String MARKER = ".extracted-v11";
    private static final String ASSET_TAR = "libretv-server.tar";
    private static final String CHANNEL_ID = "libretv_node";
    private static final int NOTIF_ID = 1001;

    private static volatile boolean sStarted = false;
    private static volatile Process sProcess = null;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i(TAG, "onCreate pid=" + android.os.Process.myPid());
        startForegroundSafely();
        boot();
    }

    private void startForegroundSafely() {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm =
                        (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "LibreTV 服务", NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            Notification.Builder b = (Build.VERSION.SDK_INT >= 26)
                    ? new Notification.Builder(this, CHANNEL_ID)
                    : new Notification.Builder(this);
            b.setContentTitle("LibreTV")
             .setContentText("本地服务运行中")
             .setSmallIcon(android.R.drawable.stat_sys_download_done)
             .setOngoing(true);
            // Android 10+ 需要显式传 foregroundServiceType（targetSdk 34+ 强制）
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, b.build(),
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIF_ID, b.build());
            }
        } catch (Throwable t) {
            Log.w(TAG, "startForeground 失败: " + t);
        }
    }

    private void boot() {
        synchronized (NodeService.class) {
            if (sStarted) return;
            sStarted = true;
        }

        new Thread(new Runnable() {
            public void run() {
                try {
                    File root = ensureExtracted(NodeService.this);
                    if (root == null) { Log.e(TAG, "解包失败"); return; }

                    File nodeBin = new File(getApplicationInfo().nativeLibraryDir, "libnodejs.so");
                    if (!nodeBin.exists()) {
                        Log.e(TAG, "找不到 node 可执行文件: " + nodeBin);
                        return;
                    }
                    if (!nodeBin.canExecute()) {
                        // 某些 ROM 解压后没有 x 位
                        boolean ok = nodeBin.setExecutable(true, false);
                        Log.w(TAG, "给 node 补执行权限: " + ok);
                    }

                    String sources = readAsset(getAssets(), "default_sources.json");
                    String liveSources = readAsset(getAssets(), "default_live_sources.json");
                    File serverJs = new File(root, "server.js");

                    ProcessBuilder pb = new ProcessBuilder(
                            nodeBin.getAbsolutePath(), serverJs.getAbsolutePath());
                    pb.directory(root);
                    pb.redirectErrorStream(true);

                    java.util.Map<String, String> env = pb.environment();
                    env.put("PORT", String.valueOf(PORT));
                    env.put("HOSTNAME", "127.0.0.1");
                    env.put("NODE_ENV", "production");
                    env.put("PASSWORD", LOCAL_PASSWORD);
                    env.put("PROXY_SECRET", "libretv-local-secret-v1");
                    env.put("DEFAULT_SOURCES", sources);
                    env.put("DEFAULT_LIVE_SOURCES", liveSources);
                    env.put("NEXT_TELEMETRY_DISABLED", "1");
                    env.put("NODE_OPTIONS", "--max-old-space-size=768");
                    env.put("TMPDIR", getCacheDir().getAbsolutePath());
                    env.put("HOME", getFilesDir().getAbsolutePath());
                    env.put("NO_PROXY", "*");
                    // 本机网络访问采集站较慢，放宽上游超时与重试
                    env.put("REQUEST_TIMEOUT", "20000");
                    env.put("MAX_RETRIES", "2");
                    env.put("SEARCH_SOURCE_TIMEOUT_MS", "25000");
                    env.put("SEARCH_MAX_PAGES", "2");
                    // node 的依赖都在 nativeLibraryDir，显式指过去更稳
                    env.put("LD_LIBRARY_PATH", getApplicationInfo().nativeLibraryDir);

                    Log.i(TAG, "启动 node: " + nodeBin + " " + serverJs);
                    Process p = pb.start();
                    sProcess = p;

                    // 把 node 输出转到 logcat，出问题时能直接看到
                    BufferedReader r = new BufferedReader(
                            new InputStreamReader(p.getInputStream(), "UTF-8"));
                    String line;
                    while ((line = r.readLine()) != null) {
                        Log.i("LibreTVNodeOut", line);
                    }
                    int rc = p.waitFor();
                    Log.e(TAG, "node 退出 rc=" + rc);
                } catch (Throwable e) {
                    Log.e(TAG, "启动异常", e);
                }
            }
        }, "node-boot").start();
    }

    private File ensureExtracted(Context ctx) {
        File root = new File(ctx.getFilesDir(), SERVER_DIR);
        File marker = new File(root, MARKER);
        if (marker.exists() && new File(root, "server.js").exists()) return root;

        try {
            if (root.exists()) deleteTree(root);
            if (!root.mkdirs()) return null;

            File tar = new File(ctx.getCacheDir(), ASSET_TAR);
            copyAsset(ctx.getAssets(), ASSET_TAR, tar);
            String out = runTar(tar, root);

            File js = new File(root, "server.js");
            if (!js.exists()) {
                // tar 里带了顶层 server/ 目录，摊平它
                File inner = new File(root, "server");
                if (new File(inner, "server.js").exists()) {
                    File[] kids = inner.listFiles();
                    if (kids != null) for (File k : kids) k.renameTo(new File(root, k.getName()));
                    inner.delete();
                }
            }
            if (!new File(root, "server.js").exists()) {
                Log.e(TAG, "解包后无 server.js: " + out);
                return null;
            }
            marker.createNewFile();
            tar.delete();
            Log.i(TAG, "服务端已释放: " + root);
            return root;
        } catch (Throwable e) {
            Log.e(TAG, "解包异常", e);
            return null;
        }
    }

    public static boolean probe(int timeoutMs) {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress("127.0.0.1", PORT), timeoutMs);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            try { s.close(); } catch (Exception ignored) { }
        }
    }

    public static boolean isExtracted(Context ctx) {
        File root = new File(ctx.getFilesDir(), SERVER_DIR);
        return new File(root, MARKER).exists() && new File(root, "server.js").exists();
    }

    public static void startService(Context ctx) {
        try {
            Intent i = new Intent(ctx, NodeService.class);
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Throwable t) {
            Log.e(TAG, "startService 失败", t);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (sProcess != null) {
            try { sProcess.destroy(); } catch (Exception ignored) { }
            sProcess = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private static String runTar(File tar, File dest) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(
                "tar", "-xf", tar.getAbsolutePath(), "-C", dest.getAbsolutePath());
        pb.redirectErrorStream(true);
        Process p = pb.start();
        StringBuilder sb = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
        String line;
        while ((line = r.readLine()) != null) {
            if (sb.length() < 1500) sb.append(line).append('\n');
        }
        r.close();
        int rc = p.waitFor();
        if (rc != 0) throw new IOException("tar rc=" + rc + " " + sb);
        return sb.toString();
    }

    private static void copyAsset(AssetManager am, String name, File out) throws IOException {
        InputStream in = am.open(name);
        OutputStream os = new FileOutputStream(out);
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        os.flush(); os.close(); in.close();
    }

    private static String readAsset(AssetManager am, String name) {
        try {
            InputStream in = am.open(name);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return bo.toString("UTF-8");
        } catch (Exception e) {
            return "[]";
        }
    }

    private static void deleteTree(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        f.delete();
    }
}
