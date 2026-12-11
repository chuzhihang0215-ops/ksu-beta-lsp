package com.chuzhihang.ksubeta.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

/** 接收 PackageInstaller 的安装结果，给用户一个明确反馈。 */
public class InstallReceiver extends BroadcastReceiver {

    private static final String CHANNEL = "install_result";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Installer.ACTION_RESULT.equals(intent.getAction())) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -100);
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);

        // -1 = STATUS_PENDING_USER_ACTION：不是失败！
        // 系统要求把确认 Intent 启动起来，才会弹出「是否安装」对话框。
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            try {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(confirm);
                }
            } catch (Throwable t) {
                notify(context, "需要确认", "无法打开安装确认框：" + t);
            }
            return;
        }

        boolean ok = status == PackageInstaller.STATUS_SUCCESS;
        String text;
        if (ok) {
            text = "安装完成，管理器已更新";
        } else if (status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE
                || status == PackageInstaller.STATUS_FAILURE_CONFLICT) {
            text = "安装被拒绝：签名不一致，请先卸载旧版管理器（会丢模块列表，请先备份）";
        } else {
            text = "安装未完成：" + (message == null ? "状态码 " + status : message);
        }
        notify(context, ok ? "安装成功" : "安装失败", text);
    }

    private void notify(Context ctx, String title, String text) {
        try {
            NotificationManager nm = ctx.getSystemService(NotificationManager.class);
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                        new NotificationChannel(CHANNEL, "安装结果", NotificationManager.IMPORTANCE_DEFAULT));
            }
            Intent open = new Intent(ctx, SettingsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(ctx, 900, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification n = new Notification.Builder(ctx, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            nm.notify(900, n);
        } catch (Throwable ignored) {
            android.widget.Toast.makeText(ctx, title + "：" + text, android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
