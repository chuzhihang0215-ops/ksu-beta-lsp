package com.chuzhihang.ksubeta.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.chuzhihang.ksubeta.core.Store;

/**
 * 接收管理器进程里「Token 索要」对话框保存的 Token。
 *
 * 管理器进程（hook 侧）不能直接写模块 App 的设置（Remote Preferences 在 hooked app 里只读），
 * 所以 hook 侧发这条广播，模块 App 在自己的进程里写入：
 *   - 本地 SharedPreferences（兜底）
 *   - Remote Preferences（通过 XposedService，hook 读的那份）
 */
public class TokenSaveReceiver extends BroadcastReceiver {

    public static final String ACTION = "com.chuzhihang.ksubeta.SAVE_TOKEN";
    public static final String EXTRA_TOKEN = "token";
    private static final String TAG = "KSUBetaLSP";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) return;
        String token = intent.getStringExtra(EXTRA_TOKEN);
        if (token == null) return;
        token = token.trim();
        try {
            Store.localEdit(context).putString(Store.K_TOKEN, token).apply();
            // 连上框架后 RemotePrefs.putString 会写 Remote Preferences；
            // 没连上时先写本地，等 onServiceBind 的 pushLocalToRemote 再补同步。
            RemotePrefs.init(context);
            RemotePrefs.putString(context, Store.K_TOKEN, token);
            Log.i(TAG, "管理器里保存的 Token 已接收（" + token.length() + " 字符）");
        } catch (Throwable t) {
            Log.w(TAG, "保存 Token 失败", t);
        }
    }
}
