package com.chuzhihang.ksubeta.core;

import android.content.Context;
import android.content.pm.PackageInfo;

/**
 * 读取设备上已安装的管理器版本。
 * 官方 KernelSU / KernelSU-Next 的 versionName 形如 v3.3.1-83-gdc37f2cf，
 * 其中 g 后面是 git 短哈希，versionCode 等于 30000 + 提交总数。
 */
public final class Installed {

    public final boolean present;
    public final String versionName;
    public final long versionCode;
    /** 版本名里解析到的短哈希（可能为空）。 */
    public final String sha;

    private Installed(boolean present, String versionName, long versionCode, String sha) {
        this.present = present;
        this.versionName = versionName == null ? "" : versionName;
        this.versionCode = versionCode;
        this.sha = sha == null ? "" : sha;
    }

    public static Installed read(Context ctx, Target t) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(t.pkg, 0);
            String vn = pi.versionName == null ? "" : pi.versionName;
            long vc = android.os.Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            return new Installed(true, vn, vc, extractSha(vn));
        } catch (Throwable e) {
            return new Installed(false, "", -1L, "");
        }
    }

    /** 从 v3.3.1-83-gdc37f2cf 里取出 dc37f2cf。 */
    static String extractSha(String versionName) {
        if (versionName == null) return "";
        java.util.regex.Matcher m =
                java.util.regex.Pattern.compile("g([0-9a-fA-F]{7,40})").matcher(versionName);
        return m.find() ? m.group(1) : "";
    }

    /** 展示用：v3.3.1-32763。 */
    public String label() {
        if (!present) return "未安装";
        String base = versionName;
        if (base.startsWith("v") || base.startsWith("V")) base = base.substring(1);
        int dash = base.indexOf('-');
        String prefix = dash > 0 ? base.substring(0, dash) : base;
        if (prefix.length() == 0) return versionName;
        return "v" + prefix + "-" + versionCode;
    }

    /** 已装版本与某次构建是否是同一个提交。 */
    public boolean sameCommit(Build b) {
        if (!present || b == null) return false;
        if (sha.length() >= 7 && b.headSha.length() >= 7) {
            int n = Math.min(8, Math.min(sha.length(), b.headSha.length()));
            return sha.regionMatches(true, 0, b.headSha, 0, n);
        }
        return false;
    }

    public boolean hasSha() {
        return sha.length() >= 7;
    }

    /** versionCode 比构建低才算有更新；拿不到提交数时退回哈希比较。 */
    public boolean isOlderThan(Build b, Target t) {
        if (!present || b == null) return false;
        long buildCode = b.versionCode(t.versionBase);
        if (buildCode > 0 && versionCode > 0) return versionCode < buildCode;
        return hasSha() && !sameCommit(b);
    }
}
