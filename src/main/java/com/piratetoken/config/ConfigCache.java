package com.piratetoken.config;

import com.piratetoken.PirateTokenMod;
import com.piratetoken.config.PirateTokenCommonConfig.DeliveryMode;
import com.piratetoken.config.PirateTokenCommonConfig.SelectionMode;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Validated, immutable view of the common config. Rebuilt on config load/reload so hot paths
 * (loot rolls, item use) never parse strings or call {@code ConfigValue.get()}.
 */
public final class ConfigCache {
    public record Snapshot(
            double dropChance,
            DeliveryMode deliveryMode,
            List<String> lootTableAllowlist,
            List<String> lootTableBlocklist,
            BlockFilterRule blockAllowlist,
            BlockFilterRule blockBlocklist,
            SelectionMode selectionMode,
            int picksPerToken,
            int allItemsDefaultCount,
            Set<ResourceLocation> allItemsBlocklist,
            boolean blockSpawnEggs,
            List<PoolEntry> configuredPool,
            int sessionTimeoutTicks,
            int useCooldownTicks,
            int chestOpenDelayTicks) {
    }

    // Before the config loads: no drops, fallback pool, spec defaults elsewhere.
    private static final Snapshot UNLOADED = new Snapshot(0.0, DeliveryMode.DIRECT_TO_PLAYER, List.of("chests/"),
            List.of(), BlockFilterRule.EMPTY, BlockFilterRule.EMPTY, SelectionMode.ALL_ITEMS, 1, 1, Set.of(), true,
            PoolEntryParser.DEFAULT_FALLBACK_POOL, 2400, 20, 140);

    // Written by the config watcher thread, read on the server thread.
    private static volatile Snapshot current = UNLOADED;

    private ConfigCache() {
    }

    public static Snapshot get() {
        return current;
    }

    public static void onLoad(ModConfigEvent.Loading event) {
        rebuildIfOurs(event);
    }

    public static void onReload(ModConfigEvent.Reloading event) {
        rebuildIfOurs(event);
    }

    private static void rebuildIfOurs(ModConfigEvent event) {
        if (event.getConfig().getSpec() == PirateTokenCommonConfig.SPEC) {
            current = build();
            PirateTokenMod.LOGGER.debug("Pirate Token config rebuilt: {}", current);
        }
    }

    private static Snapshot build() {
        Consumer<String> warn = msg -> PirateTokenMod.LOGGER.warn("[piratetoken-common.toml] {}", msg);
        List<PoolEntry> pool = PoolEntryParser.resolve(PirateTokenCommonConfig.CONFIGURED_POOL.get(),
                ConfigCache::isRealItem, PoolEntryParser.DEFAULT_FALLBACK_POOL, warn);
        return new Snapshot(
                PirateTokenCommonConfig.DROP_CHANCE.get(),
                PirateTokenCommonConfig.DELIVERY_MODE.get(),
                List.copyOf(PirateTokenCommonConfig.LOOT_TABLE_ALLOWLIST.get()),
                List.copyOf(PirateTokenCommonConfig.LOOT_TABLE_BLOCKLIST.get()),
                BlockFilterRule.parse(PirateTokenCommonConfig.BLOCK_ALLOWLIST.get(), warn),
                BlockFilterRule.parse(PirateTokenCommonConfig.BLOCK_BLOCKLIST.get(), warn),
                PirateTokenCommonConfig.SELECTION_MODE.get(),
                PirateTokenCommonConfig.PICKS_PER_TOKEN.get(),
                PirateTokenCommonConfig.ALL_ITEMS_DEFAULT_COUNT.get(),
                parseItemIds(PirateTokenCommonConfig.ALL_ITEMS_BLOCKLIST.get(), warn),
                PirateTokenCommonConfig.BLOCK_SPAWN_EGGS.get(),
                pool,
                PirateTokenCommonConfig.SESSION_TIMEOUT_TICKS.get(),
                PirateTokenCommonConfig.USE_COOLDOWN_TICKS.get(),
                PirateTokenCommonConfig.CHEST_OPEN_DELAY_TICKS.get());
    }

    private static boolean isRealItem(ResourceLocation id) {
        if (!ForgeRegistries.ITEMS.containsKey(id)) {
            return false;
        }
        Item item = ForgeRegistries.ITEMS.getValue(id);
        return item != null && item != Items.AIR;
    }

    // Blocklist ids are not registry-checked: an unknown id simply never matches.
    private static Set<ResourceLocation> parseItemIds(List<? extends String> raw, Consumer<String> warn) {
        Set<ResourceLocation> ids = new HashSet<>();
        for (String s : raw) {
            ResourceLocation id = ResourceLocation.tryParse(s.trim());
            if (id == null || id.getPath().isEmpty()) {
                warn.accept("Invalid item id '" + s + "' in allItemsBlocklist, skipped");
            } else {
                ids.add(id);
            }
        }
        return Set.copyOf(ids);
    }
}
