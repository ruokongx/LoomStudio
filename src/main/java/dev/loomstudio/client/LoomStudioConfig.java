package dev.loomstudio.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * LoomStudio 配置（JSON 文件）。
 *
 * <p>文件位于 config/loomstudio/config.json。除界面设置外，也保存工程批量制作的
 * 「暂停进度」，这样玩家可以关闭界面去补材料/存旗帜，再回来继续。
 */
public final class LoomStudioConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** 未完成工程制作的进度（最多一条：同一时间只继续一个工程）。 */
    public static final class ProjectProgress {
        public String projectHash = "";
        public String projectName = "";
        /** 用户选择的起始底色覆盖；-1 表示按设计原底色。 */
        public int baseOverride = -1;
        /** 本次制作计划的总面数。 */
        public int total = 0;
        /** 剩余待制作格子，元素为 [row, col]。 */
        public List<int[]> remaining = new ArrayList<>();
        /** 已作为空白旗帜成品占位、禁止再当作底旗材料的背包槽位。 */
        public List<Integer> reservedSlots = new ArrayList<>();
    }

    private final Path file;

    /** 自动制作每次槽位点击的间隔（毫秒）。默认 200，可调。 */
    public int clickIntervalMs = 200;

    /** Banner Writer 键盘模式开关。默认开启。 */
    public boolean keyboardMode = true;

    /** 工程网格默认使用重叠显示（行距 1 格，上下行旗面重叠半格）。默认关闭。 */
    public boolean defaultCompactRows = false;

    /** 批量制作时是否跳过只有底色、没有图案层的空白旗帜；默认 false（不跳过，按顺序放入背包）。 */
    public boolean skipBlankBanners = false;

    /** 未完成的工程制作进度；null 表示没有。 */
    public ProjectProgress projectProgress;

    public LoomStudioConfig(Path file) {
        this.file = file;
    }

    public void load() {
        try {
            if (Files.exists(file)) {
                JsonObject o = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                if (o.has("clickIntervalMs")) {
                    this.clickIntervalMs = Math.max(50, o.get("clickIntervalMs").getAsInt());
                }
                if (o.has("keyboardMode")) {
                    this.keyboardMode = o.get("keyboardMode").getAsBoolean();
                }
                if (o.has("defaultCompactRows")) {
                    this.defaultCompactRows = o.get("defaultCompactRows").getAsBoolean();
                }
                if (o.has("skipBlankBanners")) {
                    this.skipBlankBanners = o.get("skipBlankBanners").getAsBoolean();
                }
                if (o.has("projectProgress") && o.get("projectProgress").isJsonObject()) {
                    JsonObject p = o.getAsJsonObject("projectProgress");
                    ProjectProgress progress = new ProjectProgress();
                    if (p.has("projectHash")) {
                        progress.projectHash = p.get("projectHash").getAsString();
                    }
                    if (p.has("projectName")) {
                        progress.projectName = p.get("projectName").getAsString();
                    }
                    if (p.has("baseOverride")) {
                        progress.baseOverride = p.get("baseOverride").getAsInt();
                    }
                    if (p.has("total")) {
                        progress.total = p.get("total").getAsInt();
                    }
                    if (p.has("remaining") && p.get("remaining").isJsonArray()) {
                        for (JsonElement e : p.getAsJsonArray("remaining")) {
                            if (e.isJsonArray() && e.getAsJsonArray().size() >= 2) {
                                JsonArray cell = e.getAsJsonArray();
                                progress.remaining.add(new int[] {cell.get(0).getAsInt(), cell.get(1).getAsInt()});
                            }
                        }
                    }
                    if (p.has("reservedSlots") && p.get("reservedSlots").isJsonArray()) {
                        for (JsonElement e : p.getAsJsonArray("reservedSlots")) {
                            progress.reservedSlots.add(e.getAsInt());
                        }
                    }
                    if (!progress.remaining.isEmpty()) {
                        this.projectProgress = progress;
                    }
                }
            }
        } catch (Exception ignored) {
            // 配置损坏时使用默认值
        }
    }

    public void save() {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            JsonObject o = new JsonObject();
            o.addProperty("clickIntervalMs", this.clickIntervalMs);
            o.addProperty("keyboardMode", this.keyboardMode);
            o.addProperty("defaultCompactRows", this.defaultCompactRows);
            o.addProperty("skipBlankBanners", this.skipBlankBanners);
            if (this.projectProgress != null) {
                JsonObject p = new JsonObject();
                p.addProperty("projectHash", this.projectProgress.projectHash);
                p.addProperty("projectName", this.projectProgress.projectName);
                p.addProperty("baseOverride", this.projectProgress.baseOverride);
                p.addProperty("total", this.projectProgress.total);
                JsonArray cells = new JsonArray();
                for (int[] cell : this.projectProgress.remaining) {
                    JsonArray c = new JsonArray();
                    c.add(cell[0]);
                    c.add(cell[1]);
                    cells.add(c);
                }
                p.add("remaining", cells);
                JsonArray reserved = new JsonArray();
                for (int slot : this.projectProgress.reservedSlots) {
                    reserved.add(slot);
                }
                p.add("reservedSlots", reserved);
                o.add("projectProgress", p);
            }
            Files.writeString(file, GSON.toJson(o), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // 忽略
        }
    }

    /** 是否有与指定工程匹配的未完成进度。 */
    public boolean hasProjectProgress(String hash, String name) {
        return this.projectProgress != null
            && this.projectProgress.projectHash.equals(hash)
            && this.projectProgress.projectName.equals(name)
            && !this.projectProgress.remaining.isEmpty();
    }

    public void setProjectProgress(String hash, String name, int baseOverride, int total,
                                   List<int[]> remaining, List<Integer> reservedSlots) {
        ProjectProgress p = new ProjectProgress();
        p.projectHash = hash == null ? "" : hash;
        p.projectName = name == null ? "" : name;
        p.baseOverride = baseOverride;
        p.total = total;
        for (int[] cell : remaining) {
            p.remaining.add(new int[] {cell[0], cell[1]});
        }
        if (reservedSlots != null) {
            p.reservedSlots.addAll(reservedSlots);
        }
        this.projectProgress = p;
    }

    public void clearProjectProgress() {
        this.projectProgress = null;
    }
}
