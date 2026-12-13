# ksu-beta-lsp

An LSPosed module that checks KernelSU / KernelSU-Next manager CI builds when the manager app is opened, and shows an update dialog with one-click download and install. No resident background process.

## Features

- Checks for new CI builds shortly after the manager app starts; failures are silent and never crash the manager.
- Update dialog showing the new version/build number, date and changelog, with **Download and update** (via Android DownloadManager and the system installer) or **Later**. The same build is not prompted again, and checks run at most once every 30 minutes.
- Supports KernelSU (`me.weishu.kernelsu`, tiann/KernelSU, `ksud`) and KernelSU-Next (`me.weishu.kernelsu.next`, KernelSU-Next/KernelSU-Next, `ksud_oss`).
- Version rule: an update is available when the installed manager's versionCode is lower than the latest CI run number.
- Optional GitHub Token (`Actions:read` only) stored only on the device; without one it falls back to unauthenticated API access with rate limits.
- Settings for notification sound and check interval, plus a diagnostics entry showing the last check result.

## Installation

1. Download the latest `app-debug.apk` from Releases.
2. Install it, enable the module in LSPosed, and select the KernelSU manager in scope (select both managers if both are installed).
3. Force-stop and reopen the manager, and enable the module in the manager's own module list (restart the device if needed).
4. Open the manager; if a newer CI build exists, an update dialog appears.

Note: the APK is named `app-debug.apk` because the CI build does not enable minify/shrink. Installing it over the previous version keeps settings and the token.

## License

MIT License. See the LICENSE file. Inspired by touchscale/ksu-beta-watcher; this module is an independent rewrite and does not copy its code.
