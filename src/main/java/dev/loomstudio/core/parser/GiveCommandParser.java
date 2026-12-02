package dev.loomstudio.core.parser;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.MappingTable;
import dev.loomstudio.core.PatternLayer;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析 {@code /give} 命令（1.20.5+ 新组件语法；此处仅为输入格式说明，本模组只支持 MC 26.3）。
 *
 * <p>例：{@code /give @p minecraft:white_banner[banner_patterns=[{"pattern":"small_stripes","color":"lime"}]] 1}
 */
public final class GiveCommandParser {

    private static final Pattern BANNER_ITEM = Pattern.compile("minecraft:(\\w+)_banner");
    private static final Pattern PATTERNS_START = Pattern.compile("banner_patterns\\s*=\\s*\\[");

    public BannerDesign parse(String command) {
        if (command == null || command.isBlank()) {
            throw new ParseException("give 命令为空");
        }
        String cmd = command.trim();

        Matcher itemMatcher = BANNER_ITEM.matcher(cmd);
        if (!itemMatcher.find()) {
            throw new ParseException("未找到 banner 物品");
        }
        String colorName = itemMatcher.group(1);
        Integer baseId = MappingTable.colorIdFromName(colorName);
        if (baseId == null) {
            throw new ParseException("未知旗帜底色 " + colorName);
        }
        BannerColor baseColor = BannerColor.fromId(baseId);

        List<PatternLayer> layers = new ArrayList<>();
        Matcher pm = PATTERNS_START.matcher(cmd);
        if (pm.find()) {
            int start = pm.end();
            int end = findClosingBracket(cmd, start);
            if (end < 0) {
                throw new ParseException("banner_patterns 方括号不匹配");
            }
            String inner = cmd.substring(start, end);
            try {
                JsonArray arr = JsonParser.parseString("[" + inner + "]").getAsJsonArray();
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) {
                        continue;
                    }
                    JsonObject o = el.getAsJsonObject();
                    String pattern = o.get("pattern").getAsString();
                    Integer pid = MappingTable.patternIdFromModernId(pattern);
                    if (pid == null) {
                        throw new ParseException("未知图案 " + pattern);
                    }
                    String colorStr = o.get("color").getAsString();
                    Integer cid = MappingTable.colorIdFromName(colorStr);
                    if (cid == null) {
                        throw new ParseException("未知颜色 " + colorStr);
                    }
                    layers.add(new PatternLayer(pid, BannerColor.fromId(cid)));
                }
            } catch (JsonSyntaxException e) {
                throw new ParseException("banner_patterns 解析失败：" + e.getMessage(), e);
            }
        }
        return new BannerDesign(baseColor, layers);
    }

    private static int findClosingBracket(String s, int start) {
        int depth = 1;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }
}
