package dev.loomstudio.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GiveCommandExportTest {

    @TempDir
    Path temp;

    @Test
    void generatesChestContainerCommandsWithPositions() throws Exception {
        BannerDesign design = new BannerDesign(BannerColor.WHITE,
            List.of(new PatternLayer(1, BannerColor.RED)));
        Map<BannerProject.Cell, BannerDesign> cells = new LinkedHashMap<>();
        cells.put(new BannerProject.Cell(0, 1), design);
        cells.put(new BannerProject.Cell(1, 2), design);
        BannerProject project = new BannerProject("工程", 2, 3, cells);

        BannerLibrary library = new BannerLibrary(temp.resolve("library.json"));
        library.addProject("工程", project);
        library.add("单旗", design);

        GiveCommandExport.Result result = GiveCommandExport.generate(library.entries());
        assertEquals(2, result.commands());
        assertEquals(2, result.chests());
        assertEquals(3, result.banners());
        assertTrue(result.text().contains("chest[custom_name='"));
        assertTrue(result.text().contains("container=["));
        assertTrue(result.text().contains("custom_name:\"0_1\""));
        assertTrue(result.text().contains("custom_name:\"1_2\""));
        assertTrue(result.text().contains("pattern:'square_bottom_left'"));
        assertFalse(result.text().contains("/give @p minecraft:white_banner"));
    }

    @Test
    void singleBannerUsesDirectGive() throws Exception {
        BannerDesign design = new BannerDesign(BannerColor.WHITE,
            List.of(new PatternLayer(1, BannerColor.RED)));
        BannerLibrary library = new BannerLibrary(temp.resolve("library.json"));
        library.add("单旗", design);

        GiveCommandExport.Result result = GiveCommandExport.generate(library.entries());
        assertEquals(1, result.commands());
        assertEquals(0, result.chests());
        assertEquals(1, result.banners());
        assertTrue(result.text().startsWith("/give @p white_banner"));
        assertTrue(result.text().contains("[banner_patterns=["));
        assertFalse(result.text().contains("chest["));
    }

    @Test
    void splitsInto27SlotChests() throws Exception {
        BannerDesign design = new BannerDesign(BannerColor.WHITE, List.of());
        Map<BannerProject.Cell, BannerDesign> cells = new LinkedHashMap<>();
        for (int row = 0; row < 28; row++) {
            cells.put(new BannerProject.Cell(row, 0), design);
        }
        BannerProject project = new BannerProject("大工程", 28, 1, cells);
        BannerLibrary library = new BannerLibrary(temp.resolve("library.json"));
        library.addProject("大工程", project);

        GiveCommandExport.Result result = GiveCommandExport.generate(library.entries());
        assertEquals(2, result.commands());
        assertEquals(2, result.chests());
        assertEquals(28, result.banners());
        assertTrue(result.text().contains("slot:26"));
        assertEquals(2, result.text().split("___________________________", -1).length);
    }
}
