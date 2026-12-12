package com.piratetoken.loot;

import com.google.common.base.Suppliers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.piratetoken.chest.DelayedChestOpenManager;
import com.piratetoken.config.BlockFilterRule;
import com.piratetoken.config.ConfigCache;
import com.piratetoken.config.LootTableFilter;
import com.piratetoken.config.PirateTokenCommonConfig.DeliveryMode;
import com.piratetoken.network.ModNetworking;
import com.piratetoken.network.S2CTokenFoundRevealPacket;
import com.piratetoken.registry.ModItems;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

        Entity opener = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        Vec3 origin = context.getParamOrNull(LootContextParams.ORIGIN);
        // A breaker farther than the radius (quarries, remote-break mods) counts as no one; the nearest player check below decides.
        ServerPlayer recipient = isRealPlayer(opener) && (origin == null || opener.distanceToSqr(origin) <= UNATTENDED_RADIUS * UNATTENDED_RADIUS)
                ? (ServerPlayer) opener : null;
        ServerLevel level = context.getLevel();
        if (recipient == null && origin != null) {
            // TNT, creepers, pistons, hoppers, modded breakers: no breaker entity, so reveal to the nearest player.
            double best = UNATTENDED_RADIUS * UNATTENDED_RADIUS;
            for (ServerPlayer p : level.players()) {
                double d = p.distanceToSqr(origin);
                if (isRealPlayer(p) && d <= best) {
                    best = d;
                    recipient = p;
                }
            }
        }
        if (recipient == null) {
            // Nobody close enough to claim it: the token is lost rather than left for whoever wanders by.
            return generatedLoot;
        }

        DelayedChestOpenManager.INSTANCE.markTokenDropped();
        ItemStack token = new ItemStack(ModItems.PIRATE_TOKEN.get());
        if (cfg.deliveryMode() == DeliveryMode.DIRECT_TO_PLAYER) {
            ItemHandlerHelper.giveItemToPlayer(recipient, token);
        } else {
            generatedLoot.add(token);
        }

        Vec3 revealOrigin = origin != null ? origin : recipient.position().add(0.0, 1.0, 0.0);
        level.sendParticles(ParticleTypes.WAX_ON,
                revealOrigin.x, revealOrigin.y, revealOrigin.z, 16, 0.35, 0.35, 0.35, 0.08);
        level.sendParticles(ParticleTypes.END_ROD,
                revealOrigin.x, revealOrigin.y, revealOrigin.z, 12, 0.3, 0.35, 0.3, 0.09);
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.GOLD_NUGGET)),
                revealOrigin.x, revealOrigin.y, revealOrigin.z, 20, 0.3, 0.35, 0.3, 0.12);

        ModNetworking.sendToPlayer(
                new S2CTokenFoundRevealPacket(revealOrigin.x, revealOrigin.y, revealOrigin.z), recipient);
        return generatedLoot;
    }

    private static final double UNATTENDED_RADIUS = 10.0;

    private static boolean isRealPlayer(Entity e) {
        return e instanceof ServerPlayer p && !(p instanceof FakePlayer) && p.isAlive() && !p.isSpectator();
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
