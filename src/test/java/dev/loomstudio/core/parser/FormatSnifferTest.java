package dev.loomstudio.core.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FormatSnifferTest {

    @Test
    void detectsAllFormats() {
        assertEquals(Format.BANNER_FILE, FormatSniffer.sniff("北京大学,6,5,5:2:14"));
        assertEquals(Format.BANNER_CODE, FormatSniffer.sniff("b0bt14tt11"));
        assertEquals(Format.GIVE_COMMAND, FormatSniffer.sniff("/give @p minecraft:white_banner 1"));
        assertEquals(Format.GIVE_COMMAND, FormatSniffer.sniff("give @p minecraft:white_banner 1"));
        assertEquals(Format.LOOMBOOK_JSON, FormatSniffer.sniff("{\"baseColor\":\"white\"}"));
        assertEquals(Format.LOOMBOOK_JSON, FormatSniffer.sniff("[{\"baseColor\":\"white\"}]"));
    }

    @Test
    void unknownForGarbage() {
        assertEquals(Format.UNKNOWN, FormatSniffer.sniff(""));
        assertEquals(Format.UNKNOWN, FormatSniffer.sniff(null));
        assertEquals(Format.UNKNOWN, FormatSniffer.sniff("hello world"));
    }
}
