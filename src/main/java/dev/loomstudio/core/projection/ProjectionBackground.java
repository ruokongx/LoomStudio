package dev.loomstudio.core.projection;

/** 导出投影时放在旗帜后面的支撑方块。 */
public enum ProjectionBackground {
    LIGHT_GRAY_CONCRETE("minecraft:light_gray_concrete", "gui.loomstudio.projection_bg_light_gray"),
    WHITE_CONCRETE("minecraft:white_concrete", "gui.loomstudio.projection_bg_white"),
    GRAY_CONCRETE("minecraft:gray_concrete", "gui.loomstudio.projection_bg_gray"),
    STONE_BRICKS("minecraft:stone_bricks", "gui.loomstudio.projection_bg_stone_bricks"),
    SMOOTH_STONE("minecraft:smooth_stone", "gui.loomstudio.projection_bg_smooth_stone");

    private final String blockId;
    private final String translationKey;

    ProjectionBackground(String blockId, String translationKey) {
        this.blockId = blockId;
        this.translationKey = translationKey;
    }

    public String blockId() {
        return blockId;
    }

    public String translationKey() {
        return translationKey;
    }

    public ProjectionBackground next() {
        ProjectionBackground[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
