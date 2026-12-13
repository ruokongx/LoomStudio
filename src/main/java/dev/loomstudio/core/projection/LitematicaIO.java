package dev.loomstudio.core.projection;

import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.MappingTable;
import dev.loomstudio.core.PatternLayer;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Litematica {@code .litematic} 读写。只处理旗帜方块实体和它们的支撑背景，
 * 不依赖 Litematica 模组本体。
 */
public final class LitematicaIO {

    public static final int SCHEMATIC_VERSION = 7;
    public static final int SCHEMATIC_SUB_VERSION = 1;
    public static final int MINECRAFT_DATA_VERSION = SharedConstants.WORLD_VERSION;

    private static final String REGION_NAME = "LoomStudio";
    private static final String AIR = "minecraft:air";

    private LitematicaIO() {
    }

    // ------------------------------------------------------------------
    // 读取
    // ------------------------------------------------------------------

    public static ProjectionData read(Path file, String fallbackName) throws IOException {
        CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        return read(root, fallbackName);
    }

    public static ProjectionData read(CompoundTag root, String fallbackName) throws IOException {
        CompoundTag regions = root.getCompoundOrEmpty("Regions");
        if (regions.isEmpty()) {
            throw new IOException("不是有效的 litematic：缺少 Regions");
        }

        List<ProjectionBanner> banners = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        int skipped = 0;

        for (String regionName : regions.keySet()) {
            CompoundTag region = regions.getCompoundOrEmpty(regionName);
            CompoundTag position = region.getCompoundOrEmpty("Position");
            CompoundTag size = region.getCompoundOrEmpty("Size");
            ListTag palette = region.getListOrEmpty("BlockStatePalette");
            long[] states = region.getLongArray("BlockStates").orElse(null);
            if (states == null || palette.isEmpty()) {
                warnings.add("区域 " + regionName + " 缺少 BlockStates/Palette，已跳过");
                continue;
            }

            int px = position.getIntOr("x", 0);
            int py = position.getIntOr("y", 0);
            int pz = position.getIntOr("z", 0);
            int sx = Math.abs(size.getIntOr("x", 0));
            int sy = Math.abs(size.getIntOr("y", 0));
            int sz = Math.abs(size.getIntOr("z", 0));
            long volume = (long) sx * sy * sz;
            if (sx <= 0 || sy <= 0 || sz <= 0 || volume <= 0) {
                warnings.add("区域 " + regionName + " 尺寸为 0，已跳过");
                continue;
            }

            int bits = bitsForPalette(palette.size());
            if (states.length < (int) ((volume * bits + 63) / 64)) {
                warnings.add("区域 " + regionName + " 的 BlockStates 长度不足，已跳过");
                continue;
            }

            ListTag tileEntities = region.getListOrEmpty("TileEntities");
            for (int i = 0; i < tileEntities.size(); i++) {
                CompoundTag te = tileEntities.getCompoundOrEmpty(i);
                String id = te.getStringOr("id", "");
                if (!id.endsWith("banner")) {
                    continue;
                }
                int x = te.getIntOr("x", 0);
                int y = te.getIntOr("y", 0);
                int z = te.getIntOr("z", 0);
                if (!inside(x, y, z, sx, sy, sz)) {
                    int ax = x - px;
                    int ay = y - py;
                    int az = z - pz;
                    if (inside(ax, ay, az, sx, sy, sz)) {
                        x = ax;
                        y = ay;
                        z = az;
                    } else {
                        skipped++;
                        continue;
                    }
                }

                long index = (long) y * sz * sx + (long) z * sx + x;
                int paletteIndex = bitAt(states, bits, index);
                if (paletteIndex < 0 || paletteIndex >= palette.size()) {
                    skipped++;
                    continue;
                }
                CompoundTag state = palette.getCompoundOrEmpty(paletteIndex);
                String blockName = state.getStringOr("Name", "");
                BannerColor base = baseColor(blockName);
                if (base == null) {
                    skipped++;
                    continue;
                }

                String facing = "south";
                CompoundTag properties = state.getCompoundOrEmpty("Properties");
                if (properties.contains("facing")) {
                    String value = properties.getStringOr("facing", "south");
                    if (value.equals("north") || value.equals("south")
                        || value.equals("east") || value.equals("west")) {
                        facing = value;
                    }
                }

                List<PatternLayer> layers = readLayers(te, warnings);
                banners.add(new ProjectionBanner(px + x, py + y, pz + z,
                    new BannerDesign(base, layers), facing));
            }
        }

        if (skipped > 0) {
            warnings.add("跳过 " + skipped + " 个无法识别的旗帜/方块实体");
        }
        return new ProjectionData(fallbackName, banners, warnings);
    }

