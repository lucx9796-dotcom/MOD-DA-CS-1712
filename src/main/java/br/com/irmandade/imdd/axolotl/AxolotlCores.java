package br.com.irmandade.imdd.axolotl;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.dynamic.DynamicState;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.serialization.Codec;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.phys.AABB;

/** Cores extras do axolotl do próprio Minecraft: só um dado salvo no bicho, sem entidade nova. "" = cor original. */
public final class AxolotlCores {
    private AxolotlCores() {}

    public static final AttachmentType<String> COR = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(Imdd.MOD_ID, "cor_axolotl"),
            b -> b.persistent(Codec.STRING).syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all()));

    private static final Map<String, List<String>> CORES = Map.of(
            "lucy", List.of("lucy2", "lucy3", "lucy4"),
            "wild", List.of("wild2", "wild3", "wild4"),
            "gold", List.of("gold2", "gold3", "gold4", "gold5"),
            "cyan", List.of("cyan2", "cyan3", "cyan4", "cyan5", "cyan6", "cyan7", "cyan8"),
            "blue", List.of("ametista"));

    public static void init() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Axolotl a && !a.hasAttached(COR)) a.setAttached(COR, sortear(a));
        });
    }

    private static String sortear(Axolotl a) {
        List<String> lista = CORES.getOrDefault(a.getVariant().getSerializedName(), List.of());
        int i = a.getRandom().nextInt(lista.size() + 1); // a última opção é a cor original
        return i == lista.size() ? "" : lista.get(i);
    }

    /** /axolotlcor <nome|original>: pinta o axolotl mais próximo (até 8 blocos). */
    public static void register(CommandDispatcher<CommandSourceStack> d) {
        var cmd = Commands.literal("axolotlcor").requires(DynamicState.op());
        cmd.then(Commands.literal("original").executes(ctx -> pintar(ctx.getSource(), "")));
        CORES.values().forEach(l -> l.forEach(c ->
                cmd.then(Commands.literal(c).executes(ctx -> pintar(ctx.getSource(), c)))));
        d.register(cmd);
    }

    private static int pintar(CommandSourceStack src, String cor) {
        var pos = src.getPosition();
        var alvo = src.getLevel().getEntitiesOfClass(Axolotl.class, new AABB(pos, pos).inflate(8)).stream()
                .min(Comparator.comparingDouble(a -> a.distanceToSqr(pos)));
        if (alvo.isEmpty()) {
            src.sendFailure(Component.literal("Nenhum axolotl por perto."));
            return 0;
        }
        alvo.get().setAttached(COR, cor);
        src.sendSuccess(() -> Component.literal("Cor do axolotl alterada."), false);
        return 1;
    }
}
