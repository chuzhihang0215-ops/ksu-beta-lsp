package com.chuzhihang.ksubeta.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * 用 PackageInstaller 会话安装 APK。
 * 不走 FileProvider + ACTION_VIEW，避免共享目录、未知来源跳转这些老问题。
 */
final class Installer {

    static final String ACTION_RESULT = "com.chuzhihang.ksubeta.INSTALL_RESULT";
    static final String EXTRA_STATUS = "status";
    static final String EXTRA_MESSAGE = "message";

    private Installer() {
    }

    static void install(Context ctx, File apk) throws IOException {
        PackageInstaller pm = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        int sessionId = pm.createSession(params);

        PackageInstaller.Session session = null;
        try {
            session = pm.openSession(sessionId);
            long size = apk.length();
            OutputStream out = session.openWrite("base.apk", 0, size);
            FileInputStream in = new FileInputStream(apk);
            try {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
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
            Intent result = new Intent(ACTION_RESULT).setPackage(ctx.getPackageName());
            PendingIntent pi = PendingIntent.getBroadcast(
                    ctx, sessionId, result,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            session.commit(pi.getIntentSender());
        } catch (IOException e) {
            try {
                session.abandon();
            } catch (Throwable ignored) {
            }
            throw e;
        } finally {
            if (session != null) {
                try {
                    session.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
