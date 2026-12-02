package dev.loomstudio.core.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import java.util.List;
import org.junit.jupiter.api.Test;

class LoombookJsonParserTest {

    private final LoombookJsonParser parser = new LoombookJsonParser();

    @Test
    void singleBannerWithNamespacedPattern() {
        String json = "{\"id\":\"1\",\"name\":\"a\",\"baseColor\":\"white\","
            + "\"layers\":[{\"patternId\":\"minecraft:small_stripes\",\"dyeColor\":\"lime\"}]}";
        List<BannerDesign> designs = parser.parse(json);
        assertEquals(1, designs.size());
        BannerDesign d = designs.get(0);
        assertEquals(BannerColor.WHITE, d.baseColor());
        assertEquals(1, d.layerCount());
        assertEquals(13, d.layers().get(0).patternId()); // small_stripes
        assertEquals(BannerColor.LIME, d.layers().get(0).color());
    }

    @Test
    void arrayOfBanners() {
        String json = "[{\"baseColor\":\"red\",\"layers\":[]},{\"baseColor\":\"blue\",\"layers\":[]}]";
        List<BannerDesign> designs = parser.parse(json);
        assertEquals(2, designs.size());
        assertEquals(BannerColor.RED, designs.get(0).baseColor());
        assertEquals(BannerColor.BLUE, designs.get(1).baseColor());
    }

    @Test
    void numericAndNumericStringColors() {
        assertEquals(BannerColor.RED, parser.parse("{\"baseColor\":14,\"layers\":[]}").get(0).baseColor());
        assertEquals(BannerColor.RED, parser.parse("{\"baseColor\":\"14\",\"layers\":[]}").get(0).baseColor());
        BannerDesign d = parser.parse(
            "{\"baseColor\":\"white\",\"layers\":[{\"patternId\":\"circle\",\"dyeColor\":11}]}").get(0);
        assertEquals(BannerColor.BLUE, d.layers().get(0).color());
    }

    @Test
    void malformedThrows() {
        assertThrows(ParseException.class, () -> parser.parse(""));
        assertThrows(ParseException.class, () -> parser.parse("not json"));
        assertThrows(ParseException.class, () -> parser.parse("{\"layers\":[]}")); // 缺 baseColor
        assertThrows(ParseException.class, () -> parser.parse("{\"baseColor\":\"nope\",\"layers\":[]}"));
    }
}
