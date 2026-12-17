# 机身按键皮肤（r4）

机身底图采用用户提供的无按键图：`app/src/main/assets/shell-no-buttons.png`，原文件 SHA256 为 `12728cd8688e06119a95c7c9ca74574819743829a075fe04ec5fc7589ae10ac9`，尺寸 1867×842。渲染逻辑使用 1858×838 的统一坐标；内屏为 (351,90)–(1530,736)。

`app/src/main/assets/controller-skin/` 内包含从旧机身图提取的独立透明 PNG（ABXY、方向键、加减键、截图、主页、左右摇杆），以及匹配深色实体质感的新 L/R/L2/R2 PNG。左右摇杆各有固定底座圈和单独帽子纹理，源码仍保留原始整张机身图。边缘的原背景色溢出被去除，按键纹理与轮廓保留。

机身模式中，普通键绘制皮肤贴图，摇杆底座固定，帽子以中心为轴按输入方向作 Camera 透视倾斜和定向压缩，不改变整个摇杆位置。L2/R2 分别向 Eden 输出 ZL/ZR。无机身模式也沿用固定摇杆底座。

设置 → 手柄与感应器 → 机身按键布局：按住内侧拖动位置，按住外圈拖动调节大小；点内屏顶部“完成编辑”退出，修改自动保存。布局尺寸统一保存为 `bodyX_N`/`bodyY_N`/`bodySize_N`，不与无机身布局混用。初始采用原按键位置，“恢复默认布局”清除两套自定义配置。

摇杆中心短点在松手时输出 L3/R3 的一次按压；中心保持 350 ms 可持续按下，松手释放。拖动超过 10 个逻辑像素取消尚未触发的中心点击，避免普通推杆误触 L3/R3。点击区域为摇杆半径 40% 的中心。

资源重建（可选；构建 APK 无需重建 PNG）：

```bash
mkdir -p build
ffmpeg -v error -y -i app/src/main/assets/shell.webp -frames:v 1 build/original-shell.png
java -Djava.awt.headless=true tools/controller-skins/ExtractSkins.java
java -Djava.awt.headless=true tools/controller-skins/PreviewSkins.java
```

本次验证包括 Kotlin/Java 与 APK 编译、独立 PNG 的透明度/资源完整性、摇杆方向/点击区域和按键移动/缩放命中几何测试。未做实体 Android 设备运行验证。
