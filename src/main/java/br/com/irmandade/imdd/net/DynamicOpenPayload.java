package br.com.irmandade.imdd.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Servidor -> cliente (só para ADMs): abre (show = true) ou fecha (show = false) a tela "Dinamicas".
 * current = id da dinâmica ativa ("" se o servidor ainda não escolheu uma).
 */
public record DynamicOpenPayload(String current, boolean show) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<DynamicOpenPayload> TYPE = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("imdd", "dynamic_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DynamicOpenPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, DynamicOpenPayload::current, ByteBufCodecs.BOOL, DynamicOpenPayload::show, DynamicOpenPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return TYPE; }
}
