package dev.loomstudio.core.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FormatSnifferTest {

    @Test
    void detectsAllFormats() {
        assertEquals(Format.BANNER_FILE, FormatSniffer.sniff("北京大学,6,5,5:2:14"));
        assertEquals(Format.LOOMSTUDIO_JSON, FormatSniffer.sniff("{\n  \"format\": \"loomstudio\",\n  \"version\": 1,\n  \"entries\": []\n}"));
        // 剪贴板复制多个 .banner 工程/单旗（每行一个）时也必须能识别
        assertEquals(Format.BANNER_FILE, FormatSniffer.sniff("甲,1,1,0:0:0\n乙,8,14,7:0:0:1:1"));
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
