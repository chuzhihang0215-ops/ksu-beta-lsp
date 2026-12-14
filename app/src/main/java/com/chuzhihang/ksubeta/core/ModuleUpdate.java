package com.chuzhihang.ksubeta.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 模块自身的版本更新检测。
 *
 * 数据源：本仓库（chuzhihang0215-ops/ksu-beta-lsp）的 GitHub Releases。
 * 每次 push 由 build.yml 生成一个 Release（tag build-<run>，name vX.Y.Z，资产 APK）。
 * 注意跳过 pre-release（kernelsu-latest 中转 release 也在这个仓库里）。
 */
public final class ModuleUpdate {

    public static final String OWNER = "chuzhihang0215-ops";
    public static final String REPO = "ksu-beta-lsp";
    private static final String API = "https://api.github.com/repos/" + OWNER + "/" + REPO
            + "/releases?per_page=30";

    public static final class Info {
        public final String version;   // 去掉 v 的版本号，如 "2.4.0"
        public final String tag;
        public final String htmlUrl;
        public final String apkUrl;
        public final long apkSize;
        public final List<String> notes;

        Info(String version, String tag, String htmlUrl, String apkUrl, long apkSize,
             List<String> notes) {
            this.version = version;
            this.tag = tag;
            this.htmlUrl = htmlUrl == null ? "" : htmlUrl;
            this.apkUrl = apkUrl == null ? "" : apkUrl;
            this.apkSize = apkSize;
            this.notes = notes == null ? new ArrayList<String>() : notes;
        }
    }

    private ModuleUpdate() {
    }

    /**
     * 检查有没有比 currentVersion 新的模块版本；没有返回 null。
     */
    public static Info check(String currentVersion) throws IOException {
        return check(currentVersion, null);
    }

    /** @param token 可选 GitHub Token（填了就带，匿名限额 60 次/小时） */
    public static Info check(String currentVersion, String token) throws IOException {
        GitHub.Resp r = GitHub.get(API, (token == null || token.trim().length() == 0) ? null : token.trim(),
                15000, 20000);
        if (r.code < 200 || r.code >= 300) {
            throw new IOException("GitHub API " + r.code);
        }
        JSONArray arr;
        try {
            arr = new JSONArray(r.body);
        } catch (Throwable t) {
            throw new IOException("releases 解析失败：" + t);
        }

        JSONObject best = null;
        String bestVer = null;
        List<JSONObject> newer = new ArrayList<JSONObject>();

        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            if (o.optBoolean("prerelease", false)) continue;      // 跳过 kernelsu-latest 中转
            String tag = o.optString("tag_name", "");
            if (!tag.startsWith("build-")) continue;               // 只认构建 release
            String name = o.optString("name", "");
            String v = cleanVersion(name.length() > 0 ? name : tag);
            if (v.length() == 0) continue;
            if (compareVersion(v, currentVersion) <= 0) continue;

            newer.add(o);
            if (bestVer == null || compareVersion(v, bestVer) > 0) {
                bestVer = v;
                best = o;
            }
        }
        if (best == null) return null;

        // 更新内容：所有比当前新的 release 的说明拼起来（新的在前）
        List<String> notes = new ArrayList<String>();
        for (int i = 0; i < newer.size(); i++) {
            JSONObject o = newer.get(i);
            List<String> ns = parseNotes(o.optString("body", ""));
            for (int j = 0; j < ns.size(); j++) {
                if (!notes.contains(ns.get(j))) notes.add(ns.get(j));
            }
        }

        String apkUrl = "";
        long apkSize = 0;
        JSONArray assets = best.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.optJSONObject(i);
                if (a == null) continue;
                if (a.optString("name", "").toLowerCase().endsWith(".apk")) {
                    apkUrl = a.optString("browser_download_url", "");
                    apkSize = a.optLong("size", 0L);
                    break;
                }
            }
        }
        if (apkUrl.length() == 0) return null;   // 没有可下载的 APK，不算可更新

        return new Info(bestVer, best.optString("tag_name", ""),
                best.optString("html_url", ""), apkUrl, apkSize, notes);
    }

    /** "v2.4.0" → "2.4.0"；"build-28" → ""; */
    static String cleanVersion(String s) {
        String t = s == null ? "" : s.trim();
        if (t.startsWith("v") || t.startsWith("V")) t = t.substring(1);
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (!(c >= '0' && c <= '9') && c != '.') return "";
        }
        return t.contains(".") ? t : "";
    }

    /** 逐段数字比较 a 与 b：>0 表示 a 更新。 */
    public static int compareVersion(String a, String b) {
        int[] pa = nums(a), pb = nums(b);
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int x = i < pa.length ? pa[i] : 0;
            int y = i < pb.length ? pb[i] : 0;
            if (x != y) return x < y ? -1 : 1;
        }
        return 0;
    }

    private static int[] nums(String s) {
        if (s == null) return new int[0];
        String[] parts = s.split("[^0-9]+");
        List<Integer> out = new ArrayList<Integer>();
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].length() == 0) continue;
            try {
                out.add(Integer.parseInt(parts[i]));
            } catch (Throwable ignored) {
            }
        }
        int[] r = new int[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    /** 解析 release body 里的条目（支持 "### 中文" 分段 与 "1. xxx" / "- xxx" 两种）。 */
    public static List<String> parseNotes(String body) {
        List<String> out = new ArrayList<String>();
        if (body == null || body.trim().length() == 0) return out;

        boolean hasSec = body.contains("### 中文") || body.contains("### English");
        String section = null;
        for (String raw : body.split("\n")) {
            String t = raw.trim();
            if (t.startsWith("###")) {
                section = t;
                continue;
            }
            if (t.length() == 0) continue;

            String item = null;
            if (t.startsWith("- ") || t.startsWith("* ")) {
                item = t.substring(2).trim();
            } else {
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("^\\d+[.、)]\\s*(.+)$").matcher(t);
                if (m.find()) item = m.group(1).trim();
            }
            if (item == null || item.length() == 0) continue;

            if (hasSec) {
                // 只收中文段；没有中文段就收全文
                if (section != null && section.contains("中文")) out.add(item);
                else if (section == null) out.add(item);
            } else {
                out.add(item);
            }
        }
        return out;
    }
}
