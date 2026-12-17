package br.com.irmandade.imdd.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Cliente -> servidor: o ADM clicou numa dinâmica na tela. O servidor confere se quem enviou é op. */
public record DynamicChoosePayload(String id) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<DynamicChoosePayload> TYPE = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("imdd", "dynamic_choose"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DynamicChoosePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, DynamicChoosePayload::id, DynamicChoosePayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return TYPE; }
}
