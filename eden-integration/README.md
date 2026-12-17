# Eden 集成与构建说明

Ansui 的原生 Canvas 启动器与 Eden Android 运行在同一个 APK、同一个 Application 中。游戏启动使用 Eden 的运行入口，触控通过 Eden JNI 输入接口连接模拟核心。集成 flavor 最低 Android 13 / API 33，ARM64，沿用 Eden 对 Vulkan 的要求；独立启动器的 Android 8 兼容性不适用于集成版。

## 直接构建内置源码

Eden 的完整集成源码位于 [vendor](../vendor/)，不以 Git 子模块或远程 checkout 作为构建输入。构建脚本与 GitHub Actions 都直接编译这一目录，不克隆、不拉取 Eden 仓库。

在仓库根目录分别构建 Debug 和 Release：

```bash
bash tools/build-eden.sh vendor debug
bash tools/build-eden.sh vendor release
```

也可以给脚本传入另一份已集成的源码目录，但通常无需参数。构建要求：

- JDK 21、Python 3、Android SDK platform 36、build-tools 35.0.0。
- NDK `30.0.16248370`、CMake `3.31.6`、Ninja、`glslangValidator`（Debian/Ubuntu 的 `glslang-tools`）。
- Linux ARM64 还需要 `/usr/bin/qemu-x86_64` 和 `/usr/x86_64-linux-gnu` x86_64 运行库。脚本只在项目 `build/` 创建 SDK/NDK 包装层，不修改已安装的 SDK。

可通过 `ANDROID_SDK_SOURCE` 指定 SDK，ARM64 上可通过 `ANDROID_NDK_SOURCE` 指定 NDK。默认保留 NCE；ARM64 QEMU 包装会显式执行 NCE 汇编前端并限制 LLD 线程。Ansui 的 JNI 原生核心固定使用 `CMAKE_BUILD_TYPE=Release` 优化编译（APK 仍使用本地调试签名便于调试），已发版本如果是 Debug native 核心会使游戏运行明显变慢。仅在有需要时用 `EDEN_DISABLE_NCE=true` 关闭 NCE、改用 Dynarmic。

Eden 自身源码已内置，但构建尚不属于完全离线构建：Gradle wrapper、Gradle/Maven 插件和库、Android 工具，以及 Eden [cpmfile.json](../vendor/cpmfile.json) 锁定的第三方 CPM 归档仍需网络或本机缓存。Ansui flavor 关闭可选的 Android Vulkan 验证层下载。不要把这些依赖缓存写进源码包，也不要在 CMake 正使用缓存时并发改写它。

Debug 输出 `vendor/src/android/app/build/outputs/apk/ansui/debug/app-ansui-debug.apk`，应用 ID 为 `com.ansui.launcher.debug`。Release 默认输出 `vendor/src/android/app/build/outputs/apk/ansui/release/app-ansui-release-unsigned.apk`；若设置 `ANDROID_KEYSTORE_FILE`、`ANDROID_KEYSTORE_PASS`、`ANDROID_KEY_ALIAS`，则输出签名的 `app-ansui-release.apk`。不要分发或提交私钥。

## 源码同步与归档

- [app](../app/) 保存启动器 Java、资源和资产；[java](java/) 保存 Eden 接入桥。
- [sync-eden.py](../tools/sync-eden.py) 仅复制上述启动器命名空间和资源，不删除目标文件；内置非 Git 源码树只核对已有集成标记，不再次应用旧补丁。对显式指定的 Git checkout，脚本检查 [eden.patch](eden.patch) 能否应用或是否已应用，冲突即停止。
- [eden.patch](eden.patch) 是初始接入记录；后续功能以当前内置源码为准。[eden-base-revision.txt](eden-base-revision.txt) 与 vendor 内 GIT-COMMIT / GIT-REFSPEC / GIT-TAG 保留基线信息，供无 `.git` 的构建读取。
- [package-eden-source.py](../tools/package-eden-source.py) 从当前工作树打包，包含未提交的已集成功能、许可证及 Eden `dist/post_shaders`、`dist/post_presets` 等构建输入；排除 `.git`、编译缓存、签名密钥、固件、游戏和二进制输出。

生成源码归档：

```bash
python3 tools/package-eden-source.py
```

输出 `dist/Ansui-Eden-source.tar.gz`，若同名文件存在则停止，避免覆盖此前交付。解开后只有一个 `ansui/` 项目目录，Eden 位于 `ansui/vendor/`；进入 `ansui/` 后直接执行 `bash tools/build-eden.sh`。无需搬动目录或另取 Eden 源码。

## 手动 GitHub Actions

