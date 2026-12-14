package com.chuzhihang.ksubeta.hook;

/**
 * 统一日志。
 * 现代 API 下模块入口（XposedModule）可以用自己的 log() 写进 LSPosed 日志；
 * hook 内部没有那个引用，所以由 ModuleEntry 在 onModuleLoaded 时注册一个 Sink，
 * Log.i / Log.w 会同时走 logcat 和 LSPosed 日志（用户可在 LSPosed 管理器→日志里看到）。
 */
public final class Log {

    private static final String TAG = "KSUBetaLSP";

    public interface Sink {
        void log(int priority, String tag, String msg, Throwable tr);
    }

    private static volatile Sink sink;

    private Log() {
    }

    public static void setSink(Sink s) {
        sink = s;
    }

    public static void i(String msg) {
        android.util.Log.i(TAG, msg);
        Sink s = sink;
        if (s != null) {
            try {
                s.log(android.util.Log.INFO, TAG, msg, null);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void w(String msg, Throwable t) {
        android.util.Log.w(TAG, msg, t);
        Sink s = sink;
        if (s != null) {
            try {
                s.log(android.util.Log.WARN, TAG, msg, t);
            } catch (Throwable ignored) {
            }
        }
    }
}
