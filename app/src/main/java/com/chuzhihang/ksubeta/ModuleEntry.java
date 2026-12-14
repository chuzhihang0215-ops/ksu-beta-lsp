package com.chuzhihang.ksubeta;

import android.app.Activity;
import android.app.Application;
import android.content.ContextWrapper;
import android.os.Bundle;

import com.chuzhihang.ksubeta.core.Target;
import com.chuzhihang.ksubeta.hook.Log;
import com.chuzhihang.ksubeta.hook.Settings;
import com.chuzhihang.ksubeta.hook.Watch;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

/**
 * 模块入口（libxposed 现代 API）。
 * 入口类路径写在 META-INF/xposed/java_init.list。
 *
 * ── 挂载点选择的原则（踩过的坑，改之前先读）──
 * 1. 每个 hook 独立 try/catch：任何一个装不上都不能影响其它 hook。
 * 2. hook 只认具体 Method 对象，要按「真正声明该方法的类」去取 Method。
 * 3. attachBaseContext 声明在 ContextWrapper（Application 未重写）；
 *    onResume 会被管理器主界面重写，所以用 final 的 performResume 作主要触发点。
 * 4. 官方示例是在 onPackageReady 里做 hook 的（用 param.getClassLoader()）。
 *    onPackageLoaded 的“早期 hook”未必可靠 —— 所以两个回调都挂，谁先到谁装。
 */
public class ModuleEntry extends XposedModule {

