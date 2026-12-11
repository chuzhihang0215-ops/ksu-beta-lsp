package com.chuzhihang.ksubeta.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 管理器进程侧的本地状态。这里用管理器自己的私有 sp 存节流时间与已提示版本，
 * 只影响「弹不弹」的节奏，不承载设置。
 */
public final class Local {

    private static final String FILE = "ksubeta_state";

    private Local() {
    }

    private static SharedPreferences sp(Context ctx) {
        return ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static long lastCheckAt(Context ctx, String pkg) {
        return sp(ctx).getLong("last_check_" + pkg, 0L);
    }

    public static void markChecked(Context ctx, String pkg) {
        sp(ctx).edit().putLong("last_check_" + pkg, System.currentTimeMillis()).apply();
    }

    /** 已经弹过提示的 versionCode（同一版本不反复骚扰）。 */
    public static long shownVersion(Context ctx, String pkg) {
        return sp(ctx).getLong("shown_" + pkg, -1L);
    }

    public static void markShown(Context ctx, String pkg, long versionCode) {
        sp(ctx).edit().putLong("shown_" + pkg, versionCode).apply();
    }

    /** 用户点过「忽略此版本」。 */
    public static long ignoredVersion(Context ctx, String pkg) {
        return sp(ctx).getLong("ignored_" + pkg, -1L);
    }

    public static void ignoreVersion(Context ctx, String pkg, long versionCode) {
        sp(ctx).edit().putLong("ignored_" + pkg, versionCode).apply();
    }
}
