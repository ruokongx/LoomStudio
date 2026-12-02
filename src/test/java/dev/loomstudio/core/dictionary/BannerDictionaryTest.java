package dev.loomstudio.core.dictionary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BannerDictionaryTest {

    @TempDir
    Path tempDir;

    @Test
    void parsesOverlappingRowsAndSearches() throws Exception {
        Path file = tempDir.resolve("dictionary.txt");
        Files.writeString(file, String.join("\n",
            "一,3,3,1:0:0:0:0:27:5:10:15:7:15:6:15:0:0,1:1:0:0:0:0:0:0:0:0:0:0:0:0:0,1:2:0:0:0:0:0:0:0:0:0:0:0:0:0,2:0:1:0:0:0:0:0:0:0:0:0:0:0:0,2:1:1:0:0:0:0:0:0:0:0:0:0:0:0,2:2:1:0:0:0:0:0:0:0:0:0:0:0:0",
            "丁,3,3,1:0:15:0:0:0:0:0:0:0:0:0:0:0:0,2:1:15:6:5:0:0:0:0:0:0:0:0:0:0"
        ));
        BannerDictionary dict = BannerDictionary.load(file);

        assertEquals(2, dict.size());
        BannerDictionary.Entry entry = dict.entries().get(0);
        assertEquals("一", entry.key());
        // 字典里的行起点是半格行（1、2），映射为两面重叠排列的旗帜
        assertEquals(2, entry.project().rows());
        assertEquals(3, entry.project().cols());
        assertEquals(6, entry.project().cellCount());
        // 行起点 1 是最下面那排 → row0；行起点 2 → row1（预览不会上下颠倒）
        assertEquals(0, entry.project().designAt(0, 0).baseColor().getId());
        assertEquals(1, entry.project().designAt(1, 0).baseColor().getId());
        assertTrue(entry.project().designs().keySet().stream().anyMatch(c -> c.row() == 1));
        assertTrue(entry.project().designs().keySet().stream().anyMatch(c -> c.row() == 0));

        assertEquals(1, dict.search("丁").size());
        assertEquals(0, dict.search("未").size());
    }

    @Test
    void defaultDictionaryIsExtractedWhenMissing() throws Exception {
        Path file = tempDir.resolve("dictionary.txt");
        BannerDictionary dict = BannerDictionary.load(file);

        assertTrue(Files.exists(file));
        assertTrue(dict.size() > 1000, "内置字典应包含大量字符，实际：" + dict.size());
    }
}
