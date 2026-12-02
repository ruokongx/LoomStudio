package dev.loomstudio.core;

/**
 * 旗帜上的一个图案层。{@code patternId} 为 1–42 的图案 numeric id（见
 * {@link MappingTable}），顺序即绘制顺序（后画的覆盖先画的）。
 */
public record PatternLayer(int patternId, BannerColor color) {

    public PatternLayer {
        if (!MappingTable.isValidPatternId(patternId)) {
            throw new IllegalArgumentException("Invalid pattern id: " + patternId);
        }
        if (color == null) {
            throw new IllegalArgumentException("color must not be null");
        }
    }

    public int colorId() {
        return color.getId();
    }

    public String modernId() {
        return MappingTable.PATTERN_MODERN_ID[patternId];
    }

    public String shortCode() {
        return MappingTable.PATTERN_CODE[patternId];
    }

    /** 该图案是否需要「旗帜图案物品」。 */
    public boolean needsItem() {
        return MappingTable.needsItem(patternId);
    }
}
