package com.piratetoken.client;

import com.piratetoken.config.PirateTokenClientConfig;
import com.piratetoken.network.S2COpenPirateShopPacket;
import com.piratetoken.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

public final class ClientPacketHandler {
    private ClientPacketHandler() {
    }

    public static void handleOpenShop(S2COpenPirateShopPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (PirateTokenClientConfig.ANIMATION_ENABLED.get()
                && PirateTokenClientConfig.PLAY_VANILLA_TOTEM_POP.get()
                && !PirateTokenClientConfig.SKIP_TO_SHOP_DIRECTLY.get()) {
            mc.gameRenderer.displayItemActivation(new ItemStack(ModItems.PIRATE_TOKEN.get()));
        }
        mc.setScreen(new PirateShopScreen(msg));
    }
}
