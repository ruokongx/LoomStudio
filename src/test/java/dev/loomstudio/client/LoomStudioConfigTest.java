package dev.loomstudio.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LoomStudioConfigTest {

    @TempDir
    Path tempDir;

    @Test
    void defaultsAndRemovedSkipOption() throws Exception {
        Path file = this.tempDir.resolve("config.json");
        Files.writeString(file, """
            {
              "clickIntervalMs": 180,
              "keyboardMode": false,
              "defaultCompactRows": true,
              "skipBlankBanners": true
            }
            """, StandardCharsets.UTF_8);

        LoomStudioConfig config = new LoomStudioConfig(file);
        config.load();

        assertEquals(180, config.clickIntervalMs);
        assertFalse(config.keyboardMode);
        assertTrue(config.defaultCompactRows);
        assertEquals(LoomStudioConfig.ReturnMode.STACK, config.returnMode);
        assertEquals(LoomStudioConfig.CraftOrder.ROW, config.craftOrder);
    }

    @Test
    void roundTripsReturnModeAndCraftOrder() throws Exception {
        Path file = this.tempDir.resolve("config.json");
        LoomStudioConfig config = new LoomStudioConfig(file);
        config.returnMode = LoomStudioConfig.ReturnMode.FORCED_ORDER;
        config.craftOrder = LoomStudioConfig.CraftOrder.COLUMN;
        config.projectionBackground = dev.loomstudio.core.projection.ProjectionBackground.WHITE_CONCRETE;
        config.projectionOverlayMode = dev.loomstudio.core.projection.ProjectionOverlayMode.OVERLAP;
        config.save();

        LoomStudioConfig loaded = new LoomStudioConfig(file);
        loaded.load();
        assertEquals(LoomStudioConfig.ReturnMode.FORCED_ORDER, loaded.returnMode);
        assertEquals(LoomStudioConfig.CraftOrder.COLUMN, loaded.craftOrder);
        assertEquals(dev.loomstudio.core.projection.ProjectionBackground.WHITE_CONCRETE,
            loaded.projectionBackground);
        assertEquals(dev.loomstudio.core.projection.ProjectionOverlayMode.OVERLAP,
            loaded.projectionOverlayMode);
    }

    @Test
    void roundTripsCompletedProjectCells() throws Exception {
        Path file = this.tempDir.resolve("config.json");
        LoomStudioConfig config = new LoomStudioConfig(file);
        config.setProjectProgress("hash", "project", -1, 4,
            java.util.List.of(new int[] {1, 1}),
            java.util.List.of(new int[] {2, 0}, new int[] {2, 1}),
            java.util.List.of(9));
        config.save();

        LoomStudioConfig loaded = new LoomStudioConfig(file);
        loaded.load();
        assertTrue(loaded.hasProjectProgress("hash", "project"));
        assertEquals(1, loaded.projectProgress.remaining.size());
        assertEquals(2, loaded.projectProgress.completed.size());
        assertEquals(2, loaded.projectProgress.completed.get(0)[0]);
        assertEquals(0, loaded.projectProgress.completed.get(0)[1]);
    }
}
