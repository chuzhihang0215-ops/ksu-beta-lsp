package com.chuzhihang.ksubeta.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import com.chuzhihang.ksubeta.core.GitHub;
import com.chuzhihang.ksubeta.core.Relay;
import com.chuzhihang.ksubeta.core.Store;
import com.chuzhihang.ksubeta.core.Target;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 由管理器里的弹窗拉起：下载指定构建的 manager 产物，解包成 APK 并交给系统安装器。
 * 放在模块自己进程里做，所以联网、安装权限都由模块持有。
 */
public class DownloadActivity extends Activity {

    private static final String TAG = "KSUBetaLSP";

    private ProgressDialog progress;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean finished = false;
    /** true → 免 Token 中转源（本仓库 Release 资产），false → 原 GitHub API 直连 */
    private boolean relayMode = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String owner = getIntent().getStringExtra("owner");
        String repo = getIntent().getStringExtra("repo");
        long runId = getIntent().getLongExtra("runId", 0L);
        String label = getIntent().getStringExtra("versionLabel");
        String sha = getIntent().getStringExtra("sha");
        long versionCode = getIntent().getLongExtra("versionCode", -1L);
        relayMode = getIntent().getBooleanExtra("relay", false);

        // 只接受被管理器拉起的请求，避免任意 App 借本模块的 token 触发下载
        if (!launchedByManager()) {
            showError("请从 KernelSU 管理器里的更新弹窗打开本页面");
            return;
        }

        Target target = null;
        for (int i = 0; i < Target.all().size(); i++) {
            Target t = Target.all().get(i);
            if (t.owner.equals(owner) && t.repo.equals(repo)) {
                target = t;
                break;
            }
        }
        if (target == null || runId <= 0L) {
            showError("启动参数无效，请从管理器里的更新弹窗重新进入");
            return;
        }

        final Target fTarget = target;
        final long fRunId = runId;
        final String fLabel = label == null ? "" : label;
        final String fSha = sha == null ? "" : sha;
        final long fVersionCode = versionCode;

        progress = new ProgressDialog(this);
        progress.setMessage("正在准备下载 " + fLabel);
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setMax(100);
        progress.setCancelable(false);
        try {
            progress.show();
        } catch (Throwable ignored) {
        }

        if (!canInstall()) {
            showInstallPermissionGuide();
            return;
        }

