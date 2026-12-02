package dev.loomstudio.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 收藏库：把命名旗帜设计/多旗帜工程以 JSON 持久化。
 *
 * <p>一个条目可以是单面旗帜（{@link Kind#BANNER}），也可以是整份多旗帜工程
 * （{@link Kind#PROJECT}），用于支持「一个条目存整份多旗帜组合」。文件格式
 * {@code version:2}：设计存 {@code design}，工程存 {@code project}；读取时兼容
 * version 1 的 {@code code}（banner code）旧格式。纯逻辑 + 文件 IO，不依赖 net.minecraft。
 */
public final class BannerLibrary {

    /** 收藏条目类型。 */
    public enum Kind { BANNER, PROJECT }

    /** 收藏条目。 */
    public static final class Entry {
        private final String id;
        private final String name;
        private final long createdAt;
        private final Kind kind;
        private final BannerDesign design;
        private final BannerProject project;

        Entry(String id, String name, long createdAt, Kind kind, BannerDesign design, BannerProject project) {
            this.id = id;
            this.name = name;
            this.createdAt = createdAt;
            this.kind = kind;
            this.design = design;
            this.project = project;
        }

        public String id() {
            return id;
        }

        public String name() {
            return name;
        }

        public long createdAt() {
            return createdAt;
        }

        public Kind kind() {
            return kind;
        }

        public boolean isProject() {
            return kind == Kind.PROJECT;
        }

        /** 单旗帜设计；工程条目返回 null。 */
        public BannerDesign design() {
            return design;
        }

        /** 多旗帜工程；单旗帜条目返回 null。 */
        public BannerProject project() {
            return project;
        }

        /** 该条目包含的设计（单旗帜 1 个；工程按行优先展开）。 */
        public List<BannerDesign> designs() {
            if (kind == Kind.BANNER) {
                return design == null ? List.of() : List.of(design);
            }
            if (project == null) {
                return List.of();
            }
            List<BannerDesign> out = new ArrayList<>();
            // 工程坐标 row 0 在底部：制作顺序从最上面一行（rows-1）开始，逐行向下
            for (int r = project.rows() - 1; r >= 0; r--) {
                for (int c = 0; c < project.cols(); c++) {
                    BannerDesign d = project.designAt(r, c);
                    if (d != null) {
                        out.add(d);
                    }
                }
            }
            return out;
        }
    }

    /** 仅用于临时详情展示，不写入收藏库。 */
    public static Entry transientProject(String name, BannerProject project) {
        return new Entry("transient-" + System.nanoTime(), name == null ? "" : name,
            System.currentTimeMillis(), Kind.PROJECT, null, project);
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int VERSION = 2;

    private final Path file;
    private final List<Entry> entries = new ArrayList<>();

    public BannerLibrary(Path file) {
        this.file = file;
    }

    public Path file() {
        return file;
    }

    public List<Entry> entries() {
        return Collections.unmodifiableList(entries);
    }

    /** 按给定顺序原地重排条目（用于界面排序按钮）。 */
    public void sortEntries(java.util.Comparator<Entry> comparator) {
        entries.sort(comparator);
    }

    public void load() throws IOException {
        entries.clear();
        if (!Files.exists(file)) {
            return;
        }
        String text = Files.readString(file, StandardCharsets.UTF_8);
        JsonObject root;
        try {
            root = JsonParser.parseString(text).getAsJsonObject();
        } catch (Exception e) {
            throw new IOException("收藏库文件损坏：" + file, e);
        }
        JsonArray arr = root.getAsJsonArray("entries");
        if (arr == null) {
            return;
        }
        for (var el : arr) {
            JsonObject o = el.getAsJsonObject();
            String id = o.get("id").getAsString();
            String name = o.get("name").getAsString();
            long createdAt = o.has("createdAt") ? o.get("createdAt").getAsLong() : 0L;
            if ("project".equals(o.has("kind") ? o.get("kind").getAsString() : null)
                && o.has("project")) {
                entries.add(new Entry(id, name, createdAt, Kind.PROJECT, null, projectFromJson(o.getAsJsonObject("project"))));
            } else if (o.has("design")) {
                entries.add(new Entry(id, name, createdAt, Kind.BANNER, designFromJson(o.getAsJsonObject("design")), null));
            } else if (o.has("code")) {
                // version 1 旧格式：code 为 banner code。
                try {
                    BannerDesign d = new dev.loomstudio.core.parser.BannerWriterParser().parse(o.get("code").getAsString());
                    entries.add(new Entry(id, name, createdAt, Kind.BANNER, d, null));
                } catch (Exception ignored) {
                    // 单条旧数据损坏则跳过，不拖垮整个收藏库。
                }
            }
        }
    }

    public void save() throws IOException {
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", VERSION);
        JsonArray arr = new JsonArray();
        for (Entry e : entries) {
            JsonObject o = new JsonObject();
            o.addProperty("id", e.id());
            o.addProperty("name", e.name());
            o.addProperty("createdAt", e.createdAt());
            if (e.kind() == Kind.PROJECT && e.project() != null) {
                o.addProperty("kind", "project");
                o.add("project", projectToJson(e.project()));
            } else if (e.design() != null) {
                o.addProperty("kind", "banner");
                o.add("design", designToJson(e.design()));
            }
            arr.add(o);
        }
        root.add("entries", arr);
        Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
    }

    /** 添加单旗帜收藏。 */
    public Entry add(String name, BannerDesign design) {
        Entry entry = new Entry(UUID.randomUUID().toString(), name, System.currentTimeMillis(),
            Kind.BANNER, design, null);
        entries.add(entry);
        return entry;
    }

    /** 添加整份多旗帜工程收藏（一个条目存整份工程）。 */
    public Entry addProject(String name, BannerProject project) {
        Entry entry = new Entry(UUID.randomUUID().toString(), name, System.currentTimeMillis(),
            Kind.PROJECT, null, project);
        entries.add(entry);
        return entry;
    }

    public boolean remove(String id) {
        return entries.removeIf(e -> e.id().equals(id));
    }

    public boolean rename(String id, String newName) {
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            if (e.id().equals(id)) {
                entries.set(i, new Entry(e.id(), newName, e.createdAt(), e.kind(), e.design(), e.project()));
                return true;
            }
        }
        return false;
    }

    public Entry find(String id) {
        for (Entry e : entries) {
            if (e.id().equals(id)) {
                return e;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // JSON 序列化
    // ------------------------------------------------------------------

    private static JsonObject designToJson(BannerDesign d) {
        JsonObject o = new JsonObject();
        o.addProperty("baseColor", d.baseColor().mcName());
        JsonArray layers = new JsonArray();
        for (PatternLayer layer : d.layers()) {
            JsonObject lo = new JsonObject();
            lo.addProperty("patternId", layer.modernId());
            lo.addProperty("dyeColor", layer.color().mcName());
            layers.add(lo);
        }
        o.add("layers", layers);
        return o;
    }

    private static BannerDesign designFromJson(JsonObject o) {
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

    private static JsonObject projectToJson(BannerProject p) {
        JsonObject o = new JsonObject();
        o.addProperty("name", p.name());
        o.addProperty("rows", p.rows());
        o.addProperty("cols", p.cols());
        JsonArray cells = new JsonArray();
        for (Map.Entry<BannerProject.Cell, BannerDesign> e : p.designs().entrySet()) {
            JsonObject co = designToJson(e.getValue());
            co.addProperty("row", e.getKey().row());
            co.addProperty("col", e.getKey().col());
            cells.add(co);
        }
        o.add("cells", cells);
        return o;
    }

    private static BannerProject projectFromJson(JsonObject o) {
        String name = o.get("name").getAsString();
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
