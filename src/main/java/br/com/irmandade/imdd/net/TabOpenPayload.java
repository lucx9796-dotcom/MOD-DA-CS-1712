package br.com.irmandade.imdd.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Servidor -> cliente (só ADM): abre a tela "Escolha o tab". current = id do tab em uso ("" = padrão). */
public record TabOpenPayload(String current) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<TabOpenPayload> TYPE = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("imdd", "tab_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TabOpenPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, TabOpenPayload::current, TabOpenPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return TYPE; }
}
