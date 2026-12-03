package dev.loomstudio.client;

import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.BannerProject;
import dev.loomstudio.core.MappingTable;
import dev.loomstudio.core.PatternLayer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.phys.Vec3;

/**
 * 世界旗帜扫描：选择两个方块 → 读取墙面矩形内所有旗帜 → 生成工程。
 *
 * <p>扫描时没有打开任何 Screen，玩家可以自由移动/转视角；左/右键被 Mixin 拦截，
 * 只记录方块坐标，不会破坏方块或打开容器。当前织布机容器会临时保留，扫描完成后回到原界面并进入工程模式。
 */
public final class WorldBannerScanner {

    private static final int MAX_SIDE = 64;
    private static final int MAX_CELLS = 4096;
    private static final int MAX_DEPTH = 5;

    private static boolean active;
    private static LoomStudioScreen returnScreen;
    private static BlockPos firstCorner;
    private static Direction firstSide;
    private static int tickCounter;
    private static PendingScan pendingScan;

    private WorldBannerScanner() {
    }

    public static boolean isActive() {
        return active;
    }

    public static void start(LoomStudioScreen screen) {
        active = true;
        returnScreen = screen;
        firstCorner = null;
        firstSide = null;
        tickCounter = 0;
        showHint(LoomStudioScreen.trs("gui.loomstudio.scan_hint_first"));
    }

    public static void tick(Minecraft minecraft) {
        if (!active) {
            return;
        }
        if (minecraft.player == null || minecraft.level == null || minecraft.player.isDeadOrDying()) {
            // 已退出世界/死亡：不要尝试恢复界面
            active = false;
            returnScreen = null;
            return;
        }
        // 如果意外打开了其它界面（例如按 E 打开背包），退出选区模式，避免幽灵状态
        if (LoomStudioScreen.currentScreenCompat(minecraft) != null) {
            cancel();
            return;
        }
        tickCounter++;
        if (tickCounter % 20 == 1) {
            if (firstCorner == null) {
                showHint(LoomStudioScreen.trs("gui.loomstudio.scan_hint_first"));
            } else {
                showHint(LoomStudioScreen.trs("gui.loomstudio.scan_hint_second",
                    firstCorner.getX(), firstCorner.getY(), firstCorner.getZ()));
            }
        }
    }

    public static void cancel() {
        if (!active) {
            return;
        }
        active = false;
        Minecraft minecraft = Minecraft.getInstance();
        LoomStudioScreen screen = returnScreen;
        returnScreen = null;
        if (screen != null && screen.isLoomMenuActive()) {
            LoomStudioScreen.setScreenCompat(minecraft, screen);
            screen.onScanCancelled();
        } else {
            showHint(LoomStudioScreen.trs("gui.loomstudio.scan_cancelled_container_closed"));
        }
    }

    /** 左键/右键点击方块时调用；只会记录坐标，不会执行原版交互。 */
    public static void onBlockClick(BlockPos pos, Direction side) {
        if (!active || pos == null) {
            return;
        }
        if (firstCorner == null) {
            firstCorner = pos.immutable();
            firstSide = side;
            markCorner(firstCorner);
            showHint(LoomStudioScreen.trs("gui.loomstudio.scan_hint_second",
                firstCorner.getX(), firstCorner.getY(), firstCorner.getZ()));
            return;
        }
        markCorner(pos);
        finish(pos, side);
    }

    private static void finish(BlockPos second, Direction secondSide) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        Level level = minecraft.level;
        if (player == null || level == null) {
            cancel();
            return;
        }

        ScanResult result;
        try {
            result = scan(level, player, firstCorner, firstSide, second, secondSide);
        } catch (Throwable t) {
            active = false;
            LoomStudioScreen screen = returnScreen;
            returnScreen = null;
            if (screen != null && screen.isLoomMenuActive()) {
                LoomStudioScreen.setScreenCompat(minecraft, screen);
                screen.onScanFailed(LoomStudioScreen.trs("gui.loomstudio.scan_failed_title"));
            } else {
                showError(LoomStudioScreen.trs("gui.loomstudio.scan_failed_title"));
            }
            return;
        }
        if (result.errorKey() != null) {
            showError(LoomStudioScreen.trs(result.errorKey()));
            return;
        }

