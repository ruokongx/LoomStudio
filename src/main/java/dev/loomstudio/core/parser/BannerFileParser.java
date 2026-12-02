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

/**
 * 解析 MinecraftBannerDesigner 的 {@code .banner} 工程（UTF-8，一行一设计，稀疏格子）。
 *
 * <p>格式：{@code 设计名,行数,列数, 行:列:底色[:图案:颜色]*, ...}。未列出的格子为空（不放旗帜）。
 *
 * <p>说明：格式参考 MinecraftBannerDesigner（MIT，Copyright (c) 2025 345ljh）；
 * 版权与完整许可证见仓库根目录 THIRD-PARTY-NOTICES.md。
 */
public final class BannerFileParser {

    public List<BannerProject> parse(String text) {
        List<BannerProject> projects = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return projects;
        }
        for (String line : text.split("\\R")) {
            String l = line.trim();
            if (l.isEmpty()) {
                continue;
            }
            projects.add(parseLine(l));
        }
        return projects;
    }

    private BannerProject parseLine(String line) {
        String[] fields = line.split(",", -1);
        if (fields.length < 3) {
            throw new ParseException("banner 行缺少字段（至少「名称,行数,列数」）：" + truncate(line));
        }
        String name = fields[0].trim();
        int rows = parseInt(fields[1], "行数", line);
        int cols = parseInt(fields[2], "列数", line);
        if (rows <= 0 || cols <= 0) {
            throw new ParseException("网格行列必须 > 0：" + line);
        }

        Map<BannerProject.Cell, BannerDesign> designs = new LinkedHashMap<>();
        for (int i = 3; i < fields.length; i++) {
            String cell = fields[i].trim();
            if (cell.isEmpty()) {
                continue;
            }
            parseCell(cell, rows, cols, designs, line);
        }
        return new BannerProject(name, rows, cols, designs);
    }

    private void parseCell(String cell, int rows, int cols,
                           Map<BannerProject.Cell, BannerDesign> designs, String line) {
        String[] parts = cell.split(":");
        if (parts.length < 3) {
            throw new ParseException("格子格式错误（需 行:列:底色[:图案:颜色]*）：" + truncate(cell));
        }
        int r = parseInt(parts[0], "行", cell);
        int c = parseInt(parts[1], "列", cell);
        int base = parseInt(parts[2], "底色", cell);
        if (!MappingTable.isValidColorId(base)) {
            throw new ParseException("底色 ID 越界(0-15)：" + base + " in " + truncate(cell));
        }
        if (r < 0 || r >= rows || c < 0 || c >= cols) {
            throw new ParseException("格子越界 (" + r + "," + c + ")，网格为 " + rows + "x" + cols);
        }

        int rest = parts.length - 3;
        if (rest % 2 != 0) {
            throw new ParseException("格子图案/颜色必须成对：" + truncate(cell));
        }

        List<PatternLayer> layers = new ArrayList<>();
        for (int j = 3; j < parts.length; j += 2) {
            int pattern = parseInt(parts[j], "图案", cell);
            int color = parseInt(parts[j + 1], "颜色", cell);
            if (pattern == 0) {
                // 图案 0 = 无图案（空白），跳过
                continue;
            }
            if (!MappingTable.isValidPatternId(pattern)) {
                throw new ParseException("图案 ID 越界(1-42)：" + pattern + " in " + truncate(cell));
            }
            if (!MappingTable.isValidColorId(color)) {
                throw new ParseException("颜色 ID 越界(0-15)：" + color + " in " + truncate(cell));
            }
            layers.add(new PatternLayer(pattern, BannerColor.fromId(color)));
        }

        BannerProject.Cell key = new BannerProject.Cell(r, c);
        if (designs.containsKey(key)) {
            throw new ParseException("重复格子 (" + r + "," + c + ")：" + truncate(line));
        }
        designs.put(key, new BannerDesign(BannerColor.fromId(base), layers));
    }

    private static int parseInt(String s, String what, String context) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            throw new ParseException(what + "必须是整数：" + s + " in " + truncate(context), e);
        }
    }

    private static String truncate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 60 ? s.substring(0, 60) + "…" : s;
    }
}
