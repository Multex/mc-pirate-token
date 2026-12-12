package com.piratetoken;

import com.mojang.logging.LogUtils;
import com.piratetoken.chest.DelayedChestOpenEvents;
import com.piratetoken.chest.DelayedChestOpenManager;
import com.piratetoken.command.PirateTokenCommand;
import com.piratetoken.config.ConfigCache;
import com.piratetoken.config.PirateTokenClientConfig;
import com.piratetoken.config.PirateTokenCommonConfig;
import com.piratetoken.network.ModNetworking;
import com.piratetoken.registry.ModItems;
import com.piratetoken.registry.ModLootModifiers;
import com.piratetoken.registry.ModSounds;
import com.piratetoken.session.TokenSessionManager;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(PirateTokenMod.MOD_ID)
public class PirateTokenMod {
    public static final String MOD_ID = "piratetoken";
    public static final Logger LOGGER = LogUtils.getLogger();

    public PirateTokenMod(FMLJavaModLoadingContext context) {
        IEventBus modEventBus = context.getModEventBus();

        ModItems.ITEMS.register(modEventBus);
        ModLootModifiers.LOOT_MODIFIERS.register(modEventBus);
        ModSounds.SOUND_EVENTS.register(modEventBus);

        context.registerConfig(ModConfig.Type.COMMON, PirateTokenCommonConfig.SPEC, "piratetoken-common.toml");
        // Client configs are only loaded on the physical client; registering on a server is a no-op.
        context.registerConfig(ModConfig.Type.CLIENT, PirateTokenClientConfig.SPEC, "piratetoken-client.toml");

        modEventBus.addListener(ConfigCache::onLoad);
        modEventBus.addListener(ConfigCache::onReload);
        modEventBus.addListener(this::commonSetup);
        modEventBus.addListener(this::addCreative);

        MinecraftForge.EVENT_BUS.addListener(this::onPlayerLogout);
        MinecraftForge.EVENT_BUS.addListener(this::onServerStopping);
        MinecraftForge.EVENT_BUS.addListener(DelayedChestOpenEvents::onRightClickBlock);
        MinecraftForge.EVENT_BUS.addListener(DelayedChestOpenEvents::onBreakBlock);
        MinecraftForge.EVENT_BUS.addListener(DelayedChestOpenEvents::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(PirateTokenCommand::register);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(ModNetworking::register);
        LOGGER.info("Pirate Token loaded");
    }

    private void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        TokenSessionManager.INSTANCE.clearPlayer(event.getEntity().getUUID());
        DelayedChestOpenManager.INSTANCE.clearPlayer(event.getEntity().getUUID());
    }

    private void onServerStopping(ServerStoppingEvent event) {
        TokenSessionManager.INSTANCE.clearAll();
        DelayedChestOpenManager.INSTANCE.clearAll();
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(ModItems.PIRATE_TOKEN);
        }
    }
}
