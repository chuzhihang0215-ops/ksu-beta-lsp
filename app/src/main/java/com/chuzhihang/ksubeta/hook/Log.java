package com.chuzhihang.ksubeta.hook;

import de.robv.android.xposed.XposedBridge;

/** 统一日志：Info 写 logcat，异常额外写进 LSPosed 日志，方便用户排查。 */
public final class Log {

    private static final String TAG = "KSUBetaLSP";

    private Log() {
    }

    public static void i(String msg) {
        android.util.Log.i(TAG, msg);
    }

    public static void w(String msg, Throwable t) {
        android.util.Log.w(TAG, msg, t);
        try {
            XposedBridge.log("[KSUBetaLSP] " + msg + ": " + t);
        } catch (Throwable ignored) {
        }
    }
}