[android.yml](../.github/workflows/android.yml) 只声明 `workflow_dispatch`，没有 push、PR 或 schedule 触发。手动 Run workflow 时可选 `ansui-debug` 或 `ansui-release`。Workflow 会固定设置 SDK 根目录，通过 `sdkmanager --sdk_root=...` 安装 platform/build-tools/NDK/CMake，检查仓库 checkout 已包含 vendor Eden 源码，然后构建并上传 APK、完整源码归档和 SHA-256 清单。Release 默认 unsigned；可在 GitHub Actions 配置 `ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASS`、`ANDROID_KEY_ALIAS` secrets 来签名。

r22 CI log diagnosis: the failed run stopped inside `android-actions/setup-android@v3` before Gradle started. The action's default package list requested the obsolete SDK package `tools`; sdkmanager printed `Failed to find package 'tools'` and exited 1. The workflow now requests only `platform-tools` from that action, then installs pinned platform/build-tools/NDK/CMake with explicit `sdkmanager --sdk_root=...`. This addresses the logged failure; the hosted Actions rerun itself has not been executed from this local session.


Eden 设置页可由用户主动导出诊断 ZIP，并自行选择保存位置。ZIP 只包含设备与内存信息、Android 最近进程退出原因及有界退出 trace，以及最多三份近期 Eden 日志；不会收集密钥、固件、游戏、存档或配置。日志可能包含本地游戏路径，分享前请先检查 ZIP。导出前需要退出游戏。诊断只帮助定位崩溃，不代表已确认具体游戏兼容性问题。

## r5 构建记录

r5 使用 ARM64 NCE 开启的 Release 原生构建（CMake `Release`, `-O3 -DNDEBUG`），并通过 Android 调试签名输出。构建日志记录 native 编译与 APK 打包成功。已验证包名为 `com.ansui.launcher.debug`，启动 Activity 为 `com.ansui.launcher.AnsuiEdenActivity`，签名有效；APK 内 JNI 与本次 Release 产物经 Gradle strip 后的文件逐字节一致。SHA-256：APK `5b59ffb50e677d43007b90d1fa973d15b680b2eb000631421c7b784cf27ceb52`；源码归档以交付的 checksum 清单为准。

控制器几何与贴图资产检查已通过。没有实体设备运行或游戏崩溃日志，因此这次验证不确认具体游戏兼容性，也不能把性能回归修复等同于所有闪退已解决。可从 Eden 设置页导出用户主动选择保存的诊断 ZIP，以便后续定位。

## r6 UI integration update

r6 adds directional physical movement of the joystick skin with a black rounded connector, draws the in-game menu inside the handheld screen aperture, and keeps Bluetooth, network and device information panels in Ansui instead of opening Android Settings. The preparation and emulation startup loading animation is retained in the handheld screen. The existing ARM64 Release JNI library was reused unchanged; Gradle reported no CMake work for the APK build. The APK verifier confirmed a signed debug APK and ARM64 JNI library. APK SHA-256: `c385d4ea8cefe22c634efb68f89f7f0c51eb2fd9c0a4d3b77dff6d8dcfcafac2`; source archive hash is listed in the delivered checksum manifest.

Kotlin/Java compilation, controller geometry, skin assets, source synchronization, and `git diff --check` passed. No physical-device run was performed, so on-device layout and game behavior still need confirmation.

## r7 startup and menu fixes

r7 clarification: the loading view itself is now laid out only over the existing inner-screen rectangle (not merely a full-screen view drawing a clip), starts hidden until that viewport is measured, and draws only the requested looping animation over black in that viewport. No shell artwork, game logos/banners, labels, or extra dots are painted. The controller-stick connector is drawn as a thick shaded cylinder with a raised base lip, running from the fixed pivot toward the displaced stick head, matching the supplied red-mark reference. 

## r8 loading viewport and stick connector

The loading view is now actually sized and positioned to the existing Ansui screen aperture, rather than being full-frame with only clipped drawing. It stays gone until container dimensions are known, then uses the same logical aperture geometry as the game surface. Inside that small view it paints only a black backing and the looping Switch animation; no shell redraw, text, logos, banners, or extra loading dots. The joystick support is shaded as a thick black cylindrical stem with a raised base rim, from the fixed stick pivot to the displaced cap, following the supplied reference image.

The Ansui landscape manifest/early orientation fix and deferred Home/swipe-menu open are retained. Validation includes Kotlin/Java compilation, controller geometry and assets tests, source sync and merged manifest/APK checks. No physical handset test was performed.

## r10 loading and joystick behavior

Compared with the provided reference capture, the startup animation shows the animated Joy-Con pair, “加载中…” label and three animated dots only inside the game-screen aperture, with the Ansui chassis overlay visible throughout startup. The native emulator Activity continues to render into the inset surface; no extra display/window is created. The loader is forced visible when a new game starts and is hidden only after the game and shaders report ready.

