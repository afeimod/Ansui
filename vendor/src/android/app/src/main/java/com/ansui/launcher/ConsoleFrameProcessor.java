package com.ansui.launcher;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Filter names and presets for the Nokia GLES presentation processor. */
final class ConsoleFrameProcessor {
    static final List<String> FILTERS=Collections.unmodifiableList(Arrays.asList("nearest","linear","sharp","hq2x","hq3x","hq4x","xbr2x","xbr3x","xbr4x","scanlines","dot","crt"));
    static final List<String> COMPOSITE_PRESETS=Collections.unmodifiableList(Arrays.asList("hq2x+sharp","xbr2x+sharp","linear+crt","hq2x+dot","xbr3x+sharp+crt","sharp+scanlines"));
    private ConsoleFrameProcessor(){}
    static String normalize(String value){if(value==null)return "nearest";String[] parts=value.toLowerCase(Locale.ROOT).trim().split("\\+",-1);if(parts.length<1||parts.length>3)return "nearest";StringBuilder result=new StringBuilder();for(String raw:parts){String part=raw.trim();if(!FILTERS.contains(part))return "nearest";if(result.length()>0)result.append('+');result.append(part);}return result.toString();}
    static String label(String value){StringBuilder result=new StringBuilder();for(String part:normalize(value).split("\\+")){if(result.length()>0)result.append(" → ");result.append(labelPart(part));}return result.toString();}
    private static String labelPart(String value){switch(value){case "nearest":return "原始像素";case "linear":return "线性";case "sharp":return "锐化";case "hq2x":return "HQX 2×";case "hq3x":return "HQX 3×";case "hq4x":return "HQX 4×";case "xbr2x":return "xBR 2×";case "xbr3x":return "xBR 3×";case "xbr4x":return "xBR 4×";case "scanlines":return "扫描线";case "dot":return "点阵";case "crt":return "CRT";default:return value;}}
}
