package com.chuzhihang.ksubeta.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 模块设置。
 *
 * 写入策略按优先级：
 *   1. 通过 XposedService 写入 Remote Preferences（现代 API 的跨进程共享方式）
 *   2. 写本机 SharedPreferences（无框架/未连接时的兜底，设置页自身仍可读写）
 * hook 侧优先读 Remote Preferences。
 */
public final class Store {

    public static final String FILE = "settings";
    /** Remote Preferences 分组名，与 hook 侧 Settings.GROUP 一致。 */
    public static final String GROUP = "settings";

    public static final String K_ENABLED = "enabled";
    public static final String K_SHOW_DIALOG = "show_dialog";
    public static final String K_NOTIFY_ONLY = "notify_only";
    public static final String K_MIN_INTERVAL = "min_interval";
    public static final String K_TOKEN = "token";
    public static final String K_DEBUG = "debug_mode";

    private Store() {
    }

    /** 本地设置副本（跨进程不再依赖它，只作兜底与离线可用）。 */
    public static SharedPreferences open(Context ctx) {
        try {
            return ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 拿本地设置的 Editor；拿不到时返回一个哑 Editor，避免调用点判空。 */
    @SuppressWarnings("deprecation")
    public static SharedPreferences.Editor localEdit(Context ctx) {
        SharedPreferences sp = open(ctx);
        if (sp != null) return sp.edit();
        return new SharedPreferences.Editor() {
            @Override public SharedPreferences.Editor putString(String k, String v) { return this; }
            @Override public SharedPreferences.Editor putStringSet(String k, java.util.Set<String> v) { return this; }
            @Override public SharedPreferences.Editor putInt(String k, int v) { return this; }
            @Override public SharedPreferences.Editor putLong(String k, long v) { return this; }
            @Override public SharedPreferences.Editor putFloat(String k, float v) { return this; }
            @Override public SharedPreferences.Editor putBoolean(String k, boolean v) { return this; }
            @Override public SharedPreferences.Editor remove(String k) { return this; }
            @Override public SharedPreferences.Editor clear() { return this; }
            @Override public boolean commit() { return false; }
            @Override public void apply() {}
        };
    }

    public static boolean enabled(Context ctx) {
        return com.chuzhihang.ksubeta.app.RemotePrefs.getBoolean(ctx, K_ENABLED, true);
    }

    public static boolean showDialog(Context ctx) {
        return com.chuzhihang.ksubeta.app.RemotePrefs.getBoolean(ctx, K_SHOW_DIALOG, true);
    }

    public static boolean notifyOnly(Context ctx) {
        return com.chuzhihang.ksubeta.app.RemotePrefs.getBoolean(ctx, K_NOTIFY_ONLY, false);
    }

    public static int minInterval(Context ctx) {
        int v = com.chuzhihang.ksubeta.app.RemotePrefs.getInt(ctx, K_MIN_INTERVAL, 10);
        return v < 5 ? 5 : (v > 1440 ? 1440 : v);
    }

    public static boolean debug(Context ctx) {
        return com.chuzhihang.ksubeta.app.RemotePrefs.getBoolean(ctx, K_DEBUG, false);
    }

    public static String token(Context ctx) {
        String v = com.chuzhihang.ksubeta.app.RemotePrefs.getString(ctx, K_TOKEN, "");
        return v == null ? "" : v.trim();
    }
}
