package com.piratetoken;

import com.mojang.logging.LogUtils;
import com.piratetoken.config.ConfigCache;
import com.piratetoken.config.PirateTokenClientConfig;
import com.piratetoken.config.PirateTokenCommonConfig;
import com.piratetoken.registry.ModItems;
import com.piratetoken.registry.ModLootModifiers;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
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

        context.registerConfig(ModConfig.Type.COMMON, PirateTokenCommonConfig.SPEC, "piratetoken-common.toml");
        // Client configs are only loaded on the physical client; registering on a server is a no-op.
        context.registerConfig(ModConfig.Type.CLIENT, PirateTokenClientConfig.SPEC, "piratetoken-client.toml");

        modEventBus.addListener(ConfigCache::onLoad);
        modEventBus.addListener(ConfigCache::onReload);
        modEventBus.addListener(this::commonSetup);
        modEventBus.addListener(this::addCreative);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("Pirate Token loaded");
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(ModItems.PIRATE_TOKEN);
        }
    }
}
