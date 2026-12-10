package com.piratetoken.config;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LootTableFilterTest {
    private static final List<String> DEFAULT_ALLOW = List.of("chests/");
    private static final List<String> DEFAULT_BLOCK = List.of("minecraft:chests/spawn_bonus_chest");

    private static boolean allowedByDefaults(String id) {
        return LootTableFilter.isAllowed(ResourceLocation.parse(id), DEFAULT_ALLOW, DEFAULT_BLOCK);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "minecraft:chests/simple_dungeon",
            "minecraft:chests/buried_treasure",
            "minecraft:chests/village/village_weaponsmith",
            "quark:chests/pirate_ship",
            "betterdungeons:skeleton_dungeon/chests/middle",
            "lootr:chests/elytra"
    })
    void defaultsAllowChestTables(String id) {
        assertTrue(allowedByDefaults(id));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "minecraft:chests/spawn_bonus_chest",
            "minecraft:entities/zombie",
            "minecraft:gameplay/fishing",
            "minecraft:archaeology/desert_pyramid",
            "minecraft:blocks/chest"
    })
    void defaultsRejectNonChestOrBlockedTables(String id) {
        assertFalse(allowedByDefaults(id));
    }

    @Test
    void emptyAllowlistMatchesEverythingButBlocklist() {
        assertTrue(LootTableFilter.isAllowed(ResourceLocation.parse("minecraft:entities/zombie"), List.of(), DEFAULT_BLOCK));
        assertFalse(LootTableFilter.isAllowed(ResourceLocation.parse("minecraft:chests/spawn_bonus_chest"), List.of(), DEFAULT_BLOCK));
    }

    @Test
    void exactAndNamespacedPrefixRules() {
        List<String> allow = List.of("minecraft:chests/end_city_treasure", "quark:chests/");
        assertTrue(LootTableFilter.isAllowed(ResourceLocation.parse("minecraft:chests/end_city_treasure"), allow, List.of()));
        assertTrue(LootTableFilter.isAllowed(ResourceLocation.parse("quark:chests/anything"), allow, List.of()));
        assertFalse(LootTableFilter.isAllowed(ResourceLocation.parse("minecraft:chests/simple_dungeon"), allow, List.of()));
        assertFalse(LootTableFilter.isAllowed(ResourceLocation.parse("othermod:chests/x"), allow, List.of()));
    }

    @Test
    void blocklistWinsOverAllowlist() {
        List<String> block = List.of("minecraft:chests/village/");
        assertFalse(LootTableFilter.isAllowed(ResourceLocation.parse("minecraft:chests/village/village_armorer"), DEFAULT_ALLOW, block));
        assertTrue(LootTableFilter.isAllowed(ResourceLocation.parse("minecraft:chests/igloo_chest"), DEFAULT_ALLOW, block));
    }

    @Test
    void blankRulesAndNullIdNeverMatch() {
        assertFalse(LootTableFilter.isAllowed(ResourceLocation.parse("minecraft:chests/x"), List.of("", "  "), List.of()));
        assertFalse(LootTableFilter.isAllowed(null, List.of(), List.of()));
    }
}
