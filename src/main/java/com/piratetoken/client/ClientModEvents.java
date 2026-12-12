package com.piratetoken.client;

import com.piratetoken.PirateTokenMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = PirateTokenMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientModEvents {
    private ClientModEvents() {
    }

    @SubscribeEvent
    public static void onRegisterGuiOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("pirate_token_reveal", (gui, guiGraphics, partialTick, screenWidth, screenHeight) ->
                TokenRevealManager.renderOverlay(guiGraphics, screenWidth, screenHeight, false));
    }
}
