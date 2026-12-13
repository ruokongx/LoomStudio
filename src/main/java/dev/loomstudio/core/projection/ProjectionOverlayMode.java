package dev.loomstudio.core.projection;

/** 多旗帜工程导出到投影时的行距模式。 */
public enum ProjectionOverlayMode {
    /** 正常模式：工程每一行之间隔 2 格，旗帜不重叠。 */
    NORMAL("gui.loomstudio.projection_spacing_normal"),
    /** 叠加模式：工程每一行之间隔 1 格，上下旗帜的贴图互相重叠。 */
    OVERLAP("gui.loomstudio.projection_spacing_overlap");

    private final String translationKey;

    ProjectionOverlayMode(String translationKey) {
        this.translationKey = translationKey;
    }

    public String translationKey() {
        return translationKey;
    }

    public ProjectionOverlayMode next() {
        ProjectionOverlayMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
