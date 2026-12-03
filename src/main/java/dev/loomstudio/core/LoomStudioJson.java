package dev.loomstudio.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;

/**
 * LoomStudio 工程 JSON 写出器：保留单面旗帜/工程类型、名称、行列和空位，
 * 与收藏库共用 {@link BannerJson} 编解码。导入端为
 * {@code dev.loomstudio.core.parser.LoomStudioJsonParser}。
 */
public final class LoomStudioJson {

    public static final String FORMAT = "loomstudio";
    public static final int VERSION = 1;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private LoomStudioJson() {
    }

    public static String write(List<BannerLibrary.Entry> entries) {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        root.addProperty("version", VERSION);
        JsonArray arr = new JsonArray();
        for (BannerLibrary.Entry entry : entries) {
            JsonObject o = new JsonObject();
            o.addProperty("name", entry.name());
            if (entry.isProject() && entry.project() != null) {
                o.addProperty("kind", "project");
                JsonObject project = BannerJson.projectToJson(entry.project());
                // 收藏条目可重命名；导出时让工程内名称与条目名一致，导入后才不会丢名字
                project.addProperty("name", entry.name());
                o.add("project", project);
            } else if (entry.design() != null) {
                o.addProperty("kind", "banner");
                o.add("design", BannerJson.designToJson(entry.design()));
            } else {
                continue;
            }
            arr.add(o);
        }
        root.add("entries", arr);
        return GSON.toJson(root);
    }
}
