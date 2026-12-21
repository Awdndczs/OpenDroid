# OpenDroid

在安卓上跑未修改的 iOS 系统，一个普通 App，不刷机、不 root、不做 CPU 模拟。

这是 [iDroid](https://github.com/tiann/iDroid) v0.11.0 的二创作品，目标是让更多 iPhone 能用上 iDroid。当前的改动集中在 **iOS 18 支持**上。

周一到周五基本上是断更的，因为学业繁重。

- 显示名：OpenDroid
- 包名：`dev.idroid.open`（namespace `dev.idroid.panel`，沿用上游的 Java 包名）
- 许可证：GNU GPL v3 或更新版本（见 `LICENSE`、`NOTICE.md`）

## 状态

iOS 27.x 的路径沿用上游，可用。

iOS 18.x 仍在推进中：iPhone SE 3（iPhone14,6 / 22G90）在 Mali-G610 设备上能过固件准备、能起 SpringBoard 与 backboardd，但**面板还没出画面**。已知的一串崩溃（CoreFoundation 里读背光标定、CoreDisplay 读显示属性）都已修掉，剩下的卡在 iOS 从不提交第一帧。日志里 `disp0 swap` 一直是 0。

不要把它当能用的 18 环境。

## 和上游的差别

内核

- 两份内核：`libikernel.so` 走 iOS 27 的地址，`libikernel18.so` 编译期带 `IDROID_IOS18`，走 18.6.1 的地址。App 读根目录的 `SystemVersion.plist` 决定起哪一份，两套补丁互不干扰。
- 18 线：给 `IOMobileFramebufferShim` 的 disp0 补显示属性（`canvas-*` 为 64 位、`IOMFBUUID` 为 16 字节 data、其余为 32 位数字），形状照 0.9 那条线验证过的那份；给背光节点补 `backlight-calibration-parameters`。
- 18 线：检测到 GPU 可用时恢复 QuartzCore 里被换掉的 Metal 合成（三个地址，写前核对原值）。

固件准备（`tools/fwprep`）

- 18.6.1 的共享缓存补丁按缓存 UUID `b2b6e955…` 分派，与 27.2.1 的表分开。
- 新增 `reopen-setup` 子命令，配合设置里的“重新运行设置向导”。

App

- 机型表收窄到 6 款（iPhone14,3 / 14,6 / 14,7 / 14,8 / 15,2 / 15,3），面板参数写死在表里。
- 安装固件时按版本选内核；设置页有“重新运行设置向导”。

逐文件的修改清单在 `NOTICE.md`。改动日期 2026-12。

## 编译

内核（需要 NDK，与上游同）：

```sh
ANDROID_NDK=<ndk> sh scripts/build.sh
```

产出 `build/android/ikernel` 与 `build/android/ikernel18`，用 NDK 的 `llvm-strip -s` 压一下，放到 `app/jniLibs/arm64-v8a/libikernel.so` 和 `libikernel18.so`。

固件准备工具：

```sh
sh scripts/build-fwprep.sh android
```

必须走这个脚本，里面会给 `go-apfs` 打补丁，直接 `go build` 会报 `undefined: apfs.Xattr`。

APK：

```sh
PATH=<jdk17>/bin:$PATH JAVA_HOME=<jdk17> IDROID_APK=<iDroid-v0.11.0.apk> sh build711.sh
```

`build711.sh` 用 aapt2 + javac + d8 + apksigner 直编，不需要 Gradle。`IDROID_APK` 只用来抽官方包里的 `assets/`。

## 仓库里没有什么

- 没有编译好的 `.so`（`app/jniLibs`）。`libikernel*.so`、`libfwprep.so` 由上面的脚本产出，其余官方预编译库（reims、gpuhost、vulkan 驱动）从上游 APK 里取。
- 没有苹果的固件、没有从固件里提出来的任何东西。固件要自己从苹果服务器下，怎么用那是苹果的许可管的事。
- 没有 keystore（本地签名用的那把在这里）。

## 商标

“iDroid”这个名字和它的图标（肚子上有苹果的安卓机器人）是上游保留的，GPL 第 7(e) 条允许他们这么做。这个仓库因此不带那个图标，也不自称 iDroid。图标和启动画面还需要换成自己的。

包名 `dev.idroid.open` 里仍含 `idroid` 这个字符串，是为了让老版本能覆盖安装、不丢数据；这是一个已知的、有意的偏离，如果你要发布自己的版本，建议把包名和 Java 包名一起改掉。

## 许可

代码是 GPL-3.0-or-later。分发 APK 时要一并提供对应源码，本仓库就是那份源码。