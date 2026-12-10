package com.piratetoken.registry;

import com.piratetoken.PirateTokenMod;
import com.piratetoken.item.PirateTokenItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, PirateTokenMod.MOD_ID);

    public static final RegistryObject<Item> PIRATE_TOKEN = ITEMS.register("pirate_token",
            () -> new PirateTokenItem(new Item.Properties().rarity(Rarity.EPIC).stacksTo(16)));

    private ModItems() {
    }
}