    private static List<PatternLayer> readLayers(CompoundTag te, List<String> warnings) {
        List<PatternLayer> layers = new ArrayList<>();
        CompoundTag components = te.getCompoundOrEmpty("components");
        ListTag patterns = components.getListOrEmpty("patterns");
        if (patterns.isEmpty()) {
            patterns = components.getListOrEmpty("banner_patterns");
        }
        if (patterns.isEmpty()) {
            patterns = te.getListOrEmpty("patterns");
        }
        if (patterns.isEmpty()) {
            patterns = te.getListOrEmpty("banner_patterns");
        }
        if (patterns.isEmpty()) {
            patterns = te.getListOrEmpty("Patterns");
        }
        for (int i = 0; i < patterns.size(); i++) {
            CompoundTag layer = patterns.getCompoundOrEmpty(i);
            String modern = layer.getStringOr("pattern", "");
            String legacy = layer.getStringOr("Pattern", "");
            String colorName = layer.getStringOr("color", "");
            int legacyColor = layer.getIntOr("Color", -1);

            Integer patternId = null;
            if (!modern.isBlank()) {
                patternId = MappingTable.patternIdFromModernId(modern);
                if (patternId == null) {
                    patternId = MappingTable.patternIdFromShortCode(modern);
                }
            } else if (!legacy.isBlank()) {
                patternId = MappingTable.patternIdFromShortCode(legacy);
            }

            Integer colorId = colorName.isBlank() ? null : MappingTable.colorIdFromName(colorName);
            if (colorId == null && legacyColor >= 0 && legacyColor < 16) {
                colorId = legacyColor;
            }
            if (patternId == null || colorId == null) {
                warnings.add("有无法识别的旗帜图案层，已跳过");
                continue;
            }
            layers.add(new PatternLayer(patternId, BannerColor.fromId(colorId)));
        }
        return layers;
    }

    // ------------------------------------------------------------------
    // 写入
    // ------------------------------------------------------------------

    public static void write(Path file, ProjectionData data, ProjectionBackground background)
        throws IOException {
        if (data == null || data.isEmpty()) {
            throw new IOException("没有可导出的旗帜");
        }
        CompoundTag root = buildRoot(List.of(data), background);
        NbtIo.writeCompressed(root, file);
    }

    public static void writeMany(Path file, List<ProjectionData> layers, ProjectionBackground background)
        throws IOException {
        if (layers == null || layers.isEmpty()) {
            throw new IOException("没有可导出的叠加层");
        }
        CompoundTag root = buildRoot(layers, background);
        NbtIo.writeCompressed(root, file);
    }

    private static CompoundTag buildRoot(List<ProjectionData> layers, ProjectionBackground background)
        throws IOException {
        CompoundTag regions = new CompoundTag();
        int regionCount = 0;
        long totalVolume = 0;
        long totalBlocks = 0;
        int maxX = 0;
        int maxY = 0;
        int maxZ = 0;

        for (ProjectionData layer : layers) {
            RegionBuild build = buildRegion(layer, background);
            regions.put(regionCount == 0 ? REGION_NAME : REGION_NAME + "_" + regionCount, build.region());
            totalVolume += build.volume();
            totalBlocks += build.blocks();
            maxX = Math.max(maxX, build.sizeX());
            maxY = Math.max(maxY, build.sizeY());
            maxZ = Math.max(maxZ, build.sizeZ());
            regionCount++;
        }
        if (regionCount == 0) {
            throw new IOException("没有可导出的旗帜");
        }

        CompoundTag metadata = new CompoundTag();
        metadata.putString("Name", layers.get(0).name());
        metadata.putString("Author", "LoomStudio");
        metadata.putString("Description",
            "Generated by LoomStudio. Banners use wall banners; support backgrounds are included.");
        metadata.putInt("RegionCount", regionCount);
        metadata.putInt("TotalVolume", (int) Math.min(Integer.MAX_VALUE, totalVolume));
        metadata.putInt("TotalBlocks", (int) Math.min(Integer.MAX_VALUE, totalBlocks));
        long now = System.currentTimeMillis();
        metadata.putLong("TimeCreated", now);
        metadata.putLong("TimeModified", now);
        CompoundTag enclosing = new CompoundTag();
        enclosing.putInt("x", maxX);
        enclosing.putInt("y", maxY);
        enclosing.putInt("z", maxZ);
        metadata.put("EnclosingSize", enclosing);
        metadata.putInt("SchematicVersion", SCHEMATIC_VERSION);
        metadata.putInt("MinecraftDataVersion", MINECRAFT_DATA_VERSION);

        CompoundTag root = new CompoundTag();
        root.putInt("MinecraftDataVersion", MINECRAFT_DATA_VERSION);
        root.putInt("Version", SCHEMATIC_VERSION);
        root.putInt("SubVersion", SCHEMATIC_SUB_VERSION);
        root.put("Metadata", metadata);
        root.put("Regions", regions);
        return root;
    }

