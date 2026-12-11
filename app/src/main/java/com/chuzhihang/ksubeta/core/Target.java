package com.chuzhihang.ksubeta.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 受支持的 KernelSU 系列管理器，以及它们对应的 CI 构建来源。
 * 仓库 / 工作流 / 分支 / 产物名都按实际仓库核对过。
 */
public final class Target {

    /** 模块自身包名。管理器进程里通过它读设置、拉起下载界面。 */
    public static final String MODULE_PKG = "com.chuzhihang.ksubeta";

    public final String pkg;
    public final String owner;
    public final String repo;
    public final String workflow;
    public final String branch;
    public final String artifact;
    public final String mainActivity;
    /** versionCode = versionBase + 该提交上的提交总数。 */
    public final long versionBase;
    public final String displayName;

    private Target(String pkg, String owner, String repo, String workflow, String branch,
                   String artifact, String mainActivity, long versionBase, String displayName) {
        this.pkg = pkg;
        this.owner = owner;
        this.repo = repo;
        this.workflow = workflow;
        this.branch = branch;
        this.artifact = artifact;
        this.mainActivity = mainActivity;
        this.versionBase = versionBase;
        this.displayName = displayName;
    }

    private static final List<Target> ALL = new ArrayList<Target>();

    static {
        ALL.add(new Target("me.weishu.kernelsu", "tiann", "KernelSU",
                "build-manager.yml", "main", "manager",
                "me.weishu.kernelsu.ui.MainActivity", 30000L, "KernelSU"));
        ALL.add(new Target("com.rifsxd.ksunext", "KernelSU-Next", "KernelSU-Next",
                "build-manager-ci.yml", "dev", "manager",
                "com.rifsxd.ksunext.ui.MainActivity", 30000L, "KernelSU-Next"));
    }

    public static Target byPackage(String pkg) {
        if (pkg == null) return null;
        for (int i = 0; i < ALL.size(); i++) {
            if (ALL.get(i).pkg.equals(pkg)) return ALL.get(i);
        }
        return null;
    }

    public static List<Target> all() {
        return ALL;
    }

    /** 主界面判定：命中已知类名；管理器改名时按 .ui.MainActivity 后缀兜底。 */
    public boolean isMainActivity(String className) {
        if (className == null) return false;
        if (className.equals(mainActivity)) return true;
        return className.endsWith(".ui.MainActivity");
    }

    public String runUrl(long runId) {
        return "https://github.com/" + owner + "/" + repo + "/actions/runs/" + runId;
    }

    public String managerUrl() {
        return "https://github.com/" + owner + "/" + repo;
    }
}
