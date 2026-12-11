package com.chuzhihang.ksubeta.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 接收管理器进程里模块发来的心跳广播，用来在自检页证明「模块真的被注入了」。
 * 跨进程读不到对方的 SharedPreferences，所以必须靠广播回传。
 */
public class PingReceiver extends BroadcastReceiver {

    public static final String ACTION = "com.chuzhihang.ksubeta.PING";
    public static final String EXTRA_PKG = "pkg";
    /** 模块自己的本地记录。 */
    public static final String FILE = "ksubeta_ping";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) return;
        String pkg = intent.getStringExtra(EXTRA_PKG);
        if (pkg == null) return;
        try {
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                    .edit()
                    .putLong("ping_" + pkg, System.currentTimeMillis())
                    .apply();
        } catch (Throwable ignored) {
        }
    }
}
