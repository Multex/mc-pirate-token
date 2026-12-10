package com.piratetoken.network;

import com.piratetoken.client.ClientPacketHandler;
import com.piratetoken.config.PirateTokenCommonConfig.SelectionMode;
import com.piratetoken.config.PoolEntry;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public record S2COpenPirateShopPacket(
        UUID sessionId,
        SelectionMode selectionMode,
        int picksAllowed,
        int allItemsDefaultCount,
        boolean blockSpawnEggs,
        List<ResourceLocation> blocklist,
        List<PoolEntry> poolEntries
) {
    private static final int MAX_LIST_SIZE = 16384;

    public S2COpenPirateShopPacket {
        blocklist = List.copyOf(blocklist);
        poolEntries = List.copyOf(poolEntries);
    }

    public static void encode(S2COpenPirateShopPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.sessionId);
        buf.writeEnum(msg.selectionMode);
        buf.writeVarInt(msg.picksAllowed);
        buf.writeVarInt(msg.allItemsDefaultCount);
        buf.writeBoolean(msg.blockSpawnEggs);

        buf.writeVarInt(msg.blocklist.size());
        for (ResourceLocation id : msg.blocklist) {
            buf.writeResourceLocation(id);
        }

        buf.writeVarInt(msg.poolEntries.size());
        for (PoolEntry entry : msg.poolEntries) {
            buf.writeResourceLocation(entry.itemId());
            buf.writeVarInt(entry.minCount());
            buf.writeVarInt(entry.maxCount());
            buf.writeVarInt(entry.weight());
        }
    }

    public static S2COpenPirateShopPacket decode(FriendlyByteBuf buf) {
        UUID sessionId = buf.readUUID();
        SelectionMode mode = buf.readEnum(SelectionMode.class);
        int picksAllowed = buf.readVarInt();
        int allItemsDefaultCount = buf.readVarInt();
        boolean blockSpawnEggs = buf.readBoolean();

        int blocklistSize = buf.readVarInt();
        if (blocklistSize < 0 || blocklistSize > MAX_LIST_SIZE) {
            throw new DecoderException("Invalid blocklist size: " + blocklistSize);
        }
        List<ResourceLocation> blocklist = new ArrayList<>(blocklistSize);
        for (int i = 0; i < blocklistSize; i++) {
            blocklist.add(buf.readResourceLocation());
        }

        int poolSize = buf.readVarInt();
        if (poolSize < 0 || poolSize > MAX_LIST_SIZE) {
            throw new DecoderException("Invalid poolEntries size: " + poolSize);
        }
        List<PoolEntry> poolEntries = new ArrayList<>(poolSize);
        for (int i = 0; i < poolSize; i++) {
            ResourceLocation id = buf.readResourceLocation();
            int min = buf.readVarInt();
            int max = buf.readVarInt();
            int weight = buf.readVarInt();
            poolEntries.add(new PoolEntry(id, min, max, weight));
        }

        return new S2COpenPirateShopPacket(sessionId, mode, picksAllowed, allItemsDefaultCount, blockSpawnEggs, blocklist, poolEntries);
    }

    public static void handle(S2COpenPirateShopPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandler.handleOpenShop(msg)));
        ctx.setPacketHandled(true);
    }
}
