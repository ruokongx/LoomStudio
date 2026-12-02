package dev.loomstudio.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MappingTableTest {

    @Test
    void tablesHaveExpectedSizes() {
        assertEquals(16, MappingTable.COLOR_NAMES.length);
        assertEquals(43, MappingTable.PATTERN_MODERN_ID.length);
        assertEquals(43, MappingTable.PATTERN_CODE.length);
        assertNull(MappingTable.PATTERN_MODERN_ID[0]); // id 0 = 无图案
    }

    @Test
    void modernIdAndShortCodeRoundTrip() {
        for (int id = 1; id < MappingTable.PATTERN_COUNT; id++) {
            assertEquals(id, MappingTable.patternIdFromModernId(MappingTable.PATTERN_MODERN_ID[id]),
                "modernId round-trip for id " + id);
            assertEquals(id, MappingTable.patternIdFromShortCode(MappingTable.PATTERN_CODE[id]),
                "shortCode round-trip for id " + id);
        }
    }

    @Test
    void modernIdStripsMinecraftPrefix() {
        assertEquals(13, MappingTable.patternIdFromModernId("minecraft:small_stripes"));
        assertEquals(13, MappingTable.patternIdFromModernId("small_stripes"));
        assertEquals(42, MappingTable.patternIdFromModernId("minecraft:flow"));
    }

    @Test
    void flowAndGusterAcceptBothSpellings() {
        assertEquals(42, MappingTable.patternIdFromShortCode("flw"));
        assertEquals(42, MappingTable.patternIdFromShortCode("fow"));
        assertEquals(41, MappingTable.patternIdFromShortCode("gus"));
        assertEquals(41, MappingTable.patternIdFromShortCode("gst"));
    }

    @Test
    void needsItemFlagsMatchSpec() {
        for (int id : new int[] {31, 34, 35, 36, 37, 38, 39, 40, 41, 42}) {
            assertTrue(MappingTable.needsItem(id), "id " + id + " 应需要图案物品");
        }
        for (int id : new int[] {1, 5, 13, 24, 30, 32, 33}) {
            assertFalse(MappingTable.needsItem(id), "id " + id + " 不应需要图案物品");
        }
    }

    @Test
    void colorLookup() {
        assertEquals(0, MappingTable.colorIdFromName("white"));
        assertEquals(3, MappingTable.colorIdFromName("light_blue"));
        assertEquals(14, MappingTable.colorIdFromName("red"));
        assertEquals(15, MappingTable.colorIdFromName("BLACK"));
        assertNull(MappingTable.colorIdFromName("nope"));
        assertNull(MappingTable.colorIdFromName(null));
    }
}
