package com.chuzhihang.ksubeta.hook;

import android.app.Activity;

import com.chuzhihang.ksubeta.core.Build;
import com.chuzhihang.ksubeta.core.GitHub;
import com.chuzhihang.ksubeta.core.Installed;
import com.chuzhihang.ksubeta.core.Local;
import com.chuzhihang.ksubeta.core.Target;
import com.chuzhihang.ksubeta.core.TokenCheck;

import java.util.Collections;
import java.util.List;

/**
 * 后台线程检查 CI 是否有比本机更新的构建，命中就回主线程提示。
 *
 * 关键改动：任何失败都通过 {@link Diag} 记录下来并回传，不再只写 logcat。
 * 之前网络失败（尤其匿名请求被 GitHub 限流到 403）是静默的，
 * 用户只能看到"没有弹窗"，完全无从判断。
 */
final class Check extends Thread {

    private final Activity activity;
    private final Target target;
    private final Settings settings;
    private final Runnable onDone;

    Check(Activity activity, Target target, Settings settings, Runnable onDone) {
        this.activity = activity;
        this.target = target;
        this.settings = settings;
        this.onDone = onDone;
        setDaemon(true);
        setName("ksubeta-check");
    }

    @Override
    public void run() {
        try {
            doCheck();
        } catch (Throwable t) {
            String msg = t.getMessage() == null ? t.toString() : t.getMessage();
            Diag.fail(activity, target.pkg, "检查异常：" + msg);
            Log.w("检查更新失败", t);
            if (settings.debug) {
                toastOnUiThread(activity, "KSU 监控：检查失败\n" + msg);
            }
        } finally {
            // 注意：不在这里 markChecked。失败（限流/断网）不应占用节流窗口，
            // 否则一次失败会让之后 30 分钟全部静默。成功路径在 doCheck 里标记。
            if (onDone != null) onDone.run();
        }
    }

    private void toastOnUiThread(final Activity a, final String msg) {
        try {
            a.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        android.widget.Toast.makeText(a, msg, android.widget.Toast.LENGTH_LONG).show();
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private void doCheck() throws Exception {
        // 把本条链路的关键信息都记下来，自检页可以直接展示
        Installed installed = Installed.read(activity, target);
        Diag.put(activity, target.pkg, "installed", installed.label());
        Diag.put(activity, target.pkg, "installed_code", String.valueOf(installed.versionCode));
        Diag.put(activity, target.pkg, "token", settings.token.length() > 0 ? "已填" : "未填");

        if (!installed.present) {
            Diag.fail(activity, target.pkg, target.displayName + " 未安装");
            Log.i(target.displayName + " 未安装，跳过");
            return;
        }

        // ── Token 有效性校验（自动识别）──
        TokenCheck.Result tc = TokenCheck.validate(settings.token);
        Diag.put(activity, target.pkg, "token_check",
                tc.state == TokenCheck.OK ? "有效" : ("无效：" + tc.message));
        if (tc.state == TokenCheck.INVALID) {
            Diag.fail(activity, target.pkg, "Token 无效：" + tc.message);
            TokenGate.showInvalid(activity, tc.message, settings.token);
            return;
        }
        if (tc.state == TokenCheck.EMPTY) {
            TokenGate.showMissing(activity);
            return;
        }

        List<Build> builds;
        try {
            builds = GitHub.fetchRuns(target, 8, settings.token);
        } catch (java.io.IOException e) {
            String m = e.getMessage() == null ? e.toString() : e.getMessage();
            Diag.fail(activity, target.pkg, "拉取构建失败：" + m
                    + (settings.token.length() == 0
                    ? "（当前未填 Token，GitHub 匿名限额仅 60 次/小时，很容易被限流）" : ""));
            throw e;
        }
        Diag.put(activity, target.pkg, "builds", String.valueOf(builds.size()));
        // 网络检查成功完成才记时间戳（失败不记，下次打开会重试）
        Local.markChecked(activity, target.pkg);

        if (builds.isEmpty()) {
            Diag.fail(activity, target.pkg, "没有成功的构建");
            return;
        }

        Build newest = builds.get(0);
        long count = GitHub.commitCount(target, newest.headSha, settings.token);
        if (count > 0) newest = newest.withCommitCount(count);

        Diag.put(activity, target.pkg, "newest", newest.ciLabel() + " " + newest.sha8());
        Diag.put(activity, target.pkg, "newest_title", newest.title);

        if (!installed.isOlderThan(newest, target)) {
            Diag.ok(activity, target.pkg, "已是最新（" + installed.label()
                    + " / 最新 " + newest.ciLabel() + "）");
            Log.i("已是最新：" + installed.label() + " / " + newest.ciLabel());
            if (settings.debug) {
                toastOnUiThread(activity, "KSU 监控：已是最新\n已装 " + installed.label()
                        + "\n最新 " + newest.ciLabel() + " " + newest.sha8());
            }
            return;
        }

        long buildCode = newest.versionCode(target.versionBase);
        if (!settings.debug && buildCode > 0 && buildCode == Local.ignoredVersion(activity, target.pkg)) {
            Diag.fail(activity, target.pkg, "该版本已被忽略：" + buildCode);
            return;
        }
        // 注意：不再用"已提示过"做拦截。用户预期是：只要还没装上新版，
        // 每次打开管理器（超过检查间隔后）都提醒，直到装上或长按"稍后"忽略。

        final List<String> changelog = installed.hasSha()
                ? GitHub.compare(target, installed.sha, newest.headSha, 8, settings.token)
                : Collections.<String>emptyList();

        Diag.ok(activity, target.pkg, "发现更新：" + installed.label() + " → " + newest.ciLabel());
        // 缓存待更新信息：节流期间重开管理器时直接用它弹窗
        Local.savePending(activity, target.pkg, buildCode,
                newest.ciLabel(), newest.headSha, newest.title, newest.runId);

        final Build fNewest = newest;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        Diag.fail(activity, target.pkg, "界面已关闭，未能弹窗");
                        return;
                    }
                    long code = fNewest.versionCode(target.versionBase);
                    if (code > 0) Local.markShown(activity, target.pkg, code);

                    if (settings.notifyOnly || !settings.showDialog) {
                        Notify.update(activity, target, Installed.read(activity, target),
                                fNewest, code);
                        Diag.put(activity, target.pkg, "ui", "已发通知（静默模式）");
                    } else {
                        Dialog.show(activity, target, Installed.read(activity, target),
                                fNewest, changelog, settings);
                        Diag.put(activity, target.pkg, "ui", "已弹窗");
                    }
                } catch (Throwable t) {
                    Diag.fail(activity, target.pkg, "弹窗失败：" + t);
                    Log.w("提示更新失败", t);
                }
            }
        });
    }
}
