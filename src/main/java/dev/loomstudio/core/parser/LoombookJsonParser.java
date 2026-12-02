package dev.loomstudio.core.parser;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSyntaxException;
import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.MappingTable;
import dev.loomstudio.core.PatternLayer;

import java.util.ArrayList;
import java.util.List;

/**
 * 解析 Loombook 的 SavedBanner JSON（单条或数组）。
 *
 * <p>字段（已对照其源码 {@code data/SavedBanner.java}）：{@code baseColor}、
 * {@code layers:[{patternId, dyeColor}]}。对颜色值容忍「名称」或「数字」两种写法，
 * 图案名容忍可选的 {@code minecraft:} 前缀。
 *
 * <p>说明：仅为格式兼容实现，参考 Loombook（MIT，Copyright (c) 2025 dogwhale65）；
 * 版权与完整许可证见仓库根目录 THIRD-PARTY-NOTICES.md。
 */
public final class LoombookJsonParser {

    public List<BannerDesign> parse(String text) {
        if (text == null || text.isBlank()) {
            throw new ParseException("JSON 为空");
        }
        JsonElement root;
        try {
            root = JsonParser.parseString(text.trim());
        } catch (JsonSyntaxException e) {
            throw new ParseException("JSON 解析失败：" + e.getMessage(), e);
        }

        List<BannerDesign> result = new ArrayList<>();
        if (root.isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray()) {
                if (el.isJsonObject()) {
                    result.add(parseDesign(el.getAsJsonObject()));
                }
            }
        } else if (root.isJsonObject()) {
            result.add(parseDesign(root.getAsJsonObject()));
        } else {
            throw new ParseException("JSON 顶层需为对象或数组");
        }
        return result;
    }

    private BannerDesign parseDesign(JsonObject o) {
        JsonElement base = o.get("baseColor");
        if (base == null || base.isJsonNull()) {
            throw new ParseException("缺少 baseColor 字段");
        }
        BannerColor baseColor = parseColor(base);

        List<PatternLayer> layers = new ArrayList<>();
        JsonElement layersEl = o.get("layers");
        if (layersEl != null && layersEl.isJsonArray()) {
            for (JsonElement le : layersEl.getAsJsonArray()) {
                if (!le.isJsonObject()) {
                    continue;
                }
                JsonObject lo = le.getAsJsonObject();
                JsonElement pidEl = lo.get("patternId");
                if (pidEl == null || pidEl.isJsonNull()) {
                    throw new ParseException("图层缺少 patternId");
                }
                Integer pid = MappingTable.patternIdFromModernId(pidEl.getAsString());
                if (pid == null) {
                    throw new ParseException("未知图案 " + pidEl.getAsString());
                }
                JsonElement colorEl = lo.get("dyeColor");
                if (colorEl == null || colorEl.isJsonNull()) {
                    throw new ParseException("图层缺少 dyeColor");
                }
                layers.add(new PatternLayer(pid, parseColor(colorEl)));
            }
        }
        return new BannerDesign(baseColor, layers);
    }

    private BannerColor parseColor(JsonElement el) {
        if (!el.isJsonPrimitive()) {
            throw new ParseException("颜色字段需为名称字符串或数字");
        }
        JsonPrimitive p = el.getAsJsonPrimitive();
        if (p.isNumber()) {
            int id = p.getAsInt();
            if (!MappingTable.isValidColorId(id)) {
                throw new ParseException("颜色 ID 越界(0-15)：" + id);
            }
            return BannerColor.fromId(id);
        }
        if (p.isString()) {
            String s = p.getAsString().trim();
            try {
                int id = Integer.parseInt(s);
                if (MappingTable.isValidColorId(id)) {
                    return BannerColor.fromId(id);
                }
            } catch (NumberFormatException ignored) {
                // 不是数字串，按名称处理
            }
            Integer id = MappingTable.colorIdFromName(s);
            if (id != null) {
                return BannerColor.fromId(id);
            }
            throw new ParseException("未知颜色 " + s);
        }
        throw new ParseException("颜色字段格式错误");
    }
}
