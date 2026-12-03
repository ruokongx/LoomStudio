package dev.loomstudio.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 旗帜设计 / 工程的共享 JSON 编解码。
 *
 * <p>收藏库、LoomStudio 工程 JSON 导出、工程 JSON 导入都走这里，避免出现
 * 「收藏库能读、导出文件读不回来」这类格式漂移。字段约定：
 * <ul>
 *   <li>{@code baseColor}：Minecraft 染料名，如 {@code white}</li>
 *   <li>{@code patternId}：现代图案 ID，如 {@code circle}（不带命名空间）</li>
 *   <li>{@code dyeColor}：Minecraft 染料名</li>
 *   <li>工程格子用 {@code row}/{@code col} 标记，row 0 在底部</li>
 * </ul>
 */
public final class BannerJson {

    private BannerJson() {
    }

    public static JsonObject designToJson(BannerDesign design) {
        JsonObject o = new JsonObject();
        o.addProperty("baseColor", design.baseColor().mcName());
        JsonArray layers = new JsonArray();
        for (PatternLayer layer : design.layers()) {
            JsonObject lo = new JsonObject();
            lo.addProperty("patternId", layer.modernId());
            lo.addProperty("dyeColor", layer.color().mcName());
            layers.add(lo);
        }
        o.add("layers", layers);
        return o;
    }

    public static BannerDesign designFromJson(JsonObject o) {
        BannerColor base = BannerColor.fromName(o.get("baseColor").getAsString());
        List<PatternLayer> layers = new ArrayList<>();
        if (o.has("layers")) {
            for (var el : o.getAsJsonArray("layers")) {
                JsonObject lo = el.getAsJsonObject();
                Integer pid = MappingTable.patternIdFromModernId(lo.get("patternId").getAsString());
                if (pid == null) {
                    throw new IllegalArgumentException("未知图案 " + lo.get("patternId").getAsString());
                }
                BannerColor color = BannerColor.fromName(lo.get("dyeColor").getAsString());
                layers.add(new PatternLayer(pid, color));
            }
        }
        return new BannerDesign(base, layers);
    }

    public static JsonObject projectToJson(BannerProject project) {
        JsonObject o = new JsonObject();
        o.addProperty("name", project.name());
        o.addProperty("rows", project.rows());
        o.addProperty("cols", project.cols());
        JsonArray cells = new JsonArray();
        for (Map.Entry<BannerProject.Cell, BannerDesign> e : project.designs().entrySet()) {
            JsonObject co = designToJson(e.getValue());
            co.addProperty("row", e.getKey().row());
            co.addProperty("col", e.getKey().col());
            cells.add(co);
        }
        o.add("cells", cells);
        return o;
    }

    public static BannerProject projectFromJson(JsonObject o) {
        String name = o.has("name") ? o.get("name").getAsString() : "工程";
        int rows = o.get("rows").getAsInt();
        int cols = o.get("cols").getAsInt();
        Map<BannerProject.Cell, BannerDesign> designs = new LinkedHashMap<>();
        if (o.has("cells")) {
            for (var el : o.getAsJsonArray("cells")) {
                JsonObject co = el.getAsJsonObject();
                int r = co.get("row").getAsInt();
                int c = co.get("col").getAsInt();
                designs.put(new BannerProject.Cell(r, c), designFromJson(co));
            }
        }
        return new BannerProject(name, rows, cols, designs);
    }
}
