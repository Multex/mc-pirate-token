package com.piratetoken.registry;

import com.piratetoken.PirateTokenMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, PirateTokenMod.MOD_ID);

    public static final RegistryObject<SoundEvent> PIRATE_TOKEN_REVEAL = SOUND_EVENTS.register("pirate_token_reveal",
            () -> SoundEvent.createVariableRangeEvent(
                    ResourceLocation.fromNamespaceAndPath(PirateTokenMod.MOD_ID, "pirate_token_reveal")));

    private ModSounds() {
    }
}