        active = false;
        LoomStudioScreen screen = returnScreen;
        returnScreen = null;
        if (result.project() == null || result.project().cellCount() == 0) {
            if (screen != null && screen.isLoomMenuActive()) {
                LoomStudioScreen.setScreenCompat(minecraft, screen);
                screen.onScanFailed(LoomStudioScreen.trs("gui.loomstudio.scan_empty"));
            } else {
                showError(LoomStudioScreen.trs("gui.loomstudio.scan_empty"));
            }
            return;
        }
        if (screen != null && screen.isLoomMenuActive()) {
            LoomStudioScreen.setScreenCompat(minecraft, screen);
            screen.onScanFinished(result.project(), result.unloaded(), result.warnings());
        } else {
            // 织布机容器已被服务器/插件关闭：缓存工程，下次打开织布机时载入
            pendingScan = new PendingScan(result.project(), result.unloaded(), result.warnings());
            showError(LoomStudioScreen.trs("gui.loomstudio.scan_cached"));
        }
    }

    /** 缓存扫描结果，等待下一次织布机界面初始化时载入。 */
    public static PendingScan takePendingScan() {
        PendingScan pending = pendingScan;
        pendingScan = null;
        return pending;
    }

    public record PendingScan(BannerProject project, int unloaded, List<String> warnings) {
    }

    private static ScanResult scan(Level level, LocalPlayer player, BlockPos a, Direction aSide,
                                   BlockPos b, Direction bSide) {
        Direction.Axis normalAxis = null;
        if (aSide != null && aSide.getAxis().isHorizontal()) {
            normalAxis = aSide.getAxis();
        } else if (bSide != null && bSide.getAxis().isHorizontal()) {
            normalAxis = bSide.getAxis();
        }
        if (normalAxis == null) {
            Direction.Axis facingAxis = player.getDirection().getAxis();
            normalAxis = facingAxis == Direction.Axis.Y ? Direction.Axis.Z : facingAxis;
        }
        Direction.Axis horizontalAxis = normalAxis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;

        int minY = Math.min(a.getY(), b.getY());
        int maxY = Math.max(a.getY(), b.getY());
        int h1 = horizontal(a, horizontalAxis);
        int h2 = horizontal(b, horizontalAxis);
        int minH = Math.min(h1, h2);
        int maxH = Math.max(h1, h2);
        int n1 = normal(a, normalAxis);
        int n2 = normal(b, normalAxis);
        int minN = Math.min(n1, n2);
        int maxN = Math.max(n1, n2);

        if (maxH - minH + 1 > MAX_SIDE || maxY - minY + 1 > MAX_SIDE
            || (long) (maxH - minH + 1) * (maxY - minY + 1) > MAX_CELLS) {
            return ScanResult.error("gui.loomstudio.scan_too_large");
        }
        if (maxN - minN > MAX_DEPTH) {
            return ScanResult.error("gui.loomstudio.scan_wall_mismatch");
        }

        // 屏幕左方向：按玩家朝向决定列从哪端开始
        Vec3 look = player.getLookAngle();
        Vec3 left = new Vec3(look.z, 0.0D, -look.x);
        if (left.x == 0.0D && left.z == 0.0D) {
            Direction facing = player.getDirection();
            left = new Vec3(facing.getStepZ(), 0.0D, -facing.getStepX());
        }
        double leftComponent = horizontalAxis == Direction.Axis.X ? left.x : left.z;
        int leftSign = leftComponent >= 0.0D ? 1 : -1;
        int leftMost = leftSign > 0 ? maxH : minH;

        int rows = maxY - minY + 1;
        int cols = maxH - minH + 1;
        Map<BannerProject.Cell, BannerDesign> designs = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        int unloaded = 0;

        for (int row = 0; row < rows; row++) {
            int y = maxY - row;
            int cellRow = y - minY;
            for (int col = 0; col < cols; col++) {
                int h = leftSign > 0 ? leftMost - col : leftMost + col;
                BannerDesign design = null;
                boolean cellUnloaded = false;
                for (int n = minN - 1; n <= maxN + 1 && design == null; n++) {
                    BlockPos pos = posAt(normalAxis, horizontalAxis, h, y, n);
                    if (!level.isLoaded(pos)) {
                        cellUnloaded = true;
                        continue;
                    }
                    if (level.getBlockEntity(pos) instanceof BannerBlockEntity banner) {
                        design = toDesign(banner);
                    }
                }
                if (design == null && cellUnloaded) {
                    unloaded++;
                }
                if (design != null) {
                    // 工程模型 row0 在底部：墙上最上面一行对应 rows-1，显示与扫描方向才不会上下颠倒
                    designs.put(new BannerProject.Cell(cellRow, col), design);
                    if (!design.isSurvivalCraftable()) {
                        warnings.add((row + 1) + "," + (col + 1) + " 层数 " + design.layerCount());
                    }
                }
            }
        }

        BannerProject project = new BannerProject(
            LoomStudioScreen.trs("gui.loomstudio.scan_project_name"), rows, cols, designs);
        return new ScanResult(project, unloaded, warnings, null);
    }

    private static BannerDesign toDesign(BannerBlockEntity banner) {
        BannerColor base = BannerColor.fromId(banner.getBaseColor().getId());
        List<PatternLayer> layers = new ArrayList<>();
        BannerPatternLayers patterns = banner.getPatterns();
        for (BannerPatternLayers.Layer layer : patterns.layers()) {
            String modernId = layer.pattern().unwrapKey()
                .map(key -> key.identifier().getPath()).orElse(null);
            Integer patternId = modernId == null ? null : MappingTable.patternIdFromModernId(modernId);
            if (patternId != null) {
                layers.add(new PatternLayer(patternId, BannerColor.fromId(layer.color().getId())));
            }
        }
        return new BannerDesign(base, layers);
    }

    private static int horizontal(BlockPos pos, Direction.Axis axis) {
        return axis == Direction.Axis.X ? pos.getX() : pos.getZ();
    }

    private static int normal(BlockPos pos, Direction.Axis axis) {
        return axis == Direction.Axis.X ? pos.getX() : pos.getZ();
    }

    private static BlockPos posAt(Direction.Axis normalAxis, Direction.Axis horizontalAxis, int h, int y, int n) {
        if (normalAxis == Direction.Axis.X) {
            return new BlockPos(n, y, h);
        }
        return new BlockPos(h, y, n);
    }

    private static void markCorner(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        if (level == null) {
            return;
        }
        double x = pos.getX() + 0.5D;
        double y = pos.getY() + 0.5D;
        double z = pos.getZ() + 0.5D;
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4.0D;
            level.addParticle(ParticleTypes.END_ROD,
                x + Math.cos(angle) * 0.55D, y + 0.1D, z + Math.sin(angle) * 0.55D,
                0.0D, 0.0D, 0.0D);
        }
    }

    private static void showError(String text) {
        showHint(text);
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(text));
        }
    }

    private static void showHint(String text) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        minecraft.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(text));
    }

    private record ScanResult(BannerProject project, int unloaded, List<String> warnings, String errorKey) {
        static ScanResult error(String key) {
            return new ScanResult(null, 0, List.of(), key);
        }
    }
}
