package dev.loomstudio.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * W×H 网格的旗帜画工程。每个格子要么为空（不放旗帜），要么是一面旗的 {@link BannerDesign}。
 *
 * <p>对应 MinecraftBannerDesigner 的 {@code .banner} 工程：稀疏表示——只存有设计的格子。
 */
public final class BannerProject {

    /** 网格坐标（row 0..rows-1，col 0..cols-1）。 */
    public record Cell(int row, int col) {

        public Cell {
            if (row < 0 || col < 0) {
                throw new IllegalArgumentException("cell row/col must be >= 0: " + row + "," + col);
            }
        }
    }

    private final String name;
    private final int rows;
    private final int cols;
    private final Map<Cell, BannerDesign> designs;

    public BannerProject(String name, int rows, int cols, Map<Cell, BannerDesign> designs) {
        if (rows <= 0 || cols <= 0) {
            throw new IllegalArgumentException("rows/cols must be > 0: " + rows + "x" + cols);
        }
        this.name = name == null ? "" : name;
        this.rows = rows;
        this.cols = cols;
        Map<Cell, BannerDesign> copy = new LinkedHashMap<>();
        if (designs != null) {
            for (Map.Entry<Cell, BannerDesign> e : designs.entrySet()) {
                Cell c = e.getKey();
                if (c.row() >= rows || c.col() >= cols) {
                    throw new IllegalArgumentException(
                        "cell out of bounds " + c + " for grid " + rows + "x" + cols);
                }
                copy.put(c, e.getValue());
            }
        }
        this.designs = Collections.unmodifiableMap(copy);
    }

    public String name() {
        return name;
    }

    /** 行数（高度）。 */
    public int rows() {
        return rows;
    }

    /** 列数（宽度）。 */
    public int cols() {
        return cols;
    }

    /** 不可变的格子 → 设计映射（稀疏）。 */
    public Map<Cell, BannerDesign> designs() {
        return designs;
    }

    public BannerDesign designAt(int row, int col) {
        return designs.get(new Cell(row, col));
    }

    public boolean isEmpty(int row, int col) {
        return designAt(row, col) == null;
    }

    /** 有设计的格子数。 */
    public int cellCount() {
        return designs.size();
    }

    /**
     * 返回一份新工程：把指定格子（{@code cells} 为 null 表示全部格子）设计里
     * 所有等于 {@code sourceColorId} 的颜色（底色与各图案层）替换为 {@code targetColorId}。
     */
    public BannerProject recolored(Set<Cell> cells, int sourceColorId, int targetColorId) {
        if (!MappingTable.isValidColorId(sourceColorId) || !MappingTable.isValidColorId(targetColorId)) {
            throw new IllegalArgumentException("color id out of range: " + sourceColorId + "/" + targetColorId);
        }
        Map<Cell, BannerDesign> next = new LinkedHashMap<>();
        for (Map.Entry<Cell, BannerDesign> e : designs.entrySet()) {
            Cell cell = e.getKey();
            BannerDesign design = e.getValue();
            if (cells == null || cells.contains(cell)) {
                design = recolorDesign(design, sourceColorId, targetColorId);
            }
            next.put(cell, design);
        }
        return new BannerProject(name, rows, cols, next);
    }

    private static BannerDesign recolorDesign(BannerDesign design, int sourceColorId, int targetColorId) {
        BannerColor base = design.baseColor().getId() == sourceColorId
            ? BannerColor.fromId(targetColorId) : design.baseColor();
        List<PatternLayer> layers = new ArrayList<>();
        for (PatternLayer layer : design.layers()) {
            int colorId = layer.colorId() == sourceColorId ? targetColorId : layer.colorId();
            layers.add(new PatternLayer(layer.patternId(), BannerColor.fromId(colorId)));
        }
        return new BannerDesign(base, layers);
    }

    /** 网格中所有「生存不可造」（层数 > 6）的格子及其说明。 */
    public List<String> survivalWarnings() {
        List<String> warnings = new ArrayList<>();
        designs.forEach((cell, design) -> {
            if (!design.isSurvivalCraftable()) {
                warnings.add("(" + cell.row() + "," + cell.col() + ") " + design.layerCount()
                    + " 层，超过生存 6 层上限");
            }
        });
        return warnings;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof BannerProject that)) {
            return false;
        }
        return rows == that.rows && cols == that.cols
            && Objects.equals(name, that.name) && designs.equals(that.designs);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, rows, cols, designs);
    }

    @Override
    public String toString() {
        return "BannerProject{" + name + ", " + rows + "x" + cols + ", cells=" + designs.size() + "}";
    }
}
