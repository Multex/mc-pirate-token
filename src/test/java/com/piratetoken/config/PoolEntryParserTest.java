package com.piratetoken.config;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PoolEntryParserTest {
    private final List<String> warnings = new ArrayList<>();

    private Optional<PoolEntry> parse(String line) {
        return PoolEntryParser.parse(line, warnings::add);
    }

    @Test
    void parsesFullForm() {
        PoolEntry e = parse("minecraft:diamond|2|6|10").orElseThrow();
        assertEquals(new PoolEntry(ResourceLocation.fromNamespaceAndPath("minecraft", "diamond"), 2, 6, 10), e);
        assertTrue(warnings.isEmpty());
    }

    @Test
    void parsesCountShorthand() {
        PoolEntry e = parse("minecraft:emerald|5").orElseThrow();
        assertEquals(5, e.minCount());
        assertEquals(5, e.maxCount());
        assertEquals(1, e.weight());
    }

    @Test
    void parsesIdOnlyShorthandWithDefaultNamespace() {
        PoolEntry e = parse("  diamond  ").orElseThrow();
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "diamond"), e.itemId());
        assertEquals(1, e.minCount());
        assertEquals(1, e.maxCount());
        assertEquals(1, e.weight());
    }

    @Test
    void swapsMinGreaterThanMax() {
        PoolEntry e = parse("minecraft:gold_ingot|16|6|3").orElseThrow();
        assertEquals(6, e.minCount());
        assertEquals(16, e.maxCount());
        assertEquals(3, e.weight());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "minecraft:diamond|two|6|10",
            "minecraft:diamond|2|6|heavy",
            "minecraft:diamond|0|6|10",
            "minecraft:diamond|2|65|10",
            "minecraft:diamond|2|6|0",
            "minecraft:diamond|-1",
            "minecraft:diamond|2|6",
            "minecraft:diamond|1|2|3|4",
            "Minecraft:Diamond|1",
            "bad id|1",
            "|1|1|1",
            "minecraft:",
            "",
            "   "
    })
    void rejectsMalformedLinesWithWarning(String line) {
        assertTrue(parse(line).isEmpty(), "should reject: '" + line + "'");
        assertEquals(1, warnings.size());
    }

    @Test
    void rejectsNullLine() {
        assertTrue(parse(null).isEmpty());
        assertEquals(1, warnings.size());
    }

    @Test
    void resolveSkipsUnknownItemsAndKeepsValidOnes() {
        Set<ResourceLocation> known = Set.of(ResourceLocation.fromNamespaceAndPath("minecraft", "diamond"));
        List<PoolEntry> pool = PoolEntryParser.resolve(
                List.of("minecraft:diamond|1|2|3", "othermod:ghost_item|1", "garbage|x"),
                known::contains, PoolEntryParser.DEFAULT_FALLBACK_POOL, warnings::add);
        assertEquals(1, pool.size());
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "diamond"), pool.get(0).itemId());
        assertEquals(2, warnings.size());
    }

    @Test
    void resolveFallsBackWhenNothingValid() {
        List<PoolEntry> pool = PoolEntryParser.resolve(
                List.of("othermod:ghost_item|1", "not valid!"),
                id -> false, PoolEntryParser.DEFAULT_FALLBACK_POOL, warnings::add);
        assertSame(PoolEntryParser.DEFAULT_FALLBACK_POOL, pool);
        assertTrue(warnings.stream().anyMatch(w -> w.contains("fallback")));
    }

    @Test
    void resolveFallsBackOnEmptyList() {
        assertSame(PoolEntryParser.DEFAULT_FALLBACK_POOL,
                PoolEntryParser.resolve(List.of(), id -> true, PoolEntryParser.DEFAULT_FALLBACK_POOL, warnings::add));
        assertEquals(1, warnings.size());
    }

    @Test
    void fallbackPoolIsItselfValid() {
        assertFalse(PoolEntryParser.DEFAULT_FALLBACK_POOL.isEmpty());
        for (PoolEntry e : PoolEntryParser.DEFAULT_FALLBACK_POOL) {
            assertEquals("minecraft", e.itemId().getNamespace());
            assertTrue(e.minCount() >= 1 && e.minCount() <= e.maxCount() && e.maxCount() <= PoolEntryParser.MAX_COUNT);
            assertTrue(e.weight() >= 1);
        }
    }
}
