package dev.loomstudio.core.parser;

import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.BannerProject;

import java.util.List;

/**
 * 统一解析结果：{@code .banner} 得到工程列表，代码/JSON/give 得到设计列表，
 * 另有跨格式的警告（如「超过生存 6 层」）。
 */
public record ParseResult(
    List<BannerProject> projects,
    List<BannerDesign> designs,
    List<String> warnings
) {
}
