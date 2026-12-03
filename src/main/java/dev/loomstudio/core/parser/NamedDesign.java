package dev.loomstudio.core.parser;

import dev.loomstudio.core.BannerDesign;

/** 带名称的单面旗帜（LoomStudio 工程 JSON / Loombook JSON 的导入条目）。 */
public record NamedDesign(String name, BannerDesign design) {
}
