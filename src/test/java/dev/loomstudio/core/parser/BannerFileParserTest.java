package dev.loomstudio.core.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.BannerProject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class BannerFileParserTest {

    private final BannerFileParser parser = new BannerFileParser();

    @Test
    void parsesUniversitySample() throws IOException {
        String text = readSample("/samples/university.banner");
        List<BannerProject> projects = parser.parse(text);

        assertEquals(321, projects.size());

        BannerProject first = projects.get(0);
        assertEquals("北京大学", first.name());
        assertEquals(6, first.rows());
        assertEquals(5, first.cols());
        assertEquals(11, first.cellCount());
        assertTrue(first.isEmpty(0, 0));

        // 5:2:14:7:0:8:0:27:14 → 底色红 + 3 层
        BannerDesign d = first.designAt(5, 2);
        assertEquals(BannerColor.RED, d.baseColor());
        assertEquals(3, d.layerCount());
        assertEquals(7, d.layers().get(0).patternId());
        assertEquals(BannerColor.WHITE, d.layers().get(0).color());
        assertEquals(27, d.layers().get(2).patternId());
        assertEquals(BannerColor.RED, d.layers().get(2).color());
    }

    @Test
    void plainColoredBannerWithoutLayers() {
        // 3:2:11 → 纯蓝旗，无图案
        List<BannerProject> projects = parser.parse("测试,4,3,3:2:11");
        BannerDesign d = projects.get(0).designAt(3, 2);
        assertEquals(BannerColor.BLUE, d.baseColor());
        assertEquals(0, d.layerCount());
    }

    @Test
    void overSixLayersIsFlaggedNotCraftable() {
        // 7 层：图案 1..7
        String line = "测试,1,1,0:0:0:1:0:2:0:3:0:4:0:5:0:6:0:7:0";
        List<BannerProject> projects = parser.parse(line);
        BannerDesign d = projects.get(0).designAt(0, 0);
        assertEquals(7, d.layerCount());
        assertFalse(d.isSurvivalCraftable());
        assertEquals(1, projects.get(0).survivalWarnings().size());
    }

    @Test
    void malformedLinesThrow() {
        assertThrows(ParseException.class, () -> parser.parse("只有名称,1"));
        assertThrows(ParseException.class, () -> parser.parse("测试,a,b"));
        assertThrows(ParseException.class, () -> parser.parse("测试,1,1,0:0:0:1")); // 奇数段
        assertThrows(ParseException.class, () -> parser.parse("测试,1,1,5:5:0")); // 越界
        assertThrows(ParseException.class, () -> parser.parse("测试,1,1,0:0:16")); // 底色越界
        assertThrows(ParseException.class, () -> parser.parse("测试,1,1,0:0:0:99:0")); // 图案越界
    }

    @Test
    void duplicateCellThrows() {
        assertThrows(ParseException.class, () -> parser.parse("测试,2,2,0:0:0,0:0:0"));
    }

    private static String readSample(String path) throws IOException {
        try (InputStream in = BannerFileParserTest.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("test resource not found: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
