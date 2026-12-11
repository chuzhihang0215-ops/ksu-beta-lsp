package com.chuzhihang.ksubeta.hook;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import com.chuzhihang.ksubeta.core.Local;
import com.chuzhihang.ksubeta.core.Target;

/**
 * 监视管理器界面的打开时机：只在主界面 resumed 时触发检查。
 */
public final class Watch implements Application.ActivityLifecycleCallbacks {

    /** 同一进程内，5 秒内重复 resume 不重复检查。 */
    private static final long DEBOUNCE_MS = 5000L;

    private final Target target;
    private volatile long lastTriggerAt = 0L;
    private volatile boolean checking = false;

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
            if (!s.enabled) return;

            long lastCheck = Local.lastCheckAt(activity, target.pkg);
            if (now - lastCheck < s.minIntervalMinutes * 60_000L) return;

            if (checking) return;
            checking = true;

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
