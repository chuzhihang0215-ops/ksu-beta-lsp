package com.chuzhihang.ksubeta.hook;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import android.content.SharedPreferences;

import com.chuzhihang.ksubeta.core.Build;
import com.chuzhihang.ksubeta.core.Installed;
import com.chuzhihang.ksubeta.core.Local;
import com.chuzhihang.ksubeta.core.Target;

import java.util.Collections;

/**
 * 监视管理器界面的打开时机：只在主界面 resumed 时触发检查。
 *
 * 策略（按用户实际预期调整过）：
 * - 只要本机还没装上新版，每次打开管理器都提醒，直到装上或长按「稍后」忽略。
 * - 网络检查有间隔节流（防 GitHub 限流），但节流期间用缓存的待更新信息直接弹窗，
 *   不会出现"第一次弹了、之后永远没反应"的情况。
 * - 有两个来源会调到这里（ActivityLifecycleCallbacks 与 performResume 兜底 hook），
 *   所以去抖与并发标记都是进程级静态的。
 */
public final class Watch implements Application.ActivityLifecycleCallbacks {

    /** 同一进程内，5 秒内重复 resume 不重复处理。 */
    private static final long DEBOUNCE_MS = 5000L;

    private static volatile long lastTriggerAt = 0L;
    private static volatile boolean checking = false;
    /** 看门狗：检查线程若异常卡死，90 秒后允许重新发起。 */
    private static volatile long checkStartedAt = 0L;

    private final Target target;
    /** 设置来源（Remote Preferences），由 ModuleEntry 注入。 */
    private final SharedPreferences prefs;

    public Watch(Target target, SharedPreferences prefs) {
        this.target = target;
        this.prefs = prefs;
    }

    @Override
    public void onActivityResumed(final Activity activity) {
        try {
            if (activity == null || activity.isFinishing()) return;
            if (!target.isMainActivity(activity.getClass().getName())) return;

            long now = System.currentTimeMillis();
            if (now - lastTriggerAt < DEBOUNCE_MS) return;
            lastTriggerAt = now;

            // 见到主界面就发心跳：自检能区分"没注入"与"注入了但被间隔挡住"
            Ping.send(activity, target.pkg);

            final Settings s = Settings.from(prefs);
            if (!s.enabled) {
                Log.i("模块总开关已关闭");
                return;
            }

            final Installed installed = Installed.read(activity, target);
            if (!installed.present) return;

            // ── Token 门禁：没填 Token 就弹窗索要（不往下走）──
            // 读设置优先 Remote Preferences；它可能有延迟，再看一眼管理进程里缓存的那份
            String eff = s.token == null ? "" : s.token.trim();
            if (eff.length() == 0) eff = Local.managerToken(activity, target.pkg).trim();
            if (eff.length() == 0) {
                Log.i("还没有 GitHub Token，弹窗索要");
                TokenGate.showMissing(activity);
                return;
            }
            final Settings sWithToken = s.withToken(eff);

            // 装上了新版 → 清掉待更新缓存
            long pendingCode = Local.pendingCode(activity, target.pkg);
            if (pendingCode > 0 && installed.versionCode >= pendingCode) {
                Local.clearPending(activity, target.pkg);
                pendingCode = -1L;
                Log.i("已更新到 " + installed.label() + "，清除待更新缓存");
            }

            boolean intervalPassed = s.debug
                    || now - Local.lastCheckAt(activity, target.pkg) >= s.minIntervalMinutes * 60_000L;

            if (intervalPassed) {
                if (checking && now - checkStartedAt < 90_000L) return;
                checking = true;
                checkStartedAt = now;
                new Check(activity, target, sWithToken, new Runnable() {
                    @Override
                    public void run() {
                        checking = false;
                    }
                }).start();
                return;
            }

            // 节流期间：有待更新缓存就直接弹，不请求网络
            if (pendingCode > 0 && sWithToken.showDialog && !sWithToken.notifyOnly) {
                if (pendingCode == Local.ignoredVersion(activity, target.pkg)) return;
                final Build cached = new Build(
                        Local.pendingRunId(activity, target.pkg), 0L,
                        Local.pendingSha(activity, target.pkg),
                        Local.pendingTitle(activity, target.pkg),
                        0L, "",
                        pendingCode - target.versionBase);
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            Dialog.show(activity, target, installed, cached,
                                    Collections.<String>emptyList(), sWithToken);
                        } catch (Throwable t) {
                            Log.w("缓存弹窗失败", t);
                        }
                    }
                });
            }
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
