package com.piratetoken.config;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class BlockFilterRuleTest {
    private static final ResourceLocation CHEST = ResourceLocation.fromNamespaceAndPath("minecraft", "chest");
    private static final ResourceLocation BARREL = ResourceLocation.fromNamespaceAndPath("minecraft", "barrel");
    private static final ResourceLocation QUARK_CHEST = ResourceLocation.fromNamespaceAndPath("quark", "oak_chest");
    private static final Predicate<ResourceLocation> NO_TAGS = tag -> false;

    private final List<String> warnings = new ArrayList<>();

    @Test
    void separatesExactIdsFromTags() {
        BlockFilterRule rule = BlockFilterRule.parse(List.of("minecraft:chest", "#forge:chests", " lootr:lootr_chest "), warnings::add);
        assertEquals(Set.of(CHEST, ResourceLocation.fromNamespaceAndPath("lootr", "lootr_chest")), rule.blockIds());
        assertEquals(Set.of(ResourceLocation.fromNamespaceAndPath("forge", "chests")), rule.tagIds());
        assertTrue(warnings.isEmpty());
    }

    @Test
    void skipsMalformedEntriesWithWarnings() {
        BlockFilterRule rule = BlockFilterRule.parse(List.of("Bad Block", "#", "#Not:Valid", "", "minecraft:", "minecraft:barrel"), warnings::add);
        assertEquals(Set.of(BARREL), rule.blockIds());
        assertTrue(rule.tagIds().isEmpty());
        assertEquals(5, warnings.size());
    }

    @Test
    void matchesExactIdOrTag() {
        BlockFilterRule rule = BlockFilterRule.parse(List.of("minecraft:barrel", "#forge:chests"), warnings::add);
        Predicate<ResourceLocation> isChestTagged = tag -> tag.equals(ResourceLocation.fromNamespaceAndPath("forge", "chests"));
        assertTrue(rule.matches(BARREL, NO_TAGS));
        assertTrue(rule.matches(QUARK_CHEST, isChestTagged));
        assertFalse(rule.matches(QUARK_CHEST, NO_TAGS));
    }

    @Test
    void emptyAllowlistAllowsAnyBlock() {
        assertTrue(BlockFilterRule.EMPTY.isEmpty());
        assertTrue(BlockFilterRule.isAllowed(QUARK_CHEST, NO_TAGS, BlockFilterRule.EMPTY, BlockFilterRule.EMPTY));
    }

    @Test
    void allowlistRestrictsAndBlocklistWins() {
        BlockFilterRule allow = BlockFilterRule.parse(List.of("minecraft:chest", "minecraft:barrel"), warnings::add);
        BlockFilterRule block = BlockFilterRule.parse(List.of("minecraft:barrel"), warnings::add);
        assertTrue(BlockFilterRule.isAllowed(CHEST, NO_TAGS, allow, block));
        assertFalse(BlockFilterRule.isAllowed(BARREL, NO_TAGS, allow, block));
        assertFalse(BlockFilterRule.isAllowed(QUARK_CHEST, NO_TAGS, allow, block));
    }

    @Test
    void tagBlocklistRejectsTaggedBlocks() {
        BlockFilterRule block = BlockFilterRule.parse(List.of("#minecraft:shulker_boxes"), warnings::add);
        Predicate<ResourceLocation> isShulker = tag -> tag.equals(ResourceLocation.fromNamespaceAndPath("minecraft", "shulker_boxes"));
        assertFalse(BlockFilterRule.isAllowed(ResourceLocation.fromNamespaceAndPath("minecraft", "red_shulker_box"), isShulker, BlockFilterRule.EMPTY, block));
        assertTrue(BlockFilterRule.isAllowed(CHEST, NO_TAGS, BlockFilterRule.EMPTY, block));
    }
}
