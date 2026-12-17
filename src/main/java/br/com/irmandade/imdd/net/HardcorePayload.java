package br.com.irmandade.imdd.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Servidor -> cliente: este jogador está no modo Hardcore? (muda os corações para os de hardcore). */
public record HardcorePayload(boolean active) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HardcorePayload> TYPE = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("imdd", "hardcore"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HardcorePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, HardcorePayload::active, HardcorePayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return TYPE; }
}
