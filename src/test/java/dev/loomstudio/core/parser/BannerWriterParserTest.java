package dev.loomstudio.core.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.PatternLayer;
import java.util.List;
import org.junit.jupiter.api.Test;

class BannerWriterParserTest {

    private final BannerWriterParser parser = new BannerWriterParser();

    @Test
    void baseColorOnly() {
        assertEquals(new BannerDesign(BannerColor.RED, List.of()), parser.parse("b14"));
        assertEquals(new BannerDesign(BannerColor.LIME, List.of()), parser.parse("b5"));
    }

    @Test
    void documentedExample() {
        // b0bt14tt11 = 白底 + 红色下三角 + 蓝色上三角
        BannerDesign d = parser.parse("b0bt14tt11");
        assertEquals(BannerColor.WHITE, d.baseColor());
        assertEquals(2, d.layerCount());
        assertEquals(16, d.layers().get(0).patternId()); // triangle_bottom
        assertEquals(BannerColor.RED, d.layers().get(0).color());
        assertEquals(17, d.layers().get(1).patternId()); // triangle_top
        assertEquals(BannerColor.BLUE, d.layers().get(1).color());
    }

    @Test
    void flowAndGusterAliases() {
        assertEquals(42, parser.parse("b0flw14").layers().get(0).patternId());
        assertEquals(42, parser.parse("b0fow14").layers().get(0).patternId());
        assertEquals(41, parser.parse("b0gus14").layers().get(0).patternId());
        assertEquals(41, parser.parse("b0gst14").layers().get(0).patternId());
    }

    @Test
    void roundTripViaToBannerCode() {
        BannerDesign d = new BannerDesign(BannerColor.WHITE, List.of(
            new PatternLayer(16, BannerColor.RED),
            new PatternLayer(17, BannerColor.BLUE),
            new PatternLayer(42, BannerColor.LIME)));
        assertEquals(d, parser.parse(d.toBannerCode()));
    }

    @Test
    void malformedThrows() {
        assertThrows(ParseException.class, () -> parser.parse(""));
        assertThrows(ParseException.class, () -> parser.parse("b"));
        assertThrows(ParseException.class, () -> parser.parse("x0")); // 非 b 开头
        assertThrows(ParseException.class, () -> parser.parse("b0xx1")); // 未知短码
        assertThrows(ParseException.class, () -> parser.parse("b16")); // 颜色越界
    }
}
