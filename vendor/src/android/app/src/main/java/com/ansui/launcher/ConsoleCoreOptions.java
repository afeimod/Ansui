package com.ansui.launcher;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Curated options backed by the retained emulator cores' declared option keys and values. */
final class ConsoleCoreOptions {
  private ConsoleCoreOptions() {}

  /** The UI label and exact case-sensitive value accepted by the native core. */
  public static final class Option {
    public final String key;
    public final String title;
    public final String[] labels;
    public final String[] values;

    private Option(String key, String title, String[] labels, String[] values) {
      if (key == null || title == null || labels == null || values == null
          || labels.length == 0 || labels.length != values.length)
        throw new IllegalArgumentException("Invalid option schema");
      this.key = key;
      this.title = title;
      this.labels = labels.clone();
      this.values = values.clone();
    }
  }

  /** Returns a stable, immutable list; option arrays are independent copies. */
  public static List<Option> forSystem(String system) {
    if (system == null) return Collections.emptyList();
    List<Option> options = new ArrayList<>();
    switch (system.toUpperCase(java.util.Locale.ROOT)) {
      case "FC":
        options.add(option("fceumm_region", "视频制式", new String[] {"自动 / NTSC", "PAL", "Dendy"}, new String[] {"Auto", "PAL", "Dendy"}));
        options.add(option("fceumm_palette", "调色板", new String[] {"引擎默认", "PAL", "NTSC Hardware FBX", "NES Classic", "Wii VC", "Smooth FBX"}, new String[] {"default", "pal", "ntsc-hardware-fbx", "nes-classic-fbx", "wii-vc", "smooth-fbx"}));
        options.add(option("fceumm_ntsc_filter", "NTSC / 黑白滤镜", new String[] {"关闭", "NTSC 生成", "黑白"}, new String[] {"disabled", "ntsc", "monochrome"}));
        options.add(option("fceumm_overclocking", "CPU 超频 / 减少拖慢", new String[] {"关闭（原始时序）", "2× · Postrender", "2× · VBlank"}, new String[] {"disabled", "2x-Postrender", "2x-VBlank"}));
        options.add(option("fceumm_overscan_bottom", "底部过扫描裁剪", new String[] {"关闭", "裁剪"}, new String[] {"0", "8"}));
        break;
      case "SFC":
        options.add(option("snes9x_region", "主机地区", new String[] {"自动识别", "NTSC", "PAL"},
            new String[] {"auto", "ntsc", "pal"}));
        options.add(option("snes9x_audio_interpolation", "音频插值", new String[] {"高斯", "三次", "Sinc", "关闭", "线性"},
            new String[] {"gaussian", "cubic", "sinc", "none", "linear"}));
        options.add(option("snes9x_overclock_cycles", "CPU 超频 / 减少拖慢", new String[] {"关闭（原始时序）", "轻度", "兼容模式", "最大（可能破坏时序）"},
            new String[] {"disabled", "light", "compatible", "max"}));
        options.add(option("snes9x_overclock_superfx", "SuperFX 协处理器频率", new String[] {"100%（原始）", "50%", "60%", "70%", "80%", "90%", "150%", "200%", "250%", "300%", "350%", "400%", "450%", "500%"},
            new String[] {"100%", "50%", "60%", "70%", "80%", "90%", "150%", "200%", "250%", "300%", "350%", "400%", "450%", "500%"}));
        options.add(option("snes9x_reduce_sprite_flicker", "减少精灵闪烁", new String[] {"关闭", "开启"}, new String[] {"disabled", "enabled"}));
        options.add(option("snes9x_randomize_memory", "随机初始化内存", new String[] {"关闭", "开启"}, new String[] {"disabled", "enabled"}));
        options.add(option("snes9x_hires_blend", "高分辨率混合", new String[] {"关闭", "开启"}, new String[] {"disabled", "enabled"}));
        options.add(option("snes9x_overscan", "过扫描裁剪", new String[] {"保留", "裁剪"}, new String[] {"enabled", "disabled"}));
        break;
      case "GB":
      case "GBC":
      case "GBA":
        // This trimmed mGBA runtime does not register custom model/filter options.
        break;
      case "MD":
        options.add(option("genesis_plus_gx_region", "主机地区", new String[] {"自动识别", "美洲 NTSC", "欧洲 PAL", "日本 NTSC"},
            new String[] {"auto", "ntsc-u", "pal", "ntsc-j"}));
        options.add(option("genesis_plus_gx_cd_bios", "Mega-CD BIOS 选择", new String[] {"自动", "日本", "欧洲", "美国"}, new String[] {"auto", "bios_CD_J.zip", "bios_CD_E.zip", "bios_CD_U.zip"}));
        options.add(option("genesis_plus_gx_cd_fastboot", "Mega-CD 快速启动", new String[] {"开启", "关闭"}, new String[] {"enabled", "disabled"}));
        options.add(option("genesis_plus_gx_overclock", "主机 CPU 频率", new String[] {"100%", "125%", "150%", "200%"}, new String[] {"100%", "125%", "150%", "200%"}));
        options.add(option("genesis_plus_gx_input", "手柄类型", new String[] {"六键", "三键"}, new String[] {"6 button", "3 button"}));
        options.add(option("genesis_plus_gx_sms_fm", "SMS FM 音源", new String[] {"自动", "开启", "关闭"}, new String[] {"auto", "on", "off"}));
        options.add(option("genesis_plus_gx_frameskip", "跳帧", new String[] {"关闭", "1", "2", "3", "4", "5"}, new String[] {"0", "1", "2", "3", "4", "5"}));
        break;
      case "PCE":
        options.add(option("geargrafx_console_type", "主机型号", new String[] {"自动识别", "PC Engine（日版）", "SuperGrafx（日版）", "TurboGrafx-16（美版）"},
            new String[] {"Auto", "PC Engine (JAP)", "SuperGrafx (JAP)", "TurboGrafx-16 (USA)"}));
        options.add(option("geargrafx_no_sprite_limit", "取消精灵数量限制", new String[] {"关闭", "开启"}, new String[] {"Disabled", "Enabled"}));
        options.add(option("geargrafx_backup_ram", "备份 RAM", new String[] {"开启", "关闭"}, new String[] {"Enabled", "Disabled"}));
        options.add(option("geargrafx_up_down_allowed", "允许上下方向同时按下", new String[] {"关闭", "开启"}, new String[] {"Disabled", "Enabled"}));
        options.add(option("geargrafx_soft_reset", "软件复位", new String[] {"开启", "关闭"}, new String[] {"Enabled", "Disabled"}));
        options.add(option("geargrafx_turbotap", "五人 TurboTap", new String[] {"关闭", "开启"}, new String[] {"Disabled", "Enabled"}));
        break;
      default:
        return Collections.emptyList();
    }
    return Collections.unmodifiableList(options);
  }

  private static Option option(String key, String title, String[] labels, String[] values) {
    return new Option(key, title, labels, values);
  }
}
