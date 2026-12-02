package dev.loomstudio.core.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import org.junit.jupiter.api.Test;

class GiveCommandParserTest {

    private final GiveCommandParser parser = new GiveCommandParser();

    @Test
    void documentedExample() {
        String cmd = "/give @p minecraft:white_banner[banner_patterns=["
            + "{\"pattern\":\"small_stripes\",\"color\":\"lime\"}]] 1";
        BannerDesign d = parser.parse(cmd);
        assertEquals(BannerColor.WHITE, d.baseColor());
        assertEquals(1, d.layerCount());
        assertEquals(13, d.layers().get(0).patternId());
        assertEquals(BannerColor.LIME, d.layers().get(0).color());
    }

    @Test
    void baseOnly() {
        BannerDesign d = parser.parse("/give @p minecraft:red_banner 1");
        assertEquals(BannerColor.RED, d.baseColor());
        assertEquals(0, d.layerCount());
    }

    @Test
    void malformedThrows() {
        assertThrows(ParseException.class, () -> parser.parse(""));
        assertThrows(ParseException.class, () -> parser.parse("/give @p minecraft:stone 1"));
    }
}
