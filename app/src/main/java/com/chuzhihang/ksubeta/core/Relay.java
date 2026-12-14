package com.chuzhihang.ksubeta.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 免 Token 数据源：本仓库（ksu-beta-lsp）里由 GitHub Actions 定时中转的 Release 资产。
 *
 * relay-kernelsu.yml 用 Actions 自带的 GITHUB_TOKEN（实测可读 tiann/KernelSU 的 artifact）
 * 把 build-manager.yml 最新成功构建的 manager 产物转存为公开 Release（tag: kernelsu-latest）：
 *   - manager.zip  → 直接下载，匿名，无需任何 Token
 *   - latest.json  → 版本信息（versionCode / sha / 标题 / 更新日志）
 *
 * 只覆盖 tiann/KernelSU（KernelSU-Next 无中转，需要 Token 直连）。
 */
public final class Relay {

    public static final String OWNER = "chuzhihang0215-ops";
    public static final String REPO = "ksu-beta-lsp";
    public static final String TAG = "kernelsu-latest";

    public static final String MANIFEST_URL =
            "https://github.com/" + OWNER + "/" + REPO + "/releases/download/" + TAG + "/latest.json";
    public static final String DOWNLOAD_URL =
            "https://github.com/" + OWNER + "/" + REPO + "/releases/download/" + TAG + "/manager.zip";

    public static final class Info {
        public final long versionCode;
        public final String ciLabel;
        public final String headSha;
        public final String title;
        public final String createdAt;
        public final long runId;
        public final long runNumber;
        public final String htmlUrl;
        public final String downloadUrl;
        public final List<String> changelog;

        Info(long versionCode, String ciLabel, String headSha, String title, String createdAt,
             long runId, long runNumber, String htmlUrl, String downloadUrl, List<String> changelog) {
            this.versionCode = versionCode;
            this.ciLabel = ciLabel == null ? "" : ciLabel;
            this.headSha = headSha == null ? "" : headSha;
            this.title = title == null ? "" : title;
            this.createdAt = createdAt == null ? "" : createdAt;
            this.runId = runId;
            this.runNumber = runNumber;
            this.htmlUrl = htmlUrl == null ? "" : htmlUrl;
            this.downloadUrl = downloadUrl == null ? "" : downloadUrl;
            this.changelog = changelog == null ? new ArrayList<String>() : changelog;
        }
    }

    private Relay() {
    }

    /** 这个 Target 有没有对应的中转源（目前只有 tiann/KernelSU）。 */
    public static boolean supports(Target t) {
        return t != null && "tiann".equals(t.owner) && "KernelSU".equals(t.repo);
    }

    public static Info fetch() throws IOException {
        GitHub.Resp r = GitHub.get(MANIFEST_URL, null, 15000, 20000);
        if (r.code < 200 || r.code >= 300) {
            throw new IOException("中转源不可用 HTTP " + r.code);
        }
        try {
            JSONObject o = new JSONObject(r.body);
            List<String> log = new ArrayList<String>();
            JSONArray arr = o.optJSONArray("changelog");
            if (arr != null) {
                for (int i = 0; i < arr.length() && log.size() < 30; i++) {
                    String s = arr.optString(i, "");
                    if (s.length() > 0) log.add(s);
                }
            }
            return new Info(
                    o.optLong("versionCode", -1L),
                    o.optString("ciLabel", ""),
                    o.optString("headSha", ""),
                    o.optString("title", ""),
                    o.optString("createdAt", ""),
                    o.optLong("runId", 0L),
                    o.optLong("runNumber", 0L),
                    o.optString("htmlUrl", ""),
                    o.optString("downloadUrl", DOWNLOAD_URL),
                    log);
        } catch (Throwable t) {
            throw new IOException("中转源解析失败：" + (t.getMessage() == null ? t.toString() : t.getMessage()));
        }
    }

    /** 把中转信息转成 Build（commitCount = versionCode - versionBase）。 */
    public static Build toBuild(Info info, Target t) {
        long count = info.versionCode > 0 ? info.versionCode - t.versionBase : -1L;
        return new Build(info.runId, info.runNumber, info.headSha, info.title,
                parseIso(info.createdAt), info.htmlUrl, count);
    }

    private static long parseIso(String s) {
        if (s == null || s.length() < 19) return 0L;
        try {
            java.text.SimpleDateFormat f =
                    new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            java.util.Date d = f.parse(s.substring(0, 19));
            return d == null ? 0L : d.getTime();
        } catch (Throwable t) {
            return 0L;
        }
    }
}
