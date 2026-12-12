package com.piratetoken.chest;

import com.piratetoken.PirateTokenMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.UUID;

/**
 * Lootr turns {@code unpackLootTable(Player)} into a no-op and only rolls inside its block's use(),
 * via DataStorage.getInventory. Calling that same method early creates and stores the player's
 * inventory now, so the later delayed open finds it and does not roll again.
 * Reflection keeps Lootr optional; checked against lootr-forge-1.20-0.7.35.94.
 */
final class LootrCompat {
    private static final Class<?> LOOT_BE;
    private static final Class<?> LOOT_FILLER;
    private static final Method GET_TILE_ID;
    private static final Method BE_UNPACK;
    private static final Method GET_INVENTORY;

    static {
        Class<?> lootBe = null;
        Class<?> filler = null;
        Method tileId = null;
        Method unpack = null;
        Method getInventory = null;
        try {
            lootBe = Class.forName("noobanidus.mods.lootr.api.blockentity.ILootBlockEntity");
            filler = Class.forName("noobanidus.mods.lootr.api.LootFiller");
            tileId = lootBe.getMethod("getTileId");
            unpack = filler.getMethods()[0];
            unpack = lootBe.getMethod("unpackLootTable", unpack.getParameterTypes());
            getInventory = Class.forName("noobanidus.mods.lootr.data.DataStorage").getMethod("getInventory",
                    Level.class, UUID.class, BlockPos.class, ServerPlayer.class, RandomizableContainerBlockEntity.class, filler);
        } catch (ClassNotFoundException ignored) {
            lootBe = null; // Lootr not installed
        } catch (ReflectiveOperationException | RuntimeException e) {
            PirateTokenMod.LOGGER.warn("Lootr found but its API changed; Lootr chests will open without the reveal delay", e);
            lootBe = null;
        }
        LOOT_BE = lootBe;
        LOOT_FILLER = filler;
        GET_TILE_ID = tileId;
        BE_UNPACK = unpack;
        GET_INVENTORY = getInventory;
    }

    private LootrCompat() {
    }

    static boolean isLootrChest(BlockEntity be) {
        // Custom-inventory chests copy a stored item list instead of rolling a table.
        return LOOT_BE != null && LOOT_BE.isInstance(be)
                && !be.getClass().getName().endsWith("LootrInventoryBlockEntity");
    }

    /** Rolls the player's Lootr inventory now; a player who already opened this chest gets no new roll. */
    static void preRoll(RandomizableContainerBlockEntity be, ServerPlayer player) {
        try {
            Object filler = Proxy.newProxyInstance(LOOT_FILLER.getClassLoader(), new Class<?>[]{LOOT_FILLER},
                    (proxy, method, args) -> method.getDeclaringClass() == Object.class
                            ? method.invoke(be, args)
                            : BE_UNPACK.invoke(be, args));
            GET_INVENTORY.invoke(null, be.getLevel(), GET_TILE_ID.invoke(be), be.getBlockPos(), player, be, filler);
        } catch (ReflectiveOperationException | RuntimeException e) {
            PirateTokenMod.LOGGER.warn("Lootr pre-roll failed at {}; chest opens without the reveal delay", be.getBlockPos(), e);
        }
    }
}