The physical stick now travels up to 82% of its base radius so the displaced cap visibly clears its original position. At that fixed pivot, a recessed black socket is painted; a wide, shaded cylindrical shaft and enlarged beveled cap connect it to the moved knob. Host geometry/asset tests and Android compilation/build validate the changes; no physical handset playback was performed.

## r11 single-Activity Ansui launch

The game launch path no longer calls `startActivity()` from `AnsuiEdenActivity`. Ansui's Activity now derives from Eden's `EmulationActivity` host, and `EmulationActivity` derives from the Ansui base shell Activity. The game fragment/container is mounted into the existing Activity root while the shell view is hidden; on normal game exit it is removed and the same shell view is restored. The in-game boot animation is drawn by the same `EdenControllerView` that paints the chassis and is clipped to its inner-screen aperture, with the reference Joy-Con, loading label and animated dots. This architecture change passed Android source compilation and APK packaging; no device run is claimed.

## r13 startup gap and library refresh

r13 keeps the existing shell underneath the game root instead of hiding the launcher during transition. The Ansui game `SurfaceView` starts `INVISIBLE` and is made visible only after its in-screen aperture bounds are applied, preventing its initial full-window black surface from obscuring the chassis. The loading animation stays in the visible chassis controller overlay. The homepage's first menu item is now “游戏库” and opens the in-body Eden library. Game-library enumeration is no longer triggered on every resume or page entry; pressing X on the home page explicitly refreshes the Eden library. Game import operations continue refreshing after their own completion. Build and static checks are the proof boundary here; no physical-device playback verification is claimed.

## r14 persistent homepage library and capture key

Recognized Eden games and their cached cover art now persist in app-private preferences/files and are restored when the shell starts, so an already-populated library remains visible on the homepage after process recreation. X still triggers an explicit rescan; entering or resuming the homepage no longer performs a library scan. The in-game Ansui capture button now requests PixelCopy from the emulator's current SurfaceView and writes a PNG into the same private `screenshots/` folder used by the launcher album. SYSRQ dispatch is also routed to this game-surface capture path while an Ansui game is active. Android compilation and host controller tests are the proof boundary; no device test is claimed.

## r16 in-shell settings, display and game menu

Eden/global and per-game settings invoked from Ansui now use an Ansui-drawn settings panel; Ansui's game menu Settings/Controls items do not navigate to `SettingsActivity`. Driver status and installed-driver choices are listed in the same in-game overlay; selecting default/custom uses Eden's `DriverViewModel` path. Installing a custom GPU driver ZIP is offered from the Ansui Eden settings page and uses the launcher file browser and Eden's `GpuDriverHelper` validation/install code.

The visible shell aperture is enlarged to logical x=340..1540 and y=78..753 (1200×675, exactly 16:9 at the reference 1858×838 shell size). The emulation Surface is fitted and centered to 16:9 within this aperture instead of stretching to a non-16:9 rectangle. The in-game menu panel uses narrower margins and reserves header/footer space so every row and the footer remain inside the display.

Android compilation, the updated shell-geometry assertion, controller/asset tests, and static routing checks passed. No physical-device verification is claimed.

r17 follow-up: the in-game menu now translates drawing into the SurfaceView's offset relative to the full-chassis overlay, and touch hit-testing converts the same coordinates back to that viewport. The selected-item panel and footer are clipped to that exact screen rectangle. The overlay menu now exposes both chassis-button and controllerless-button edit modes; existing independent size/position editing remains active, with a per-selected-key opacity slider added. The game menu's Settings and Controls actions stay in the inner menu instead of navigating to a separate settings Activity. 

## r18 complete Eden settings panel

## r27 GitHub Actions archive-check fix

The uploaded Actions failure was caused by `tar -tzf archive | grep -q ...` under `set -o pipefail`: grep exits after the first match, tar receives SIGPIPE while writing its listing, and the step reports `tar: stdout: write error` even though the archive had been created successfully. The workflow now writes the complete tar listing to a temporary file and matches that file. The vendor-source preflight uses command substitution for `git ls-files` instead of an early-exit grep pipeline. This was reproduced locally against a real source archive (old pipeline exited 141); the new pipefail-safe check passed.

GitHub-hosted Actions still needs to be rerun after these workflow edits are pushed.



此前的集成基线曾通过 Linux ARM64/QEMU 全量 native 编译、链接、Kotlin/Java 编译、APK 签名和内容检查。该历史结果不能替代对当前修改的重新构建。构建脚本会检查签名、包名、启动 Activity 和 `lib/arm64-v8a/libyuzu-android.so`；编译和静态检查不能证明实体设备兼容性、文件权限、多指输入或游戏运行成功，设备端仍需验证。

## 许可证和数据

保留 Eden 工程原有许可证、版权和第三方声明。分发集成二进制时须提供对应可重建源码与依赖说明，遵守 Eden 及各第三方组件许可证。密钥、固件和游戏数据由用户自行提供，项目不包含这些文件。
