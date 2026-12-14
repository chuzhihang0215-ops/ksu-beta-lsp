package com.chuzhihang.ksubeta.hook;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import com.chuzhihang.ksubeta.app.TokenDialog;
import com.chuzhihang.ksubeta.core.Target;

/**
 * 管理器进程里的「Token 门禁」。
 *
 * 打开管理器主界面时，如果没有 Token 或 Token 验证不通过，
 * 自动弹出 TokenDialog 索要（带获取方法与「去获取 Token」按钮）。
 *
 * 保存路径：管理器进程写不了模块 App 的 Remote Preferences（hooked app 里只读），
 * 所以验证通过后发广播，让模块 App 在自己的进程里保存。
 */
final class TokenGate {

    private TokenGate() {
    }

    /** 没填 Token 时的弹窗。 */
    static void showMissing(final Activity activity) {
        show(activity, "还没有 GitHub Token",
                "还没有填写 GitHub Token。\n它是下载 KernelSU CI 安装包所必需的（检查更新本身不需要它）。",
                "");
    }

    /** Token 验证不通过时的弹窗。 */
    static void showInvalid(final Activity activity, String why, String currentToken) {
        show(activity, "GitHub Token 无效",
                "你填写的 GitHub Token 无效或已过期：\n" + (why == null ? "" : why),
                currentToken == null ? "" : currentToken);
    }

    private static void show(final Activity activity, final String title,
                             final String reason, final String prefill) {
        try {
            activity.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        TokenDialog.show(activity, title, reason, prefill, new TokenDialog.OnSaved() {
                            @Override
                            public void onSaved(String token) {
                                saveFromManager(activity, token);
                            }
                        });
                    } catch (Throwable t) {
                        Log.w("弹 Token 对话框失败", t);
                    }
                }
            });
        } catch (Throwable t) {
            Log.w("弹 Token 对话框失败", t);
        }
    }

    /** 发广播让模块 App 保存 Token（同时写本地和 Remote Preferences）。 */
    static void saveFromManager(Context ctx, String token) {
        try {
            // 管理器进程里也记一份：Remote Preferences 的更新可能有延迟
            for (Target t : Target.all()) {
                com.chuzhihang.ksubeta.core.Local.setManagerToken(ctx, t.pkg, token);
            }
            Intent i = new Intent("com.chuzhihang.ksubeta.SAVE_TOKEN");
            i.setPackage(Target.MODULE_PKG);
            i.putExtra("token", token);
            ctx.sendBroadcast(i);
            Log.i("已广播保存 Token（" + (token == null ? 0 : token.length()) + " 字符）");
        } catch (Throwable t) {
            Log.w("广播保存 Token 失败", t);
        }
    }
}
