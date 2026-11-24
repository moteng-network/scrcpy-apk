# scrcpy APK

**简体中文** · [English](README.en.md) · [项目主页](https://scrcpy.oh-my-term.cn/)

在一台 Android 手机上查看并控制另一台 Android 设备，支持网络 ADB 和数据线 USB ADB。客户端独立完成连接、视频解码和控制，无需电脑中转，也无需在被控端安装常驻应用。

- 无线调试支持二维码 / 六位配对码配对、自动发现端口与 TLS 加密连接，可自定义本机名称。
- 保存并切换多台设备的完整连接配置，支持 H.264 / H.265 和画质快捷档。
- 触控、多指、返回 / Home / 最近任务、四边手势，以及六行 QWERTY 虚拟键盘。
- 远端系统声音 → 本机、本机麦克风 → 远端两个独立开关，默认关闭麦克风转发。
- 竖屏与横屏布局、远端方向同步、手动旋转、仅观看和保持唤醒。
- 深色设置界面，支持中文 / 英文及跟随系统语言，内含关于、版本、项目主页和代码仓库入口。

包名现为 `cn.ohmyterm.scrcpy`。早期 `cn.felix021.scrcpy` 是独立应用，旧配置和配对身份不会自动迁移；安装新版后需重新配置和授权。

## 下载与安装

从 [Google Play](https://play.google.com/store/apps/details?id=cn.ohmyterm.scrcpy) 获取 Android 版，或从 [GitHub Releases](https://github.com/moteng-network/scrcpy-apk/releases/latest) 下载 APK。同一包名可覆盖升级；旧包名用户按上文重新配置。Release 同时提供 SHA-256 校验文件；安装包使用非调试构建，并沿用早期版本的签名证书。

Google Play 版本为一次购买 US$0.99，已正式上架。商店签名与 GitHub APK 不同，不同证书签名的安装不能互相覆盖升级，详见 [Google Play 指南](docs/google-play.md)。

## 快速上手

客户端需要 Android 8.0+；声音播放需要远端 Android 11+，其他能力与远端系统、编码器及厂商权限有关。

**网络连接：** 远端开启传统 ADB TCP（例如先通过已授权的 adb 执行 `adb -s '<target-serial>' tcpip 5555`），在客户端填写可访问的 IP / 主机名和端口，点击连接，首次在远端确认调试授权。也可在远端 Android 11+ 开启「无线调试」，点击应用中的「无线调试配对」，使用二维码或六位配对码；配对成功后连接其无线调试端口。

**USB 连接：** 主控手机开启 USB Host / OTG，被控手机开启 USB 调试，用支持数据传输的线连接。选择「USB ADB」和设备，点击连接，分别确认本机 USB 访问和远端调试授权。USB ADB 已通过用户实机验收。

连接后可以直接触控。键盘图标展开虚拟键盘，齿轮打开远控设置；断开连接需要确认。配置页右上角的齿轮提供本机名称、应用语言与关于信息。完整操作、声音和系统手势的限制见 [使用说明](docs/usage.md)，遇到问题见 [排障指南](docs/troubleshooting.md)。

## 构建

准备 JDK 17+（本轮使用 21）、Python 3.8+、Android SDK 36、NDK 28.0.13004108 和 CMake 3.31.6，设置 `JAVA_HOME`、`ANDROID_HOME`，然后运行：

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

首次构建会下载并校验固定版本的官方 scrcpy server 与 BoringSSL 源码，编译加密库。APK 输出为 `app/build/outputs/apk/debug/app-debug.apk`，包名为 `cn.ohmyterm.scrcpy`。编译产物和本机配置不提交。环境设置与离线构建见 [开发指南](docs/development.md)。

## 文档与贡献

[文档索引](docs/README.md)按使用、架构、配置、开发、验证、发布和排障组织。AI 开发先读 [AGENTS.md](AGENTS.md)，按任务加载主题；历史结果保存在 [验证记录](docs/validation/README.md)。

中英文 README 同步维护；详细技术文档目前使用中文。文档改动可运行 `python3 scripts/check-docs.py` 检查本地链接和索引。

## 许可证

应用使用 [GPL-3.0](LICENSE)。ADB 库使用 BSD 许可，官方 scrcpy server 使用 Apache-2.0；来源与本地修改见 [第三方说明](third_party/README.md)。参考项目：[scrcpy-android](https://github.com/huage2580/scrcpy-android)。
