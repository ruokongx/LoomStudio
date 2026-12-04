package dev.loomstudio.client;

import java.util.ArrayList;
import java.util.List;
import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.MappingTable;
import dev.loomstudio.core.PatternLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

/**
 * 轻量摆放辅助 HUD：更像一张工程图纸。
 *
 * <p>显示目标序号、行/列方块标尺、工程坐标、制作顺序和下一面在背包的位置；
 * 手持本工程旗帜时反馈它对应的目标坐标；创造模式放置时通过方块交互事件推进。
 * 工程制作完成不会关闭 HUD；只在切换工程、导入/导出、重置或手动关闭时消失。
 */
public final class PlacementAssistHud {

    public record Target(BannerDesign design, int index, int total,
                         int row, int rows, int col, int cols) {
    }

    private static boolean active;
    private static boolean finished;
    private static boolean columnOrder;
    private static String projectName = "";
    private static List<Target> targets = List.of();
    private static int cursor;
    private static int lastTargetCount = -1;
    private static Object level;
    private static BannerDesign pendingUseDesign;

    private PlacementAssistHud() {
    }

    public static void enable(Minecraft mc, String projectName, List<Target> targets,
                              int startIndex, boolean columnOrder) {
        if (mc == null || mc.level == null || mc.player == null || targets == null || targets.isEmpty()) {
            return;
        }
        PlacementAssistHud.active = true;
        PlacementAssistHud.finished = false;
        PlacementAssistHud.columnOrder = columnOrder;
        PlacementAssistHud.projectName = projectName == null ? "" : projectName;
        PlacementAssistHud.targets = List.copyOf(targets);
        PlacementAssistHud.cursor = Math.max(0, Math.min(startIndex, targets.size() - 1));
        PlacementAssistHud.level = mc.level;
        PlacementAssistHud.lastTargetCount = countDesign(mc, currentTarget().design());
    }

    public static void disable() {
        active = false;
        finished = false;
        projectName = "";
        targets = List.of();
        cursor = 0;
        lastTargetCount = -1;
        level = null;
        pendingUseDesign = null;
    }

    public static boolean isActive() {
        return active && !targets.isEmpty();
    }

    private static Target currentTarget() {
        return targets.get(Math.min(cursor, targets.size() - 1));
    }

    /** 创造模式放置前记录手持旗帜设计；放置成功后由 commitUse 推进。 */
    public static void prepareUse(ItemStack stack) {
        if (!isActive()) {
            return;
        }
        pendingUseDesign = stackToDesign(stack);
    }

    /** 创造模式成功放置后推进；生存模式继续用背包数量变化推进。 */
    public static void commitUse(boolean creative) {
        if (!isActive() || !creative || finished || pendingUseDesign == null) {
            pendingUseDesign = null;
            return;
        }
        BannerDesign used = pendingUseDesign;
        pendingUseDesign = null;
        if (used.equals(currentTarget().design())) {
            advance();
        }
    }

    public static void tick(Minecraft mc) {
        if (!isActive()) {
            return;
        }
        if (mc == null || mc.player == null || mc.level == null || mc.level != level) {
            disable();
            return;
        }
        if (finished) {
            return;
        }
        Target target = currentTarget();
        int count = countDesign(mc, target.design());
        if (count < lastTargetCount) {
            advance();
        } else {
            lastTargetCount = count;
        }
    }

    private static void advance() {
        cursor++;
        if (cursor >= targets.size()) {
            finished = true;
            cursor = targets.size() - 1;
            return;
        }
        lastTargetCount = countDesign(Minecraft.getInstance(), currentTarget().design());
    }

