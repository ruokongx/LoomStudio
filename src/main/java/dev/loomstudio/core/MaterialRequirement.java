package dev.loomstudio.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 一面旗帜设计所需的材料清单（纯逻辑，可单测）。
 *
 * <p>织布机规则：每层消耗 1 个对应颜色的染料；旗帜图案物品不消耗（只需至少 1 个对应类型）；
 * 需要 1 面底色的旗帜。
 */
public record MaterialRequirement(
    BannerColor baseColor,
    Map<BannerColor, Integer> dyeCounts,
    Set<Integer> requiredPatternItems
) {

    public static MaterialRequirement of(BannerDesign design) {
        Map<BannerColor, Integer> dyes = new HashMap<>();
        Set<Integer> items = new HashSet<>();
        for (PatternLayer layer : design.layers()) {
            dyes.merge(layer.color(), 1, Integer::sum);
            if (layer.needsItem()) {
                items.add(layer.patternId());
            }
        }
        return new MaterialRequirement(
            design.baseColor(),
            Collections.unmodifiableMap(dyes),
            Collections.unmodifiableSet(items));
    }

    /** 需要的染料总个数。 */
    public int totalDyeCount() {
        int sum = 0;
        for (int c : dyeCounts.values()) {
            sum += c;
        }
        return sum;
    }

    /** 需要的图案物品种类数。 */
    public int patternItemKindCount() {
        return requiredPatternItems.size();
    }
}