    private static RegionBuild buildRegion(ProjectionData data, ProjectionBackground background)
        throws IOException {
        Map<Pos, Placement> blocks = new LinkedHashMap<>();
        Map<String, TileEntityData> tiles = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();

        for (ProjectionBanner banner : data.banners()) {
            String facing = banner.facing();
            int[] vec = switch (facing) {
                case "north" -> new int[] {0, 0, -1};
                case "east" -> new int[] {1, 0, 0};
                case "west" -> new int[] {-1, 0, 0};
                default -> new int[] {0, 0, 1};
            };
            Pos bannerPos = new Pos(banner.x(), banner.y(), banner.z());
            Pos support = new Pos(banner.x() - vec[0], banner.y() - vec[1], banner.z() - vec[2]);
            blocks.putIfAbsent(support, Placement.background(background.blockId()));
            // 一面旗帜在工程显示中占两格：上格是旗帜，下格也要有背景。
            // 背景放在同一支撑平面（旗帜后方）的下一格，投影里会形成两格高的背景墙。
            Pos lowerSupport = new Pos(support.x(), support.y() - 1, support.z());
            blocks.putIfAbsent(lowerSupport, Placement.background(background.blockId()));
            if (blocks.containsKey(bannerPos) && blocks.get(bannerPos).banner()) {
                warnings.add("坐标 " + bannerPos + " 有重复旗帜，已跳过");
                continue;
            }
            blocks.put(bannerPos, Placement.banner(banner.design(), facing));
            tiles.put(bannerPos.key(), new TileEntityData(bannerPos, banner.design()));
        }

        if (blocks.isEmpty()) {
            throw new IOException("没有可导出的方块");
        }

        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (Pos pos : blocks.keySet()) {
            minX = Math.min(minX, pos.x());
            maxX = Math.max(maxX, pos.x());
            minY = Math.min(minY, pos.y());
            maxY = Math.max(maxY, pos.y());
            minZ = Math.min(minZ, pos.z());
            maxZ = Math.max(maxZ, pos.z());
        }
        int sizeX = maxX - minX + 1;
        int sizeY = maxY - minY + 1;
        int sizeZ = maxZ - minZ + 1;

        List<PaletteEntry> palette = new ArrayList<>();
        palette.add(new PaletteEntry(AIR, Map.of()));
        Map<String, Integer> paletteIndex = new LinkedHashMap<>();
        paletteIndex.put(AIR, 0);

        long[] states = new long[(int) (((long) sizeX * sizeY * sizeZ * 2 + 63) / 64)];
        // 先不预估 bits；下面按最终 palette 重建。
        List<Integer> cellPaletteIds = new ArrayList<>(sizeX * sizeY * sizeZ);
        for (int i = 0; i < sizeX * sizeY * sizeZ; i++) {
            cellPaletteIds.add(0);
        }
        for (Map.Entry<Pos, Placement> e : blocks.entrySet()) {
            Pos pos = e.getKey();
            Placement placement = e.getValue();
            String key = placement.paletteKey();
            int index = paletteIndex.computeIfAbsent(key, k -> {
                palette.add(placement.paletteEntry());
                return palette.size() - 1;
            });
            int localX = pos.x() - minX;
            int localY = pos.y() - minY;
            int localZ = pos.z() - minZ;
            int cell = (localY * sizeZ + localZ) * sizeX + localX;
            cellPaletteIds.set(cell, index);
        }

        int bits = bitsForPalette(palette.size());
        states = encodeBitArray(cellPaletteIds, bits, cellPaletteIds.size());

        ListTag paletteTag = new ListTag();
        for (PaletteEntry entry : palette) {
            CompoundTag tag = new CompoundTag();
            tag.putString("Name", entry.name());
            if (!entry.properties().isEmpty()) {
                CompoundTag props = new CompoundTag();
                entry.properties().forEach(props::putString);
                tag.put("Properties", props);
            }
            paletteTag.add(tag);
        }

        ListTag tileTags = new ListTag();
        for (TileEntityData tile : tiles.values()) {
            CompoundTag te = new CompoundTag();
            te.putString("id", "minecraft:banner");
            te.putInt("x", tile.pos().x() - minX);
            te.putInt("y", tile.pos().y() - minY);
            te.putInt("z", tile.pos().z() - minZ);
            ListTag patterns = new ListTag();
            for (PatternLayer layer : tile.design().layers()) {
                CompoundTag pattern = new CompoundTag();
                pattern.putString("pattern", "minecraft:" + layer.modernId());
                pattern.putString("color", layer.color().mcName());
                patterns.add(pattern);
            }
            if (!patterns.isEmpty()) {
                CompoundTag components = new CompoundTag();
                components.put("patterns", patterns.copy());
                te.put("components", components);
                // 兼容直接读取顶层 patterns 的旧读取器。
                te.put("patterns", patterns);
            }
            tileTags.add(te);
        }

        CompoundTag region = new CompoundTag();
        CompoundTag position = new CompoundTag();
        position.putInt("x", 0);
        position.putInt("y", 0);
        position.putInt("z", 0);
        region.put("Position", position);
        CompoundTag size = new CompoundTag();
        size.putInt("x", sizeX);
        size.putInt("y", sizeY);
        size.putInt("z", sizeZ);
        region.put("Size", size);
        region.put("BlockStatePalette", paletteTag);
        region.put("BlockStates", new LongArrayTag(states));
        region.put("TileEntities", tileTags);

        for (String warning : warnings) {
            // 目前 buildRegion 的 warnings 没有向上传递；保留给调试用的空检查。
            if (warning.isEmpty()) {
                break;
            }
        }
        return new RegionBuild(region, sizeX, sizeY, sizeZ,
            (long) sizeX * sizeY * sizeZ, blocks.size());
    }

