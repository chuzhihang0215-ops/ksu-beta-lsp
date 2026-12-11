package com.chuzhihang.ksubeta.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** GitHub 公开 API 的最小封装（JDK + org.json，不引第三方网络库）。 */
public final class GitHub {

    private static final String API = "https://api.github.com";
    private static final String UA = "KSUBetaLSP/1.0";

    private GitHub() {
    }

    public static final class Resp {
        public final int code;
        public final String body;
        public final String link;

        Resp(int code, String body, String link) {
            this.code = code;
            this.body = body == null ? "" : body;
            this.link = link == null ? "" : link;
        }
    }

    static Resp get(String url, String token) throws IOException {
        return get(url, token, 15000, 20000);
    }

    static Resp get(String url, String token, int connectTimeout, int readTimeout) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            if (token != null && token.length() > 0) {
                conn.setRequestProperty("Authorization", "Bearer " + token);
            }
            conn.setConnectTimeout(connectTimeout);
            conn.setReadTimeout(readTimeout);
            conn.setInstanceFollowRedirects(true);

            int code = conn.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (in != null) {
                BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                try {
                    char[] buf = new char[8192];
                    int n;
                    while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
                } finally {
                    r.close();
                }
            }
            return new Resp(code, sb.toString(), conn.getHeaderField("Link"));
        } finally {
            conn.disconnect();
        }
    }

    /** 最近的构建（只保留成功的，最近的在前）。 */
    public static List<Build> fetchRuns(Target t, int limit, String token) throws IOException {
        if (limit < 1) limit = 1;
        if (limit > 100) limit = 100;
        String url = API + "/repos/" + t.owner + "/" + t.repo + "/actions/workflows/" + t.workflow
                + "/runs?branch=" + URLEncoder.encode(t.branch, "UTF-8") + "&per_page=" + limit;
        Resp resp = get(url, token);
        if (resp.code < 200 || resp.code >= 300) {
            throw new IOException("GitHub API " + resp.code + (resp.code == 403 ? "（请求过于频繁，稍后再试）" : ""));
        }
        JSONArray arr;
        try {
            arr = new JSONObject(resp.body).optJSONArray("workflow_runs");
        } catch (org.json.JSONException e) {
            throw new IOException("返回内容不是合法 JSON：" + e.getMessage());
        }
        List<Build> out = new ArrayList<Build>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length() && out.size() < limit; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String status = o.optString("status", "");
            String conclusion = o.isNull("conclusion") ? "" : o.optString("conclusion", "");
            if (!"completed".equals(status) || !"success".equals(conclusion)) continue;
            String title = o.optString("display_title", "");
            if (title.length() == 0) title = o.optString("name", "");
            int nl = title.indexOf('\n');
            if (nl >= 0) title = title.substring(0, nl);
            if (title.length() > 120) title = title.substring(0, 120);
            out.add(new Build(
                    o.optLong("id", 0L),
                    o.optLong("run_number", 0L),
                    o.optString("head_sha", ""),
                    title.trim(),
                    parseIso(o.optString("created_at", "")),
                    o.optString("html_url", ""),
                    -1L));
        }
        return out;
    }

    /** 提交总数 = commits?sha=X&per_page=1 的 Link 中 rel="last" 的 page。 */
    public static long commitCount(Target t, String sha, String token) {
        if (sha == null || sha.length() < 7) return -1L;
        try {
            String url = API + "/repos/" + t.owner + "/" + t.repo + "/commits?sha="
                    + URLEncoder.encode(sha, "UTF-8") + "&per_page=1";
            Resp resp = get(url, token, 12000, 18000);
            if (resp.code < 200 || resp.code >= 300) return -1L;
            Matcher m = Pattern.compile("[?&]page=(\\d+)>;\\s*rel=\"last\"").matcher(resp.link);
            if (m.find()) {
                try {
                    return Long.parseLong(m.group(1));
                } catch (NumberFormatException ignored) {
                    return -1L;
                }
            }
            return 1L;
        } catch (Throwable t2) {
            return -1L;
        }
    }

    /** 两次构建之间的提交说明，最多 limit 条；失败返回空表。 */
    public static List<String> compare(Target t, String base, String head, int limit, String token) {
        List<String> out = new ArrayList<String>();
        if (base == null || head == null || base.length() < 7 || head.length() < 7) return out;
        if (base.startsWith(head) || head.startsWith(base)) return out;
        try {
            String url = API + "/repos/" + t.owner + "/" + t.repo + "/compare/"
                    + URLEncoder.encode(base, "UTF-8") + "..." + URLEncoder.encode(head, "UTF-8");
            Resp resp = get(url, token, 12000, 18000);
            if (resp.code < 200 || resp.code >= 300) return out;
            JSONArray arr = new JSONObject(resp.body).optJSONArray("commits");
            if (arr == null) return out;
            for (int i = 0; i < arr.length() && out.size() < limit; i++) {
                JSONObject c = arr.optJSONObject(i);
                if (c == null) continue;
                JSONObject commit = c.optJSONObject("commit");
                if (commit == null) continue;
                String msg = commit.optString("message", "");
                int nl = msg.indexOf('\n');
                String subject = (nl >= 0 ? msg.substring(0, nl) : msg).trim();
                if (subject.length() == 0) continue;
                String author = "";
                JSONObject a = c.optJSONObject("author");
                if (a != null) author = a.optString("login", "");
                out.add(author.length() > 0 ? subject + "  (" + author + ")" : subject);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** 找到目标产物 id，找不到返回 -1。 */
    public static long findArtifactId(Target t, long runId, String token) throws IOException {
        String url = API + "/repos/" + t.owner + "/" + t.repo + "/actions/runs/" + runId + "/artifacts";
        Resp resp = get(url, token);
        if (resp.code < 200 || resp.code >= 300) {
            throw new IOException("列出产物失败 HTTP " + resp.code);
        }
        JSONArray arr;
        try {
            arr = new JSONObject(resp.body).optJSONArray("artifacts");
        } catch (org.json.JSONException e) {
            throw new IOException("返回内容不是合法 JSON：" + e.getMessage());
        }
        if (arr == null) return -1L;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            if (t.artifact.equals(o.optString("name", "")) && !o.optBoolean("expired", false)) {
                return o.optLong("id", -1L);
            }
        }
        return -1L;
    }

    /** 产物 zip 的 API 地址（下载必须带 token，否则 401）。 */
    public static String artifactZipUrl(Target t, long artifactId) {
        return API + "/repos/" + t.owner + "/" + t.repo + "/actions/artifacts/" + artifactId + "/zip";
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