        final String token = Store.token(this);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    runDownload(fTarget, fRunId, token, fLabel, fSha, fVersionCode);
                } catch (final Throwable t) {
                    Log.w(TAG, "下载失败", t);
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            showError(t.getMessage() == null ? t.toString() : t.getMessage());
                        }
                    });
                }
            }
        }, "ksubeta-download").start();
    }

    /** 是否允许安装未知来源应用。 */
    private boolean canInstall() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                return getPackageManager().canRequestPackageInstalls();
            }
            return true;
        } catch (Throwable t) {
            return true;
        }
    }

    private void showInstallPermissionGuide() {
        dismissProgress();
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("需要「安装未知应用」权限")
                .setMessage("下载完成后需要安装管理器 APK。请允许本模块安装应用后再回来。")
                .setPositiveButton("去设置", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        try {
                            android.content.Intent i = new android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    android.net.Uri.parse("package:" + getPackageName()));
                            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(i);
                        } catch (Throwable t) {
                            android.widget.Toast.makeText(DownloadActivity.this,
                                    "请到系统设置 → 应用 → 特殊权限里手动开启", android.widget.Toast.LENGTH_LONG).show();
                        }
                        finish();
                    }
                })
                .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        finish();
                    }
                })
                .show();
    }

    /** 来源校验：允许管理器进程、或直接点开（无 referrer）的情况。 */
    private boolean launchedByManager() {
        try {
            android.net.Uri refUri = getReferrer();
            if (refUri != null && refUri.getScheme() != null
                    && refUri.getScheme().startsWith("android-app")) {
                String p = refUri.getHost();
                for (int i = 0; i < Target.all().size(); i++) {
                    if (Target.all().get(i).pkg.equals(p)) return true;
                }
                // 管理器被隐藏/克隆时包名可能不同，退回检查是否为本模块自己
                return getPackageName().equals(p);
            }
            return true;
        } catch (Throwable t) {
            return true;
        }
    }

    private void runDownload(Target t, long runId, String token, String label,
                             String sha, long versionCode) throws IOException {
        if (relayMode) {
            runRelayDownload(t, label, sha);
            return;
        }
        if (token.length() == 0) {
            throw new IOException("还没填 GitHub Token。请打开「KSU 内测版监控」→ 设置，粘贴一个带 Actions: read 的 token。");
        }

        setMessage("查询构建产物…");
        long artifactId = GitHub.findArtifactId(t, runId, token);
        if (artifactId <= 0) {
            throw new IOException("这次构建没有可下载的 manager 产物，可能已经过期");
        }

        File dir = new File(getExternalFilesDir(null), "apk");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建下载目录");
        File zip = new File(dir, "manager-" + artifactId + ".zip");
        download(GitHub.artifactZipUrl(t, artifactId), token, zip);

        setMessage("解包 APK…");
        File apk = unzipApk(zip, dir, t, label, sha);
        try {
            zip.delete();
        } catch (Throwable ignored) {
        }
        if (apk == null) throw new IOException("产物压缩包里没有 APK");

        setMessage("正在安装…");
        Installer.install(this, apk);

        ui.post(new Runnable() {
            @Override
            public void run() {
                dismissProgress();
                Toast.makeText(DownloadActivity.this,
                        "下载完成，请在弹出的确认框中点击「安装」", Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    /** 免 Token 路径：直接从本仓库的中转 Release 资产下载 manager.zip。 */
    private void runRelayDownload(Target t, String label, String sha) throws IOException {
        setMessage("正在下载（免 Token 中转源）…");
        File dir = new File(getExternalFilesDir(null), "apk");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建下载目录");
        File zip = new File(dir, "manager-relay.zip");
        downloadRelay(Relay.DOWNLOAD_URL, zip);

        setMessage("解包 APK…");
        File apk = unzipApk(zip, dir, t, label, sha);
        try {
            zip.delete();
        } catch (Throwable ignored) {
        }
        if (apk == null) throw new IOException("中转源压缩包里没有 APK");

        setMessage("正在安装…");
        Installer.install(this, apk);

        ui.post(new Runnable() {
            @Override
            public void run() {
                dismissProgress();
                Toast.makeText(DownloadActivity.this,
                        "下载完成，请在弹出的确认框中点击「安装」", Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    /**
     * 匿名下载中转源文件（不带任何 Authorization）。
     * 手动处理 302：github.com → release-assets.githubusercontent.com 是跨域跳转，
     * 不依赖 HttpURLConnection 的自动跟随（Android 上跨域 302 的行为不可控）。
     */
    private void downloadRelay(String url, File dest) throws IOException {
        String cur = url;
        for (int i = 0; i < 5; i++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(cur).openConnection();
            try {
                conn.setRequestProperty("User-Agent", "KSUBetaLSP/1.0");
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(180000);
                conn.setInstanceFollowRedirects(false);
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    if (loc == null || loc.length() == 0) {
                        throw new IOException("中转源重定向缺 Location（HTTP " + code + "）");
                    }
                    cur = new URL(new URL(cur), loc).toString();
                    continue;
                }
                if (code < 200 || code >= 300) {
                    throw new IOException("中转源下载失败 HTTP " + code);
                }
                streamToFile(conn, dest);
                return;
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("中转源重定向次数过多");
    }

    private void setMessage(final String text) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (progress != null && progress.isShowing()) progress.setMessage(text);
            }
        });
    }

    private void updateProgress(final int pct) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (progress != null && progress.isShowing()) progress.setProgress(pct);
            }
        });
    }

    private void download(String url, String token, File dest) throws IOException {
        // 第一步：请求 API 拿 302 跳转地址。
        // GitHub 现在要求 Accept 必须是 application/json（或 +json），
        // 用 application/octet-stream 会被拒（HTTP 415）。
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        String blobUrl;
        try {
            conn.setRequestProperty("User-Agent", "KSUBetaLSP/1.0");
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(60000);
            conn.setInstanceFollowRedirects(false);

            int code = conn.getResponseCode();
            if (code == 302 || code == 301 || code == 307) {
                blobUrl = conn.getHeaderField("Location");
                if (blobUrl == null || blobUrl.length() == 0) {
                    throw new IOException("下载失败：服务器未返回跳转地址");
                }
            } else if (code >= 200 && code < 300) {
                // 少数情况直接返回内容，就地下载
                streamToFile(conn, dest);
                return;
            } else {
                String hint = (code == 401 || code == 403)
                        ? "（Token 无效或没有 Actions: read 权限）"
                        : (code == 404 ? "（产物已过期）" : "");
                throw new IOException("下载失败 HTTP " + code + hint);
            }
        } finally {
            conn.disconnect();
        }

        // 第二步：从 blob 存储下载。绝不能带 Authorization 头，
        // Azure blob 见到多余的认证头会拒绝。
        HttpURLConnection blob = (HttpURLConnection) new URL(blobUrl).openConnection();
        try {
            blob.setRequestProperty("User-Agent", "KSUBetaLSP/1.0");
            blob.setConnectTimeout(20000);
            blob.setReadTimeout(180000);
            blob.setInstanceFollowRedirects(true);
            int code = blob.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("下载失败 HTTP " + code + "（产物存储）");
            }
            streamToFile(blob, dest);
        } finally {
            blob.disconnect();
        }
    }

    /** 把连接内容写到文件，带进度回调。调用方负责 disconnect。 */
    private void streamToFile(HttpURLConnection conn, File dest) throws IOException {
        long total = conn.getContentLengthLong();
        InputStream in = new BufferedInputStream(conn.getInputStream(), 64 * 1024);
        FileOutputStream out = new FileOutputStream(dest);
        try {
            byte[] buf = new byte[64 * 1024];
            long read = 0L;
            int n;
            int lastPct = -1;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                read += n;
                if (total > 0) {
                    int pct = (int) (read * 100L / total);
                    if (pct != lastPct) {
                        lastPct = pct;
                        updateProgress(pct);
                    }
                }
            }
        } finally {
            closeQuietly(out);
            closeQuietly(in);
        }
    }

    private File unzipApk(File zip, File dir, Target t, String label, String sha) throws IOException {
        ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)));
        try {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                if (!e.getName().toLowerCase(Locale.US).endsWith(".apk")) continue;
                String name = safeName(t.displayName + "-" + label
                        + (sha.length() > 0 ? "-" + sha : "") + ".apk");
                File outFile = new File(dir, name);
                FileOutputStream fos = new FileOutputStream(outFile);
                try {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = zis.read(buf)) > 0) fos.write(buf, 0, n);
                } finally {
                    closeQuietly(fos);
                }
                return outFile;
            }
        } finally {
            closeQuietly(zis);
        }
        return null;
    }

    /** 文件名里去掉可能的分隔符与非法字符。 */
    private static String safeName(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean bad = c == '/' || c == '\\' || c == ':' || c == '*' || c == '?'
                    || c == '"' || c == '<' || c == '>' || c == '|';
            sb.append(bad ? '_' : c);
        }
        return sb.toString();
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (Throwable ignored) {
        }
    }

    private void dismissProgress() {
        try {
            if (progress != null && progress.isShowing()) progress.dismiss();
        } catch (Throwable ignored) {
        }
        progress = null;
    }

    private void showError(String msg) {
        if (finished) return;
        finished = true;
        dismissProgress();
        try {
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("下载失败")
                    .setMessage(msg)
                    .setPositiveButton("好", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int which) {
                            finish();
                        }
                    })
                    .setOnDismissListener(new DialogInterface.OnDismissListener() {
                        @Override
                        public void onDismiss(DialogInterface d) {
                            finish();
                        }
                    })
                    .show();
        } catch (Throwable t) {
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        dismissProgress();
        ui.removeCallbacksAndMessages(null);
    }
}
