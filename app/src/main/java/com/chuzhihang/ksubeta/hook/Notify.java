package com.chuzhihang.ksubeta.hook;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.chuzhihang.ksubeta.core.Build;
import com.chuzhihang.ksubeta.core.Installed;
import com.chuzhihang.ksubeta.core.Target;

/** 静默模式下的通知提示。 */
final class Notify {

    private static final String CHANNEL = "ksubeta_update";

    private Notify() {
    }

    static void update(Context ctx, Target t, Installed installed, Build build, long versionCode) {
        try {
            NotificationManager nm = ctx.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL, t.displayName + " 内测更新", NotificationManager.IMPORTANCE_DEFAULT));

            Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(
                    build.htmlUrl.length() > 0 ? build.htmlUrl : t.runUrl(build.runId)));
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(ctx, 800, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            String text = "已装 " + installed.label() + " → " + build.ciLabel()
                    + "  " + build.sha8() + "\n" + build.title;
            Notification n = new Notification.Builder(ctx, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_notify_sync)
                    .setContentTitle("发现 " + t.displayName + " 新构建")
                    .setContentText(build.ciLabel() + "  " + build.sha8())
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            nm.notify(800, n);
        } catch (Throwable e) {
            Log.w("发送通知失败", e);
        }
    }
}
