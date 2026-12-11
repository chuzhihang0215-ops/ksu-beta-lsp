package com.chuzhihang.ksubeta.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.chuzhihang.ksubeta.core.Build;
import com.chuzhihang.ksubeta.core.GitHub;
import com.chuzhihang.ksubeta.core.Installed;
import com.chuzhihang.ksubeta.core.Store;
import com.chuzhihang.ksubeta.core.Target;

import java.util.List;

/**
 * 模块设置页：开关、检查间隔、GitHub Token，以及「立即检查」用于验证配置。
 * 界面全部用代码搭，不依赖任何资源布局或第三方库。
 */
public class SettingsActivity extends Activity {

    private LinearLayout content;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        content.setPadding(pad, pad, pad, pad);
        scroll.addView(content);
        setContentView(scroll);

        buildUi();
        requestNotificationPermission();
    }

    /** Android 13+ 需要运行时通知权限，否则安装结果看不到。 */
    private void requestNotificationPermission() {
        try {
            if (android.os.Build.VERSION.SDK_INT < 33) return;
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1001);
        } catch (Throwable ignored) {
        }
    }

    private void buildUi() {
        content.removeAllViews();

        addTitle("KSU 内测版监控 · LSPosed 模块");
        addCaption("打开 KernelSU / KernelSU-Next 管理器时，自动检查官方 CI 的最新内测构建，"
                + "发现更新就在管理器里弹出更新对话框。");

        addSwitch("启用检查", Store.enabled(this), new OnChecked() {
            @Override
            public void onChecked(boolean v) {
                Store.open(SettingsActivity.this).edit().putBoolean(Store.K_ENABLED, v).apply();
            }
        });

        addSwitch("发现更新时弹窗", Store.showDialog(this), new OnChecked() {
            @Override
            public void onChecked(boolean v) {
                Store.open(SettingsActivity.this).edit().putBoolean(Store.K_SHOW_DIALOG, v).apply();
            }
        });

        addSwitch("静默模式（不弹窗，只用通知）", Store.notifyOnly(this), new OnChecked() {
            @Override
            public void onChecked(boolean v) {
                Store.open(SettingsActivity.this).edit().putBoolean(Store.K_NOTIFY_ONLY, v).apply();
            }
        });

        addValueRow("检查间隔", Store.minInterval(this) + " 分钟", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editInterval();
            }
        });

        addValueRow("GitHub Token", Store.token(this).length() > 0 ? "已填写" : "未填写（下载需要）",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        editToken();
                    }
                });

        addButton("立即检查更新", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                manualCheck();
            }
        });

        addButton("运行自检", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runSelfCheck();
            }
        });

        addButton("说明 / 排障", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showHelp();
            }
        });

        addButton("查看已安装管理器版本", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showInstalled();
            }
        });

        status = new TextView(this);
        status.setTextSize(13);
        status.setPadding(0, dp(16), 0, 0);
        status.setText("提示：改完设置后建议重启一次管理器（从最近任务划掉再打开），"
                + "让新设置生效。需要授予通知权限才能看到安装结果。");
        content.addView(status);
    }

    // ---------- 各项交互 ----------

    private void editInterval() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setText(String.valueOf(Store.minInterval(this)));
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("检查间隔（分钟，5–1440）")
                .setView(et)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        int v;
                        try {
                            v = Integer.parseInt(et.getText().toString().trim());
                        } catch (Throwable t) {
                            v = 30;
                        }
                        if (v < 5) v = 5;
                        if (v > 1440) v = 1440;
                        Store.open(SettingsActivity.this).edit()
                                .putInt(Store.K_MIN_INTERVAL, v).apply();
                        buildUi();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void editToken() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        et.setHint("ghp_… 或 github_pat_…");
        et.setText(Store.token(this));
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("GitHub Token")
                .setMessage("只需要 Actions: read 权限，用于下载 CI 产物。留空则无法下载，但检查更新仍可用。")
                .setView(et)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Store.open(SettingsActivity.this).edit()
                                .putString(Store.K_TOKEN, et.getText().toString().trim()).apply();
                        buildUi();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 自检：把「作用域/注入/网络/判定」逐项过一遍，指出卡在哪。 */
    private void runSelfCheck() {
        StringBuilder sb = new StringBuilder();
        // 1 作用域
        sb.append("① 作用域\n");
        boolean anyInstalled = false;
        for (int i = 0; i < Target.all().size(); i++) {
            Target t = Target.all().get(i);
            Installed ins = Installed.read(this, t);
            if (ins.present) anyInstalled = true;
            sb.append("   ").append(t.displayName).append("：")
                    .append(ins.present ? "已安装 " + ins.label() : "未安装").append('\n');
        }
        if (!anyInstalled) {
            sb.append("   → 本机没有受支持的管理器，模块不会做任何事\n");
        }
        sb.append("   请在 LSPosed 里确认已勾选对应管理器\n\n");

        // 2 模块是否被注入：靠心跳广播回传（跨进程读不到对方 sp）
        sb.append("② 注入状态\n");
        boolean injected = false;
        for (int i = 0; i < Target.all().size(); i++) {
            Target t = Target.all().get(i);
            long last = getSharedPreferences(PingReceiver.FILE, MODE_PRIVATE)
                    .getLong("ping_" + t.pkg, 0L);
            if (last > 0) {
                injected = true;
                sb.append("   ").append(t.displayName).append(" 上次检查：")
                        .append(new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US)
                                .format(new java.util.Date(last))).append('\n');
            }
        }
        if (!injected) {
            sb.append("   还没有检查记录 → 说明模块没在管理器里跑起来\n");
            sb.append("   常见原因：作用域没勾 / 模块没启用 / 装完没重启管理器\n");
        }
        sb.append('\n');

        // 3 设置
        sb.append("③ 当前设置\n");
        sb.append("   总开关：").append(Store.enabled(this) ? "开" : "关").append('\n');
        sb.append("   检查间隔：").append(Store.minInterval(this)).append(" 分钟\n");
        sb.append("   Token：").append(Store.token(this).length() > 0 ? "已填" : "未填（下载需要）").append('\n');
        sb.append('\n');
        sb.append("详细日志：adb logcat -s KSUBetaLSP\n");
        sb.append("模块注入成功时会打印「模块已注入进程」");

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("运行自检")
                .setMessage(sb.toString())
                .setPositiveButton("好", null)
                .show();
    }

    private void showHelp() {
        String text = "工作原理\n"
                + "打开管理器主界面时，模块在管理器进程内检查官方 CI 的最新构建，"
                + "发现比本机新就在管理器里弹出对话框。\n\n"
                + "没反应时依次检查\n"
                + "1. LSPosed 里模块已启用\n"
                + "2. 作用域勾选了「KernelSU」（或 KernelSU-Next）\n"
                + "3. 把管理器从最近任务划掉后重新打开\n"
                + "4. 已到检查间隔（默认 30 分钟）\n\n"
                + "下载需要 GitHub Token，只要 Actions: read 权限。\n\n"
                + "日志：adb logcat -s KSUBetaLSP";
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("说明 / 排障")
                .setMessage(text)
                .setPositiveButton("好", null)
                .show();
    }

    private void showInstalled() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Target.all().size(); i++) {
            Target t = Target.all().get(i);
            Installed ins = Installed.read(this, t);
            sb.append(t.displayName).append('\n');
            sb.append("  包名  ").append(t.pkg).append('\n');
            sb.append("  版本  ").append(ins.label()).append('\n');
            sb.append("  来源  ").append(t.owner).append('/').append(t.repo)
                    .append(" (").append(t.branch).append(")\n\n");
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("已安装的管理器")
                .setMessage(sb.toString().trim())
                .setPositiveButton("好", null)
                .show();
    }

    /** 立即检查：走和钩子完全一样的判断逻辑，方便在没有 root 环境时验证。 */
    private void manualCheck() {
        final ProgressDialog pd = new ProgressDialog(this);
        pd.setMessage("正在检查…");
        pd.setCancelable(false);
        pd.show();

        new Thread(new Runnable() {
            @Override
            public void run() {
                final StringBuilder out = new StringBuilder();
                try {
                    String token = Store.token(SettingsActivity.this);
                    for (int i = 0; i < Target.all().size(); i++) {
                        Target t = Target.all().get(i);
                        Installed ins = Installed.read(SettingsActivity.this, t);
                        out.append(t.displayName).append("：");
                        if (!ins.present) {
                            out.append("未安装\n");
                            continue;
                        }
                        out.append("已装 ").append(ins.label()).append('\n');
                        List<Build> builds = GitHub.fetchRuns(t, 5, token);
                        if (builds.isEmpty()) {
                            out.append("  没有成功的构建\n");
                            continue;
                        }
                        Build newest = builds.get(0);
                        long count = GitHub.commitCount(t, newest.headSha, token);
                        if (count > 0) newest = newest.withCommitCount(count);
                        out.append("  最新 ").append(newest.ciLabel())
                                .append("  ").append(newest.sha8()).append('\n');
                        out.append("  ").append(newest.title).append('\n');
                        out.append("  ").append(ins.isOlderThan(newest, t) ? "→ 有更新" : "→ 已是最新")
                                .append('\n');
                    }
                } catch (Throwable e) {
                    out.append("\n检查失败：").append(e.getMessage() == null ? e.toString() : e.getMessage());
                }
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            pd.dismiss();
                        } catch (Throwable ignored) {
                        }
                        new AlertDialog.Builder(SettingsActivity.this,
                                android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                .setTitle("检查结果")
                                .setMessage(out.toString().trim())
                                .setPositiveButton("好", null)
                                .show();
                    }
                });
            }
        }, "ksubeta-manual").start();
    }

    // ---------- 简易 UI 构件 ----------

    private interface OnChecked {
        void onChecked(boolean v);
    }

    private void addTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(20);
        tv.setPadding(0, 0, 0, dp(8));
        content.addView(tv);
    }

    private void addCaption(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setAlpha(0.7f);
        tv.setPadding(0, 0, 0, dp(18));
        content.addView(tv);
    }

    private void addSwitch(String label, boolean checked, final OnChecked cb) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextSize(15);
        sw.setChecked(checked);
        sw.setPadding(0, dp(6), 0, dp(6));
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                cb.onChecked(isChecked);
            }
        });
        content.addView(sw);
    }

    private void addValueRow(String label, String value, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(12), 0, dp(12));
        row.setOnClickListener(onClick);
        row.setClickable(true);

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(15);
        l.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(l);

        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(15);
        v.setAlpha(0.7f);
        row.addView(v);
        content.addView(row);
    }

    private void addButton(String label, View.OnClickListener onClick) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(15);
        tv.setPadding(0, dp(14), 0, dp(14));
        tv.setOnClickListener(onClick);
        tv.setClickable(true);
        content.addView(tv);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, "打开 LSPosed");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            try {
                startActivity(new Intent().setClassName("org.lsposed.manager",
                        "org.lsposed.manager.ui.activity.MainActivity"));
            } catch (Throwable t) {
                Toast.makeText(this, "没找到 LSPosed 管理器", Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
