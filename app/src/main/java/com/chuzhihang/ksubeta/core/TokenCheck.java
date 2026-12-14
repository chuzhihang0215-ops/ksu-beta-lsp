package com.chuzhihang.ksubeta.core;

import org.json.JSONObject;

/**
 * GitHub Token 有效性校验。
 *
 * 走 GET https://api.github.com/rate_limit（不需要任何 scope）：
 *   - 200 且 resources.core.limit == 5000  → Token 有效（已认证的限额档）
 *   - 200 且 limit == 60                    → 没带上 Authorization（按匿名处理）
 *   - 401                                   → Bad credentials（Token 无效/已过期）
 *   - 403                                   → 被拒绝（权限不足或限流）
 */
public final class TokenCheck {

    public static final int OK = 0;
    public static final int EMPTY = 1;
    public static final int INVALID = 2;
    public static final int ERROR = 3;

    public static final class Result {
        public final int state;
        public final String message;

        public Result(int state, String message) {
            this.state = state;
            this.message = message;
        }

        public boolean ok() {
            return state == OK;
        }
    }

    private TokenCheck() {
    }

    public static Result validate(String token) {
        String t = token == null ? "" : token.trim();
        if (t.length() == 0) return new Result(EMPTY, "还没有填写 GitHub Token");
        try {
            GitHub.Resp r = GitHub.get("https://api.github.com/rate_limit", t, 10000, 15000);
            if (r.code == 200) {
                long limit = -1L;
                try {
                    JSONObject root = new JSONObject(r.body);
                    JSONObject res = root.optJSONObject("resources");
                    JSONObject core = res == null ? null : res.optJSONObject("core");
                    if (core != null) limit = core.optLong("limit", -1L);
                } catch (Throwable ignored) {
                }
                if (limit > 0 && limit <= 60) {
                    // 带了 token 却还是匿名限额档 → token 没生效
                    return new Result(INVALID, "Token 未生效（仍按匿名限额 60 次/小时计算）");
                }
                return new Result(OK, "Token 有效");
            }
            if (r.code == 401) {
                return new Result(INVALID, "Token 无效或已过期（HTTP 401 Bad credentials）");
            }
            if (r.code == 403) {
                return new Result(INVALID, "Token 被 GitHub 拒绝（HTTP 403），可能已过期或权限不足");
            }
            return new Result(ERROR, "GitHub 返回 HTTP " + r.code);
        } catch (Throwable e) {
            String m = e.getMessage() == null ? e.toString() : e.getMessage();
            return new Result(ERROR, "网络错误：" + m);
        }
    }

    /** 掩码显示，仅用于对话框里核对（不打完整 token）。 */
    public static String mask(String token) {
        String t = token == null ? "" : token.trim();
        if (t.length() <= 8) return t;
        return t.substring(0, 4) + "…" + t.substring(t.length() - 4);
    }
}
