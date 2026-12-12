package com.piratetoken.client;

import com.piratetoken.network.S2COpenPirateShopPacket;
import com.piratetoken.network.S2CTokenFoundRevealPacket;
import net.minecraft.client.Minecraft;

public final class ClientPacketHandler {
    private ClientPacketHandler() {
    }

    public static void handleOpenShop(S2COpenPirateShopPacket msg) {
        Minecraft.getInstance().setScreen(new PirateShopScreen(msg));
    }

    public static void handleTokenFoundReveal(S2CTokenFoundRevealPacket msg) {
        TokenRevealManager.startReveal(msg.x(), msg.y(), msg.z());
    }
}
