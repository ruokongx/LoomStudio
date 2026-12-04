package dev.loomstudio.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * 轻量材料 HUD：从材料详情里开启后，关闭界面时在游戏 HUD 上显示材料清单。
 *
 * <p>显式关闭条件：切换工程、工程制作完成、打开导入/导出流程、再次点「隐藏 HUD」、
 * 切换世界/维度或退出世界。打开任意界面时只临时隐藏，关闭界面后若仍开启会重新显示。
 */
public final class MaterialHud {

    private static final int MAX_LINES = 12;

    private static String title = "";
    private static List<String> lines = List.of();
    private static boolean active;
    private static Object level;

    private MaterialHud() {
    }

    public static void show(Minecraft mc, String title, List<String> lines) {
        if (mc == null || mc.level == null || mc.player == null || lines.isEmpty()) {
            return;
        }
        MaterialHud.title = title == null ? "" : title;
        MaterialHud.lines = List.copyOf(lines.subList(0, Math.min(MAX_LINES, lines.size())));
        MaterialHud.active = true;
        MaterialHud.level = mc.level;
    }

    public static void hide() {
        title = "";
        lines = List.of();
        active = false;
        level = null;
    }

    public static boolean isShowing() {
        return active && !lines.isEmpty();
    }

    public static boolean isVisible(Minecraft mc) {
        return isShowing()
            && mc != null
            && mc.player != null
            && mc.level != null
            && mc.level == level
            && LoomStudioScreen.currentScreenCompat(mc) == null;
    }

    /** 每 tick 做一次硬性清理：离开世界或切换维度后不保留旧 HUD。 */
    public static void tick(Minecraft mc) {
        if (active && (mc == null || mc.player == null || mc.level == null || mc.level != level)) {
            hide();
        }
    }

    public static void render(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (!isVisible(mc)) {
            return;
        }
        int screenW = mc.getWindow().getGuiScaledWidth();
        int panelW = Math.min(180, Math.max(96, mc.font.width(title) + 12));
        for (String line : lines) {
            panelW = Math.min(180, Math.max(panelW, mc.font.width(line) + 12));
        }
        int lineH = 10;
        int panelH = 16 + lines.size() * lineH + 8;
        int x = screenW - panelW - 4;
        int y = 4;
        graphics.fill(x, y, x + panelW, y + panelH, 0xCC202020);
        graphics.fill(x, y, x + panelW, y + 1, 0xFFBFBFBF);
        graphics.fill(x, y + panelH - 1, x + panelW, y + panelH, 0xFF555555);
        graphics.fill(x, y, x + 1, y + panelH, 0xFFBFBFBF);
        graphics.fill(x + panelW - 1, y, x + panelW, y + panelH, 0xFF555555);
        graphics.text(mc.font, Component.literal(title), x + 5, y + 4, 0xFFFFFFFF, false);
        int lineY = y + 16;
        for (String line : lines) {
            graphics.text(mc.font, Component.literal(line), x + 5, lineY, 0xFFE0E0E0, false);
            lineY += lineH;
        }
    }

    /** 按 HUD 宽度换行；由界面线程构造，避免 HUD 渲染时再计算。 */
    public static List<String> wrap(Minecraft mc, List<String> source, int maxWidth) {
        List<String> out = new ArrayList<>();
        for (String src : source) {
            String rest = src == null ? "" : src;
            while (!rest.isEmpty() && out.size() < MAX_LINES) {
                String piece = mc.font.plainSubstrByWidth(rest, maxWidth);
                if (piece.isEmpty()) {
                    break;
                }
                out.add(piece.trim());
                rest = rest.substring(piece.length());
            }
        }
        return out;
    }
}
