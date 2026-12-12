package com.piratetoken.config;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/** Server-relevant settings, file {@code piratetoken-common.toml}. Read through {@link ConfigCache}, never at class init. */
public final class PirateTokenCommonConfig {
    public enum DeliveryMode { DIRECT_TO_PLAYER, IN_CHEST }

    public enum SelectionMode { ALL_ITEMS, CONFIGURED_POOL }

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue DROP_CHANCE;
    public static final ForgeConfigSpec.EnumValue<DeliveryMode> DELIVERY_MODE;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> LOOT_TABLE_ALLOWLIST;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> LOOT_TABLE_BLOCKLIST;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> BLOCK_ALLOWLIST;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> BLOCK_BLOCKLIST;
    public static final ForgeConfigSpec.IntValue CHEST_OPEN_DELAY_TICKS;

    public static final ForgeConfigSpec.EnumValue<SelectionMode> SELECTION_MODE;
    public static final ForgeConfigSpec.IntValue PICKS_PER_TOKEN;
    public static final ForgeConfigSpec.IntValue ALL_ITEMS_DEFAULT_COUNT;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ALL_ITEMS_BLOCKLIST;
    public static final ForgeConfigSpec.BooleanValue BLOCK_SPAWN_EGGS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> CONFIGURED_POOL;
    public static final ForgeConfigSpec.IntValue SESSION_TIMEOUT_TICKS;
    public static final ForgeConfigSpec.IntValue USE_COOLDOWN_TICKS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("drop");
        DROP_CHANCE = b.comment("Chance (0.0 to 1.0) that a matching chest loot roll also yields a Pirate Token.")
                .defineInRange("dropChance", 0.08, 0.0, 1.0);
        DELIVERY_MODE = b.comment("DIRECT_TO_PLAYER gives the token to the player who opened the chest (falls back to the chest",
                        "for hoppers, minecarts without a player, or fake players). IN_CHEST always puts it in the loot.")
                .defineEnum("deliveryMode", DeliveryMode.DIRECT_TO_PLAYER);
        LOOT_TABLE_ALLOWLIST = b.comment("Loot tables that can drop tokens. An entry with ':' matches a full id or id prefix",
                        "(e.g. 'minecraft:chests/'); without ':' it matches anywhere in the path (e.g. 'chests/'). Empty = all tables.")
                .defineListAllowEmpty(List.of("lootTableAllowlist"), () -> List.of("chests/"), PirateTokenCommonConfig::isString);
        LOOT_TABLE_BLOCKLIST = b.comment("Loot tables that never drop tokens. Same matching rules as the allowlist; the blocklist wins.")
                .defineListAllowEmpty(List.of("lootTableBlocklist"), () -> List.of("minecraft:chests/spawn_bonus_chest"), PirateTokenCommonConfig::isString);
        BLOCK_ALLOWLIST = b.comment("Container blocks that can drop tokens, as 'mod:block' or '#namespace:tag'. Empty = any block.",
                        "Only checked when the loot origin has a block entity, so chest minecarts and boats are unaffected.")
                .defineListAllowEmpty(List.of("blockAllowlist"), List::of, PirateTokenCommonConfig::isString);
        BLOCK_BLOCKLIST = b.comment("Container blocks that never drop tokens, as 'mod:block' or '#namespace:tag'.")
                .defineListAllowEmpty(List.of("blockBlocklist"), List::of, PirateTokenCommonConfig::isString);
        CHEST_OPEN_DELAY_TICKS = b.comment("Ticks a chest stays closed after a player's click rolls a token, so the reveal plays first.",
                        "Default 140 = 7.00s (6.45s reveal + 0.55s pause). 0 opens the chest immediately.")
                .defineInRange("chestOpenDelayTicks", 140, 0, 400);
        b.pop();

        b.push("shop");
        SELECTION_MODE = b.comment("ALL_ITEMS offers every registered item (minus the blocklist). CONFIGURED_POOL uses configuredPool.")
                .defineEnum("selectionMode", SelectionMode.ALL_ITEMS);
        PICKS_PER_TOKEN = b.comment("How many picks one token grants.")
                .defineInRange("picksPerToken", 1, 1, 16);
        ALL_ITEMS_DEFAULT_COUNT = b.comment("Stack size handed out per pick in ALL_ITEMS mode (capped by the item's max stack size).")
                .defineInRange("allItemsDefaultCount", 1, 1, 64);
        ALL_ITEMS_BLOCKLIST = b.comment("Items never offered in ALL_ITEMS mode.")
                .defineListAllowEmpty(List.of("allItemsBlocklist"), () -> List.of(
                        "minecraft:command_block", "minecraft:chain_command_block", "minecraft:repeating_command_block",
                        "minecraft:barrier", "minecraft:structure_block", "minecraft:structure_void", "minecraft:jigsaw",
                        "minecraft:debug_stick", "minecraft:light", "minecraft:bedrock", "minecraft:knowledge_book",
                        "minecraft:spawner", "minecraft:end_portal_frame", "piratetoken:pirate_token"),
                        PirateTokenCommonConfig::isString);
        BLOCK_SPAWN_EGGS = b.comment("Exclude every spawn egg from ALL_ITEMS mode.")
                .define("blockSpawnEggs", true);
        CONFIGURED_POOL = b.comment("Weighted pool for CONFIGURED_POOL mode: 'item_id|min|max|weight', 'item_id|count' or 'item_id'.",
                        "Unknown items and malformed lines are skipped with a warning; an empty result uses a built-in fallback.")
                .defineListAllowEmpty(List.of("configuredPool"), () -> List.of(
                        "minecraft:diamond|2|6|10",
                        "minecraft:gold_ingot|6|16|15",
                        "minecraft:emerald|4|10|12",
                        "minecraft:netherite_scrap|1|2|4",
                        "minecraft:enchanted_golden_apple|1|1|2",
                        "minecraft:totem_of_undying|1|1|3"), PirateTokenCommonConfig::isString);
        SESSION_TIMEOUT_TICKS = b.comment("Ticks an open shop session stays valid (20 ticks = 1 second).")
                .defineInRange("sessionTimeoutTicks", 2400, 200, 24000);
        USE_COOLDOWN_TICKS = b.comment("Cooldown in ticks after using a token.")
                .defineInRange("useCooldownTicks", 20, 0, 200);
        b.pop();

        SPEC = b.build();
    }

    private PirateTokenCommonConfig() {
    }

    private static boolean isString(Object o) {
        return o instanceof String;
    }
}
