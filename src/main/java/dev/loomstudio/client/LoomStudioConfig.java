package dev.loomstudio.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * LoomStudio 配置（JSON 文件）。当前仅「点击间隔」一项，后续里程碑扩展配置界面。
 *
 * <p>文件位于 config/loomstudio/config.json。
 */
public final class LoomStudioConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;

    /** 自动制作每次槽位点击的间隔（毫秒）。默认 200，可调。 */
    public int clickIntervalMs = 200;

    /** Banner Writer 键盘模式开关。默认开启。 */
    public boolean keyboardMode = true;

    /** 工程网格默认使用重叠显示（行距 1 格，上下行旗面重叠半格）。默认关闭。 */
    public boolean defaultCompactRows = false;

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
            Files.writeString(file, GSON.toJson(o), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // 忽略
        }
    }
}
