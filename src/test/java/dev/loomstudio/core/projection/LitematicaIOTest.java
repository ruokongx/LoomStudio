package dev.loomstudio.core.projection;

import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.PatternLayer;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LitematicaIOTest {

    private static BannerDesign design(int base, int pattern, int color) {
        return new BannerDesign(BannerColor.fromId(base),
            List.of(new PatternLayer(pattern, BannerColor.fromId(color))));
    }

    @Test
    void exportsProjectWithNormalAndOverlapRowSpacing() {
        BannerDesign bottom = design(15, 27, 5);
        BannerDesign top = design(0, 30, 15);
        java.util.Map<dev.loomstudio.core.BannerProject.Cell, BannerDesign> cells =
            new java.util.LinkedHashMap<>();
        cells.put(new dev.loomstudio.core.BannerProject.Cell(0, 0), bottom);
        cells.put(new dev.loomstudio.core.BannerProject.Cell(1, 0), top);
        dev.loomstudio.core.BannerProject project = new dev.loomstudio.core.BannerProject(
            "spacing", 2, 1, cells);

        var normal = ProjectionData.fromProject(project, ProjectionOverlayMode.NORMAL);
        assertEquals(0, normal.banners().get(0).y());
        assertEquals(2, normal.banners().get(1).y());

        var overlap = ProjectionData.fromProject(project, ProjectionOverlayMode.OVERLAP);
        assertEquals(0, overlap.banners().get(0).y());
        assertEquals(1, overlap.banners().get(1).y());

        var converted = normal.toProject("back");
        assertEquals(2, converted.project().rows());
        assertEquals(15, converted.project().designAt(0, 0).baseColor().getId());
        assertEquals(0, converted.project().designAt(1, 0).baseColor().getId());
    }

    @Test
    void roundTripsBannerDesigns() throws Exception {
        ProjectionData data = new ProjectionData("roundtrip", List.of(
            new ProjectionBanner(0, 0, 0, design(15, 27, 5), "south"),
            new ProjectionBanner(1, 0, 0, design(0, 30, 15), "south")
        ), List.of());

        Path file = Files.createTempFile("loomstudio-", ".litematic");
        try {
            LitematicaIO.write(file, data, ProjectionBackground.LIGHT_GRAY_CONCRETE);
            ProjectionData loaded = LitematicaIO.read(file, "roundtrip");
            assertEquals(2, loaded.banners().size());
            assertEquals(15, loaded.banners().get(0).design().baseColor().getId());
            assertEquals(27, loaded.banners().get(0).design().layers().get(0).patternId());
            assertEquals(5, loaded.banners().get(0).design().layers().get(0).colorId());
            assertEquals(0, loaded.banners().get(1).design().baseColor().getId());
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void convertsBannersToProjectGrid() {
        ProjectionData data = new ProjectionData("grid", List.of(
            new ProjectionBanner(10, 20, 0, design(15, 27, 5), "south"),
            new ProjectionBanner(11, 20, 0, design(0, 30, 15), "south")
        ), List.of());
        var conversion = data.toProject("grid");
        assertEquals(1, conversion.project().rows());
        assertEquals(2, conversion.project().cols());
        assertEquals(2, conversion.project().cellCount());
        assertTrue(conversion.warnings().isEmpty());
    }

    @Test
    void mapsBottomRowToProjectRowZero() {
        ProjectionData data = new ProjectionData("vertical", List.of(
            new ProjectionBanner(0, 0, 0, design(15, 27, 5), "south"),
            new ProjectionBanner(0, 2, 0, design(0, 30, 15), "south")
        ), List.of());
        var conversion = data.toProject("vertical");
        assertEquals(2, conversion.project().rows());
        assertEquals(1, conversion.project().cols());
        assertEquals(15, conversion.project().designAt(0, 0).baseColor().getId());
        assertEquals(0, conversion.project().designAt(1, 0).baseColor().getId());
    }

    @Test
    void retainsOverlayLayers() {
        ProjectionData data = new ProjectionData("overlay", List.of(
            new ProjectionBanner(0, 0, 0, design(15, 27, 5), "south"),
            new ProjectionBanner(0, 0, 0, design(15, 30, 5), "south"),
            new ProjectionBanner(1, 0, 0, design(0, 7, 15), "south")
        ), List.of());
        var layers = data.overlayLayers();
        assertEquals(2, layers.size());
        assertEquals(2, layers.get(0).banners().size());
        assertEquals(2, layers.get(1).banners().size());
    }

    @Test
    void writesMultiRegionOverlayFile() throws Exception {
        ProjectionData first = new ProjectionData("layer1", List.of(
            new ProjectionBanner(0, 0, 0, design(15, 27, 5), "south")
        ), List.of());
        ProjectionData second = new ProjectionData("layer2", List.of(
            new ProjectionBanner(0, 0, 0, design(15, 30, 5), "south")
        ), List.of());
        Path file = Files.createTempFile("loomstudio-overlay-", ".litematic");
        try {
            LitematicaIO.writeMany(file, List.of(first, second), ProjectionBackground.WHITE_CONCRETE);
            ProjectionData loaded = LitematicaIO.read(file, "overlay");
            assertEquals(2, loaded.banners().size());
            assertEquals(2, loaded.overlayLayers().size());
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
