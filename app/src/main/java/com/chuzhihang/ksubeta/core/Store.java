package com.chuzhihang.ksubeta.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 模块设置（真源）。设置页写入，钩子进程通过 XSharedPreferences 读取同一份文件。
 * LSPosed 启用了 xposedsharedprefs，因此这里必须用 MODE_WORLD_READABLE 打开。
 */
public final class Store {

    public static final String FILE = "settings";

    public static final String K_ENABLED = "enabled";
    public static final String K_SHOW_DIALOG = "show_dialog";
    public static final String K_NOTIFY_ONLY = "notify_only";
    public static final String K_MIN_INTERVAL = "min_interval";
    public static final String K_TOKEN = "token";
    public static final String K_DEBUG = "debug_mode";

    private Store() {
    }

    @SuppressWarnings("deprecation")
    public static SharedPreferences open(Context ctx) {
        try {
            return ctx.getSharedPreferences(FILE, Context.MODE_WORLD_READABLE);
        } catch (Throwable t) {
            // 没装/没启用模块时 LSPosed 不接管目录，退回普通模式，功能仍可在本页预览
            return ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        }
    }

    public static boolean enabled(Context ctx) {
        return open(ctx).getBoolean(K_ENABLED, true);
    }

    public static boolean showDialog(Context ctx) {
        return open(ctx).getBoolean(K_SHOW_DIALOG, true);
    }

    public static boolean notifyOnly(Context ctx) {
        return open(ctx).getBoolean(K_NOTIFY_ONLY, false);
    }

    public static int minInterval(Context ctx) {
        int v = open(ctx).getInt(K_MIN_INTERVAL, 10);
        return v < 5 ? 5 : (v > 1440 ? 1440 : v);
    }

    public static boolean debug(Context ctx) {
        return open(ctx).getBoolean(K_DEBUG, false);
    }

    public static String token(Context ctx) {
        String v = open(ctx).getString(K_TOKEN, "");
        return v == null ? "" : v.trim();
    }
}
