package com.piratetoken.registry;

import com.mojang.serialization.Codec;
import com.piratetoken.PirateTokenMod;
import com.piratetoken.loot.PirateTokenLootModifier;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModLootModifiers {
    public static final DeferredRegister<Codec<? extends IGlobalLootModifier>> LOOT_MODIFIERS =
            DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, PirateTokenMod.MOD_ID);

    public static final RegistryObject<Codec<? extends IGlobalLootModifier>> PIRATE_TOKEN_CHEST_LOOT =
            LOOT_MODIFIERS.register("pirate_token_chest_loot", PirateTokenLootModifier.CODEC);

    private ModLootModifiers() {
    }
}
