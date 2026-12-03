package dev.loomstudio.core.parser;

import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.BannerJson;
import dev.loomstudio.core.BannerProject;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;

/**
 * 解析 LoomStudio 工程 JSON（本模组自己的无损交换格式）。
 *
 * <p>格式：
 * <pre>{@code
 * {
 *   "format": "loomstudio",
 *   "version": 1,
 *   "entries": [
 *     {"name":"单旗", "kind":"banner", "design":{"baseColor":"white","layers":[]}},
 *     {"name":"工程", "kind":"project", "project":{"name":"工程","rows":8,"cols":14,"cells":[]}}
 *   ]
 * }
 * }</pre>
 */
public final class LoomStudioJsonParser {

    public ParseResult parse(String text) {
        JsonObject root;
        try {
            JsonElement element = JsonParser.parseString(text);
            if (!element.isJsonObject()) {
                throw new ParseException("LoomStudio JSON 根节点必须是对象");
            }
            root = element.getAsJsonObject();
        } catch (ParseException e) {
            throw e;
        } catch (Exception e) {
            throw new ParseException("LoomStudio JSON 解析失败：" + e.getMessage(), e);
        }

        JsonArray entries = root.has("entries") && root.get("entries").isJsonArray()
            ? root.getAsJsonArray("entries") : null;
        if (entries == null) {
            throw new ParseException("LoomStudio JSON 缺少 entries 数组");
        }

        List<BannerProject> projects = new ArrayList<>();
        List<NamedDesign> namedDesigns = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (JsonElement el : entries) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject entry = el.getAsJsonObject();
            String name = entry.has("name") ? entry.get("name").getAsString() : "";
            if (entry.has("project") && entry.get("project").isJsonObject()) {
                BannerProject project = BannerJson.projectFromJson(entry.getAsJsonObject("project"));
                projects.add(project);
                for (String w : project.survivalWarnings()) {
                    warnings.add(project.name() + "：" + w);
                }
            } else if (entry.has("design") && entry.get("design").isJsonObject()) {
                BannerDesign design = BannerJson.designFromJson(entry.getAsJsonObject("design"));
                namedDesigns.add(new NamedDesign(name, design));
                if (!design.isSurvivalCraftable()) {
                    warnings.add((name.isBlank() ? "" : name + "：") + design.layerCount()
                        + " 层，超过生存 6 层上限");
                }
            }
        }
        return new ParseResult(projects, List.of(), warnings, namedDesigns);
    }
}
