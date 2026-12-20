[English](README.en.md)

# KSU 内测版监控 · LSPosed 模块

把 [touchscale/ksu-beta-watcher](https://github.com/touchscale/ksu-beta-watcher) 的「轮询 CI、发现新构建、提醒更新」这套能力，做成一个 **LSPosed / Xposed 模块**：

> 只要打开 **KernelSU**（或 KernelSU-Next）管理器，模块就在管理器**内部**检查官方 CI 的最新内测构建。发现有比本机更新的版本时，直接在管理器界面弹出更新对话框，可以一键下载并安装。

不用另外开一个 App、不用常驻后台、不用保活、不用通知轰炸。

## 它是怎么工作的

```
管理器进程启动
  └─ XposedInit（assets/xposed_init）
       └─ hook Application.attachBaseContext（onCreate 兜底）
            └─ registerActivityLifecycleCallbacks(Watch)
                 └─ MainActivity resumed
                      ├─ 读设置（XSharedPreferences）
                      ├─ 节流：距上次检查 >= 检查间隔？
                      └─ 后台线程 Check
                           ├─ GitHub API：拉该工作流的成功构建
                           ├─ GitHub API：算最新构建的提交总数 → versionCode
                           ├─ 与本机已装 versionCode 比较
                           ├─ GitHub API：compare 取更新日志
                           └─ 回主线程 → Dialog.show()
                                └─「下载并安装」→ 模块的 DownloadActivity
                                     └─ 下载产物 zip → 解出 APK → PackageInstaller
```

**关键点：不 hook 管理器内部的任何具体方法。** 只用 `Application` + `ActivityLifecycleCallbacks` 判断「管理器主界面被打开了」。所以管理器升级、改混淆、换 Compose 版本都不会导致模块失效。

## 支持的管理器

| 管理器 | 包名 | CI 来源 | 分支 | 产物 |
|---|---|---|---|---|
| KernelSU | `me.weishu.kernelsu` | `tiann/KernelSU` `build-manager.yml` | `main` | `manager` |
| KernelSU-Next | `com.rifsxd.ksunext` | `KernelSU-Next/KernelSU-Next` `build-manager-ci.yml` | `dev` | `manager` |

版本号规则与官方管理器一致：

```
versionCode = 30000 + 该提交上的提交总数（git rev-list --count HEAD）
显示编号     = #ci_<提交总数>
```

判定「有更新」用 `已装 versionCode < 最新构建 versionCode`；拿不到提交数时退回比较 commit 短哈希。

## 安装

1. 装好 LSPosed（KernelSU / KernelSU-Next 均可）。
2. 安装本模块 APK，在 LSPosed 里启用。
3. **作用域勾选「KernelSU」**（或 KernelSU-Next）。
4. 打开模块 App，填 GitHub Token（见下）。
5. 从最近任务划掉管理器，重新打开 → 就会检查一次。

## GitHub Token

- 检查构建列表用公开 API，**不需要** Token。
- **下载** CI 产物必须带 Token：不带会返回 401。Token 只需要 `Actions: read` 权限（细粒度 Token 即可，不用给仓库写权限）。
- Token 只存在本机模块的 SharedPreferences 里，不会上传到任何地方。

> 原项目 `ksu-beta-watcher` 内置了一个 AES-GCM 混淆的 Token。**本模块不使用那个内置 Token**：把一个共享 Token 硬编码进 APK 谁都能反编译取出来，对仓库所有者是风险。请填自己的。

## 设置项

| 设置 | 默认 | 说明 |
|---|---|---|
| 启用检查 | 开 | 总开关 |
| 调试模式 | 关 | 每次打开管理器都强制检查并用 Toast 提示结果（含失败原因），跳过节流与"已提示过"限制 |
| 发现更新时弹窗 | 开 | 关掉则改用通知 |
| 静默模式 | 关 | 不弹窗，只发通知 |
| 检查间隔 | 30 分钟 | 范围 5–1440，避免频繁打开管理器时反复请求 |
| GitHub Token | 空 | 下载用 |

「立即检查更新」按钮走的是和钩子完全一样的判断逻辑，装完模块可以先点它确认配置没问题。

## 一些设计取舍

- **对话框在管理器进程里画**：用的是 `android.app.AlertDialog` + 纯代码构建布局。不加载模块的资源表（模块资源没有注入目标进程，加载会失败）。
- **下载放在模块自己进程**：`DownloadActivity` 由弹窗通过显式 Intent 拉起，联网、`REQUEST_INSTALL_PACKAGES`、安装会话都在模块进程完成，不碰管理器的权限。
- **有更新就持续提醒**：只要还没装上新版，每次打开管理器都弹窗（网络检查有间隔节流，节流期间用缓存直接弹）。长按「稍后」可彻底忽略某个版本；装上新版后自动停止提醒。
- **失败静默**：网络错误、限流、没产物都只写 logcat / LSPosed 日志，不打扰用户。

## 构建

### 云端（推荐）

推到 `main` 即自动构建，产物在 Actions artifact 和 Releases 里。

可选 Secret（有就签正式包）：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。

### 本地（不需要 Android SDK）

```bash
./local-build.sh 1.0.0 1
```

只用 `aapt2 + javac + d8 + zipalign + apksigner`，产物 `KSUBetaLSP-v1.0.0.apk`。
需要预先准备 `android.jar`（`ANDROID_JAR` 环境变量）、`r8.jar`（`R8_JAR`）。

## 排障

看日志：

```bash
adb logcat -s KSUBetaLSP
```

或在 LSPosed 管理器 → 日志里搜 `KSUBetaLSP`。

| 现象 | 原因 |
|---|---|
| 打开管理器没反应 | 作用域没勾管理器；或模块没启用；或管理器进程不是主进程 |
| 一直提示「已是最新」 | 本机版本已是最新；或提交数取不到（限流） |
| 不弹窗 | 设了静默模式；或该版本已提示过（长按「稍后」可忽略）；或没到检查间隔 |
| 下载失败 401 | Token 无效或没有 `Actions: read` |
| 下载失败 404 | 产物过期（GitHub 只保留 90 天） |
| 安装失败 | 签名不一致，需先卸载旧管理器（会丢模块列表，先备份） |

## 开源与致谢

- **本模块**：[chuzhihang0215-ops/ksu-beta-lsp](https://github.com/chuzhihang0215-ops/ksu-beta-lsp)，作者 chuzhihang0215-ops，MIT License。
- **引用的上游项目**：[touchscale/ksu-beta-watcher](https://github.com/touchscale/ksu-beta-watcher)，作者 touchscale。本模块的 CI 监控思路、版本号规则（`30000 + 提交总数`）与 GitHub API 调用方式参考自该项目，在此致谢。上游未声明许可证，本模块为独立重写实现，未复制其代码。

## 许可

MIT License，见 [LICENSE](LICENSE)。

## 技术栈说明（v2.0 起）

v2.0 已从**已废弃的旧版 XposedBridge API**（`de.robv.android.xposed.*`）迁移到 **libxposed 现代 API**（`io.github.libxposed.*`），消除 LSPosed「使用了已废弃且即将移除的功能」警告：

| | 旧版（≤1.7.1） | 现代 API（≥2.0） |
|---|---|---|
| 入口 | `assets/xposed_init` + `IXposedHookLoadPackage` | `META-INF/xposed/java_init.list` + `extends XposedModule` |
| 元数据 | manifest 里 `xposedmodule` / `xposedscope` 等 | `META-INF/xposed/{java_init,scope}.list` + `module.prop` |
| 挂钩 | `XposedBridge.hookAllMethods` | `hook(Method).intercept(...)` 拦截器链 |
| 设置共享 | `XSharedPreferences`（已移除） | `getRemotePreferences()` + XposedService 写入 |

## 免 Token 模式（v2.2 起，默认）

默认不需要任何 GitHub Token：

- 本仓库的 `relay-kernelsu.yml` 每 20 分钟用 Actions 自带的 `GITHUB_TOKEN` 把 `tiann/KernelSU` `build-manager.yml` 最新成功构建的 `manager` 产物转存为公开 Release 资产（tag `kernelsu-latest`，含 `manager.zip` 和 `latest.json`）。
- 模块没有 Token 时就读这份 `latest.json` 判断更新，点「下载并安装」直接从 `manager.zip` 下载——全程匿名，无 API 限额。
- 填了 GitHub Token 时仍走原来的 GitHub API 直连路径（可选）。
- KernelSU-Next 暂无中转源，仍需 Token。

## 模块自身更新检测

打开模块 App 时会自动查本仓库的 GitHub Releases（30 分钟节流一次）：

- 有新版本 → 弹「发现模块新版本 vX.Y.Z」对话框，列出**更新内容**，可「下载并安装」/「查看发布页」/「稍后」
- 设置页有「检查模块更新」按钮可手动检查
- 下载的是 release 里的 APK 资产（公开，匿名可下），下载完走已有 PackageInstaller 安装确认框

## 版本记录

- **v2.4.4** 修 relay workflow 的 artifacts 分页 bug：接口默认 per_page=30，该 run 有 32 个 artifact，`manager` 在第 2 页被漏掉 → 每天报「中继内核SU管理器构建工作流运行失败」邮件。改 per_page=100 + 翻页，加 manager-gradle 兜底。

- **v2.4.3** 修：清空 Token 后残留的管理进程 managerToken 旧缓存会让 Dialog 误判“有 Token”→ relay 标志 false → DownloadActivity 报「还没填 GitHub Token」。去掉旧缓存兜底，且 DownloadActivity 见 token 为空一律走 relay。模块自更新自动检测去掉 30 分钟节流（只在同进程自动查一次）。

- **v2.4.2** 免 Token 中转下载改为手动处理 302 跳转（github.com → release-assets.githubusercontent.com 跨域）；模块自更新下载同样处理。

- **v2.4** 模块自身更新检测（GitHub Releases → 新版本弹窗 + 更新内容 + 下载安装）；发布说明改由 git log 自动生成（Release body = 本次提交列表）。

- **v2.3** 补 `onPackageReady` 入口（官方示例的 hook 落点，用 `param.getClassLoader()`）；hook 挂在 `onPackageLoaded` 和 `onPackageReady` 两处，谁先成功谁生效、不重复。日志同时写入 LSPosed 日志（LSPosed 管理器→日志可看 `KSUBetaLSP`）。

- **v2.2.1** 修复 Diag 诊断广播缺 intent-filter（「运行自检」一直读不到检查流水）；检查失败改为始终 Toast 提示（不再只在调试模式）。

- **v2.2** 新增免 Token 模式：无 Token 时走 GitHub Actions 中转的 Release 资产（`kernelsu-latest`），检查与下载都不再要求 Token；`Token` 变为可选项。

- **v2.1** 自动校验 GitHub Token：打开管理器或打开模块本身时，没有 Token / Token 无效会自动弹窗索要——弹窗里有获取方法说明、「去获取 Token」按钮（跳浏览器打开 GitHub Token 创建页）和输入框，保存前先在线验证。

- **v2.0** 迁移到 libxposed 现代 API，消除 LSPosed 废弃警告；设置改用 Remote Preferences，模块 App 通过 XposedService 写入并双向兜底本地存储。

- **v1.7.1** Token 获取说明扩展为三种方式：细粒度 Token（推荐）、经典 Token、gh CLI（含权限风险提醒），每种都可一键打开对应页面。

- **v1.6** 修复安装「状态码 -1」：-1 是 STATUS_PENDING_USER_ACTION（需要用户确认），现在会正确拉起系统安装确认框。弹窗策略改为「有更新就每次打开都提醒」，节流期间用缓存弹窗；装上新版自动停止。

- **v1.5** 新增调试模式与诊断回传：每次检查的结果（含失败原因）通过广播回传到模块，「运行自检」页直接展示完整过程，不再需要翻 logcat。修复匿名请求被 GitHub 限流（60 次/小时）时静默失败的问题。
- **v1.4** 修复 v1.3.0 入口日志使用可能为 null 的 lpparam.appInfo 导致 NPE、所有 hook 装不上的致命问题；每个 hook 独立 try/catch。

- **v1.2** 修正 hook 挂载点（`attachBaseContext` 声明在 `ContextWrapper`，原先 hook `Application` 永远不命中，模块实际不生效）；三条路径统一进 `Watch`，去抖改成进程级静态；补核心逻辑单测 `tools/test`。
- **v1.1** 补「安装未知应用」权限引导、Android 13+ 通知权限请求、内置排障说明页。
- **v1.0** 首版：hook 管理器主界面、检查 CI、弹窗、下载安装。
