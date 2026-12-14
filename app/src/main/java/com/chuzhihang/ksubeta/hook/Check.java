package com.chuzhihang.ksubeta.hook;

import android.app.Activity;

import com.chuzhihang.ksubeta.core.Build;
import com.chuzhihang.ksubeta.core.GitHub;
import com.chuzhihang.ksubeta.core.Installed;
import com.chuzhihang.ksubeta.core.Local;
import com.chuzhihang.ksubeta.core.Relay;
import com.chuzhihang.ksubeta.core.Target;
import com.chuzhihang.ksubeta.core.TokenCheck;

import java.util.Collections;
import java.util.List;

/**
 * 后台线程检查 CI 是否有比本机更新的构建，命中就回主线程提示。
 *
 * 两条数据源：
 *   1) 没填 GitHub Token → 免 Token 的 GitHub Actions 中转源（Relay，本仓库 Release 资产）
 *   2) 填了 Token        → 原来直连 GitHub API 的路径（先校验 Token）
 *
 * 关键改动：任何失败都通过 {@link Diag} 记录下来并回传，不再只写 logcat。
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
        boolean hasToken = settings.token != null && settings.token.trim().length() > 0;
        Diag.put(activity, target.pkg, "token", hasToken ? "已填" : "未填（走免 Token 中转）");

        if (!installed.present) {
            Diag.fail(activity, target.pkg, target.displayName + " 未安装");
            Log.i(target.displayName + " 未安装，跳过");
            return;
        }

        final String token = settings.token == null ? "" : settings.token.trim();

        // ── 没填 Token：走免 Token 的 GitHub Actions 中转源 ──
        if (token.length() == 0) {
            if (Relay.supports(target)) {
                doCheckViaRelay(installed);
            } else {
                Diag.fail(activity, target.pkg,
                        "未填 Token，且该管理器（" + target.displayName + "）没有免 Token 中转源，请填 GitHub Token");
            }
            return;
        }

        // ── 有 Token：原直连路径，先校验 Token 有效性 ──
        TokenCheck.Result tc = TokenCheck.validate(token);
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
            builds = GitHub.fetchRuns(target, 8, token);
        } catch (java.io.IOException e) {
            String m = e.getMessage() == null ? e.toString() : e.getMessage();
            Diag.fail(activity, target.pkg, "拉取构建失败：" + m);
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
        long count = GitHub.commitCount(target, newest.headSha, token);
        if (count > 0) newest = newest.withCommitCount(count);

        Diag.put(activity, target.pkg, "newest", newest.ciLabel() + " " + newest.sha8());
        Diag.put(activity, target.pkg, "newest_title", newest.title);

        handleNewest(installed, newest, null);
    }

    /** 免 Token 路径：读本仓库由 Actions 中转的 Release 资产（kernelsu-latest）。 */
    private void doCheckViaRelay(Installed installed) throws Exception {
        Relay.Info info;
        try {
            info = Relay.fetch();
        } catch (java.io.IOException e) {
            Diag.fail(activity, target.pkg, "读取免 Token 中转源失败：" + e.getMessage());
            throw e;
        }
        Build newest = Relay.toBuild(info, target);
        Diag.put(activity, target.pkg, "source", "免 Token 中转（kernelsu-latest）");
        Diag.put(activity, target.pkg, "newest", newest.ciLabel() + " " + newest.sha8());
        Diag.put(activity, target.pkg, "newest_title", newest.title);
        Local.markChecked(activity, target.pkg);
        handleNewest(installed, newest, info.changelog);
    }

    /**
     * 拿到最新构建后：比对版本 → 弹更新对话框。
     *
     * @param providedChangelog 非 null 时直接用（中转源自带的更新日志）；null 时走 GitHub compare
     */
    private void handleNewest(Installed installed, Build newest, List<String> providedChangelog)
            throws Exception {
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

        final List<String> changelog;
        if (providedChangelog != null) {
            changelog = providedChangelog;
        } else {
            changelog = installed.hasSha()
                    ? GitHub.compare(target, installed.sha, newest.headSha, 8, settings.token)
                    : Collections.<String>emptyList();
        }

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
