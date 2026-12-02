package dev.loomstudio.core.parser;

import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.MappingTable;
import dev.loomstudio.core.PatternLayer;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析 Banner Writer 代码，形如 {@code b0bt14tt11}、{@code b14}。
 *
 * <p>结构：{@code b<底色数字>[(短码)(颜色数字)]*}。短码为字母、颜色为数字，逐段
 * 按「字母串 + 数字串」切分，天然消解 {@code bt}/{@code bts} 这类前缀歧义。
 */
public final class BannerWriterParser {

    private static final Pattern PART = Pattern.compile("([a-z]+)(\\d+)");

    public BannerDesign parse(String code) {
        if (code == null || code.isBlank()) {
            throw new ParseException("banner code 为空");
        }
        String c = code.trim().toLowerCase();

        List<String[]> parts = new ArrayList<>();
        Matcher m = PART.matcher(c);
        int lastEnd = 0;
        while (m.find()) {
            if (m.start() != lastEnd) {
                throw new ParseException("banner code 含非法字符：" + c);
            }
            parts.add(new String[] { m.group(1), m.group(2) });
            lastEnd = m.end();
        }
        if (parts.isEmpty() || lastEnd != c.length()) {
            throw new ParseException("banner code 格式错误（需 b<底色>[(短码)(颜色)]*）：" + c);
        }

        String[] base = parts.get(0);
        if (!"b".equals(base[0])) {
            throw new ParseException("banner code 必须以底色 b 开头：" + c);
        }
        BannerColor baseColor = parseColor(base[1], c);

        List<PatternLayer> layers = new ArrayList<>();
        for (int i = 1; i < parts.size(); i++) {
            String shortCode = parts.get(i)[0];
            Integer pid = MappingTable.patternIdFromShortCode(shortCode);
            if (pid == null) {
                throw new ParseException("未知图案短码 '" + shortCode + "'：" + c);
            }
            BannerColor color = parseColor(parts.get(i)[1], c);
            layers.add(new PatternLayer(pid, color));
        }
        return new BannerDesign(baseColor, layers);
    }

    private static BannerColor parseColor(String digits, String code) {
        try {
            int id = Integer.parseInt(digits);
            if (!MappingTable.isValidColorId(id)) {
                throw new ParseException("颜色 ID 越界(0-15)：" + digits + " in " + code);
            }
            return BannerColor.fromId(id);
        } catch (NumberFormatException e) {
            throw new ParseException("颜色必须是数字：" + digits + " in " + code, e);
        }
    }
}
