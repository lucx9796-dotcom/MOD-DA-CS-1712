package br.com.irmandade.imdd.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Cliente -> servidor: o ADM clicou num tab na tela. O servidor confere se é ADM e se a CS 4 está ativa. */
public record TabChoosePayload(String id) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<TabChoosePayload> TYPE = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("imdd", "tab_choose"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TabChoosePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, TabChoosePayload::id, TabChoosePayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return TYPE; }
}