    public static void render(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (!isActive() || mc.player == null || mc.level != level
            || LoomStudioScreen.currentScreenCompat(mc) != null) {
            return;
        }
        List<String> lines = new ArrayList<>();
        if (finished) {
            lines.add(trs("gui.loomstudio.assist_section_done"));
            lines.add(trs("gui.loomstudio.assist_finished"));
            Target last = targets.get(targets.size() - 1);
            lines.add(trs("gui.loomstudio.assist_line_order_total",
                trs(columnOrder ? "gui.loomstudio.craft_order_column" : "gui.loomstudio.craft_order_row"),
                targets.size(), last.rows(), last.cols()));
        } else {
            Target target = currentTarget();
            lines.add(trs("gui.loomstudio.assist_section_target"));
            lines.add(trs("gui.loomstudio.assist_line_order_total",
                trs(columnOrder ? "gui.loomstudio.craft_order_column" : "gui.loomstudio.craft_order_row"),
                target.total(), target.rows(), target.cols()));
            lines.add(trs("gui.loomstudio.assist_line_position",
                target.index(), target.row(), target.col()));
            lines.add("");
            lines.add(trs("gui.loomstudio.assist_section_held"));
            ItemStack held = mc.player.getMainHandItem();
            BannerDesign heldDesign = stackToDesign(held);
            String targetSpot = findInventorySpot(mc, target.design());
            if (heldDesign == null) {
                lines.add(trs("gui.loomstudio.assist_warn_not_banner"));
                lines.add(targetSpot != null
                    ? trs("gui.loomstudio.assist_warn_target_at", targetSpot)
                    : trs("gui.loomstudio.assist_warn_target_missing"));
            } else {
                List<Target> matches = findDesignTargets(heldDesign);
                if (matches.isEmpty()) {
                    lines.add(trs("gui.loomstudio.assist_warn_not_project"));
                    lines.add(targetSpot != null
                        ? trs("gui.loomstudio.assist_warn_target_at", targetSpot)
                        : trs("gui.loomstudio.assist_warn_target_missing"));
                } else {
                    Target first = matches.get(0);
                    String line = trs("gui.loomstudio.assist_line_position",
                        first.index(), first.row(), first.col());
                    if (matches.size() > 1) {
                        line = line + trs("gui.loomstudio.assist_held_more", matches.size() - 1);
                    }
                    lines.add(line);
                    if (!heldDesign.equals(target.design())) {
                        lines.add(targetSpot != null
                            ? trs("gui.loomstudio.assist_warn_target_at", targetSpot)
                            : trs("gui.loomstudio.assist_warn_target_missing"));
                    } else {
                        lines.add(trs("gui.loomstudio.assist_match"));
                    }
                }
            }
        }
        int panelW = 128;
        for (String line : lines) {
            panelW = Math.max(panelW, mc.font.width(line) + 12);
        }
        panelW = Math.min(210, panelW);
        int lineH = 10;
        int panelH = 18 + lines.size() * lineH + 4;
        int x = 4;
        int y = 4;
        graphics.fill(x, y, x + panelW, y + panelH, 0xCC202020);
        graphics.fill(x, y, x + panelW, y + 1, 0xFFBFBFBF);
        graphics.fill(x, y + panelH - 1, x + panelW, y + panelH, 0xFF555555);
        graphics.fill(x, y, x + 1, y + panelH, 0xFFBFBFBF);
        graphics.fill(x + panelW - 1, y, x + panelW, y + panelH, 0xFF555555);
        String title = mc.font.plainSubstrByWidth(
            trs("gui.loomstudio.assist_title", projectName), panelW - 10);
        graphics.text(mc.font, Component.literal(title), x + 5, y + 4, 0xFFFFFFFF, false);
        int lineY = y + 17;
        for (String line : lines) {
            if (line.isEmpty()) {
                lineY += 4;
                continue;
            }
            int color = line.startsWith("【") ? 0xFFFFD479
                : line.startsWith("⚠") ? 0xFFFF8080
                : line.startsWith("✓") ? 0xFF9BE89B : 0xFFE0E0E0;
            String shown = mc.font.plainSubstrByWidth(line, panelW - 10);
            graphics.text(mc.font, Component.literal(shown), x + 5, lineY, color, false);
            lineY += lineH;
        }
        drawHotbarSlotNumbers(graphics, mc);
    }

