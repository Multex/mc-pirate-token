package com.piratetoken.item;

import com.piratetoken.config.ConfigCache;
import com.piratetoken.config.PirateTokenCommonConfig.SelectionMode;
import com.piratetoken.network.ModNetworking;
import com.piratetoken.network.S2COpenPirateShopPacket;
import com.piratetoken.session.TokenSessionManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class PirateTokenItem extends Item {
    public PirateTokenItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.piratetoken.pirate_token.desc").withStyle(ChatFormatting.GOLD));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSpectator() || !player.isAlive() || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            ConfigCache.Snapshot cfg = ConfigCache.get();
            int cooldown = cfg.useCooldownTicks();
            if (cooldown > 0) {
                serverPlayer.getCooldowns().addCooldown(this, cooldown);
            }

            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55f, 1.35f);

            TokenSessionManager.TokenSession session = TokenSessionManager.INSTANCE.openSession(
                    serverPlayer.getUUID(), serverPlayer.server.getTickCount(), cfg.sessionTimeoutTicks());

            boolean isAllItems = cfg.selectionMode() == SelectionMode.ALL_ITEMS;
            S2COpenPirateShopPacket packet = new S2COpenPirateShopPacket(
                    session.sessionId(),
                    cfg.selectionMode(),
                    cfg.picksPerToken(),
                    cfg.allItemsDefaultCount(),
                    cfg.blockSpawnEggs(),
                    isAllItems ? List.copyOf(cfg.allItemsBlocklist()) : List.of(),
                    isAllItems ? List.of() : cfg.configuredPool()
            );
            ModNetworking.sendToPlayer(packet, serverPlayer);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
