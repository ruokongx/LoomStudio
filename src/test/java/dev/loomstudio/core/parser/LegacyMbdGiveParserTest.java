package dev.loomstudio.core.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.BannerProject;
import dev.loomstudio.core.MappingTable;
import org.junit.jupiter.api.Test;

class LegacyMbdGiveParserTest {

    private static final String COMMAND = """
        /give @p minecraft:chest{display: {Name: '{"text":"几","color":"gold"}'},BlockEntityTag:{Items:[
        {Slot:0b,id:"minecraft:black_banner",Count:1b,tag:{display: {Name: '{"text":"2_0"}'},BlockEntityTag:{Patterns:[{Pattern:"rs",Color:5},]}}},
        {Slot:1b,id:"minecraft:black_banner",Count:1b,tag:{display: {Name: '{"text":"2_1"}'},BlockEntityTag:{Patterns:[{Pattern:"ts",Color:5},]}}},
        {Slot:2b,id:"minecraft:black_banner",Count:1b,tag:{display: {Name: '{"text":"2_2"}'},BlockEntityTag:{Patterns:[{Pattern:"ls",Color:5},]}}},
        {Slot:3b,id:"minecraft:black_banner",Count:1b,tag:{display: {Name: '{"text":"1_0"}'},BlockEntityTag:{Patterns:[{Pattern:"hh",Color:5},{Pattern:"mr",Color:5},{Pattern:"bl",Color:5},{Pattern:"bts",Color:15},{Pattern:"ls",Color:5},{Pattern:"ld",Color:15},]}}},
        {Slot:4b,id:"minecraft:black_banner",Count:1b,tag:{display: {Name: '{"text":"1_1"}'},}},
        {Slot:5b,id:"minecraft:black_banner",Count:1b,tag:{display: {Name: '{"text":"1_2"}'},BlockEntityTag:{Patterns:[{Pattern:"rs",Color:5},{Pattern:"hh",Color:15},{Pattern:"bs",Color:5},{Pattern:"ls",Color:5},]}}},
        ]}}
        ___________________________
        """;

    @Test
    void parsesLegacyChestCommandWithDivider() {
        assertTrue(LegacyMbdGiveParser.looksLike(COMMAND));
        assertEquals(Format.GIVE_COMMAND, FormatSniffer.sniff(COMMAND.strip()));

        ParseResult result = new BannerParser().parse(COMMAND);
        assertEquals(1, result.projects().size());
        BannerProject project = result.projects().get(0);
        assertEquals("几", project.name());
        assertEquals(3, project.rows());
        assertEquals(3, project.cols());
        assertEquals(6, project.cellCount());

        BannerDesign r20 = project.designAt(2, 0);
        assertNotNull(r20);
        assertEquals(BannerColor.BLACK, r20.baseColor());
        assertEquals(1, r20.layerCount());
        assertEquals(MappingTable.patternIdFromShortCode("rs"), r20.layers().get(0).patternId());
        assertEquals(5, r20.layers().get(0).colorId());

        BannerDesign r10 = project.designAt(1, 0);
        assertNotNull(r10);
        assertEquals(6, r10.layerCount());

        BannerDesign r11 = project.designAt(1, 1);
        assertNotNull(r11);
        assertEquals(0, r11.layerCount());

        assertNull(project.designAt(0, 0));
        assertTrue(result.warnings().isEmpty());
    }
}