    // ------------------------------------------------------------------
    // 方块状态与位数组
    // ------------------------------------------------------------------

    private static BannerColor baseColor(String blockName) {
        String name = blockName;
        if (name.startsWith("minecraft:")) {
            name = name.substring("minecraft:".length());
        }
        if (name.endsWith("_wall_banner")) {
            name = name.substring(0, name.length() - "_wall_banner".length());
        } else if (name.endsWith("_banner")) {
            name = name.substring(0, name.length() - "_banner".length());
        } else {
            return null;
        }
        try {
            return BannerColor.fromName(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean inside(int x, int y, int z, int sx, int sy, int sz) {
        return x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz;
    }

    private static int bitsForPalette(int paletteSize) {
        if (paletteSize <= 1) {
            return 2;
        }
        return Math.max(2, 32 - Integer.numberOfLeadingZeros(paletteSize - 1));
    }

    private static int bitAt(long[] states, int bits, long index) {
        long bitOffset = index * bits;
        int longIndex = (int) (bitOffset >>> 6);
        int shift = (int) (bitOffset & 63L);
        long value = states[longIndex] >>> shift;
        if (shift + bits > 64) {
            value |= states[longIndex + 1] << (64 - shift);
        }
        return (int) (value & ((1L << bits) - 1L));
    }

    private static long[] encodeBitArray(List<Integer> values, int bits, int total) {
        long[] out = new long[(int) (((long) total * bits + 63) / 64)];
        long mask = (1L << bits) - 1L;
        for (int i = 0; i < total; i++) {
            long value = values.get(i) & mask;
            long bitOffset = (long) i * bits;
            int longIndex = (int) (bitOffset >>> 6);
            int shift = (int) (bitOffset & 63L);
            out[longIndex] |= value << shift;
            if (shift + bits > 64) {
                out[longIndex + 1] |= value >>> (64 - shift);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 内部记录
    // ------------------------------------------------------------------

    private record Pos(int x, int y, int z) {
        String key() {
            return x + "," + y + "," + z;
        }

        @Override
        public String toString() {
            return "(" + x + "," + y + "," + z + ")";
        }
    }

    private record Placement(boolean banner, BannerDesign design, String facing,
                             String paletteKey, String blockName,
                             Map<String, String> properties) {
        static Placement background(String blockId) {
            return new Placement(false, null, "south", blockId, blockId, Map.of());
        }

        static Placement banner(BannerDesign design, String facing) {
            String block = "minecraft:" + design.baseColor().mcName() + "_wall_banner";
            String key = block + "[facing=" + facing + "]";
            return new Placement(true, design, facing, key, block, Map.of("facing", facing));
        }

        PaletteEntry paletteEntry() {
            return new PaletteEntry(blockName, properties);
        }
    }

    private record PaletteEntry(String name, Map<String, String> properties) {
    }

    private record TileEntityData(Pos pos, BannerDesign design) {
    }

    private record RegionBuild(CompoundTag region, int sizeX, int sizeY, int sizeZ,
                               long volume, int blocks) {
    }
}
