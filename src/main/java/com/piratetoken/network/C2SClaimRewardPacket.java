package com.piratetoken.network;

import com.piratetoken.PirateTokenMod;
import com.piratetoken.config.ConfigCache;
import com.piratetoken.config.PirateTokenCommonConfig.SelectionMode;
import com.piratetoken.config.PoolEntry;
import com.piratetoken.registry.ModItems;
import com.piratetoken.session.TokenSessionManager;
import io.netty.handler.codec.DecoderException;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public record C2SClaimRewardPacket(UUID sessionId, List<ResourceLocation> selectedItemIds) {
    public static final int MAX_SELECTED_ITEMS = 64;

    public C2SClaimRewardPacket {
        selectedItemIds = List.copyOf(selectedItemIds);
    }

    public static void encode(C2SClaimRewardPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.sessionId);
        buf.writeVarInt(msg.selectedItemIds.size());
        for (ResourceLocation id : msg.selectedItemIds) {
            buf.writeResourceLocation(id);
        }
    }

    public static C2SClaimRewardPacket decode(FriendlyByteBuf buf) {
        UUID sessionId = buf.readUUID();
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_SELECTED_ITEMS) {
            throw new DecoderException("Invalid selectedItemIds count: " + count);
        }
        List<ResourceLocation> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(buf.readResourceLocation());
        }
        return new C2SClaimRewardPacket(sessionId, ids);
    }

    public static void handle(C2SClaimRewardPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> processClaim(msg, ctx.getSender()));
        ctx.setPacketHandled(true);
    }

    private static void processClaim(C2SClaimRewardPacket msg, ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }

        // Consume session atomically FIRST before any config/inventory checks.
        if (!TokenSessionManager.INSTANCE.consumeSession(player.getUUID(), msg.sessionId, player.server.getTickCount())) {
            player.displayClientMessage(Component.translatable("message.piratetoken.session_expired").withStyle(ChatFormatting.RED), true);
            return;
        }

        ConfigCache.Snapshot cfg = ConfigCache.get();
        if (msg.selectedItemIds.isEmpty() || msg.selectedItemIds.size() > cfg.picksPerToken()) {
            player.displayClientMessage(Component.translatable("message.piratetoken.invalid_selection").withStyle(ChatFormatting.RED), true);
            return;
        }

        List<ItemStack> rewards = resolveValidatedRewards(msg.selectedItemIds, cfg, player);
        if (rewards == null) {
            player.displayClientMessage(Component.translatable("message.piratetoken.invalid_selection").withStyle(ChatFormatting.RED), true);
            return;
        }

        if (!consumeOneToken(player)) {
            player.displayClientMessage(Component.translatable("message.piratetoken.missing_token").withStyle(ChatFormatting.RED), true);
            return;
        }

        for (ItemStack reward : rewards) {
            giveSplitStacks(player, reward);
        }
        PirateTokenMod.LOGGER.info("[PirateToken] {} ({}) claimed {} in {} at {}",
                player.getGameProfile().getName(), player.getUUID(),
                rewards.stream().map(r -> r.getCount() + "x " + ForgeRegistries.ITEMS.getKey(r.getItem())).toList(),
                player.level().dimension().location(), player.blockPosition().toShortString());

        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.15f);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9f, 1.25f);
        player.displayClientMessage(Component.translatable("message.piratetoken.claimed").withStyle(ChatFormatting.GOLD), true);
    }

    private static List<ItemStack> resolveValidatedRewards(
            List<ResourceLocation> requestedIds,
            ConfigCache.Snapshot cfg,
            ServerPlayer player) {
        List<ItemStack> rewards = new ArrayList<>(requestedIds.size());
        for (ResourceLocation id : requestedIds) {
            if (!ForgeRegistries.ITEMS.containsKey(id)) {
                return null;
            }
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null || item == Items.AIR || !item.isEnabled(player.level().enabledFeatures())) {
                return null;
            }

            int count;
            if (cfg.selectionMode() == SelectionMode.ALL_ITEMS) {
                if (cfg.allItemsBlocklist().contains(id) || (cfg.blockSpawnEggs() && item instanceof SpawnEggItem)) {
                    return null;
                }
                int maxStack = new ItemStack(item).getMaxStackSize();
                count = Math.max(1, Math.min(cfg.allItemsDefaultCount(), maxStack));
            } else {
                PoolEntry matched = findPoolEntry(cfg.configuredPool(), id);
                if (matched == null) {
                    return null;
                }
                int min = matched.minCount();
                int max = matched.maxCount();
                count = (min == max) ? min : min + player.getRandom().nextInt(max - min + 1);
            }
            rewards.add(new ItemStack(item, count));
        }
        return rewards;
    }

    private static PoolEntry findPoolEntry(List<PoolEntry> pool, ResourceLocation id) {
        for (PoolEntry entry : pool) {
            if (entry.itemId().equals(id)) {
                return entry;
            }
        }
        return null;
    }

    private static void giveSplitStacks(ServerPlayer player, ItemStack stack) {
        int remaining = stack.getCount();
        int maxStack = Math.max(1, stack.getMaxStackSize());
        while (remaining > 0) {
            int give = Math.min(remaining, maxStack);
            ItemHandlerHelper.giveItemToPlayer(player, new ItemStack(stack.getItem(), give));
            remaining -= give;
        }
    }

    private static boolean consumeOneToken(ServerPlayer player) {
        Item tokenItem = ModItems.PIRATE_TOKEN.get();
        Inventory inv = player.getInventory();
        if (tryShrink(inv.getSelected(), tokenItem)
                || tryShrinkFromList(inv.offhand, tokenItem)
                || tryShrinkFromList(inv.items, tokenItem)) {
            inv.setChanged();
            player.inventoryMenu.broadcastChanges();
            return true;
        }
        return false;
    }

    private static boolean tryShrinkFromList(List<ItemStack> stacks, Item tokenItem) {
        for (ItemStack stack : stacks) {
            if (tryShrink(stack, tokenItem)) {
                return true;
            }
        }
        return false;
    }

    private static boolean tryShrink(ItemStack stack, Item tokenItem) {
        if (!stack.isEmpty() && stack.is(tokenItem)) {
            stack.shrink(1);
            return true;
        }
        return false;
    }
}
