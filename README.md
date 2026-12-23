# Ansui 原生掌机启动器

Ansui 启动器与 Eden Android 模拟核心集成在同一个 APK 中。Eden 源码直接保存在项目的 [vendor](vendor/) 中，默认构建读取这份源码，不克隆或拉取 Eden 仓库。集成版的构建环境、目录和验证边界见 [Eden 集成说明](eden-integration/README.md)。旧版独立启动器 APK 不能代表当前集成版的功能或兼容性。

纯原生 Android Java 项目：Android Canvas/View + SDK API；无 HTML、WebView、浏览器内容或运行时网络依赖。目标最低 Android 8 (API 26)，默认横屏沉浸显示。

当前集成版更新包括：项目内置 Eden 源码、主菜单的小型主机模拟器（来自 /root/nokia 的多主机核心与 ARM64 库），使用机身及无机身共用按键，可在掌机 LCD 内设置画面比例、控制映射、核心选项、BIOS 和即时存档。支持 FC/FDS、SFC、GB、GBC、GBA、MD/SMS/Game Gear、PCE 的卡带/单文件 ROM；FDS 使用随包准备的 `disksys.rom`，不附带其他 ROM 或第三方 BIOS。Nokia 上游导入器未实现多轨 Mega-CD/PCE-CD，当前 Ansui 端也未移植其光盘文件组导入，因此不能宣称已支持两种 CD-ROM 主机模式。核心许可证包括非商业限制组件，详见 [第三方声明](THIRD_PARTY_NOTICES.md)。
## 构建 Eden 集成版

需要 JDK 21、Android SDK 36、build-tools 35.0.0、NDK 30.0.16248370、CMake 3.31.6、Ninja 与 glslangValidator。Eden 完整源码直接保存在仓库 `vendor/`，仓库克隆和源码包都包含它；构建不会 clone/fetch Eden 仓库。首次构建仍需下载 Android/Gradle/Maven 工具及 Eden `cpmfile.json` 锁定的第三方依赖。

```bash
bash tools/build-eden.sh vendor debug
bash tools/build-eden.sh vendor release
```

Debug 输出为 `vendor/src/android/app/build/outputs/apk/ansui/debug/app-ansui-debug.apk`。Release 默认输出 `vendor/src/android/app/build/outputs/apk/ansui/release/app-ansui-release-unsigned.apk`；这是未签名发布构建，安装或分发前需用自己的密钥签名。设置 `ANDROID_KEYSTORE_FILE`、`ANDROID_KEYSTORE_PASS` 和 `ANDROID_KEY_ALIAS` 可由构建脚本直接签名。

GitHub Actions 手动 workflow 提供 `ansui-debug` 与 `ansui-release` 两种选择。可配置 Actions secrets `ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASS`、`ANDROID_KEY_ALIAS` 对 Release 签名；未配置则上传 unsigned APK。APK、含 `ansui/vendor/` 完整 Eden 源码的归档和 SHA-256 清单作为同一 artifact 提供。The Android workflow uses the GitHub runner SDK root and explicitly passes `--sdk_root` to `sdkmanager`. The setup action installs only `platform-tools`; the removed SDK package `tools` is not requested. Eden's own source tree is committed under `vendor/` and packaged into the source artifact, with no Eden repository clone/fetch.

## 小型主机模拟器移植

从游戏新闻内进入“小型主机模拟器”。支持 FC/FDS、SFC、GB/GBC/GBA、MD/SMS/Game Gear 与 PCE 卡带/单文件 ROM，含核心运行、机身和浮动按键共用的可自定义映射、原生比例/4:3/16:9/1:1/铺满 LCD、单机核心设置、FDS 换面和 10 个即时存档槽。ROM 导入使用 Ansui 内屏文件浏览器，并存入应用私有存储。游戏运行、比例、BIOS 状态、按键映射、核心选项、即时存档与版权说明都留在掌机 LCD 界面。

FDS 的 `disksys.rom` 会从 `app/src/main/assets/portable-bios/` 首次启动时复制到应用私有目录，并校验 8192 字节和 SHA-256；该镜像的来源与权利说明见 `NOTICE-disksys.md`。用户可在 BIOS 页替换它，也可导入支持标准名称的 GB/GBC/GBA BIOS；部分 GB 系统用核心的启动替代实现，不强制要求 BIOS。CD 镜像以及配套多轨文件导入尚未迁移：虽然上游核心源码有 Mega-CD/PCE-CD 路径，Ansui 这一移植只承诺其卡带/单文件 ROM 导入。各第三方核心的许可证和预编译动态核心来源边界见 [第三方声明](THIRD_PARTY_NOTICES.md) 与 `console-core/src/main/assets/legal/`。

