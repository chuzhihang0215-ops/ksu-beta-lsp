package com.chuzhihang.ksubeta.hook;

import android.content.Context;
import android.content.Intent;

import com.chuzhihang.ksubeta.core.Target;

/**
 * 诊断信息回传。
 *
 * 管理器进程和模块进程是不同的进程，读不到对方的 SharedPreferences，
 * 所以把每一步的关键信息用广播发回模块，由模块 App 的接收器记录下来，
 * 用户在「运行自检」里就能看到卡在哪一步，不必去翻 logcat。
 */
public final class Diag {

    /** 与模块 App 里的接收器保持一致。 */
    public static final String ACTION = "com.chuzhihang.ksubeta.DIAG";
    public static final String EXTRA_PKG = "pkg";
    public static final String EXTRA_STEP = "step";
    public static final String EXTRA_VALUE = "value";
    public static final String EXTRA_LEVEL = "level";

    public static final String LEVEL_INFO = "info";
    public static final String LEVEL_OK = "ok";
    public static final String LEVEL_FAIL = "fail";

    private Diag() {
    }

    /** 记录一条普通信息。 */
    public static void put(Context ctx, String pkg, String step, String value) {
        send(ctx, pkg, step, value, LEVEL_INFO);
    }

    /** 记录一条成功结果。 */
    public static void ok(Context ctx, String pkg, String value) {
        send(ctx, pkg, "result", value, LEVEL_OK);
    }

    /** 记录一条失败原因。 */
    public static void fail(Context ctx, String pkg, String value) {
        send(ctx, pkg, "result", value, LEVEL_FAIL);
    }

    private static void send(Context ctx, String pkg, String step, String value, String level) {
        try {
            Intent i = new Intent(ACTION);
            i.setPackage(Target.MODULE_PKG);
            i.putExtra(EXTRA_PKG, pkg);
            i.putExtra(EXTRA_STEP, step);
            i.putExtra(EXTRA_VALUE, value == null ? "" : value);
            i.putExtra(EXTRA_LEVEL, level);
            ctx.sendBroadcast(i);
        } catch (Throwable t) {
            Log.w("诊断信息回传失败", t);
        }
    }
}
