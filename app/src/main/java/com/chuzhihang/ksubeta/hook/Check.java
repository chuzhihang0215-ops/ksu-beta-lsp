package com.chuzhihang.ksubeta.hook;

import android.app.Activity;

import com.chuzhihang.ksubeta.core.Build;
import com.chuzhihang.ksubeta.core.GitHub;
import com.chuzhihang.ksubeta.core.Installed;
import com.chuzhihang.ksubeta.core.Local;
import com.chuzhihang.ksubeta.core.Target;

import java.util.Collections;
import java.util.List;

/** 后台线程检查 CI 是否有比本机更新的构建，命中就回主线程提示。 */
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
            Log.w("检查更新失败", t);
        } finally {
            // 无论成功失败都记一次检查时间，避免网络异常时反复重试
            try {
                Local.markChecked(activity, target.pkg);
            } catch (Throwable ignored) {
            }
            if (onDone != null) onDone.run();
        }
    }

    private void doCheck() throws Exception {
        final Installed installed = Installed.read(activity, target);
        if (!installed.present) {
            Log.i(target.displayName + " 未安装，跳过");
            return;
        }
        List<Build> builds = GitHub.fetchRuns(target, 8, settings.token);
        if (builds.isEmpty()) {
            Log.i("没有可用的成功构建");
            return;
        }
        Build newest = builds.get(0);
        long count = GitHub.commitCount(target, newest.headSha, settings.token);
        if (count > 0) newest = newest.withCommitCount(count);

        if (!installed.isOlderThan(newest, target)) {
            Log.i("已是最新：" + installed.label() + " / " + newest.ciLabel());
            return;
        }
        long buildCode = newest.versionCode(target.versionBase);
        if (buildCode > 0 && buildCode == Local.ignoredVersion(activity, target.pkg)) {
            Log.i("该版本已被忽略：" + buildCode);
            return;
        }
        // 同一版本只提示一次（用户关掉后不再反复弹）
        if (buildCode > 0 && buildCode == Local.shownVersion(activity, target.pkg)) {
            Log.i("该版本已提示过：" + buildCode);
            return;
        }

        final List<String> changelog = installed.hasSha()
                ? GitHub.compare(target, installed.sha, newest.headSha, 8, settings.token)
                : Collections.<String>emptyList();

        final Build fNewest = newest;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    long code = fNewest.versionCode(target.versionBase);
                    if (code > 0) Local.markShown(activity, target.pkg, code);

                    if (settings.notifyOnly) {
                        Notify.update(activity, target, installed, fNewest, code);
                    } else if (settings.showDialog) {
                        Dialog.show(activity, target, installed, fNewest, changelog, settings);
                    } else {
                        Notify.update(activity, target, installed, fNewest, code);
                    }
                } catch (Throwable t) {
                    Log.w("提示更新失败", t);
                }
            }
        });
    }
}
