package dev.loomstudio.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 生成 MinecraftBannerDesigner（MBD）风格的 1.20.5+ {@code /give} 指令：
 * 一个箱子最多装 27 面旗帜，每面旗帜的 {@code custom_name} 写工程位置 {@code 行_列}，
 * 多旗帜工程因此可以一次性导出成若干条 /give 指令。
 *
 * <p>该格式参考 MBD 的 {@code CommandGenerator1_20_5}（MIT，Copyright (c) 2025 345ljh）；
 * 仅生成指令文本，不依赖 net.minecraft。
 */
public final class GiveCommandExport {

    public static final int CHEST_SLOTS = 27;

    private static final String DIVIDER = "\n___________________________\n";

    public record Result(String text, int commands, int chests, int banners) {
    }

    private GiveCommandExport() {
    }

    public static Result generate(List<BannerLibrary.Entry> entries) {
        // 单面旗帜直接给，命令更短，也方便命令方块
        if (entries.size() == 1 && !entries.get(0).isProject() && entries.get(0).design() != null) {
            return new Result(directBannerCommand(entries.get(0).design()), 1, 0, 1);
        }
        List<String> commands = new ArrayList<>();
        int banners = 0;
        for (BannerLibrary.Entry entry : entries) {
            List<Item> items = new ArrayList<>();
            if (entry.isProject() && entry.project() != null) {
                BannerProject project = entry.project();
                // 与 MBD 一致：从最上面一行开始、行内从左到右
                for (int row = project.rows() - 1; row >= 0; row--) {
                    for (int col = 0; col < project.cols(); col++) {
                        BannerDesign design = project.designAt(row, col);
                        if (design != null) {
                            items.add(new Item(row + "_" + col, design));
                        }
                    }
                }
            } else if (entry.design() != null) {
                items.add(new Item("0_0", entry.design()));
            }
            banners += items.size();
            for (int start = 0; start < items.size(); start += CHEST_SLOTS) {
                int end = Math.min(items.size(), start + CHEST_SLOTS);
                commands.add(chestCommand(entry.name(), items.subList(start, end)));
            }
        }
        return new Result(String.join(DIVIDER, commands), commands.size(), commands.size(), banners);
    }

    private static String directBannerCommand(BannerDesign design) {
        StringBuilder sb = new StringBuilder("/give @p ")
            .append(design.baseColor().mcName()).append("_banner");
        if (!design.layers().isEmpty()) {
            sb.append("[banner_patterns=[");
            for (int i = 0; i < design.layers().size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                PatternLayer layer = design.layers().get(i);
                sb.append("{pattern:'").append(layer.modernId())
                    .append("',color:'").append(layer.color().mcName()).append("'}");
            }
            sb.append("]]");
        }
        sb.append(" 1");
        return sb.toString();
    }

    private static String chestCommand(String chestName, List<Item> items) {
        StringBuilder sb = new StringBuilder("/give @p chest[custom_name='{\"text\":\"")
            .append(safeChestName(chestName))
            .append("\",\"color\":\"gold\"}',container=[");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            Item item = items.get(i);
            sb.append("{slot:").append(i).append(",item:{id:\"")
                .append(item.design().baseColor().mcName()).append("_banner\",components:{custom_name:\"")
                .append(item.position()).append('"');
            if (!item.design().layers().isEmpty()) {
                sb.append(",banner_patterns:[");
                for (int k = 0; k < item.design().layers().size(); k++) {
                    if (k > 0) {
                        sb.append(',');
                    }
                    PatternLayer layer = item.design().layers().get(k);
                    sb.append("{pattern:'").append(layer.modernId())
                        .append("',color:'").append(layer.color().mcName()).append("'}");
                }
                sb.append(']');
            }
            sb.append("}}}");
        }
        sb.append("]]");
        return sb.toString();
    }

    /** 箱子 custom_name 外层是单引号 SNBT，名字中的引号/换行要清理，避免指令断裂。 */
    private static String safeChestName(String name) {
        String s = name == null ? "" : name;
        s = s.replace('\\', '_').replace('\'', '_').replace('"', '_')
            .replace('\r', '_').replace('\n', '_');
        return s.isBlank() ? "LoomStudio" : s;
    }

    private record Item(String position, BannerDesign design) {
    }
}
