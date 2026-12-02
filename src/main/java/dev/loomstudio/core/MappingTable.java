package dev.loomstudio.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 颜色 / 图案 映射表（数据模型的核心映射，纯静态，无 net.minecraft 依赖）。
 *
 * <p>来源与口径（2026-11-29 已对照源码核实）：
 * <ul>
 *   <li>颜色 ID 0–15 与 Minecraft 染料颜色一致（见 MinecraftBannerDesigner
 *       {@code utils/pattern.py} 的 {@code color_name}，与 Banner Writer / typst-banners 一致）。</li>
 *   <li>图案 numeric id 采用 MinecraftBannerDesigner {@code utils/pattern.py} 的
 *       {@code type}/{@code advanced_type} 数组下标（0–42），这是 {@code .banner} 文件使用的图案 ID。</li>
 *   <li>{@code modernId} 为 Minecraft 1.20.5+ {@code banner_pattern} 注册表的 snake_case 键名，
 *       即 Loombook JSON 与 {@code /give} 命令里使用的名称（仅格式说明，本模组只支持 MC 26.3）。</li>
 *   <li>banner code 短码以 ClongCraft-Bot / typst-banners（实际生成 {@code b0bt14tt11} 这类代码的生态）
 *       为准；flow/guster 两个图案在 MinecraftBannerDesigner 中写作 {@code fow}/{@code gst}，
 *       这里同时接受两种写法（见 {@link #SHORT_TO_ID}）。</li>
 * </ul>
 *
 * <p>说明：本映射表数据参考自 MinecraftBannerDesigner（MIT，Copyright (c) 2025 345ljh）
 * 的 {@code utils/pattern.py}；版权与完整许可证见仓库根目录 THIRD-PARTY-NOTICES.md。
 */
public final class MappingTable {

    private MappingTable() {
    }

    /** 生存模式下织布机可叠加的最大层数（服务器侧校验，只警示不绕过）。 */
    public static final int SURVIVAL_MAX_LAYERS = 6;

    /** 有效颜色 ID 数量（0–15）。 */
    public static final int COLOR_COUNT = 16;

    /** 有效图案 ID 数量（0 为空/底色标记，1–42 为真实图案）。 */
    public static final int PATTERN_COUNT = 43;

    /** 颜色 ID → 现代名称（与 Minecraft 染料颜色注册名一致）。 */
    public static final String[] COLOR_NAMES = {
        "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
        "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
    };

    /** 图案 numeric id → 现代名称（banner_pattern 注册键）。下标 0 为「无图案」。 */
    public static final String[] PATTERN_MODERN_ID = {
        null,                                   // 0 no
        "square_bottom_left",                   // 1 bl
        "square_bottom_right",                  // 2 br
        "square_top_left",                      // 3 tl
        "square_top_right",                     // 4 tr
        "stripe_bottom",                        // 5 bs
        "stripe_top",                           // 6 ts
        "stripe_left",                          // 7 ls
        "stripe_right",                         // 8 rs
        "stripe_center",                        // 9 cs
        "stripe_middle",                        // 10 ms
        "stripe_downright",                     // 11 drs
        "stripe_downleft",                      // 12 dls
        "small_stripes",                        // 13 ss
        "cross",                                // 14 cr
        "straight_cross",                       // 15 sc
        "triangle_bottom",                      // 16 bt
        "triangle_top",                         // 17 tt
        "triangles_bottom",                     // 18 bts
        "triangles_top",                        // 19 tts
        "diagonal_left",                        // 20 ld
        "diagonal_up_right",                    // 21 rd
        "diagonal_up_left",                     // 22 lud
        "diagonal_right",                       // 23 rud
        "circle",                               // 24 mc
        "rhombus",                              // 25 mr
        "half_vertical",                        // 26 vh
        "half_horizontal",                      // 27 hh
        "half_vertical_right",                  // 28 vhr
        "half_horizontal_bottom",               // 29 hhb
        "border",                               // 30 bo
        "curly_border",                         // 31 cbo *
        "gradient",                             // 32 gra
        "gradient_up",                          // 33 gru
        "bricks",                               // 34 bri *
        "flower",                               // 35 flo *
        "creeper",                              // 36 cre *
        "skull",                                // 37 sku *
        "mojang",                               // 38 moj *
        "globe",                                // 39 glb *
        "piglin",                               // 40 pig *
        "guster",                               // 41 gst *
        "flow"                                  // 42 fow *
    };

    /** 图案 numeric id → banner code 短码（以 ClongCraft/typst-banners 为准）。下标 0 为「no」。 */
    public static final String[] PATTERN_CODE = {
        null,                                   // 0
        "bl", "br", "tl", "tr", "bs", "ts", "ls", "rs", "cs", "ms",
        "drs", "dls", "ss", "cr", "sc", "bt", "tt", "bts", "tts", "ld", "rd",
        "lud", "rud", "mc", "mr", "vh", "hh", "vhr", "hhb", "bo", "cbo",
        "gra", "gru", "bri", "flo", "cre", "sku", "moj", "glb", "pig", "gus", "flw"
    };

    /** 需要「旗帜图案物品」（不消耗）的图案 numeric id 集合。 */
    public static final Set<Integer> NEEDS_ITEM_IDS = Set.of(
        31, 34, 35, 36, 37, 38, 39, 40, 41, 42
    );

    /** 短码 → 图案 numeric id（含 flow/guster 的两种写法）。 */
    public static final Map<String, Integer> SHORT_TO_ID;

    /** 现代名称 → 图案 numeric id。 */
    public static final Map<String, Integer> MODERN_ID_TO_ID;

    static {
        Map<String, Integer> shortMap = new HashMap<>();
        Map<String, Integer> modernMap = new HashMap<>();
        for (int id = 1; id < PATTERN_COUNT; id++) {
            shortMap.put(PATTERN_CODE[id], id);
            modernMap.put(PATTERN_MODERN_ID[id], id);
        }
        // MinecraftBannerDesigner 对 flow/guster 的别名写法。
        shortMap.put("fow", 42);
        shortMap.put("gst", 41);
        SHORT_TO_ID = Collections.unmodifiableMap(shortMap);
        MODERN_ID_TO_ID = Collections.unmodifiableMap(modernMap);
    }

    public static boolean isValidColorId(int id) {
        return id >= 0 && id < COLOR_COUNT;
    }

    public static boolean isValidPatternId(int id) {
        return id >= 1 && id < PATTERN_COUNT;
    }

    /** 颜色名称（white/light_blue…）→ 颜色 ID；未知返回 null。 */
    public static Integer colorIdFromName(String name) {
        if (name == null) {
            return null;
        }
        String n = name.trim().toLowerCase();
        for (int i = 0; i < COLOR_NAMES.length; i++) {
            if (COLOR_NAMES[i].equals(n)) {
                return i;
            }
        }
        return null;
    }

    /** banner code 短码 → 图案 numeric id；未知返回 null。 */
    public static Integer patternIdFromShortCode(String code) {
        if (code == null) {
            return null;
        }
        return SHORT_TO_ID.get(code.trim().toLowerCase());
    }

    /** 现代名称（可带 minecraft: 前缀）→ 图案 numeric id；未知返回 null。 */
    public static Integer patternIdFromModernId(String modernId) {
        if (modernId == null) {
            return null;
        }
        String m = modernId.trim().toLowerCase();
        if (m.startsWith("minecraft:")) {
            m = m.substring("minecraft:".length());
        }
        return MODERN_ID_TO_ID.get(m);
    }

    public static boolean needsItem(int patternId) {
        return NEEDS_ITEM_IDS.contains(patternId);
    }
}
