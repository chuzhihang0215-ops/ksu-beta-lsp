package com.chuzhihang.ksubeta;

import android.app.Activity;
import android.app.Application;
import android.content.ContextWrapper;

import com.chuzhihang.ksubeta.core.Target;
import com.chuzhihang.ksubeta.hook.Log;
import com.chuzhihang.ksubeta.hook.Watch;

import java.lang.reflect.Method;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

/**
 * 模块入口，路径写在 assets/xposed_init。
 *
 * 不 hook 管理器内部任何具体业务方法，只依赖框架自身的方法，
 * 所以管理器升级、改混淆都不会让模块失效。
 *
 * ── 挂载点选择的两个坑（都踩过，务必按此实现）──
 * 1. XposedBridge.hookAllMethods 只遍历 getDeclaredMethods()，即「只认类自身声明的方法」，
 *    不会去父类找。所以不能拿 Application 去 hook attachBaseContext：
 *    该方法实际声明在 ContextWrapper 上，Application 并没有重写它。
 * 2. 同理，hook Activity.onResume 也基本没用：管理器的主界面会重写 onResume，
 *    父类那份实现根本不会被调用。要 hook 就用 final 的、框架内部调用的方法。
 *
 * ── 实际采用的挂载点 ──
 *   ContextWrapper.attachBaseContext  —— Application.attach() 内部会调它，且 Application 未重写，
 *                                        能最早拿到 Application 实例，用来注册生命周期回调。
 *   Activity.performResume / performCreate —— 框架分发生命周期用的方法，业务代码不会重写，
 *                                        作为回调注册失败时的独立兜底。
 *   Application.onCreate              —— 再兜一次。
 *   所有路径统一进 Watch，由 Watch 做进程级去抖与并发保护。
 */
public class XposedInit implements IXposedHookLoadPackage {

    private static volatile boolean lifecycleInstalled = false;

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) {
        try {
            final Target target = Target.byPackage(lpparam.packageName);
            if (target == null) {
                return;
            }
            // 只做主进程：管理器还有 :webui 之类子进程
            if (lpparam.processName != null && !lpparam.processName.equals(lpparam.packageName)) {
                Log.i("跳过子进程 " + lpparam.processName);
                return;
            }

            // 打一条明确的"我进来了"，用户排查时先看有没有这行
            Log.i("模块已注入进程：" + lpparam.processName + " (uid=" + lpparam.appInfo.uid + ")");
            Log.i("目标：" + target.displayName + " / 主界面 " + target.mainActivity);

            final Watch watch = new Watch(target);

            // ── 主路径：拿到 Application，注册 ActivityLifecycleCallbacks ──
            hookFirstDeclared(ContextWrapper.class, "attachBaseContext",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (!(param.thisObject instanceof Application)) return;
                            install(watch, (Application) param.thisObject, target);
                        }
                    }, "ContextWrapper.attachBaseContext");

            hookFirstDeclared(Application.class, "onCreate", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Application)) return;
                    install(watch, (Application) param.thisObject, target);
                }
            }, "Application.onCreate");

            // ── 最可靠的兜底：Activity.performResume 在 AOSP 里是 final void，
            //    管理器界面重写 onResume 也绕不过它，且参数带了 reason 便于排查 ──
            hookFirstDeclared(Activity.class, "performResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Activity)) return;
                    watch.onActivityResumed((Activity) param.thisObject);
                }
            }, "Activity.performResume");

            hookFirstDeclared(Activity.class, "performStart", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Activity)) return;
                    watch.onActivityResumed((Activity) param.thisObject);
                }
            }, "Activity.performStart");

            // ── 再兜一层：直接 hook 主界面类自身的 onResume ──
            try {
                Class<?> main = Class.forName(target.mainActivity, false, lpparam.classLoader);
                XposedBridge.hookAllMethods(main, "onResume", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!(param.thisObject instanceof Activity)) return;
                        watch.onActivityResumed((Activity) param.thisObject);
                    }
                });
                Log.i("已 hook 主界面 onResume");
            } catch (Throwable t) {
                Log.i("主界面类未找到（" + t.getClass().getSimpleName()
                        + "），依赖通用路径，类名可能与预期不同：" + target.mainActivity);
            }
        } catch (Throwable t) {
            Log.w("handleLoadPackage 失败", t);
        }
    }

    /**
     * hook 指定类自身声明的方法；若没有则沿父类向上找一层。
     * 用来避免「方法其实声明在父类」导致 hook 静默失效。
     */
    private static void hookFirstDeclared(Class<?> cls, String name, XC_MethodHook cb, String label) {
        try {
            if (XposedBridge.getXposedVersion() <= 0) {
                Log.i("警告：Xposed 版本号异常，模块可能未被框架正确加载");
            }
            Class<?> cur = cls;
            for (int depth = 0; depth < 3 && cur != null && cur != Object.class; depth++) {
                Method[] ms = cur.getDeclaredMethods();
                boolean found = false;
                for (Method m : ms) {
                    if (m.getName().equals(name) && !java.lang.reflect.Modifier.isAbstract(m.getModifiers())) {
                        found = true;
                        break;
                    }
                }
                if (found) {
                    XposedBridge.hookAllMethods(cur, name, cb);
                    Log.i("已 hook " + label + (depth > 0 ? "（实际声明在 " + cur.getName() + "）" : ""));
                    return;
                }
                cur = cur.getSuperclass();
            }
            Log.i("跳过 " + label + "：找不到该方法的声明");
        } catch (Throwable t) {
            Log.w("hook " + label + " 失败", t);
        }
    }

    private static void install(Watch watch, Application app, Target target) {
        if (lifecycleInstalled) return;
        synchronized (XposedInit.class) {
            if (lifecycleInstalled) return;
            try {
                app.registerActivityLifecycleCallbacks(watch);
                lifecycleInstalled = true;
                Log.i("ActivityLifecycleCallbacks 已注册：" + target.displayName);
            } catch (Throwable t) {
                Log.w("注册生命周期回调失败（将依赖 performResume 兜底）", t);
            }
        }
    }
}
