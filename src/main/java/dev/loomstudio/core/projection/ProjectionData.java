package dev.loomstudio.core.projection;

import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.BannerProject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 从投影文件读出的旗帜集合。保留原始 x/y/z 与朝向，因此在同一格叠加多个投影层时
 * 不会立刻丢失数据；需要编辑时再通过 {@link #toProject(String)} 汇总成二维工程。
 */
public record ProjectionData(String name, List<ProjectionBanner> banners, List<String> warnings) {

    public ProjectionData {
        name = name == null ? "" : name;
        banners = List.copyOf(banners == null ? List.of() : banners);
        warnings = List.copyOf(warnings == null ? List.of() : warnings);
    }

    public boolean isEmpty() {
        return banners.isEmpty();
    }

    public Bounds bounds() {
        if (banners.isEmpty()) {
            return new Bounds(0, 0, 0, 0, 0, 0);
        }
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (ProjectionBanner b : banners) {
            minX = Math.min(minX, b.x());
            maxX = Math.max(maxX, b.x());
            minY = Math.min(minY, b.y());
            maxY = Math.max(maxY, b.y());
            minZ = Math.min(minZ, b.z());
            maxZ = Math.max(maxZ, b.z());
        }
        return new Bounds(minX, maxX, minY, maxY, minZ, maxZ);
    }

    /**
     * 汇总为二维工程：x 是列，y 是高度方向，row 0 在底部。
     *
     * <p>同一 cell 有多个旗帜时保留第一个，并产生 warning；需要导出叠加旗帜时请使用
     * {@link #overlayLayers()} 而不是这个二维工程。</p>
     */
    public ProjectConversion toProject(String projectName) {
        Bounds b = bounds();
        int cols = b.maxX() - b.minX() + 1;
        if (cols <= 0 || banners.isEmpty()) {
            return new ProjectConversion(new BannerProject(projectName, 1, 1, Map.of()), List.of());
        }
        // 竖直方向按实际出现的 y 层压缩，而不是 maxY-y。
        // 正常工程行距是 2 格、叠加工程行距是 1 格；导入时都还原成连续的工程行，
        // row 0 仍然在底部，顶部不会被翻到下面。
        java.util.TreeSet<Integer> yLevels = new java.util.TreeSet<>();
        for (ProjectionBanner banner : banners) {
            yLevels.add(banner.y());
        }
        Map<Integer, Integer> rowIndex = new LinkedHashMap<>();
        int row = 0;
        for (int y : yLevels) {
            rowIndex.put(y, row++);
        }
        int rows = rowIndex.size();
        Map<BannerProject.Cell, BannerDesign> designs = new LinkedHashMap<>();
        List<String> resultWarnings = new ArrayList<>();
        Map<BannerProject.Cell, ProjectionBanner> kept = new LinkedHashMap<>();
        for (ProjectionBanner banner : banners) {
            int cellRow = rowIndex.get(banner.y());
            int col = banner.x() - b.minX();
            BannerProject.Cell cell = new BannerProject.Cell(cellRow, col);
            if (kept.containsKey(cell)) {
                resultWarnings.add("坐标 (" + banner.x() + "," + banner.y() + "," + banner.z()
                    + ") 与另一面旗帜重叠，工程只保留第一面");
                continue;
            }
            kept.put(cell, banner);
            designs.put(cell, banner.design());
        }
        return new ProjectConversion(new BannerProject(projectName, rows, cols, designs), resultWarnings);
    }

    /**
     * 按 x/y 格分组，把同一格的多个旗帜拆成独立层。没有叠加时只有一层。
     * 每层都保留所有格子：某层的某格没有旗帜时复用该格第一面，避免层文件缺格。
     */
    public List<ProjectionData> overlayLayers() {
        Map<Long, List<ProjectionBanner>> groups = new LinkedHashMap<>();
        for (ProjectionBanner banner : banners) {
            long key = (((long) banner.x()) << 32) ^ (banner.y() & 0xffffffffL);
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(banner);
        }
        int maxLayers = 1;
        for (List<ProjectionBanner> group : groups.values()) {
            maxLayers = Math.max(maxLayers, group.size());
        }
        List<ProjectionData> layers = new ArrayList<>(maxLayers);
        for (int layer = 0; layer < maxLayers; layer++) {
            List<ProjectionBanner> layerBanners = new ArrayList<>(groups.size());
            for (List<ProjectionBanner> group : groups.values()) {
                layerBanners.add(group.get(Math.min(layer, group.size() - 1)));
            }
            layers.add(new ProjectionData(name + " 层 " + (layer + 1), layerBanners, warnings));
        }
        return layers;
    }

    /** 每格只留第一面，用于普通单层导出。 */
    public ProjectionData firstPerCell() {
        Bounds b = bounds();
        Map<Long, ProjectionBanner> kept = new LinkedHashMap<>();
        for (ProjectionBanner banner : banners) {
            long key = (((long) banner.x()) << 32) ^ (banner.y() & 0xffffffffL);
            kept.putIfAbsent(key, banner);
        }
        return new ProjectionData(name, new ArrayList<>(kept.values()), warnings);
    }

    public boolean matchesProject(BannerProject project) {
        if (project == null) {
            return false;
        }
        ProjectConversion conversion = toProject(project.name());
        BannerProject converted = conversion.project();
        return converted.rows() == project.rows() && converted.cols() == project.cols()
            && converted.designs().equals(project.designs());
    }

    /**
     * 把二维工程转成投影实例。row 0 在底部；正常模式行距 2 格，叠加模式行距 1 格。
     */
    public static ProjectionData fromProject(BannerProject project, ProjectionOverlayMode mode) {
        int step = mode == ProjectionOverlayMode.OVERLAP ? 1 : 2;
        List<ProjectionBanner> banners = new ArrayList<>();
        for (Map.Entry<BannerProject.Cell, BannerDesign> e : project.designs().entrySet()) {
            BannerProject.Cell cell = e.getKey();
            int y = cell.row() * step;
            banners.add(new ProjectionBanner(cell.col(), y, 0, e.getValue(), "south"));
        }
        return new ProjectionData(project.name(), banners, List.of());
    }

    public record Bounds(int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
        public int width() {
            return maxX - minX + 1;
        }

        public int height() {
            return maxY - minY + 1;
        }

        public int depth() {
            return maxZ - minZ + 1;
        }
    }

    public record ProjectConversion(BannerProject project, List<String> warnings) {
    }
}
