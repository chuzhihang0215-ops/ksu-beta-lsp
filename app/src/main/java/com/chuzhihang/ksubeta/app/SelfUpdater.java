package com.chuzhihang.ksubeta.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.chuzhihang.ksubeta.core.ModuleUpdate;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 模块自身的更新：
 *   - 打开模块 App 时自动查 GitHub Releases，有新版弹更新提示（含更新内容）
 *   - 「下载并安装」→ 下载 release 里的 APK → 系统安装确认
 */
public final class SelfUpdater {

    private static final String PREF = "self_update";
    private static final long AUTO_INTERVAL_MS = 30 * 60 * 1000L;

    private static boolean checkedThisProcess = false;

    private SelfUpdater() {
    }

    /** 打开模块 App 时调用：节流后自动检查。 */
    public static void autoCheck(final Activity activity) {
        if (checkedThisProcess) return;
        checkedThisProcess = true;
        try {
            SharedPreferences sp = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            long last = sp.getLong("last_check", 0L);
            if (System.currentTimeMillis() - last < AUTO_INTERVAL_MS) return;
            sp.edit().putLong("last_check", System.currentTimeMillis()).apply();
        } catch (Throwable ignored) {
        }
        doCheck(activity, false);
    }

    /** 手动检查（设置页按钮）。 */
    public static void check(Activity activity) {
        doCheck(activity, true);
    }

    private static void doCheck(final Activity activity, final boolean manual) {
        final String cur = currentVersion(activity);
        final String token = com.chuzhihang.ksubeta.core.Store.token(activity);
        new Thread(new Runnable() {
            @Override
            public void run() {
                ModuleUpdate.Info info = null;
                String err = null;
                try {
                    info = ModuleUpdate.check(cur, token);
                } catch (Throwable t) {
                    err = t.getMessage() == null ? t.toString() : t.getMessage();
                }
                final ModuleUpdate.Info fInfo = info;
                final String fErr = err;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (activity.isFinishing()) return;
                            if (fErr != null) {
                                if (manual) {
                                    toast(activity, "检查模块更新失败：" + fErr);
                                }
                                return;
                            }
                            if (fInfo == null) {
                                if (manual) toast(activity, "已是最新版本 v" + cur);
                                return;
                            }
                            showDialog(activity, cur, fInfo);
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
        }, "ksubeta-self-update").start();
    }

    private static String currentVersion(Activity a) {
        try {
            return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "0";
        }
    }

    private static void showDialog(final Activity activity, String cur,
                                   final ModuleUpdate.Info info) {
        StringBuilder sb = new StringBuilder();
        sb.append("当前版本  v").append(cur).append('\n');
        sb.append("最新版本  v").append(info.version).append('\n');
        sb.append('\n');
        if (info.notes.isEmpty()) {
            sb.append("更新内容：详见发布页");
        } else {
            sb.append("更新内容：\n");
            for (int i = 0; i < info.notes.size(); i++) {
                sb.append("· ").append(info.notes.get(i)).append('\n');
            }
        }

        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("发现模块新版本 v" + info.version)
                .setMessage(sb.toString().trim())
                .setPositiveButton("下载并安装", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        downloadAndInstall(activity, info);
                    }
                })
                .setNeutralButton("查看发布页", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        try {
                            activity.startActivity(new Intent(Intent.ACTION_VIEW,
                                    Uri.parse(info.htmlUrl)));
                        } catch (Throwable ignored) {
                        }
                    }
                })
                .setNegativeButton("稍后", null)
                .show();
    }

    /** 下载 release 的 APK 并拉起安装。 */
    private static void downloadAndInstall(final Activity activity, final ModuleUpdate.Info info) {
        final ProgressDialog pd = new ProgressDialog(activity);
        pd.setMessage("正在下载 v" + info.version + " …");
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setMax(100);
        pd.setCancelable(false);
        try {
            pd.show();
        } catch (Throwable ignored) {
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File dir = new File(activity.getExternalFilesDir(null), "apk");
                    if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建下载目录");
                    File apk = new File(dir, "KSUBetaLSP-v" + info.version + ".apk");
                    download(info.apkUrl, apk, pd);
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                pd.dismiss();
                                Installer.install(activity, apk);
                                toast(activity, "下载完成，请在弹出的确认框中点击「安装」");
                            } catch (Throwable t) {
                                toast(activity, "安装启动失败：" + t);
                            }
                        }
                    });
                } catch (final Throwable t) {
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                pd.dismiss();
                            } catch (Throwable ignored) {
                            }
                            toast(activity, "下载失败：" + (t.getMessage() == null ? t.toString() : t.getMessage()));
                        }
                    });
                }
            }
        }, "ksubeta-self-download").start();
    }

    private static void download(String url, File dest, final ProgressDialog pd) throws IOException {
        // 手动处理 302（github.com → release-assets.githubusercontent.com 跨域跳转）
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
                    if (loc == null || loc.length() == 0) throw new IOException("重定向缺 Location（HTTP " + code + "）");
                    cur = new URL(new URL(cur), loc).toString();
                    continue;
                }
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                long total = conn.getContentLengthLong();
                InputStream in = new BufferedInputStream(conn.getInputStream(), 64 * 1024);
                FileOutputStream out = new FileOutputStream(dest);
                try {
                    byte[] buf = new byte[64 * 1024];
                    long read = 0;
                    int n;
                    int last = -1;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        read += n;
                        if (total > 0) {
                            final int pct = (int) (read * 100L / total);
                            if (pct != last) {
                                last = pct;
                                pd.setProgress(pct);
                            }
                        }
                    }
                } finally {
                    try {
                        out.close();
                    } catch (IOException ignored) {
                    }
                    try {
                        in.close();
                    } catch (IOException ignored) {
                    }
                }
                return;
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("重定向次数过多");
    }

    private static void toast(Activity a, String msg) {
        try {
            Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
        }
    }
}
