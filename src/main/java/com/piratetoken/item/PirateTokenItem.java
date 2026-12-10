package com.piratetoken.item;

import com.piratetoken.config.ConfigCache;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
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
        if (player.isSpectator() || !player.isAlive()) {
            return InteractionResultHolder.fail(stack);
        }
        if (!level.isClientSide) {
            int cooldown = ConfigCache.get().useCooldownTicks();
            if (cooldown > 0) {
                player.getCooldowns().addCooldown(this, cooldown);
            }
            // TODO(step 3): open the shop session over the network; the token is consumed there, not here.
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
