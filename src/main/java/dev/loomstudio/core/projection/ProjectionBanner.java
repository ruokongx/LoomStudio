package dev.loomstudio.core.projection;

import dev.loomstudio.core.BannerDesign;

/**
 * 投影中的一个旗帜实例。坐标使用投影局部坐标；{@code facing} 为 wall banner 的朝向：
 * north / south / east / west。
 */
public record ProjectionBanner(int x, int y, int z, BannerDesign design, String facing) {

    public ProjectionBanner {
        if (design == null) {
            throw new IllegalArgumentException("design must not be null");
        }
        if (facing == null || !(facing.equals("north") || facing.equals("south")
            || facing.equals("west") || facing.equals("east"))) {
            facing = "south";
        }
    }

    public int cellX() {
        return x;
    }

    public int cellY() {
        return y;
    }
}
