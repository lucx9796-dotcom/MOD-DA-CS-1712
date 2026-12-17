package br.com.irmandade.imdd.clava;

import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.tab.TabText;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/** /clava remover | liberar | status (só OP; vale em qualquer dinâmica). */
public final class ClavaCommand {
    private ClavaCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("clava").requires(DynamicState.op())
                .then(Commands.literal("remover").executes(ctx -> {
                    int[] r = ClavaState.enable(ctx.getSource().getServer());
                    reply(ctx.getSource(), "Clava e Núcleo Pesado removidos: &b" + r[0] + "&f item(ns) de jogadores e &b" + r[1]
                            + "&f no chão. Conquistas da Clava apagadas. Continua valendo até &e/clava liberar&f.");
                    return r[0] + r[1];
                }))
                .then(Commands.literal("liberar").executes(ctx -> {
                    ClavaState.disable();
                    reply(ctx.getSource(), "Clava e Núcleo Pesado liberados de novo (o que já foi apagado não volta).");
                    return 1;
                }))
                .then(Commands.literal("status").executes(ctx -> {
                    reply(ctx.getSource(), "Remoção da Clava: " + (ClavaState.isEnabled() ? "&aligada" : "&cdesligada") + "&f.");
                    return 1;
                })));
    }

    private static void reply(CommandSourceStack src, String msg) {
        src.sendSuccess(() -> TabText.parse("&dECS &7» &f" + msg), true);
    }
}