普通 Gradle 构建会打包随仓库附带的核心运行库。若需要自行从本地 C/C++ 核心树重新构建五个 JNI shim，模块支持 `-PsourceNativeBuild=true` 的替代构建路径；MD/PCE 两个动态 core 仍使用已随包的 Nokia 二进制，不由该 CMake 路径重建。

需要 JDK 17+、Android SDK `platforms;android-35`、`build-tools;35.0.0`。标准方式：

```bash
./gradlew :app:assembleDebug
```

若使用 Android SDK 自带工具的 Linux ARM64 环境，可执行：

```bash
bash tools/build-apk.sh
```

内部媒体浏览器可选择本机图片或视频；自定义头像支持在机身屏幕内拖动、缩放方形裁剪，自定义主页/锁屏背景支持图片或静音循环视频。Android 13+运行时申请照片/视频媒体权限，Android 8–12申请媒体读取权限；集成版的游戏、密钥和固件文件访问还需要相应的文件权限。锁屏支持本地4–12位数字 PIN，PBKDF2 盐化哈希保存于本机，并有失败次数冷却。设置中按 A 会直接进入右侧列表。

本版本 APK 输出：`dist/Ansui-1.5.0-test.apk`。

## 界面和输入

- 首次启动按参考视频逐步设置语言、居住地、使用说明、Wi-Fi/时区与时间、头像/昵称、账户与监护说明。
- 主菜单卡槽默认**为空**，初次用户使用灰色系统默认头像；不预置封面游戏或视频截图里的用户头像。
- HOME 左右移动选择，A / Enter 确认，B / Esc 返回。X 打开本机应用列表，搜索或翻页，把应用绑定到空卡槽；选卡后可再次确认启动。长按卡片可重新绑定、换封面或移除应用绑定。
- 主机按钮和面板可触摸。真实游戏手柄的 A/B/X/Y、方向键、肩键、摇杆输入均受支持；屏幕上按键按下有位移动画，两个摇杆跟随手指并回弹。
- 左侧截图键把内屏画面保存到本机相册。可浏览、删除或导出截图。
- HOME 图标提供游戏新闻指南、商店说明、相册、分享、手柄、虚拟游戏卡、设置与休眠入口。设置可调整启动器窗口亮度和媒体音量、查看电池/存储、检查手柄、切换主题、访问系统 Wi-Fi / 蓝牙 / 显示设置。
- 音效片段从提供的视频录音中截取，用于启动、移动、确认、返回、菜单打开、截图、休眠、唤醒、滑块和完成提示；Android 媒体音量负责播放音效。

### 虚拟手柄与动画

设置 → 手柄与感应器里可启用无机身模式。启用后隐藏机身图片和截图上的按键，内屏铺满应用界面，按键会以半透明浮层重新绘制。进入“屏幕按键布局”编辑状态，按住需要调整的虚拟按键并拖动；位置立即保存在本机。大小和透明度用滑块调节，也可恢复默认位置。左右摇杆可拖动并回弹，方向键、ABXY、肩键、截图键、主页键与加减键有触控和按压效果。

主题设置含游戏卡片透明度选项，默认 90%。菜单选中呼吸、游戏卡片选中框、窗口转场及弹窗均带动画。


这是 Android 启动器，不是任天堂系统模拟器。游戏卡绑定并启动此 Android 设备上实际安装的应用。项目使用参考游戏封面和菜单图标还原外观，空白默认库不内置这些游戏，APK 也不提供游戏数据、eShop 下载、Nintendo Account / Switch Online、amiibo、家长监护或 Switch 存档迁移服务。相关入口会说明限制。打开 Android 系统设置或启动其他应用时，会切换到对应的系统/应用窗口；Android 普通应用无法将这些外部窗口限制在模拟机身显示区内。

源码在 `app/src/main/java`，新机身、头像及透明菜单图标在 `app/src/main/assets`，声音在 `app/src/main/res/raw`。`tools/build-apk.sh` 可在 Linux ARM64 + SDK 环境重建签名测试 APK。
