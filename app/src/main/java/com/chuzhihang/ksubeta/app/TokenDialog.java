package com.chuzhihang.ksubeta.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.chuzhihang.ksubeta.core.TokenCheck;

/**
 * 「索要 GitHub Token」的对话框。管理器进程（hook 侧）和模块 App 都会用。
 *
 * 内容：为什么需要 → 怎么获取（分步）→ 输入框粘贴 → 保存并验证
 * 按钮：「去获取 Token」直接跳浏览器打开 GitHub 的 Token 创建页。
 */
public final class TokenDialog {

    /** GitHub 细粒度 Token 的创建页（权限最小，推荐）。 */
    public static final String TOKEN_URL = "https://github.com/settings/personal-access-tokens/new";

    public interface OnSaved {
        void onSaved(String token);
    }

    private TokenDialog() {
    }

    private static final String HOWTO =
            "获取方法（约 1 分钟）：\n"
            + "1. 点下方「去获取 Token」→ 浏览器打开 GitHub 生成页（需登录）\n"
            + "2. Repository access 选 Public Repositories (read-only)\n"
            + "3. Permissions → Repository permissions → Actions → 选 Read-only\n"
            + "4. 点 Generate token → 复制 github_pat_ 开头的字符串\n"
            + "5. 粘贴到下面的输入框，点「保存并验证」";

    /**
     * 弹出索要对话框。
     *
     * @param reason  为什么弹（缺 Token / Token 无效…）
     * @param prefill 输入框预填内容（已有 token 时方便修改）
     * @param onSaved 验证通过后的保存回调（由调用方决定存哪里）
     */
    public static void show(final Activity activity, final String title, final String reason,
                            final String prefill, final OnSaved onSaved) {
        if (activity == null || activity.isFinishing()) return;

        int pad = (int) (16 * activity.getResources().getDisplayMetrics().density);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, 0);

        TextView msg = new TextView(activity);
        msg.setText(reason + "\n\n" + HOWTO);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        msg.setLineSpacing(0f, 1.05f);
        root.addView(msg);

        final EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("粘贴 GitHub Token（github_pat_... 或 ghp_...）");
        input.setSingleLine(true);
        if (prefill != null && prefill.length() > 0) input.setText(prefill);
        root.addView(input);

        AlertDialog.Builder b = new AlertDialog.Builder(activity,
                android.R.style.Theme_DeviceDefault_Dialog_Alert);
        b.setTitle(title);
        b.setView(root);
        b.setPositiveButton("保存并验证", null);
        b.setNeutralButton("去获取 Token", null);
        b.setNegativeButton("稍后", null);

        final AlertDialog dialog = b.create();
        dialog.show();

        // 「去获取 Token」→ 浏览器打开 GitHub Token 创建页
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openTokenPage(activity);
            }
        });

        // 「保存并验证」：自定义点击（默认点击会直接关掉对话框，验证失败还想留在原地）
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String t = input.getText().toString().trim();
                if (t.length() == 0) {
                    Toast.makeText(activity, "请先粘贴 GitHub Token", Toast.LENGTH_SHORT).show();
                    return;
                }
                Toast.makeText(activity, "正在验证 Token…", Toast.LENGTH_SHORT).show();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final TokenCheck.Result r = TokenCheck.validate(t);
                        activity.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    if (r.state == TokenCheck.OK) {
                                        if (onSaved != null) onSaved.onSaved(t);
                                        dialog.dismiss();
                                        Toast.makeText(activity, "Token 验证通过，已保存",
                                                Toast.LENGTH_SHORT).show();
                                    } else if (r.state == TokenCheck.INVALID) {
                                        Toast.makeText(activity, "Token 无效：" + r.message,
                                                Toast.LENGTH_LONG).show();
                                    } else {
                                        Toast.makeText(activity, "验证失败：" + r.message,
                                                Toast.LENGTH_LONG).show();
                                    }
                                } catch (Throwable ignored) {
                                }
                            }
                        });
                    }
                }, "ksubeta-token-check").start();
            }
        });
    }

    /** 用浏览器打开 GitHub Token 创建页。 */
    public static void openTokenPage(Activity activity) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(TOKEN_URL));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(activity, "没有可用的浏览器，请手动打开：\n" + TOKEN_URL,
                    Toast.LENGTH_LONG).show();
        }
    }
}
