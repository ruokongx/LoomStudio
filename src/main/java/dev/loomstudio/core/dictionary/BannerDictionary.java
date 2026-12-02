package dev.loomstudio.core.dictionary;

import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.BannerProject;
import dev.loomstudio.core.MappingTable;
import dev.loomstudio.core.PatternLayer;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * 可搜索的旗帜字典模块（可整体移除：本类 + 内置资源 + 界面入口互相独立）。
 *
 * <p>数据来源优先使用外部文件（便于用户替换/更新）；外部文件不存在时，把内置字典释放到该路径。
 * 文件格式与 {@code .banner} 工程一致：每行
 * {@code 字符,纵向格数,列数,行:列:底色[:图案:颜色]...}。其中「行」是旗帜占位起始的半格行（1 起），
 * 多行旗帜按重叠显示排列。
 */
public final class BannerDictionary {

    /** 字典中的一个单字符条目。 */
    public record Entry(String key, BannerProject project) {}

    /** 内置默认字典资源（首次运行释放到外部文件）。 */
    private static final String DEFAULT_RESOURCE = "/assets/loomstudio/dictionary/dictionary.txt";

    private final List<Entry> entries = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private Path sourceFile;

    private BannerDictionary() {
    }

    /** 加载字典：必要时先释放内置默认文件，再优先读取外部可替换文件。 */
    public static BannerDictionary load(Path file) {
        BannerDictionary dict = new BannerDictionary();
        dict.ensureDefaultFile(file);
        dict.read(file);
        return dict;
    }

    public List<Entry> entries() {
        return entries;
    }

    public int size() {
        return entries.size();
    }

    public Path sourceFile() {
        return sourceFile;
    }

    public List<String> warnings() {
        return warnings;
    }

    /** 搜索：先精确匹配，再包含匹配；空查询返回空列表。 */
    public List<Entry> search(String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            return List.of();
        }
        List<Entry> exact = new ArrayList<>();
        List<Entry> ignoreCase = new ArrayList<>();
        List<Entry> partial = new ArrayList<>();
        String lower = q.toLowerCase(Locale.ROOT);
        for (Entry e : entries) {
            String k = e.key();
            if (k.equals(q)) {
                exact.add(e);
            } else if (k.equalsIgnoreCase(q)) {
                ignoreCase.add(e);
            } else if (k.toLowerCase(Locale.ROOT).contains(lower)) {
                partial.add(e);
            }
        }
        exact.addAll(ignoreCase);
        exact.addAll(partial);
        if (exact.size() > 200) {
            return new ArrayList<>(exact.subList(0, 200));
        }
        return exact;
    }

    private void ensureDefaultFile(Path file) {
        try {
            if (file == null || Files.exists(file)) {
                return;
            }
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            try (InputStream in = BannerDictionary.class.getResourceAsStream(DEFAULT_RESOURCE)) {
                if (in != null) {
                    Files.copy(in, file);
                }
            }
        } catch (Exception e) {
            warnings.add("释放默认字典失败：" + e.getMessage());
        }
    }

    private void read(Path file) {
        this.sourceFile = file;
        if (file == null || !Files.exists(file)) {
            return;
        }
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (String line : lines) {
                try {
                    Entry entry = this.parseLine(line);
                    if (entry != null) {
                        this.entries.add(entry);
                    }
                } catch (Exception e) {
                    if (this.warnings.size() < 20) {
                        this.warnings.add("跳过无法解析的字典行：" + e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            this.warnings.add("读取字典失败：" + e.getMessage());
        }
    }

    private Entry parseLine(String raw) {
        String line = raw == null ? "" : raw.trim();
        if (line.isEmpty() || line.startsWith("#")) {
            return null;
        }
        String[] fields = line.split(",", -1);
        if (fields.length < 3) {
            return null;
        }
        String key = fields[0].trim();
        if (key.isEmpty()) {
            return null;
        }
        int gridRows = Integer.parseInt(fields[1].trim());
        int cols = Integer.parseInt(fields[2].trim());
        if (gridRows <= 0 || cols <= 0) {
            return null;
        }

        TreeSet<Integer> rowStartSet = new TreeSet<>();
        Map<String, BannerDesign> parsed = new LinkedHashMap<>();
        for (int i = 3; i < fields.length; i++) {
            String group = fields[i].trim();
            if (group.isEmpty()) {
                continue;
            }
            String[] parts = group.split(":");
            if (parts.length < 3) {
                continue;
            }
            try {
                int rowStart = Integer.parseInt(parts[0].trim());
                int col = Integer.parseInt(parts[1].trim());
                int base = Integer.parseInt(parts[2].trim());
                if (col < 0 || col >= cols || !MappingTable.isValidColorId(base)) {
                    continue;
                }
                List<PatternLayer> layers = new ArrayList<>();
                for (int k = 3; k + 1 < parts.length; k += 2) {
                    int patternId = Integer.parseInt(parts[k].trim());
                    int colorId = Integer.parseInt(parts[k + 1].trim());
                    if (patternId <= 0) {
                        continue;
                    }
                    if (!MappingTable.isValidPatternId(patternId) || !MappingTable.isValidColorId(colorId)) {
                        continue;
                    }
                    layers.add(new PatternLayer(patternId, BannerColor.fromId(colorId)));
                }
                rowStartSet.add(rowStart);
                parsed.put(rowStart + ":" + col, new BannerDesign(BannerColor.fromId(base), layers));
            } catch (NumberFormatException ignored) {
                // 跳过损坏的单个格子
            }
        }
        if (rowStartSet.isEmpty() || parsed.isEmpty()) {
            return null;
        }
        List<Integer> starts = new ArrayList<>(rowStartSet);
        int rows = starts.size();
        Map<BannerProject.Cell, BannerDesign> designs = new LinkedHashMap<>();
        for (Map.Entry<String, BannerDesign> e : parsed.entrySet()) {
            String[] rc = e.getKey().split(":");
            int rowStart = Integer.parseInt(rc[0]);
            int col = Integer.parseInt(rc[1]);
            // 字典的行起始坐标自下而上，而工程模型 row0 在底部；字典坐标 1 是最下面那排，
            // 所以按索引升序直接映射即可，否则整个字符会上下颠倒。
            int row = starts.indexOf(rowStart);
            designs.put(new BannerProject.Cell(row, col), e.getValue());
        }
        return new Entry(key, new BannerProject(key, rows, cols, designs));
    }
}
