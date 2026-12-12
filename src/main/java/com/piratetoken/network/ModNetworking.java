package com.piratetoken.network;

import com.piratetoken.PirateTokenMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ModNetworking {
    private static final String PROTOCOL_VERSION = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(PirateTokenMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int nextPacketId = 0;

    private ModNetworking() {
    }

    public static void register() {
        CHANNEL.messageBuilder(S2COpenPirateShopPacket.class, nextPacketId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2COpenPirateShopPacket::encode)
                .decoder(S2COpenPirateShopPacket::decode)
                .consumerNetworkThread(S2COpenPirateShopPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SClaimRewardPacket.class, nextPacketId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SClaimRewardPacket::encode)
                .decoder(C2SClaimRewardPacket::decode)
                .consumerNetworkThread(C2SClaimRewardPacket::handle)
                .add();

        CHANNEL.messageBuilder(S2CTokenFoundRevealPacket.class, nextPacketId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CTokenFoundRevealPacket::encode)
                .decoder(S2CTokenFoundRevealPacket::decode)
                .consumerNetworkThread(S2CTokenFoundRevealPacket::handle)
                .add();
    }

    public static void sendToPlayer(Object packet, ServerPlayer player) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }
}
