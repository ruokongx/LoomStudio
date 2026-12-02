package dev.loomstudio.core;

/** 16 种旗帜/染料颜色，ID 与 Minecraft 颜色 ID 一致（见 {@link MappingTable#COLOR_NAMES}）。 */
public enum BannerColor {
    WHITE(0),
    ORANGE(1),
    MAGENTA(2),
    LIGHT_BLUE(3),
    YELLOW(4),
    LIME(5),
    PINK(6),
    GRAY(7),
    LIGHT_GRAY(8),
    CYAN(9),
    PURPLE(10),
    BLUE(11),
    BROWN(12),
    GREEN(13),
    RED(14),
    BLACK(15);

    private final int id;

    BannerColor(int id) {
        this.id = id;
    }

    public int getId() {
        return id;
    }

    /** 现代名称（white/light_blue/…），与 Minecraft 染料颜色注册名一致。 */
    public String mcName() {
        return MappingTable.COLOR_NAMES[id];
    }

    public static BannerColor fromId(int id) {
        for (BannerColor c : values()) {
            if (c.id == id) {
                return c;
            }
        }
        throw new IllegalArgumentException("Invalid banner color id: " + id);
    }

    /** 按现代名称解析；不区分大小写。 */
    public static BannerColor fromName(String name) {
        Integer id = MappingTable.colorIdFromName(name);
        if (id == null) {
            throw new IllegalArgumentException("Unknown banner color name: " + name);
        }
        return fromId(id);
    }
}
