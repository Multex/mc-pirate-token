package com.piratetoken.item;

import com.piratetoken.config.ConfigCache;
import com.piratetoken.config.PirateTokenCommonConfig.SelectionMode;
import com.piratetoken.network.ModNetworking;
import com.piratetoken.network.S2COpenPirateShopPacket;
import com.piratetoken.session.TokenSessionManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

            spawnGoldenBurst(serverPlayer);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.15f);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9f, 1.3f);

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

    private static void spawnGoldenBurst(ServerPlayer player) {
        ServerLevel serverLevel = player.serverLevel();
        double x = player.getX();
        double y = player.getY() + 1.0;
        double z = player.getZ();

        serverLevel.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.GOLD_NUGGET)),
                x, y, z, 28, 0.35, 0.45, 0.35, 0.14);
        serverLevel.sendParticles(ParticleTypes.WAX_ON,
                x, y, z, 16, 0.5, 0.5, 0.5, 0.08);
        serverLevel.sendParticles(ParticleTypes.END_ROD,
                x, y, z, 12, 0.35, 0.45, 0.35, 0.1);
    }
}
