# ksu-beta-lsp

[中文说明](README.md)

An LSPosed module that checks KernelSU / KernelSU-Next manager CI builds when the manager app is opened, and shows an update dialog with one-click download and install. No resident background process.

## Features

- Hooks `Application.attachBaseContext` in the manager app, then checks for new CI builds on its own thread about 1 second after startup; failures are silent and never crash the manager.
- Update dialog showing the new version/build number, date and changelog (from the GitHub Release notes), with **Download and update** (via Android DownloadManager and the system installer) or **Later**. Updates are re-shown on each manager launch (throttled by a 30-minute cache); long-pressing Later ignores that version permanently.
- Supports KernelSU (`me.weishu.kernelsu`, tiann/KernelSU, `ksud`) and KernelSU-Next (`com.rifsxd.ksunext`, KernelSU-Next/KernelSU-Next, `ksud_oss`).
- Version rule: an update is available when the installed manager's versionCode is lower than the latest CI build's versionCode (30000 + commit count).
- Checking the build list needs no token, but downloading CI artifacts requires a GitHub Token with `Actions:read` permission, stored only on the device.
- Settings for enabling checks, popup/notification mode, and check interval (default 30 minutes), plus a diagnostics entry showing the last check result.

## Installation

1. Make sure LSPosed is installed.
2. Install this module's APK from Releases and enable it in LSPosed, selecting the KernelSU manager in scope (select both managers if both are installed).
3. Open the module app and enter a GitHub Token with `Actions:read` permission (required for downloading; token creation is linked in the app).
4. Swipe away and reopen the manager (restart the device if needed), enable the module in the manager's own module list, and open the manager; if a newer CI build exists, an update dialog appears.

Note: the APK is named `app-debug.apk` because the CI build does not enable minify/shrink. Installing it over the previous version keeps settings and the token.

## License

MIT License. See the LICENSE file. Inspired by touchscale/ksu-beta-watcher; this module is an independent rewrite and does not copy its code.
