package com.chuzhihang.ksubeta.hook;

import android.content.SharedPreferences;

/**
 * 在管理器进程里读模块设置。
 *
 * 现代 API（libxposed）下设置走 Remote Preferences：由 Xposed 框架保存，
 * hook 侧通过 {@code getRemotePreferences("settings")} 拿到只读副本。
 * 旧的 XSharedPreferences 已废弃（LSPosed v2.1.0 起新 XSharedPreferences 移除），
 * 新版 XSharedPreferences 也只能读，不能跨进程实时。
 *
 * 注意：Remote Preferences 在 hooked app 里是只读的，所以这里只读不写。
 * 写入由模块 App 侧完成（见 Store）。
 */
public final class Settings {

    /** Remote Preferences 的分组名，与模块 App 写入时保持一致。 */
    public static final String GROUP = "settings";

    public final boolean enabled;
    public final boolean showDialog;
    public final boolean notifyOnly;
    public final int minIntervalMinutes;
    public final String token;
    /** 调试模式：跳过节流，每次打开管理器都给出可见反馈。 */
    public final boolean debug;

    private Settings(boolean enabled, boolean showDialog, boolean notifyOnly,
                     int minIntervalMinutes, String token, boolean debug) {
        this.enabled = enabled;
        this.showDialog = showDialog;
        this.notifyOnly = notifyOnly;
        this.minIntervalMinutes = minIntervalMinutes;
        this.token = token;
        this.debug = debug;
    }

    /** 从框架提供的 Remote Preferences 构造；prefs 为 null 时用默认值。 */
    public static Settings from(SharedPreferences prefs) {
        if (prefs == null) {
            return defaults();
        }
        try {
            return new Settings(
                    prefs.getBoolean("enabled", true),
                    prefs.getBoolean("show_dialog", true),
                    prefs.getBoolean("notify_only", false),
                    clamp(prefs.getInt("min_interval", 10), 5, 1440),
                    orEmpty(prefs.getString("token", "")),
                    prefs.getBoolean("debug_mode", false));
        } catch (Throwable t) {
            Log.w("读取远程设置失败，使用默认值", t);
            return defaults();
        }
    }

    /** 复制一份并替换 token（用于管理器进程里刚保存的 token 兜底）。 */
    public Settings withToken(String newToken) {
        return new Settings(enabled, showDialog, notifyOnly, minIntervalMinutes,
                newToken == null ? "" : newToken, debug);
    }

    public static Settings defaults() {
        return new Settings(true, true, false, 10, "", false);
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
