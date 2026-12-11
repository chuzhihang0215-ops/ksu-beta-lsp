package com.chuzhihang.ksubeta;

import android.app.Application;

import com.chuzhihang.ksubeta.core.Target;
import com.chuzhihang.ksubeta.hook.Log;
import com.chuzhihang.ksubeta.hook.Watch;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

/**
 * 模块入口，路径写在 assets/xposed_init。
 *
 * 只处理受支持的 KernelSU 管理器主进程。拿到 Application 后注册
 * ActivityLifecycleCallbacks，从而得知「管理器主界面被打开了」。
 * 不 hook 管理器内部的任何具体方法，管理器升级、改混淆都不会导致失效。
 */
public class XposedInit implements IXposedHookLoadPackage {

    /** 同一进程只注册一次。 */
    private static volatile boolean installed = false;

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) {
        try {
            final Target target = Target.byPackage(lpparam.packageName);
            if (target == null) return;
            if (lpparam.processName != null && !lpparam.processName.equals(lpparam.packageName)) return;

            XC_MethodHook hook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Application)) return;
                    install((Application) param.thisObject, target);
                }
            };
            // 主路径：Application 创建时挂生命周期回调
            XposedBridge.hookAllMethods(Application.class, "attachBaseContext", hook);
            // 兜底：万一上面那条被 ROM 拦掉，Application.onCreate 也能接上（install 内部幂等）
            XposedBridge.hookAllMethods(Application.class, "onCreate", hook);
            Log.i("模块已加载：" + target.displayName);
        } catch (Throwable t) {
            Log.w("handleLoadPackage 失败", t);
        }
    }

    private static void install(Application app, Target target) {
        if (installed) return;
        synchronized (XposedInit.class) {
            if (installed) return;
            try {
                app.registerActivityLifecycleCallbacks(new Watch(target));
                installed = true;
                Log.i("已挂载 " + target.displayName + " (" + target.pkg + ")");
            } catch (Throwable t) {
                Log.w("注册生命周期回调失败", t);
            }
        }
    }
}
