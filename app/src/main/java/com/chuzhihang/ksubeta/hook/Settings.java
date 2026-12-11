package com.chuzhihang.ksubeta.hook;

import android.content.SharedPreferences;

import com.chuzhihang.ksubeta.core.Target;

import de.robv.android.xposed.XSharedPreferences;

/**
 * 在管理器进程里读模块设置。LSPosed 会接管模块的 preferences 目录，
 * 所以这里读到的和模块设置页写入的是同一份文件。
 */
public final class Settings {

    public static final String FILE = "settings";

    /** 默认值同时也是兜底：设置读不到时按这些走。 */
    public final boolean enabled;
    public final boolean showDialog;
    public final boolean notifyOnly;
    public final int minIntervalMinutes;
    public final String token;
    /** 调试模式：跳过节流与"已提示过"限制，每次都给出可见反馈。 */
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

    public static Settings load() {
        try {
            XSharedPreferences sp = new XSharedPreferences(Target.MODULE_PKG, FILE);
            sp.reload();
            return new Settings(
                    sp.getBoolean("enabled", true),
                    sp.getBoolean("show_dialog", true),
                    sp.getBoolean("notify_only", false),
                    clamp(sp.getInt("min_interval", 30), 5, 1440),
                    sp.getString("token", ""),
                    sp.getBoolean("debug_mode", false));
        } catch (Throwable t) {
            Log.w("读取模块设置失败，使用默认值", t);
            return new Settings(true, true, false, 30, "", false);
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
