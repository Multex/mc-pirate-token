package com.piratetoken.chest;

import com.piratetoken.chest.DelayedChestOpenManager.PendingChestOpen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DelayedChestOpenManagerTest {
    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    private static final ResourceLocation NETHER = ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether");
    private static final BlockPos POS = new BlockPos(10, 64, -5);

    private static PendingChestOpen entry(long openAt) {
        return new PendingChestOpen(OVERWORLD, POS, InteractionHand.MAIN_HAND, null, openAt);
    }

    @Test
    void preRollReportsDropOnlyWhenMarked() {
        DelayedChestOpenManager m = new DelayedChestOpenManager();
        m.beginPreRoll();
        m.markTokenDropped();
        assertTrue(m.endPreRollAndCheck());

        m.beginPreRoll();
        assertFalse(m.endPreRollAndCheck());
    }

    @Test
    void markOutsidePreRollDoesNotLeakIntoNextPreRoll() {
        DelayedChestOpenManager m = new DelayedChestOpenManager();
        m.markTokenDropped();
        m.beginPreRoll();
        assertFalse(m.endPreRollAndCheck());

        m.beginPreRoll();
        m.markTokenDropped();
        assertTrue(m.endPreRollAndCheck());
        m.markTokenDropped();
        assertFalse(m.endPreRollAndCheck());
    }

    @Test
    void waitingMatchesOnlySameDimensionAndPos() {
        DelayedChestOpenManager m = new DelayedChestOpenManager();
        UUID p = UUID.randomUUID();
        assertFalse(m.isWaitingForChest(p, OVERWORLD, POS));

        m.schedule(p, entry(200L));
        assertTrue(m.isWaitingForChest(p, OVERWORLD, POS));
        assertTrue(m.isWaitingForChest(p, OVERWORLD, new BlockPos(10, 64, -5)));
        assertFalse(m.isWaitingForChest(p, NETHER, POS));
        assertFalse(m.isWaitingForChest(p, OVERWORLD, POS.above()));
        assertFalse(m.isWaitingForChest(UUID.randomUUID(), OVERWORLD, POS));
    }

    @Test
    void pollDueReturnsOnlyDueEntriesAndRemovesThem() {
        DelayedChestOpenManager m = new DelayedChestOpenManager();
        UUID early = UUID.randomUUID();
        UUID late = UUID.randomUUID();
        m.schedule(early, entry(100L));
        m.schedule(late, entry(150L));

        assertTrue(m.pollDue(99L).isEmpty());

        List<Map.Entry<UUID, PendingChestOpen>> due = m.pollDue(100L);
        assertEquals(1, due.size());
        assertEquals(early, due.get(0).getKey());
        assertEquals(100L, due.get(0).getValue().openAtTick());
        assertFalse(m.isWaitingForChest(early, OVERWORLD, POS));
        assertTrue(m.pollDue(100L).isEmpty());

        assertEquals(List.of(late), m.pollDue(500L).stream().map(Map.Entry::getKey).toList());
        assertTrue(m.pollDue(500L).isEmpty());
    }

    @Test
    void scheduleReplacesPreviousEntryForPlayer() {
        DelayedChestOpenManager m = new DelayedChestOpenManager();
        UUID p = UUID.randomUUID();
        m.schedule(p, entry(100L));
        m.schedule(p, entry(300L));

        assertTrue(m.pollDue(200L).isEmpty());
        assertEquals(1, m.pollDue(300L).size());
    }

    @Test
    void clearPlayerAndClearAll() {
        DelayedChestOpenManager m = new DelayedChestOpenManager();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        m.schedule(a, entry(100L));
        m.schedule(b, entry(100L));

        m.clearPlayer(a);
        m.clearPlayer(null);
        assertFalse(m.isWaitingForChest(a, OVERWORLD, POS));
        assertTrue(m.isWaitingForChest(b, OVERWORLD, POS));

        m.clearAll();
        assertTrue(m.pollDue(Long.MAX_VALUE).isEmpty());
    }
}
