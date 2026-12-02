package dev.loomstudio.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class MaterialRequirementTest {

    @Test
    void countsDyesPerColor() {
        BannerDesign d = new BannerDesign(BannerColor.WHITE, List.of(
            new PatternLayer(16, BannerColor.RED),
            new PatternLayer(17, BannerColor.RED),
            new PatternLayer(24, BannerColor.LIME)));
        MaterialRequirement req = MaterialRequirement.of(d);

        assertEquals(BannerColor.WHITE, req.baseColor());
        assertEquals(3, req.totalDyeCount());
        assertEquals(2, req.dyeCounts().get(BannerColor.RED));
        assertEquals(1, req.dyeCounts().get(BannerColor.LIME));
    }

    @Test
    void collectsRequiredPatternItems() {
        // curly_border(31) 与 creeper(36) 需要图案物品
        BannerDesign d = new BannerDesign(BannerColor.BLACK, List.of(
            new PatternLayer(31, BannerColor.WHITE),
            new PatternLayer(36, BannerColor.BLACK),
            new PatternLayer(24, BannerColor.RED)));
        MaterialRequirement req = MaterialRequirement.of(d);

        assertEquals(2, req.patternItemKindCount());
        assertTrue(req.requiredPatternItems().contains(31));
        assertTrue(req.requiredPatternItems().contains(36));
    }

    @Test
    void plainBannerNeedsOnlyBase() {
        BannerDesign d = new BannerDesign(BannerColor.RED, List.of());
        MaterialRequirement req = MaterialRequirement.of(d);
        assertEquals(0, req.totalDyeCount());
        assertEquals(0, req.patternItemKindCount());
    }
}
