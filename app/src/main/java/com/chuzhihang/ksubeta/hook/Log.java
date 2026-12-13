package com.chuzhihang.ksubeta.hook;

/**
 * 统一日志。
 * 旧版依赖 XposedBridge.log 写进 LSPosed 日志；
 * 现代 API 下模块入口持有 XposedInterface，可调用其 log，
 * 但 hook 内部（非入口类）没有该引用，统一走 logcat 更简单可靠。
 * 需要写框架日志的地方由 ModuleEntry 单独处理。
 */
public final class Log {

    private static final String TAG = "KSUBetaLSP";

    private Log() {
    }

    public static void i(String msg) {
        android.util.Log.i(TAG, msg);
    }

    public static void w(String msg, Throwable t) {
        android.util.Log.w(TAG, msg, t);
    }
}
