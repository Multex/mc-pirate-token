package com.piratetoken.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.piratetoken.PirateTokenMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraftforge.event.RegisterCommandsEvent;

public final class PirateTokenCommand {
    private static final ResourceLocation DEFAULT_LOOT_TABLE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "chests/simple_dungeon");

    private PirateTokenCommand() {
    }

    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal(PirateTokenMod.MOD_ID)
                .then(Commands.literal("spawnchest")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> spawnChest(ctx.getSource(), DEFAULT_LOOT_TABLE))
                        .then(Commands.argument("lootTable", ResourceLocationArgument.id())
                                .executes(ctx -> spawnChest(ctx.getSource(),
                                        ResourceLocationArgument.getId(ctx, "lootTable"))))));
    }

    private static int spawnChest(CommandSourceStack src, ResourceLocation lootTable) {
        try {
            ServerPlayer player = src.getPlayerOrException();
            ServerLevel level = player.serverLevel();
            BlockPos front = player.blockPosition().relative(player.getDirection(), 2);
            BlockPos pos = level.getBlockState(front).canBeReplaced() ? front : player.blockPosition();
            level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState()
                    .setValue(ChestBlock.FACING, player.getDirection().getOpposite()));
            if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container) {
                container.setLootTable(lootTable, level.random.nextLong());
            }
            src.sendSuccess(() -> Component.literal("Spawned loot chest at " + pos.getX() + " " + pos.getY()
                    + " " + pos.getZ() + " with table " + lootTable), true);
            return 1;
        } catch (CommandSyntaxException e) {
            src.sendFailure(Component.literal("This command must be run by a player."));
            return 0;
        }
    }
}
