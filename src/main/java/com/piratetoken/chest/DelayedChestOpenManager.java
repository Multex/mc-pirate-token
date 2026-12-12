package com.piratetoken.chest;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chest opens held back until the token reveal finishes, one per player, plus the per-thread flag
 * that tells a pre-roll whether the loot modifier awarded a token.
 */
public final class DelayedChestOpenManager {
    // Dimension is stored as its id: ResourceKey construction needs a bootstrapped registry, which unit tests lack.
    public record PendingChestOpen(ResourceLocation dimension, BlockPos pos, InteractionHand hand,
                                   BlockHitResult hitResult, long openAtTick) {
    }

    public static final DelayedChestOpenManager INSTANCE = new DelayedChestOpenManager();

    private final ConcurrentHashMap<UUID, PendingChestOpen> pending = new ConcurrentHashMap<>();
    // null = no pre-roll active on this thread, so marks from ordinary loot rolls are ignored.
    private final ThreadLocal<Boolean> tokenDroppedThisRoll = new ThreadLocal<>();

    public void beginPreRoll() {
        tokenDroppedThisRoll.set(Boolean.FALSE);
    }

    public void markTokenDropped() {
        if (tokenDroppedThisRoll.get() != null) {
            tokenDroppedThisRoll.set(Boolean.TRUE);
        }
    }

    public boolean endPreRollAndCheck() {
        boolean dropped = Boolean.TRUE.equals(tokenDroppedThisRoll.get());
        tokenDroppedThisRoll.remove();
        return dropped;
    }

    public boolean isWaitingForChest(UUID playerId, ResourceLocation dimension, BlockPos pos) {
        PendingChestOpen entry = pending.get(playerId);
        return entry != null && entry.dimension().equals(dimension) && entry.pos().equals(pos);
    }

    public void schedule(UUID playerId, PendingChestOpen entry) {
        pending.put(playerId, entry);
    }

    public List<Map.Entry<UUID, PendingChestOpen>> pollDue(long currentTick) {
        List<Map.Entry<UUID, PendingChestOpen>> due = new ArrayList<>();
        for (Map.Entry<UUID, PendingChestOpen> e : pending.entrySet()) {
            PendingChestOpen entry = e.getValue();
            // remove(key, value) skips an entry that was rescheduled since we read it.
            if (currentTick >= entry.openAtTick() && pending.remove(e.getKey(), entry)) {
                due.add(Map.entry(e.getKey(), entry));
            }
        }
        return due;
    }

    public void clearPlayer(UUID playerId) {
        if (playerId != null) {
            pending.remove(playerId);
        }
    }

    public void clearAll() {
        pending.clear();
    }
}
