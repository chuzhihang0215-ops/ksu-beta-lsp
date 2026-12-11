package com.chuzhihang.ksubeta.hook;

import android.content.Context;
import android.content.Intent;

import com.chuzhihang.ksubeta.core.Target;

/** 给模块自己发一条心跳广播，用于自检页确认模块确实被注入并运行过。 */
final class Ping {

    private static final String ACTION = "com.chuzhihang.ksubeta.PING";

    private Ping() {
    }

    static void send(Context ctx, String targetPkg) {
        try {
            Intent i = new Intent(ACTION);
            i.setPackage(Target.MODULE_PKG);
            i.putExtra("pkg", targetPkg);
            ctx.sendBroadcast(i);
        } catch (Throwable t) {
            Log.w("发送心跳失败", t);
        }
    }
}
