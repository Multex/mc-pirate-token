package com.piratetoken.network;

import com.piratetoken.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record S2CTokenFoundRevealPacket(double x, double y, double z) {
    public static void encode(S2CTokenFoundRevealPacket msg, FriendlyByteBuf buf) {
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
    }

    public static S2CTokenFoundRevealPacket decode(FriendlyByteBuf buf) {
        return new S2CTokenFoundRevealPacket(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(S2CTokenFoundRevealPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandler.handleTokenFoundReveal(msg)));
        ctx.setPacketHandled(true);
    }
}
