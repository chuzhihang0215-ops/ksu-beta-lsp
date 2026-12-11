package com.chuzhihang.ksubeta;

import android.app.Activity;
import android.app.Application;
import android.content.ContextWrapper;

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
 * 只处理受支持的 KernelSU 管理器主进程，不 hook 管理器内部任何具体方法，
 * 所以管理器升级、改混淆都不会让模块失效。
 *
 * 挂载点（这几个点都实测确认过声明位置）：
 *   - XposedBridge.hookAllMethods 只遍历 getDeclaredMethods()，即「只认类自身声明的方法」，
 *     不会去找父类的。所以不能拿 Application 去 hook attachBaseContext：
 *     该方法实际声明在 ContextWrapper 上，Application 并未重写。
 *   - Application.attach() 内部调用 ContextWrapper.attachBaseContext，所以 hook
 *     ContextWrapper.attachBaseContext 能最早拿到 Application 实例。
 *   - 再补 Application.onCreate 与 Activity.onResume 作为兜底。
 *   所有路径统一进 Watch，由 Watch 做进程级去抖与并发保护。
 */
public class XposedInit implements IXposedHookLoadPackage {

    private static volatile boolean lifecycleInstalled = false;

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) {
        try {
            final Target target = Target.byPackage(lpparam.packageName);
            if (target == null) return;
            // 只做主进程：管理器还有 :webui 之类子进程
            if (lpparam.processName != null && !lpparam.processName.equals(lpparam.packageName)) {
                Log.i("跳过子进程 " + lpparam.processName);
                return;
            }

            final Watch watch = new Watch(target);

            // 主路径：Application 创建时（最早）注册 ActivityLifecycleCallbacks
            XposedBridge.hookAllMethods(ContextWrapper.class, "attachBaseContext", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Application)) return;
                    install(watch, (Application) param.thisObject, target);
                }
            });

            // 兜底 1：某些 ROM 上 Application 生命周期更晚，onCreate 时再试一次
            XposedBridge.hookAllMethods(Application.class, "onCreate", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Application)) return;
                    install(watch, (Application) param.thisObject, target);
                }
            });

            // 兜底 2：主界面 resume 时直接判断（不依赖回调注册成功）
            XposedBridge.hookAllMethods(Activity.class, "onResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Activity)) return;
                    watch.onActivityResumed((Activity) param.thisObject);
                }
            });

            // 兜底 3：精确 hook 主界面自身的 onResume（子类重写时上面那条不会命中）
            try {
                Class<?> main = Class.forName(target.mainActivity, false, lpparam.classLoader);
                XposedBridge.hookAllMethods(main, "onResume", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!(param.thisObject instanceof Activity)) return;
                        watch.onActivityResumed((Activity) param.thisObject);
                    }
                });
            } catch (Throwable ignored) {
                // 类名不匹配（管理器改名）时忽略，其它路径仍可用
            }

            Log.i("模块已加载：" + target.displayName + " (" + target.pkg + ")");
        } catch (Throwable t) {
            Log.w("handleLoadPackage 失败", t);
        }
    }

    private static void install(Watch watch, Application app, Target target) {
        if (lifecycleInstalled) return;
        synchronized (XposedInit.class) {
            if (lifecycleInstalled) return;
            try {
                app.registerActivityLifecycleCallbacks(watch);
                lifecycleInstalled = true;
                Log.i("生命周期回调已注册：" + target.displayName);
            } catch (Throwable t) {
                Log.w("注册生命周期回调失败", t);
            }
        }
    }
}
