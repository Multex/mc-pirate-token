package com.piratetoken.chest;

import com.piratetoken.chest.DelayedChestOpenManager.PendingChestOpen;
import com.piratetoken.config.ConfigCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;

import java.util.Map;
import java.util.UUID;

/**
 * Rolls an unopened loot chest's table on click, before vanilla opens it. If that roll awards a token,
 * the open is cancelled and replayed once the client-side reveal has finished.
 */
public final class DelayedChestOpenEvents {
    // Vanilla container stillValid() reach, so a player who walked away does not get a remote GUI.
    private static final double MAX_OPEN_DISTANCE_SQR = 6.5 * 6.5;

    private DelayedChestOpenEvents() {
    }

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide()
                || !(event.getEntity() instanceof ServerPlayer player)
                || player instanceof FakePlayer
                || !player.isAlive()
                || player.isSpectator()) {
            return;
        }
        BlockPos pos = event.getPos();
        if (DelayedChestOpenManager.INSTANCE.isWaitingForChest(player.getUUID(), player.level().dimension().location(), pos)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
            return;
        }
        int delayTicks = ConfigCache.get().chestOpenDelayTicks();
        if (delayTicks <= 0 || player.isSecondaryUseActive()) {
            return;
        }
        BlockEntity be = event.getLevel().getBlockEntity(pos);
        if (!(be instanceof RandomizableContainerBlockEntity container)
                || !container.saveWithoutMetadata().contains("LootTable")) {
            return;
        }

        // The table is consumed here either way, so the vanilla open below never rolls it twice.
        DelayedChestOpenManager.INSTANCE.beginPreRoll();
        boolean dropped;
        try {
            if (LootrCompat.isLootrChest(container)) {
                LootrCompat.preRoll(container, player);
            } else {
                container.unpackLootTable(player);
            }
        } finally {
            dropped = DelayedChestOpenManager.INSTANCE.endPreRollAndCheck();
        }
        if (!dropped) {
            return;
        }
        long openAt = player.server.getTickCount() + delayTicks;
        DelayedChestOpenManager.INSTANCE.schedule(player.getUUID(), new PendingChestOpen(
                player.level().dimension().location(), pos.immutable(), event.getHand(), event.getHitVec(), openAt));
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
    }

    // Breaking an unopened loot chest rolls it with the player as THIS_ENTITY, so the reveal plays
    // where the chest was; the now-empty table keeps the vanilla break from rolling it again.
    public static void onBreakBlock(BlockEvent.BreakEvent event) {
        if (event.getLevel().isClientSide()
                || !(event.getPlayer() instanceof ServerPlayer player)
                || player instanceof FakePlayer
                || !player.isAlive()
                || player.isSpectator()) {
            return;
        }
        BlockEntity be = event.getLevel().getBlockEntity(event.getPos());
        if (be instanceof RandomizableContainerBlockEntity container
                && container.saveWithoutMetadata().contains("LootTable")) {
            container.unpackLootTable(player);
        }
    }

    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Map.Entry<UUID, PendingChestOpen> due : DelayedChestOpenManager.INSTANCE.pollDue(event.getServer().getTickCount())) {
            PendingChestOpen entry = due.getValue();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(due.getKey());
            if (player == null || !player.isAlive() || player.isSpectator()
                    || !player.level().dimension().location().equals(entry.dimension())) {
                continue;
            }
            ServerLevel level = player.serverLevel();
            if (!level.isLoaded(entry.pos()) || level.getBlockEntity(entry.pos()) == null
                    || entry.pos().distToCenterSqr(player.position()) > MAX_OPEN_DISTANCE_SQR) {
                continue;
            }
            level.getBlockState(entry.pos()).use(level, player, entry.hand(), entry.hitResult());
        }
    }
}
