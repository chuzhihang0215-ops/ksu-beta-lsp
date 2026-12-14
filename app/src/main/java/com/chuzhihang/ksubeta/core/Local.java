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

    /** 清掉节流时间戳、已提示、已忽略、待更新缓存（保留其它）。 */
    public static void resetCheckState(Context ctx, String pkg) {
        sp(ctx).edit()
                .remove("last_check_" + pkg)
                .remove("shown_" + pkg)
                .remove("ignored_" + pkg)
                .remove("pending_code_" + pkg)
                .remove("pending_run_" + pkg)
                .remove("pending_label_" + pkg)
                .remove("pending_sha_" + pkg)
                .remove("pending_title_" + pkg)
                .apply();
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

    // ---------- 待更新缓存：节流期间重开管理器时直接用它弹窗，不再请求网络 ----------

    public static void savePending(Context ctx, String pkg, long versionCode,
                                   String ciLabel, String sha, String title, long runId) {
        sp(ctx).edit()
                .putLong("pending_run_" + pkg, runId)
                .putLong("pending_code_" + pkg, versionCode)
                .putString("pending_label_" + pkg, ciLabel)
                .putString("pending_sha_" + pkg, sha)
                .putString("pending_title_" + pkg, title)
                .apply();
    }

    public static void clearPending(Context ctx, String pkg) {
        sp(ctx).edit()
                .remove("pending_run_" + pkg)
                .remove("pending_code_" + pkg)
                .remove("pending_label_" + pkg)
                .remove("pending_sha_" + pkg)
                .remove("pending_title_" + pkg)
                .apply();
    }

    public static long pendingRunId(Context ctx, String pkg) {
        return sp(ctx).getLong("pending_run_" + pkg, 0L);
    }

    public static long pendingCode(Context ctx, String pkg) {
        return sp(ctx).getLong("pending_code_" + pkg, -1L);
    }

    public static String pendingLabel(Context ctx, String pkg) {
        return sp(ctx).getString("pending_label_" + pkg, "");
    }

    public static String pendingSha(Context ctx, String pkg) {
        return sp(ctx).getString("pending_sha_" + pkg, "");
    }

    public static String pendingTitle(Context ctx, String pkg) {
        return sp(ctx).getString("pending_title_" + pkg, "");
    }

    // ---------- 管理器进程里保存的 Token（对话框里刚填的，兜底 Remote Preferences 的延迟） ----------

    public static String managerToken(Context ctx, String pkg) {
        return sp(ctx).getString("mgr_token_" + pkg, "");
    }

    public static void setManagerToken(Context ctx, String pkg, String token) {
        sp(ctx).edit().putString("mgr_token_" + pkg, token == null ? "" : token).apply();
    }

    /** 用户点过「忽略此版本」。 */
    public static long ignoredVersion(Context ctx, String pkg) {
        return sp(ctx).getLong("ignored_" + pkg, -1L);
    }

    public static void ignoreVersion(Context ctx, String pkg, long versionCode) {
        sp(ctx).edit().putLong("ignored_" + pkg, versionCode).apply();
    }
}
