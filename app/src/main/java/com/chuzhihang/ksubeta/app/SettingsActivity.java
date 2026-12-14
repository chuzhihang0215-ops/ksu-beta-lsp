package com.chuzhihang.ksubeta.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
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
import com.chuzhihang.ksubeta.core.Relay;
import com.chuzhihang.ksubeta.core.Store;
import com.chuzhihang.ksubeta.core.Target;
import com.chuzhihang.ksubeta.core.TokenCheck;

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

        RemotePrefs.init(this);
        buildUi();
        requestNotificationPermission();

        // 打开模块本身时自动校验 Token（无/无效 → 弹窗索要）
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                autoCheckToken();
            }
        }, 800);

        // 打开模块本身时自动检查模块自身的 GitHub 新版本 → 有更新弹提示
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                SelfUpdater.autoCheck(SettingsActivity.this);
            }
        }, 1200);
    }

    private boolean tokenCheckedOnOpen = false;

    /** 打开模块本身时自动校验 Token：没有或无效 → 弹窗索要（带获取方法+获取按钮）。 */
    private void autoCheckToken() {
        if (tokenCheckedOnOpen) return;
        tokenCheckedOnOpen = true;
        final String t = Store.token(this);
        if (t == null || t.trim().length() == 0) {
            // 免 Token 模式：没填 Token 也能用（走中转源），不再弹窗索要
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final TokenCheck.Result r = TokenCheck.validate(t);
                if (r.state == TokenCheck.OK) return;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            TokenDialog.show(SettingsActivity.this, "GitHub Token 无效",
                                    "你填写的 GitHub Token 无效或已过期：\n" + r.message,
                                    t, new TokenDialog.OnSaved() {
                                        @Override
                                        public void onSaved(String token) {
                                            RemotePrefs.putString(SettingsActivity.this, Store.K_TOKEN, token);
                                            buildUi();
                                        }
                                    });
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
        }, "ksubeta-token-open-check").start();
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
                + "发现更新就在管理器里弹出更新对话框。\n"
                + "默认免 Token：自动走 GitHub Actions 中转源（本仓库 Release），不用填 GitHub Token；"
                + "填了 Token 则走 GitHub API 直连。");

        addSwitch("启用检查", Store.enabled(this), new OnChecked() {
            @Override
            public void onChecked(boolean v) {
                RemotePrefs.putBoolean(SettingsActivity.this, Store.K_ENABLED, v);
            }
        });

        addSwitch("发现更新时弹窗", Store.showDialog(this), new OnChecked() {
            @Override
            public void onChecked(boolean v) {
                RemotePrefs.putBoolean(SettingsActivity.this, Store.K_SHOW_DIALOG, v);
            }
        });

        addSwitch("静默模式（不弹窗，只用通知）", Store.notifyOnly(this), new OnChecked() {
            @Override
            public void onChecked(boolean v) {
                RemotePrefs.putBoolean(SettingsActivity.this, Store.K_NOTIFY_ONLY, v);
            }
        });

        addSwitch("调试模式（每次打开管理器都提示结果）", Store.debug(this), new OnChecked() {
            @Override
            public void onChecked(boolean v) {
                RemotePrefs.putBoolean(SettingsActivity.this, Store.K_DEBUG, v);
            }
        });

        addValueRow("检查间隔", Store.minInterval(this) + " 分钟", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editInterval();
            }
        });

        addValueRow("GitHub Token", Store.token(this).length() > 0 ? "已填写" : "未填写（可选，默认免 Token）",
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

        addButton("检查模块更新", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SelfUpdater.check(SettingsActivity.this);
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
                        RemotePrefs.putInt(SettingsActivity.this, Store.K_MIN_INTERVAL, v);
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
                .setMessage("可选。留空 = 默认的免 Token 中转源（推荐，可正常检查与下载）；填了 = 走 GitHub API 直连（需要 Actions: read 权限）。")
                .setView(et)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        RemotePrefs.putString(SettingsActivity.this, Store.K_TOKEN, et.getText().toString().trim());
                        buildUi();
                    }
                })
                .setNeutralButton("获取说明", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        showTokenGuide();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** GitHub Token 获取说明：三种方式任选其一。 */
    private void showTokenGuide() {
        String intro = "Token 是可选的：不填也能用（默认走 GitHub Actions 中转源）。\n"
                + "填了会走 GitHub API 直连，需要 Actions: read 权限。Token 只存在你本机，不会上传。\n\n"
                + "三种获取方式（任选一种，点下方按钮查看步骤）\n"
                + "· 方式一：细粒度 Token（推荐，权限最小）\n"
                + "· 方式二：经典 Token（步骤最少）\n"
                + "· 方式三：gh CLI（电脑上已装 gh 时用）\n\n"
                + "通用注意\n"
                + "· 只需读取 Actions 的权限，不要给仓库写权限\n"
                + "· 每个使用者需要自己的 Token（共享 Token 会被反编译提取，不安全）\n"
                + "· 过期后重新生成一个即可";
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("如何获取 GitHub Token")
                .setMessage(intro)
                .setPositiveButton("方式一：细粒度", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        showTokenGuideFine();
                    }
                })
                .setNeutralButton("方式二：经典", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        showTokenGuideClassic();
                    }
                })
                .setNegativeButton("方式三：gh CLI", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        showTokenGuideCli();
                    }
                })
                .show();
    }

    /** 方式一：细粒度 Token（推荐）。 */
    private void showTokenGuideFine() {
        String text = "方式一：细粒度 Token（推荐）\n"
                + "权限可以精确到「只读 Actions」，最安全。\n\n"
                + "1. 点下方按钮打开生成页（需登录 GitHub）\n"
                + "2. Token name 随便填，如 ksu-beta\n"
                + "3. Expiration 建议 90 天\n"
                + "4. Repository access 选\n"
                + "   Public Repositories (read-only access)\n"
                + "   （KernelSU 是公开仓库，不用授权自己的仓库）\n"
                + "5. Permissions → Repository permissions\n"
                + "   → 找到 Actions → 选 Read-only\n"
                + "6. 点 Generate token\n"
                + "7. 复制 github_pat_ 开头的字符串，回本模块粘贴保存";
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("方式一：细粒度 Token")
                .setMessage(text)
                .setPositiveButton("打开生成页", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        openUrl("https://github.com/settings/personal-access-tokens/new");
                    }
                })
                .setNegativeButton("返回", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        showTokenGuide();
                    }
                })
                .show();
    }

    /** 方式二：经典 Token。 */
    private void showTokenGuideClassic() {
        String text = "方式二：经典 Token（步骤最少）\n"
                + "勾选一项即可，但权限粒度比细粒度粗。\n\n"
                + "1. 点下方按钮打开生成页（需登录 GitHub）\n"
                + "2. Note 随便填，如 ksu-beta\n"
                + "3. Expiration 建议 90 天\n"
                + "4. 只勾选 workflow 这一项\n"
                + "   （它包含读取 Actions 产物的权限，其它都不勾）\n"
                + "5. 拉到底点 Generate token\n"
                + "6. 复制 ghp_ 开头的字符串，回本模块粘贴保存\n\n"
                + "注意：经典 Token 的 workflow 权限也含写工作流能力，\n"
                + "介意权限范围就用方式一。";
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("方式二：经典 Token")
                .setMessage(text)
                .setPositiveButton("打开生成页", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        openUrl("https://github.com/settings/tokens/new?scopes=workflow&description=ksu-beta");
                    }
                })
                .setNegativeButton("返回", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        showTokenGuide();
                    }
                })
                .show();
    }

    /** 方式三：gh CLI。 */
    private void showTokenGuideCli() {
        String text = "方式三：gh CLI（电脑上已装 gh 时用）\n\n"
                + "1. 电脑终端执行：gh auth token\n"
                + "2. 复制输出的字符串，回本模块粘贴保存\n\n"
                + "⚠ 重要提醒\n"
                + "gh auth token 输出的是你 gh 登录用的完整令牌，\n"
                + "权限等于你的账号（能读写你的仓库）。\n"
                + "把它填进 App 意味着这个令牌离开了电脑。\n"
                + "仅建议在私有/测试环境临时使用；\n"
                + "日常请用方式一或方式二生成最小权限令牌。\n\n"
                + "更稳妥的 CLI 做法：\n"
                + "gh auth login 用最小权限令牌登录，\n"
                + "或直接在网页按方式一生成。";
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("方式三：gh CLI")
                .setMessage(text)
                .setPositiveButton("gh 安装说明", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        openUrl("https://cli.github.com/");
                    }
                })
                .setNegativeButton("返回", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        showTokenGuide();
                    }
                })
                .show();
    }

    /** 关于页：开源信息、作者、引用的上游项目。 */
    private void showAbout() {
        String ver;
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            ver = "?";
        }
        String text = "KSU 内测版监控 · LSPosed 模块\n"
                + "版本 v" + ver + "\n\n"
                + "打开 KernelSU / KernelSU-Next 管理器时，自动检查官方 CI 的最新内测构建，"
                + "发现更新就在管理器里弹出对话框，可一键下载安装。\n\n"
                + "开源信息\n"
                + "本模块：github.com/chuzhihang0215-ops/ksu-beta-lsp\n"
                + "作者：chuzhihang0215-ops\n\n"
                + "引用的上游项目\n"
                + "github.com/touchscale/ksu-beta-watcher\n"
                + "作者：touchscale\n"
                + "本模块的 CI 监控思路、版本号规则（30000+提交总数）与 GitHub API "
                + "调用方式参考自该项目，在此致谢。上游未声明许可证，"
                + "本模块为独立重写实现。\n\n"
                + "支持的管理器\n"
                + "· KernelSU（me.weishu.kernelsu，tiann/KernelSU）\n"
                + "· KernelSU-Next（com.rifsxd.ksunext）";
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("关于")
                .setMessage(text)
                .setPositiveButton("本模块仓库", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        openUrl("https://github.com/chuzhihang0215-ops/ksu-beta-lsp");
                    }
                })
                .setNeutralButton("上游项目", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        openUrl("https://github.com/touchscale/ksu-beta-watcher");
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开浏览器", Toast.LENGTH_SHORT).show();
        }
    }

    /** 自检：把「作用域/注入/网络/判定」逐项过一遍，指出卡在哪。 */
    private void runSelfCheck() {
        StringBuilder sb = new StringBuilder();
        SharedPreferences ping = getSharedPreferences(PingReceiver.FILE, MODE_PRIVATE);

        // ① 目标管理器
        sb.append("① 目标管理器\n");
        boolean anyInstalled = false;
        for (int i = 0; i < Target.all().size(); i++) {
            Target t = Target.all().get(i);
            Installed ins = Installed.read(this, t);
            if (ins.present) anyInstalled = true;
            sb.append("   ").append(t.displayName).append("：")
                    .append(ins.present ? "已装 " + ins.label() : "未装").append('\n');
        }
        if (!anyInstalled) {
            sb.append("   → 本机没有受支持的管理器，模块不会做事\n");
        }
        sb.append('\n');

        // ② 注入状态
        sb.append("② 注入状态\n");
        boolean injected = false;
        for (int i = 0; i < Target.all().size(); i++) {
            Target t = Target.all().get(i);
            long last = ping.getLong("ping_" + t.pkg, 0L);
            if (last > 0) {
                injected = true;
                sb.append("   ").append(t.displayName).append(" 已注入，最后活动 ")
                        .append(fmtTime(last)).append('\n');
            }
        }
        if (!injected) {
            sb.append("   ✗ 没有心跳 → 模块没在管理器进程里跑起来\n");
            sb.append("     检查：LSPosed 已启用本模块 / 作用域已勾选管理器 / 装完重启了管理器\n");
        }
        sb.append('\n');

        // ③ 最近一次检查的诊断流水
        sb.append("③ 最近一次检查\n");
        String log = "";
        for (int i = 0; i < Target.all().size(); i++) {
            Target t = Target.all().size() > i ? Target.all().get(i) : null;
            if (t == null) continue;
            long at = ping.getLong("diag_at_" + t.pkg, 0L);
            if (at <= 0) continue;
            String value = ping.getString("diag_value_" + t.pkg, "");
            String level = ping.getString("diag_level_" + t.pkg, "info");
            String mark = "fail".equals(level) ? "✗" : ("ok".equals(level) ? "✓" : "·");
            sb.append("   ").append(mark).append(' ').append(value)
                    .append("   (").append(fmtTime(at)).append(")\n");
            String l = ping.getString("diag_log_" + t.pkg, "");
            if (l.length() > 0) {
                sb.append("   ── 过程 ──\n");
                for (String line : l.split("\n")) {
                    sb.append("     ").append(line).append('\n');
                }
            }
        }
        if (!injected) {
            sb.append("   （还没有检查记录）\n");
        }
        sb.append('\n');

        // ④ 当前设置
        sb.append("④ 当前设置\n");
        sb.append("   总开关：").append(Store.enabled(this) ? "开" : "关").append('\n');
        sb.append("   弹窗：").append(Store.showDialog(this) ? "开" : "关（改用通知）").append('\n');
        sb.append("   静默模式：").append(Store.notifyOnly(this) ? "开" : "关").append('\n');
        sb.append("   检查间隔：").append(Store.minInterval(this)).append(" 分钟\n");
        sb.append("   Token：").append(Store.token(this).length() > 0 ? "已填" : "未填").append('\n');
        if (Store.token(this).length() == 0) {
            sb.append("   ⚠ 未填 Token 时 GitHub 匿名接口只有 60 次/小时限额，很容易被限流\n");
        }
        sb.append('\n');
        sb.append("日志：adb logcat -s KSUBetaLSP");

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("运行自检")
                .setMessage(sb.toString())
                .setPositiveButton("好", null)
                .show();
    }

    private static String fmtTime(long t) {
        try {
            return new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US)
                    .format(new java.util.Date(t));
        } catch (Throwable e) {
            return String.valueOf(t);
        }
    }

    private void showHelp() {
        String text = "工作原理\n"
                + "打开管理器主界面时，模块在管理器进程内检查官方 CI 的最新构建，"
                + "发现比本机新就在管理器里弹出对话框。\n\n"
                + "没反应时依次检查\n"
                + "1. LSPosed 里模块已启用\n"
                + "2. 作用域勾选了「KernelSU」（或 KernelSU-Next）\n"
                + "3. 把管理器从最近任务划掉后重新打开\n"
                + "4. 已到检查间隔（默认 10 分钟）\n\n"
                + "默认免 Token：自动走 GitHub Actions 中转源，无需任何 Token。\n"
                + "想直连 GitHub API 才需要填 Token（Actions: read）。\n\n"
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
                        Build newest;
                        if (token.trim().length() == 0 && Relay.supports(t)) {
                            Relay.Info ri = Relay.fetch();
                            newest = Relay.toBuild(ri, t);
                            out.append("  数据源：免 Token 中转（kernelsu-latest）\n");
                        } else {
                            List<Build> builds = GitHub.fetchRuns(t, 5, token);
                            if (builds.isEmpty()) {
                                out.append("  没有成功的构建\n");
                                continue;
                            }
                            newest = builds.get(0);
                            long count = GitHub.commitCount(t, newest.headSha, token);
                            if (count > 0) newest = newest.withCommitCount(count);
                        }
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
        menu.add(0, 2, 0, "关于");
        menu.add(0, 1, 1, "打开 LSPosed");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 2) {
            showAbout();
            return true;
        }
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
