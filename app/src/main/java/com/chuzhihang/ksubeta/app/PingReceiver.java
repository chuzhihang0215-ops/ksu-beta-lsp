package com.chuzhihang.ksubeta.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * 接收管理器进程里模块发来的两类广播：
 *  - PING：心跳，证明模块确实被注入并运行过
 *  - DIAG：每一步的诊断信息，指出卡在哪一环
 *
 * 跨进程读不到对方的 SharedPreferences，所以必须靠广播回传。
 */
public class PingReceiver extends BroadcastReceiver {

    public static final String ACTION_PING = "com.chuzhihang.ksubeta.PING";
    public static final String ACTION_DIAG = "com.chuzhihang.ksubeta.DIAG";

    public static final String EXTRA_PKG = "pkg";
    public static final String EXTRA_STEP = "step";
    public static final String EXTRA_VALUE = "value";
    public static final String EXTRA_LEVEL = "level";

    /** 模块自己的本地记录。 */
    public static final String FILE = "ksubeta_ping";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!ACTION_PING.equals(action) && !ACTION_DIAG.equals(action)) return;

        String pkg = intent.getStringExtra(EXTRA_PKG);
        if (pkg == null) return;

        try {
            SharedPreferences sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = sp.edit();
            if (ACTION_PING.equals(action)) {
                ed.putLong("ping_" + pkg, System.currentTimeMillis());
            } else {
                String step = intent.getStringExtra(EXTRA_STEP);
                String value = intent.getStringExtra(EXTRA_VALUE);
                String level = intent.getStringExtra(EXTRA_LEVEL);
                ed.putLong("diag_at_" + pkg, System.currentTimeMillis());
                ed.putString("diag_step_" + pkg, step == null ? "" : step);
                ed.putString("diag_value_" + pkg, value == null ? "" : value);
                ed.putString("diag_level_" + pkg, level == null ? "info" : level);
                // 保留一份逐步骤的流水，方便看完整过程
                String log = sp.getString("diag_log_" + pkg, "");
                String line = "[" + level + "] " + step + ": " + value;
                if (log.length() > 0) log = log + "\n";
                log = log + line;
                if (log.length() > 4000) log = log.substring(log.length() - 4000);
                ed.putString("diag_log_" + pkg, log);
            }
            ed.apply();
        } catch (Throwable ignored) {
        }
    }
}
