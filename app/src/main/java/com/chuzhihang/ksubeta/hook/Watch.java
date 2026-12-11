package com.chuzhihang.ksubeta.hook;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import com.chuzhihang.ksubeta.core.Local;
import com.chuzhihang.ksubeta.core.Target;

/**
 * 监视管理器界面的打开时机：只在主界面 resumed 时触发检查。
 *
 * 有两个来源会调到这里（ActivityLifecycleCallbacks 与 Activity.onResume 的兜底 hook），
 * 所以去抖与并发标记都必须是进程级静态的，否则会重复检查两次。
 */
public final class Watch implements Application.ActivityLifecycleCallbacks {

    /** 同一进程内，5 秒内重复 resume 不重复检查。 */
    private static final long DEBOUNCE_MS = 5000L;

    private static volatile long lastTriggerAt = 0L;
    private static volatile boolean checking = false;

    private final Target target;

    public Watch(Target target) {
        this.target = target;
    }

    @Override
    public void onActivityResumed(Activity activity) {
        try {
            if (activity == null || activity.isFinishing()) return;
            if (!target.isMainActivity(activity.getClass().getName())) return;

            long now = System.currentTimeMillis();
            if (now - lastTriggerAt < DEBOUNCE_MS) return;
            lastTriggerAt = now;

            Settings s = Settings.load();
            if (!s.enabled) {
                Log.i("模块总开关已关闭");
                return;
            }

            long lastCheck = Local.lastCheckAt(activity, target.pkg);
            long elapsed = now - lastCheck;
            if (lastCheck > 0 && elapsed < s.minIntervalMinutes * 60_000L) {
                Log.i("距上次检查 " + (elapsed / 60_000L) + " 分钟，未到间隔 "
                        + s.minIntervalMinutes + " 分钟");
                return;
            }

            if (checking) return;
            checking = true;
            // 标记「模块确实在管理器进程里跑起来了」，供设置页自检读取
            activity.getSharedPreferences("ksubeta_state", android.content.Context.MODE_PRIVATE)
                    .edit()
                    .putLong("injected_at", System.currentTimeMillis())
                    .apply();

            new Check(activity, target, s, new Runnable() {
                @Override
                public void run() {
                    checking = false;
                }
            }).start();
        } catch (Throwable t) {
            checking = false;
            Log.w("onActivityResumed", t);
        }
    }

    @Override public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
