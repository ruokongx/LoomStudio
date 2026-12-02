package dev.loomstudio.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BannerLibraryTest {

    @TempDir
    Path tempDir;

    @Test
    void roundTripPersistsDesigns() throws Exception {
        Path file = tempDir.resolve("library.json");
        BannerLibrary lib = new BannerLibrary(file);

        BannerDesign d = new BannerDesign(BannerColor.WHITE, List.of(
            new PatternLayer(16, BannerColor.RED),
            new PatternLayer(17, BannerColor.BLUE)));
        BannerLibrary.Entry entry = lib.add("测试旗", d);
        lib.save();

        BannerLibrary loaded = new BannerLibrary(file);
        loaded.load();
        assertEquals(1, loaded.entries().size());
        BannerLibrary.Entry e = loaded.entries().get(0);
        assertEquals("测试旗", e.name());
        assertEquals(d, e.design());
        assertNotNull(e.id());
    }

    @Test
    void renameAndRemove() throws Exception {
        Path file = tempDir.resolve("library.json");
        BannerLibrary lib = new BannerLibrary(file);
        BannerLibrary.Entry entry = lib.add("a", new BannerDesign(BannerColor.RED, List.of()));

        assertTrue(lib.rename(entry.id(), "b"));
        assertEquals("b", lib.find(entry.id()).name());

        assertTrue(lib.remove(entry.id()));
        assertNull(lib.find(entry.id()));
        assertEquals(0, lib.entries().size());
    }

    @Test
    void missingFileLoadsEmpty() throws Exception {
        BannerLibrary lib = new BannerLibrary(tempDir.resolve("nope.json"));
        lib.load();
        assertEquals(0, lib.entries().size());
    }
}