    /** 当前目标旗帜在背包里的位置；找不到返回 null。 */
    private static String findInventorySpot(Minecraft mc, BannerDesign design) {
        if (mc.player == null) {
            return null;
        }
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            BannerDesign held = stackToDesign(mc.player.getInventory().getItem(i));
            if (design.equals(held)) {
                if (i < 9) {
                    return trs("gui.loomstudio.assist_slot_hotbar", i + 1);
                }
                int row = (i - 9) / 9 + 1;
                int col = (i - 9) % 9 + 1;
                return trs("gui.loomstudio.assist_slot_main", row, col);
            }
        }
        return null;
    }
    private static List<Target> findDesignTargets(BannerDesign design) {
        List<Target> matches = new ArrayList<>();
        for (Target target : targets) {
            if (target.design().equals(design)) {
                matches.add(target);
            }
        }
        return matches;
    }

    private static int countDesign(Minecraft mc, BannerDesign design) {
        if (mc.player == null) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            BannerDesign held = stackToDesign(mc.player.getInventory().getItem(i));
            if (design.equals(held)) {
                count += mc.player.getInventory().getItem(i).getCount();
            }
        }
        return count;
    }

    private static BannerDesign stackToDesign(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BannerItem bannerItem)) {
            return null;
        }
        BannerColor base = BannerColor.fromId(bannerItem.getColor().getId());
        List<PatternLayer> layers = new ArrayList<>();
        BannerPatternLayers bpl = stack.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY);
        for (BannerPatternLayers.Layer layer : bpl.layers()) {
            String modernId = layer.pattern().unwrapKey().map(k -> k.identifier().getPath()).orElse(null);
            if (modernId == null) {
                continue;
            }
            Integer pid = MappingTable.patternIdFromModernId(modernId);
            if (pid != null) {
                layers.add(new PatternLayer(pid, BannerColor.fromId(layer.color().getId())));
            }
        }
        return new BannerDesign(base, layers);
    }

    private static String trs(String key, Object... args) {
        String text = LoomStudioScreen.trs(key, args);
        if (!text.equals(key)) {
            return text;
        }
        // HUD 可能在语言资源尚未就绪时绘制；保底用内置中文，避免显示 GUI.loomstudio.* 键名
        String fallback = switch (key) {
            case "gui.loomstudio.assist_title" -> "摆放辅助：%s";
            case "gui.loomstudio.assist_section_target" -> "【当前目标】";
            case "gui.loomstudio.assist_section_held" -> "【手持旗帜】";
            case "gui.loomstudio.assist_section_done" -> "【完成】";
            case "gui.loomstudio.assist_line_order_total" -> "顺序：%s 共 %s 面 · %s 行 · %s 列";
            case "gui.loomstudio.assist_line_position" -> "第 %s 面 · 第 %s 行 · 第 %s 列";
            case "gui.loomstudio.assist_order" -> "顺序：%s";
            case "gui.loomstudio.assist_line_row" -> "第 %s 行 / 共 %s 行";
            case "gui.loomstudio.assist_line_col" -> "第 %s 列 / 共 %s 列";
            case "gui.loomstudio.assist_line_next_slot" -> "下一面在：%s";
            case "gui.loomstudio.assist_slot_hotbar" -> "快捷栏 #%s";
            case "gui.loomstudio.assist_slot_main" -> "背包第 %s 行第 %s 列";
            case "gui.loomstudio.assist_slot_none" -> "背包中未找到";
            case "gui.loomstudio.assist_held_at" -> "第 %s 面 · 第 %s 行 · 第 %s 列";
            case "gui.loomstudio.assist_held_more" -> "，另有 %s 处";
            case "gui.loomstudio.assist_warn_not_banner" -> "⚠ 手持的不是旗帜";
            case "gui.loomstudio.assist_warn_not_project" -> "⚠ 这张旗帜不属于本工程";
            case "gui.loomstudio.assist_warn_mismatch" -> "⚠ 手持的不是当前目标";
            case "gui.loomstudio.assist_warn_target_at" -> "⚠ 目标在：%s";
            case "gui.loomstudio.assist_warn_target_missing" -> "⚠ 目标不在背包里";
            case "gui.loomstudio.assist_finished" -> "✓ 工程摆放完成";
            case "gui.loomstudio.assist_match" -> "✓ 与当前目标一致";
            default -> null;
        };
        if (fallback == null) {
            return text;
        }
        try {
            return String.format(fallback, args);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    /** 在快捷栏槽位左上角画槽位编号。 */
    private static void drawHotbarSlotNumbers(GuiGraphicsExtractor graphics, Minecraft mc) {
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();
        int hotbarW = 182;
        int hotbarX = (screenW - hotbarW) / 2;
        int hotbarY = screenH - 22;
        for (int i = 0; i < 9; i++) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(hotbarX + 3 + i * 20, hotbarY + 2);
            graphics.pose().scale(0.62F, 0.62F);
            graphics.text(mc.font, Component.literal(String.valueOf(i + 1)), 0, 0, 0xCCFFFFFF, true);
            graphics.pose().popMatrix();
        }
    }
}
