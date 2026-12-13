package com.chuzhihang.ksubeta.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.Map;

import io.github.libxposed.service.RemotePreferences;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/**
 * 模块设置的双写桥：Remote Preferences（框架侧，hook 读这个）+ 本地 SharedPreferences（兜底）。
 *
 * 现代 API 下 hook 侧用 getRemotePreferences("settings") 读取，而那份数据由模块 App
 * 通过 XposedService 写入。没有连上框架（未启用模块/框架未启动）时只写本地，
 * 设置页仍可正常使用，等连上后再同步。
 */
public final class RemotePrefs {

    private static final String TAG = "KSUBetaLSP";
    public static final String GROUP = "settings";

    private static volatile XposedService service;

    private RemotePrefs() {
    }

    /** 在 Application/Activity 启动时调用一次，尝试连接框架服务。 */
    public static void init(Context ctx) {
        try {
            XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
                @Override
                public void onServiceBind(XposedService s) {
                    service = s;
                    Log.i(TAG, "已连接 Xposed 服务：" + s.getFrameworkName()
                            + " " + s.getFrameworkVersion());
                    // 连上后把本地已有设置推给框架，避免升级后设置丢失
                    pushLocalToRemote(ctx.getApplicationContext());
                }

                @Override
                public void onServiceDied(XposedService s) {
                    service = null;
                    Log.i(TAG, "Xposed 服务断开");
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "注册 Xposed 服务监听失败（模块可能未启用）", t);
        }
    }

    public static boolean available() {
        return service != null;
    }

    public static String frameworkInfo() {
        XposedService s = service;
        if (s == null) return "未连接";
        try {
            return s.getFrameworkName() + " " + s.getFrameworkVersion();
        } catch (Throwable t) {
            return "未连接";
        }
    }

    /** 把本地设置整体推到框架侧。 */
    private static void pushLocalToRemote(Context ctx) {
        try {
            SharedPreferences local = com.chuzhihang.ksubeta.core.Store.open(ctx);
            SharedPreferences remote = remote();
            if (remote == null) return;
            SharedPreferences.Editor ed = remote.edit();
            for (Map.Entry<String, ?> e : local.getAll().entrySet()) {
                Object v = e.getValue();
                if (v instanceof Boolean) ed.putBoolean(e.getKey(), (Boolean) v);
                else if (v instanceof Integer) ed.putInt(e.getKey(), (Integer) v);
                else if (v instanceof Long) ed.putLong(e.getKey(), (Long) v);
                else if (v instanceof Float) ed.putFloat(e.getKey(), (Float) v);
                else if (v instanceof String) ed.putString(e.getKey(), (String) v);
            }
            ed.apply();
            Log.i(TAG, "本地设置已同步到框架");
        } catch (Throwable t) {
            Log.w(TAG, "同步设置到框架失败", t);
        }
    }

    private static SharedPreferences remote() {
        XposedService s = service;
        if (s == null) return null;
        try {
            return s.getRemotePreferences(GROUP);
        } catch (Throwable t) {
            Log.w(TAG, "获取 RemotePreferences 失败", t);
            return null;
        }
    }

    /** 写一个值：本地 + 框架（若可用）。 */
    public static void putBoolean(Context ctx, String key, boolean v) {
        com.chuzhihang.ksubeta.core.Store.localEdit(ctx).putBoolean(key, v).apply();
        SharedPreferences r = remote();
        if (r != null) r.edit().putBoolean(key, v).apply();
    }

    public static void putInt(Context ctx, String key, int v) {
        com.chuzhihang.ksubeta.core.Store.localEdit(ctx).putInt(key, v).apply();
        SharedPreferences r = remote();
        if (r != null) r.edit().putInt(key, v).apply();
    }

    public static void putString(Context ctx, String key, String v) {
        com.chuzhihang.ksubeta.core.Store.localEdit(ctx).putString(key, v).apply();
        SharedPreferences r = remote();
        if (r != null) r.edit().putString(key, v).apply();
    }

    /** 读出设置时优先用框架侧（与 hook 看到的一致），否则用本地。 */
    public static boolean getBoolean(Context ctx, String key, boolean def) {
        SharedPreferences r = remote();
        if (r != null) {
            try {
                return r.getBoolean(key, def);
            } catch (Throwable ignored) {
            }
        }
        return com.chuzhihang.ksubeta.core.Store.open(ctx).getBoolean(key, def);
    }

    public static int getInt(Context ctx, String key, int def) {
        SharedPreferences r = remote();
        if (r != null) {
            try {
                return r.getInt(key, def);
            } catch (Throwable ignored) {
            }
        }
        return com.chuzhihang.ksubeta.core.Store.open(ctx).getInt(key, def);
    }

    public static String getString(Context ctx, String key, String def) {
        SharedPreferences r = remote();
        if (r != null) {
            try {
                String v = r.getString(key, def);
                if (v != null) return v;
            } catch (Throwable ignored) {
            }
        }
        return com.chuzhihang.ksubeta.core.Store.open(ctx).getString(key, def);
    }
}
