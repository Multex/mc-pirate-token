package com.piratetoken.loot;

import com.google.common.base.Suppliers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.piratetoken.config.BlockFilterRule;
import com.piratetoken.config.ConfigCache;
import com.piratetoken.config.LootTableFilter;
import com.piratetoken.config.PirateTokenCommonConfig.DeliveryMode;
import com.piratetoken.registry.ModItems;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Supplier;

/**
 * Adds a Pirate Token to chest loot. Works for vanilla, Quark and Lootr containers because all of
 * them generate through the queried loot table; Lootr rolls per player, so each player rolls once.
 */
public class PirateTokenLootModifier extends LootModifier {
    public static final Supplier<Codec<PirateTokenLootModifier>> CODEC = Suppliers.memoize(() ->
            RecordCodecBuilder.create(inst -> codecStart(inst).apply(inst, PirateTokenLootModifier::new)));

    public PirateTokenLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        ConfigCache.Snapshot cfg = ConfigCache.get();
        if (cfg.dropChance() <= 0.0) {
            return generatedLoot;
        }
        if (!LootTableFilter.isAllowed(context.getQueriedLootTableId(), cfg.lootTableAllowlist(), cfg.lootTableBlocklist())) {
            return generatedLoot;
        }
        if (!passesBlockFilter(context, cfg)) {
            return generatedLoot;
        }
        if (context.getRandom().nextDouble() >= cfg.dropChance()) {
            return generatedLoot;
        }

        ItemStack token = new ItemStack(ModItems.PIRATE_TOKEN.get());
        Entity opener = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        if (cfg.deliveryMode() == DeliveryMode.DIRECT_TO_PLAYER
                && opener instanceof ServerPlayer sp && !(sp instanceof FakePlayer) && sp.isAlive()) {
            ItemHandlerHelper.giveItemToPlayer(sp, token);
        } else {
            generatedLoot.add(token);
        }
        return generatedLoot;
    }

    // Only real container blocks are filtered; minecart/boat origins (rail, air, water) have no block entity.
    private static boolean passesBlockFilter(LootContext context, ConfigCache.Snapshot cfg) {
        if (cfg.blockAllowlist().isEmpty() && cfg.blockBlocklist().isEmpty()) {
            return true;
        }
        Vec3 origin = context.getParamOrNull(LootContextParams.ORIGIN);
        if (origin == null) {
            return true;
        }
        ServerLevel level = context.getLevel();
        BlockPos pos = BlockPos.containing(origin);
        if (!level.isLoaded(pos) || level.getBlockEntity(pos) == null) {
            return true;
        }
        BlockState state = level.getBlockState(pos);
        return BlockFilterRule.isAllowed(ForgeRegistries.BLOCKS.getKey(state.getBlock()),
                tag -> state.is(TagKey.create(Registries.BLOCK, tag)),
                cfg.blockAllowlist(), cfg.blockBlocklist());
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC.get();
    }
}