    private static volatile boolean hooksInstalled = false;
    /** 当前进程名，来自 onModuleLoaded。 */
    private static volatile String processName = "";

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        try {
            processName = param.getProcessName();
            // 把 Log 也接到 LSPosed 日志（用户能在 LSPosed 管理器→日志里看到）
            Log.setSink(new Log.Sink() {
                @Override
                public void log(int priority, String tag, String msg, Throwable tr) {
                    try {
                        ModuleEntry.this.log(priority, tag, msg, tr);
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("onModuleLoaded: " + processName + " | api=" + getApiVersion()
                    + " | " + getFrameworkName() + " " + getFrameworkVersion());
        } catch (Throwable t) {
            Log.w("onModuleLoaded 异常", t);
        }
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        try {
            String pkg = param.getPackageName();
            if (Target.byPackage(pkg) == null) return;
            Log.i("onPackageLoaded: " + pkg);
            install(pkg, param.getDefaultClassLoader());
        } catch (Throwable t) {
            Log.w("onPackageLoaded 异常", t);
        }
    }

    /** 官方示例里做 hook 的地方（AppComponentFactory 已创建 ClassLoader 之后）。 */
    @Override
    public void onPackageReady(PackageReadyParam param) {
        try {
            String pkg = param.getPackageName();
            if (Target.byPackage(pkg) == null) return;
            Log.i("onPackageReady: " + pkg);
            install(pkg, param.getClassLoader());
        } catch (Throwable t) {
            Log.w("onPackageReady 异常", t);
        }
    }

    private void install(String pkg, ClassLoader cl) {
        if (hooksInstalled) return;
        final Target target = Target.byPackage(pkg);
        if (target == null) return;

        // 只做主进程
        String proc = processName;
        if (proc != null && !proc.equals(pkg)) {
            Log.i("跳过子进程 " + proc);
            return;
        }

        synchronized (ModuleEntry.class) {
            if (hooksInstalled) return;

            Log.i("模块已注入：" + pkg + " → " + target.displayName);

            // Remote Preferences：框架保存、hook 侧只读
            android.content.SharedPreferences remote;
            try {
                remote = getRemotePreferences(Settings.GROUP);
            } catch (Throwable t) {
                Log.w("获取 Remote Preferences 失败，使用默认设置", t);
                remote = null;
            }
            final Watch watch = new Watch(target, remote);

            int hooked = 0;

            // ── 主路径：Application 创建时注册生命周期回调 ──
            if (hookMethod(ContextWrapper.class, "attachBaseContext", new Hooker() {
                @Override
                public void after(Object thisObj) {
                    if (thisObj instanceof Application) {
                        install2((Application) thisObj, watch, target);
                    }
                }
            }, "ContextWrapper.attachBaseContext")) hooked++;

            if (hookMethod(Application.class, "onCreate", new Hooker() {
                @Override
                public void after(Object thisObj) {
                    if (thisObj instanceof Application) {
                        install2((Application) thisObj, watch, target);
                    }
                }
            }, "Application.onCreate")) hooked++;

            // ── 兜底：performResume / performStart 在 AOSP 里是 final void，业务代码绕不过 ──
            if (hookMethod(Activity.class, "performResume", new Hooker() {
                @Override
                public void after(Object thisObj) {
                    if (thisObj instanceof Activity) {
                        watch.onActivityResumed((Activity) thisObj);
                    }
                }
            }, "Activity.performResume")) hooked++;

            if (hookMethod(Activity.class, "performStart", new Hooker() {
                @Override
                public void after(Object thisObj) {
                    if (thisObj instanceof Activity) {
                        watch.onActivityResumed((Activity) thisObj);
                    }
                }
            }, "Activity.performStart")) hooked++;

            // ── 再兜一层：直接 hook 主界面自身的 onResume ──
            try {
                Class<?> main = Class.forName(target.mainActivity, false, cl);
                for (Method m : main.getDeclaredMethods()) {
                    if (!m.getName().equals("onResume")) continue;
                    hook(m).intercept(new XposedInterface.Hooker() {
                        @Override
                        public Object intercept(XposedInterface.Chain chain) throws Throwable {
                            Object r = chain.proceed();
                            Object self = chain.getThisObject();
                            if (self instanceof Activity) {
                                watch.onActivityResumed((Activity) self);
                            }
                            return r;
                        }
                    });
                    Log.i("已 hook 主界面 onResume");
                    hooked++;
                    break;
                }
            } catch (Throwable t) {
                Log.i("主界面类不可用（" + t.getClass().getSimpleName() + "），依赖通用路径");
            }

            // 一个 hook 都没装上时不置位 —— 等 onPackageReady 再试一次
            if (hooked > 0) hooksInstalled = true;
            Log.i("hook 安装完成，成功 " + hooked + " 个");
        }
    }

    /** 简单的“方法执行后回调”，把拦截器链的噪音收敛掉。 */
    private interface Hooker {
        void after(Object thisObj) throws Throwable;
    }

    /**
     * hook 一个方法的 after 回调。
     * 逐层往父类找该方法的真正声明位置，因为 getDeclaredMethod 不接受父类方法。
     */
    private boolean hookMethod(Class<?> cls, final String name, final Hooker body, String label) {
        try {
            Method m = findMethod(cls, name);
            if (m == null) {
                Log.i("跳过 " + label + "：未找到声明");
                return false;
            }
            m.setAccessible(true);
            hook(m).intercept(new XposedInterface.Hooker() {
                @Override
                public Object intercept(XposedInterface.Chain chain) throws Throwable {
                    Object result = chain.proceed();
                    try {
                        body.after(chain.getThisObject());
                    } catch (Throwable t) {
                        Log.w(name + " 回调异常", t);
                    }
                    return result;
                }
            });
            Log.i("已 hook " + m.getDeclaringClass().getName() + "." + name);
            return true;
        } catch (Throwable t) {
            Log.w("hook " + label + " 失败", t);
            return false;
        }
    }

    private static Method findMethod(Class<?> cls, String name) {
        Class<?> cur = cls;
        for (int i = 0; i < 4 && cur != null && cur != Object.class; i++) {
            for (Method m : cur.getDeclaredMethods()) {
                if (m.getName().equals(name) && !Modifier.isAbstract(m.getModifiers())) {
                    return m;
                }
            }
            cur = cur.getSuperclass();
        }
        return null;
    }

    private void install2(Application app, Watch watch, Target target) {
        if (lifecycleInstalled) return;
        synchronized (ModuleEntry.class) {
            if (lifecycleInstalled) return;
            try {
                app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                    @Override public void onActivityResumed(Activity a) {
                        watch.onActivityResumed(a);
                    }
                    @Override public void onActivityCreated(Activity a, Bundle b) {}
                    @Override public void onActivityStarted(Activity a) {}
                    @Override public void onActivityPaused(Activity a) {}
                    @Override public void onActivityStopped(Activity a) {}
                    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                    @Override public void onActivityDestroyed(Activity a) {}
                });
                lifecycleInstalled = true;
                Log.i("ActivityLifecycleCallbacks 已注册：" + target.displayName);
            } catch (Throwable t) {
                Log.w("注册生命周期回调失败（依赖 performResume 兜底）", t);
            }
        }
    }

    private static volatile boolean lifecycleInstalled = false;
}
