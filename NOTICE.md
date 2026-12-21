# 修改声明 / NOTICE

本仓库是 iDroid v0.11.0（https://github.com/tiann/iDroid ，GPL-3.0-or-later）的二创作品。
下面的文件由 OpenDroid 修改，改动日期 2026-12，每个文件头部也有一行 `Modified for OpenDroid, 2026-12` 的声明。

## 内核（kernel/）

- `iokit.cpp` —— disp0 的显示属性、iOS 18 的背光标定字典、IOMFB selector 的诊断日志、display link 的 frame info
- `loader.cpp` —— 18 自己的 Metal 合成恢复（`restore_metal_compositor_18`）、`needs_metal()` 的 18 分支
- `proc.cpp` —— `ikernel: exec <path>` 日志
- `identity.cpp` —— 18 的 Darwin 版本口径
- `ios18.h` —— 新增，编译期区分 18
- `bsd_sysctl.cpp` —— `kern.osrelease` 在 18 上的取值

## 固件准备（tools/fwprep/）

- `cache.go` —— 18.6.1 的缓存补丁表与按 UUID 分派
- `main.go` —— `reopen-setup` 子命令
- `setupassistant.go` —— 重跑设置向导

## App（app/src/dev/idroid/panel/）

- `Kernel.java` —— 按根版本选内核、`reopenSetup`
- `FirmwareInstall.java` —— 安装时按版本选 `-ikernel`
- `SettingsActivity.java`、`Device.java`、`PanelView.java`、`PhoneDisplay.java`、`MainActivity.java`、`Ipsw.java`、`HomeKey.java` —— 机型表、面板参数、设置项
- `res/values*/` 里的文案

## 构建

- `CMakeLists.txt` —— 新增 `ikernel18` 目标
- `build711.sh` —— 新增，aapt2 + javac + d8 直编 APK 的脚本（上游用 Gradle）

## 未改动的部分

`gpu/`、`guest/`、`fw/`、`tests/`、`docs/`、`assets/`、`scripts/` 基本是上游原样；`tools/gen_logo.py` 与 `app/src/dev/idroid/panel/BootAnimation.java` 属于上游保留的图标与启动画面（见 TRADEMARKS.md），本仓库尚未替换。

## 许可

以上改动同样以 GPL-3.0-or-later 授权。