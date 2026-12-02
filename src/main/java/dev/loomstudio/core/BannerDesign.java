package dev.loomstudio.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 一面旗帜的设计：底色 + 有序图案层序列。
 *
 * <p>生存模式下织布机最多 6 层（{@link MappingTable#SURVIVAL_MAX_LAYERS}），
 * 超过 6 层仅作警示，不尝试绕过服务器校验。
 */
public final class BannerDesign {

    private final BannerColor baseColor;
    private final List<PatternLayer> layers;

    public BannerDesign(BannerColor baseColor, List<PatternLayer> layers) {
        if (baseColor == null) {
            throw new IllegalArgumentException("baseColor must not be null");
        }
        this.baseColor = baseColor;
        this.layers = Collections.unmodifiableList(new ArrayList<>(layers == null ? List.of() : layers));
    }

    public BannerColor baseColor() {
        return baseColor;
    }

    /** 不可变、有序的图案层列表。 */
    public List<PatternLayer> layers() {
        return layers;
    }

    public int layerCount() {
        return layers.size();
    }

    /** 是否需要任意一种「旗帜图案物品」。 */
    public boolean needsPatternItem() {
        for (PatternLayer layer : layers) {
            if (layer.needsItem()) {
                return true;
            }
        }
        return false;
    }

    /** 层数是否在生存织布机的 6 层上限内。 */
    public boolean isSurvivalCraftable() {
        return layers.size() <= MappingTable.SURVIVAL_MAX_LAYERS;
    }

    /** 导出为 banner code（形如 {@code b0bt14tt11}）。 */
    public String toBannerCode() {
        StringBuilder sb = new StringBuilder("b").append(baseColor.getId());
        for (PatternLayer layer : layers) {
            sb.append(layer.shortCode()).append(layer.colorId());
        }
        return sb.toString();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof BannerDesign that)) {
            return false;
        }
        return baseColor == that.baseColor && layers.equals(that.layers);
    }

    @Override
    public int hashCode() {
        return Objects.hash(baseColor, layers);
    }

    @Override
    public String toString() {
        return "BannerDesign{" + toBannerCode() + "}";
    }
}
