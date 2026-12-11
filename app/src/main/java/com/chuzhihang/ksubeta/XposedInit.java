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
 * ── 设计原则（前几版踩的坑都写在这里，改代码前先读）──
 * 1. 每个 hook 单独 try/catch：任何一个装不上都不能影响其它 hook。
 *    曾经在 hook 之前写了一句 lpparam.appInfo.uid 打日志，appInfo 为 null 时抛 NPE，
 *    被外层 catch 吞掉，导致所有 hook 全都没装 —— 表现就是"模块完全没效果"。
 *    **入口里不要碰任何可能为 null 的东西。**
 * 2. hookAllMethods 只遍历 getDeclaredMethods()，只认类自身声明的方法：
 *    - attachBaseContext 声明在 ContextWrapper，Application 没重写 → 要 hook ContextWrapper
 *    - onResume 会被管理器主界面重写 → hook 它基本没用
 * 3. 生命周期判定改用 final 方法，业务代码绕不过去：
 *    Activity.performResume / performStart / performCreate 在 AOSP 里都是 final void。
 *
 * ── 当前挂载点 ──
 *   ContextWrapper.attachBaseContext  → 注册 ActivityLifecycleCallbacks（主路径）
 *   Application.onCreate              → 同上，兜底
 *   Activity.performResume            → 兜底，final 不可重写
 *   Activity.performStart             → 兜底
 *   主界面类的 onResume                → 再兜一层（类存在时）
 *   全部收敛到 Watch，由 Watch 做进程级去抖。
 */
public class XposedInit implements IXposedHookLoadPackage {

    private static volatile boolean lifecycleInstalled = false;

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) {
        // 第一层保护：最外层也不让异常逃逸
        try {
            doLoad(lpparam);
        } catch (Throwable t) {
            Log.w("handleLoadPackage 异常", t);
        }
    }

    private void doLoad(LoadPackageParam lpparam) {
        // 这里只读 packageName / processName，两者都可能为 null，全部做空安全
        final String pkg = lpparam.packageName;
        final Target target = Target.byPackage(pkg);
        if (target == null) return;

        final String proc = lpparam.processName;
        if (proc != null && !proc.equals(pkg)) {
            Log.i("跳过子进程 " + proc);
            return;
        }

        Log.i("模块已注入：" + (proc == null ? pkg : proc) + " → " + target.displayName);

        final Watch watch = new Watch(target);

        // ── 主路径 1：Application 创建时注册生命周期回调 ──
        safeHook(ContextWrapper.class, "attachBaseContext", new HookBody() {
            @Override
            public void after(Object thisObj) {
                if (thisObj instanceof Application) {
                    install((Application) thisObj, target);
                }
            }
        });

        // ── 主路径 2：onCreate 兜底 ──
        safeHook(Application.class, "onCreate", new HookBody() {
            @Override
            public void after(Object thisObj) {
                if (thisObj instanceof Application) {
                    install((Application) thisObj, target);
                }
            }
        });

        // ── 兜底 1：performResume（final，业务代码无法重写）──
        safeHook(Activity.class, "performResume", new HookBody() {
            @Override
            public void after(Object thisObj) {
                if (thisObj instanceof Activity) {
                    watch.onActivityResumed((Activity) thisObj);
                }
            }
        });

        // ── 兜底 2：performStart（final）──
        safeHook(Activity.class, "performStart", new HookBody() {
            @Override
            public void after(Object thisObj) {
                if (thisObj instanceof Activity) {
                    watch.onActivityResumed((Activity) thisObj);
                }
            }
        });

        // ── 兜底 3：直接 hook 主界面自身的 onResume ──
        try {
            Class<?> main = Class.forName(target.mainActivity, false, lpparam.classLoader);
            XposedBridge.hookAllMethods(main, "onResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.thisObject instanceof Activity) {
                        watch.onActivityResumed((Activity) param.thisObject);
                    }
                }
            });
            Log.i("已 hook 主界面 onResume");
        } catch (Throwable t) {
            // 类名可能因隐藏/改名而不同，其它路径仍然工作
            Log.i("主界面类不可用（" + t.getClass().getSimpleName() + "），依赖通用路径");
        }
    }

    private interface HookBody {
        void after(Object thisObj);
    }

    /**
     * 安全地 hook 一个方法：逐层往父类找它真正的声明位置，找不到就跳过。
     * 每个 hook 独立 try/catch，互不影响。
     */
    private static void safeHook(Class<?> cls, final String name, final HookBody body) {
        try {
            Class<?> decl = findDeclaring(cls, name);
            if (decl == null) {
                Log.i("跳过 " + cls.getSimpleName() + "." + name + "：未找到声明");
                return;
            }
            XposedBridge.hookAllMethods(decl, name, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        body.after(param.thisObject);
                    } catch (Throwable t) {
                        Log.w(name + " 回调异常", t);
                    }
                }
            });
            Log.i("已 hook " + decl.getName() + "." + name);
        } catch (Throwable t) {
            Log.w("hook " + cls.getSimpleName() + "." + name + " 失败", t);
        }
    }

    private static Class<?> findDeclaring(Class<?> cls, String name) {
        Class<?> cur = cls;
        for (int i = 0; i < 4 && cur != null && cur != Object.class; i++) {
            try {
                java.lang.reflect.Method[] ms = cur.getDeclaredMethods();
                for (java.lang.reflect.Method m : ms) {
                    if (m.getName().equals(name)
                            && !java.lang.reflect.Modifier.isAbstract(m.getModifiers())) {
                        return cur;
                    }
                }
            } catch (Throwable ignored) {
            }
            cur = cur.getSuperclass();
        }
        return null;
    }

    private static void install(Application app, Target target) {
        if (lifecycleInstalled) return;
        synchronized (XposedInit.class) {
            if (lifecycleInstalled) return;
            try {
                app.registerActivityLifecycleCallbacks(new Watch(target));
                lifecycleInstalled = true;
                Log.i("ActivityLifecycleCallbacks 已注册：" + target.displayName);
            } catch (Throwable t) {
                Log.w("注册生命周期回调失败（依赖 performResume 兜底）", t);
            }
        }
    }
}
