package com.chuzhihang.ksubeta.core;

/** 一次 CI 构建的快照。 */
public final class Build {

    public final long runId;
    public final long runNumber;
    public final String headSha;
    public final String title;
    public final long createdAt;
    public final String htmlUrl;
    /** 该提交上的提交总数（决定 versionCode / #ci_ 编号），未知为 -1。 */
    public final long commitCount;

    public Build(long runId, long runNumber, String headSha, String title,
                 long createdAt, String htmlUrl, long commitCount) {
        this.runId = runId;
        this.runNumber = runNumber;
        this.headSha = headSha == null ? "" : headSha;
        this.title = title == null ? "" : title;
        this.createdAt = createdAt;
        this.htmlUrl = htmlUrl == null ? "" : htmlUrl;
        this.commitCount = commitCount;
    }

    public Build withCommitCount(long count) {
        return new Build(runId, runNumber, headSha, title, createdAt, htmlUrl, count);
    }

    public String shortSha() {
        return headSha.length() > 10 ? headSha.substring(0, 10) : headSha;
    }

    public String sha8() {
        return headSha.length() > 8 ? headSha.substring(0, 8) : headSha;
    }

    public long versionCode(long base) {
        return commitCount > 0 ? base + commitCount : -1L;
    }

    public String ciLabel() {
        return commitCount > 0 ? "#ci_" + commitCount : ("#" + runNumber);
    }
}
