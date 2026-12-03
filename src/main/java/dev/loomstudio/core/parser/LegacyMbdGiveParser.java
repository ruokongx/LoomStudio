package dev.loomstudio.core.parser;

import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.BannerProject;
import dev.loomstudio.core.MappingTable;
import dev.loomstudio.core.PatternLayer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析 MinecraftBannerDesigner「1.13+」旧风格的多旗帜箱子指令。
 *
 * <p>这是 MBD 停止更新前仍会产生的旧 NBT 格式，例如：
 * <pre>{@code
 * /give @p minecraft:chest{display: {Name: '{"text":"几","color":"gold"}'},
 *   BlockEntityTag:{Items:[{Slot:0b,id:"minecraft:black_banner",Count:1b,
 *     tag:{display: {Name: '{"text":"2_0"}'},BlockEntityTag:{Patterns:[{Pattern:"rs",Color:5},]}}},...]}},
 * ___________________________
 * }</pre>
 *
 * <p>该格式在 26.x 已经不能直接执行，但可以还原成 LoomStudio 工程：
 * 箱子 display 名称作为工程名，每面旗的 display Name（行_列）作为位置，
 * 底色取物品 ID，图案短码/颜色取 BlockEntityTag.Patterns。
 */
public final class LegacyMbdGiveParser {

    private static final Pattern ITEM_START =
        Pattern.compile("\\{Slot:\\s*(\\d+)b\\s*,\\s*id:\\s*\"([^\"]+)\"");
    private static final Pattern NAME_TEXT =
        Pattern.compile("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
    private static final Pattern DISPLAY_NAME =
        Pattern.compile("display:\\s*\\{\\s*Name:\\s*'([^']*)'");
    private static final Pattern POSITION = Pattern.compile("(\\d+)_(\\d+)");
    private static final Pattern PATTERN_LAYER =
        Pattern.compile("Pattern:\\s*\"([^\"]+)\"\\s*,\\s*Color:\\s*(\\d+)");

    /** 该文本是否看起来像 MBD 1.13 旧箱子指令。 */
    public static boolean looksLike(String text) {
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase(java.util.Locale.ROOT);
        return (t.contains("/give") || t.startsWith("give "))
            && t.contains("chest")
            && (t.contains("blockentitytag") || t.contains("items:"))
            && t.contains("{");
    }

    public ParseResult parse(String text) {
        if (text == null || text.isBlank()) {
            throw new ParseException("旧版 MBD 指令为空");
        }
        String cleaned = stripWrapper(text.replace("\r\n", "\n").replace('\r', '\n'));
        String[] commands = cleaned.split("(?m)^\\s*_{5,}\\s*$");
        String projectName = "";
        Map<BannerProject.Cell, BannerDesign> designs = new LinkedHashMap<>();
        int maxRow = -1;
        int maxCol = -1;
        int parsedItems = 0;

        for (String command : commands) {
            if (!looksLike(command)) {
                continue;
            }
            int itemsStart = command.toLowerCase(java.util.Locale.ROOT).indexOf("items:");
            if (itemsStart < 0) {
                continue;
            }
            String prefix = command.substring(0, itemsStart);
            if (projectName.isBlank()) {
                projectName = extractText(prefix);
            }
            int itemsEnd = command.lastIndexOf(']');
            String itemPart = itemsEnd > itemsStart ? command.substring(itemsStart, itemsEnd) : command.substring(itemsStart);

            List<Integer> starts = new ArrayList<>();
            Matcher startMatcher = ITEM_START.matcher(itemPart);
            while (startMatcher.find()) {
                starts.add(startMatcher.start());
            }
            for (int i = 0; i < starts.size(); i++) {
                int start = starts.get(i);
                int end = i + 1 < starts.size() ? starts.get(i + 1) : itemPart.length();
                String item = itemPart.substring(start, end);
                ParsedItem parsed = parseItem(item);
                if (parsed == null) {
                    continue;
                }
                designs.put(new BannerProject.Cell(parsed.row(), parsed.col()), parsed.design());
                maxRow = Math.max(maxRow, parsed.row());
                maxCol = Math.max(maxCol, parsed.col());
                parsedItems++;
            }
        }

        if (parsedItems == 0 || maxRow < 0 || maxCol < 0) {
            throw new ParseException("旧版 MBD 指令中没有找到可解析的旗帜");
        }
        String name = projectName.isBlank() ? "MBD 指令导入" : projectName;
        BannerProject project = new BannerProject(name, maxRow + 1, maxCol + 1, designs);
        return new ParseResult(List.of(project), List.of(), project.survivalWarnings());
    }

    private static ParsedItem parseItem(String item) {
        Matcher startMatcher = ITEM_START.matcher(item);
        if (!startMatcher.find()) {
            return null;
        }
        String itemId = startMatcher.group(2);
        int colon = itemId.indexOf(':');
        String localId = colon >= 0 ? itemId.substring(colon + 1) : itemId;
        if (!localId.endsWith("_banner")) {
            return null;
        }
        BannerColor base = BannerColor.fromName(localId.substring(0, localId.length() - "_banner".length()));

        String position = extractDisplayText(item);
        if (position == null) {
            return null;
        }
        Matcher posMatcher = POSITION.matcher(position);
        if (!posMatcher.find()) {
            return null;
        }
        int row = Integer.parseInt(posMatcher.group(1));
        int col = Integer.parseInt(posMatcher.group(2));

        List<PatternLayer> layers = new ArrayList<>();
        Matcher layerMatcher = PATTERN_LAYER.matcher(item);
        while (layerMatcher.find()) {
            Integer patternId = MappingTable.patternIdFromShortCode(layerMatcher.group(1));
            int colorId = Integer.parseInt(layerMatcher.group(2));
            if (patternId == null || !MappingTable.isValidColorId(colorId)) {
                throw new ParseException("旧版 MBD 图案无法识别：" + layerMatcher.group(1)
                    + " / 颜色 " + colorId);
            }
            layers.add(new PatternLayer(patternId, BannerColor.fromId(colorId)));
        }
        return new ParsedItem(row, col, new BannerDesign(base, layers));
    }

    /** 提取第一个 display Name 的 JSON text；优先使用第一段（箱子名/旗帜名）。 */
    private static String extractDisplayText(String text) {
        Matcher display = DISPLAY_NAME.matcher(text);
        if (!display.find()) {
            return null;
        }
        return extractText(display.group(1));
    }

    private static String extractText(String jsonOrText) {
        Matcher matcher = NAME_TEXT.matcher(jsonOrText);
        return matcher.find() ? unescape(matcher.group(1)) : null;
    }

    private static String unescape(String s) {
        return s.replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static String stripWrapper(String text) {
        String t = text.trim();
        // 用户可能把整段命令放在中文/英文引号里
        if (t.startsWith("\"") || t.startsWith("“")) {
            t = t.substring(1);
        }
        if (t.endsWith("\"") || t.endsWith("”")) {
            t = t.substring(0, t.length() - 1);
        }
        return t.trim();
    }

    private record ParsedItem(int row, int col, BannerDesign design) {
    }
}
