package com.chuzhihang.ksubeta.hook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.chuzhihang.ksubeta.core.Build;
import com.chuzhihang.ksubeta.core.Installed;
import com.chuzhihang.ksubeta.core.Local;
import com.chuzhihang.ksubeta.core.Target;

import java.util.List;

/**
 * 更新对话框。整个界面用代码搭出来，不依赖模块资源，
 * 因为模块的资源表没有加载进管理器进程。
 */
final class Dialog {

    private Dialog() {
    }

    static void show(final Activity activity, final Target target, Installed installed,
                     final Build build, List<String> changelog, final Settings settings) {

        Context ctx = activity;
        int pad = dp(ctx, 20);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, dp(ctx, 8), pad, 0);

        // 版本对比
        TextView versions = new TextView(ctx);
        versions.setText("已安装  " + installed.label() + "\n最新构建  " + build.ciLabel()
                + "    " + build.sha8());
        versions.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        versions.setTextColor(secondTextColor(ctx));
        versions.setLineSpacing(dp(ctx, 3), 1f);
        root.addView(versions);

        // 提交标题
        TextView title = new TextView(ctx);
        title.setText(build.title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(primaryTextColor(ctx));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(ctx, 12);
        title.setLayoutParams(tp);
        root.addView(title);

        // 更新日志
        if (changelog != null && !changelog.isEmpty()) {
            TextView count = new TextView(ctx);
            count.setText("本次更新 " + changelog.size() + " 条提交");
            count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            count.setTextColor(secondTextColor(ctx));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cp.topMargin = dp(ctx, 14);
            count.setLayoutParams(cp);
            root.addView(count);

            TextView list = new TextView(ctx);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < changelog.size(); i++) {
                if (i > 0) sb.append('\n');
                sb.append("· ").append(changelog.get(i));
            }
            list.setText(sb.toString());
            list.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            list.setTextColor(primaryTextColor(ctx));
            list.setLineSpacing(dp(ctx, 4), 1f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(ctx, 6);
            list.setLayoutParams(lp);
            root.addView(list);
        }

        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(root);
        scroll.setVerticalScrollBarEnabled(false);

        AlertDialog.Builder b = new AlertDialog.Builder(
                ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        b.setTitle("发现 " + target.displayName + " 新构建");
        b.setView(scroll);
        b.setPositiveButton("下载并安装", new android.content.DialogInterface.OnClickListener() {
            @Override
            public void onClick(android.content.DialogInterface d, int which) {
                startDownload(activity, target, build, settings);
            }
        });
        b.setNeutralButton("查看构建", new android.content.DialogInterface.OnClickListener() {
            @Override
            public void onClick(android.content.DialogInterface d, int which) {
                openUrl(activity, build.htmlUrl.length() > 0 ? build.htmlUrl : target.runUrl(build.runId));
            }
        });
        b.setNegativeButton("稍后", null);

        final AlertDialog dialog = b.create();
        dialog.setCanceledOnTouchOutside(true);
        try {
            dialog.show();
            // 「忽略此版本」放在次要位置，避免误点
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    long code = build.versionCode(target.versionBase);
                    if (code > 0) {
                        Local.ignoreVersion(activity, target.pkg, code);
                        Toast.makeText(activity, "已忽略 " + build.ciLabel(), Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                    }
                    return true;
                }
            });
        } catch (Throwable t) {
            Log.w("显示对话框失败", t);
        }
    }

    /** 拉起模块自己的下载界面（模块持有 REQUEST_INSTALL_PACKAGES 与 FileProvider）。 */
    private static void startDownload(Context ctx, Target target, Build build, Settings settings) {
        try {
            Intent i = new Intent();
            i.setClassName(Target.MODULE_PKG, Target.MODULE_PKG + ".app.DownloadActivity");
            // 没填 Token 走免 Token 中转源；填了 Token 走原直连
            boolean relay = settings == null || settings.token == null
                    || settings.token.trim().length() == 0;
            i.putExtra("relay", relay);
            i.putExtra("owner", target.owner);
            i.putExtra("repo", target.repo);
            i.putExtra("artifact", target.artifact);
            i.putExtra("runId", build.runId);
            i.putExtra("versionCode", build.versionCode(target.versionBase));
            i.putExtra("versionLabel", build.ciLabel());
            i.putExtra("sha", build.sha8());
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable t) {
            Log.w("拉起下载界面失败", t);
            Toast.makeText(ctx, "未能启动下载，请打开 KSU 内测版监控", Toast.LENGTH_LONG).show();
            openUrl(ctx, build.htmlUrl.length() > 0 ? build.htmlUrl : target.runUrl(build.runId));
        }
    }

    private static void openUrl(Context ctx, String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable t) {
            Log.w("打开链接失败", t);
        }
    }

    private static int dp(Context ctx, int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 跟随系统深浅色。 */
    private static int primaryTextColor(Context ctx) {
        return isNight(ctx) ? 0xFFECEFF1 : 0xFF1B1B1F;
    }

    private static int secondTextColor(Context ctx) {
        return isNight(ctx) ? 0xFFB0BEC5 : 0xFF5F6368;
    }

    private static boolean isNight(Context ctx) {
        try {
            int mode = ctx.getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
            return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 未使用但保留：纯文本兜底时的占位。 */
    @SuppressWarnings("unused")
    private static CharSequence join(List<String> list) {
        return TextUtils.join("\n", list);
    }

    @SuppressWarnings("unused")
    private static int transparent() {
        return Color.TRANSPARENT;
    }
}
