package dev.loomstudio.core.parser;

/** 可粘贴的旗帜输入格式。 */
public enum Format {
    /** MinecraftBannerDesigner 的 {@code .banner} 工程（一行一设计）。 */
    BANNER_FILE,
    /** Banner Writer 代码，形如 {@code b0bt14tt11}。 */
    BANNER_CODE,
    /** Loombook 的单条/数组 SavedBanner JSON。 */
    LOOMBOOK_JSON,
    /** LoomStudio 的无损工程 JSON（entries，含工程网格与单旗类型）。 */
    LOOMSTUDIO_JSON,
    /** {@code /give} 命令（新组件语法）。 */
    GIVE_COMMAND,
    UNKNOWN
}
