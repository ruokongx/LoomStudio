package dev.loomstudio.core.parser;

import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.BannerProject;

import java.util.ArrayList;
import java.util.List;

/** 统一入口：嗅探格式并分发到对应解析器。 */
public final class BannerParser {

    public ParseResult parse(String text) {
        Format format = FormatSniffer.sniff(text);
        List<String> warnings = new ArrayList<>();
        List<BannerProject> projects = new ArrayList<>();
        List<BannerDesign> designs = new ArrayList<>();

        switch (format) {
            case BANNER_FILE -> {
                projects = new BannerFileParser().parse(text);
                for (BannerProject p : projects) {
                    for (String w : p.survivalWarnings()) {
                        warnings.add(p.name() + "：" + w);
                    }
                }
            }
            case BANNER_CODE -> {
                BannerDesign d = new BannerWriterParser().parse(text);
                designs.add(d);
                warnIfUncraftable(d, null, warnings);
            }
            case LOOMBOOK_JSON -> {
                designs = new LoombookJsonParser().parse(text);
                for (BannerDesign d : designs) {
                    warnIfUncraftable(d, null, warnings);
                }
            }
            case LOOMSTUDIO_JSON -> {
                return new LoomStudioJsonParser().parse(text);
            }
            case GIVE_COMMAND -> {
                // MBD 停止更新前仍可能生成 1.13 旧 NBT 箱子指令；优先识别并还原为工程
                if (LegacyMbdGiveParser.looksLike(text)) {
                    return new LegacyMbdGiveParser().parse(text);
                }
                BannerDesign d = new GiveCommandParser().parse(text);
                designs.add(d);
                warnIfUncraftable(d, null, warnings);
            }
            default -> throw new ParseException("无法识别的旗帜输入格式");
        }
        return new ParseResult(projects, designs, warnings);
    }

    private static void warnIfUncraftable(BannerDesign d, String name, List<String> warnings) {
        if (!d.isSurvivalCraftable()) {
            warnings.add((name == null ? "" : name + "：") + d.layerCount() + " 层，超过生存 6 层上限");
        }
    }
}
