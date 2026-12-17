package br.com.irmandade.imdd.dynamic;

import br.com.irmandade.imdd.tab.TabText;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * /dinamica                       abre a tela de escolha (ou mostra a dinâmica atual se não houver cliente com o mod)
 * /dinamica status                mostra a dinâmica atual (ou as juntadas)
 * /dinamica imdd                  relíquias + Dia do Expurgo
 * /dinamica cs4 (ou cs)           relíquias lendárias, sem eventos (sem Dia do Expurgo)
 * /dinamica imdd1 | imdd2 | imdd4 | cs1 | cs3 | cs5   demais temporadas
 * /dinamica juntar <a> <b> [...]  junta 2 ou mais dinâmicas numa nova (ex.: /dinamica juntar cs4 cs3).
 *                                 Substitui o que estava ativo; para separar, escolha uma só (ex.: /dinamica cs4).
 */
public final class DynamicCommand {
    private DynamicCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("dinamica")
                .requires(DynamicState.op())
                .executes(ctx -> menu(ctx))
                .then(Commands.literal("status").executes(ctx -> status(ctx)))
                .then(Commands.literal("juntar")
                        .executes(ctx -> usage(ctx))
                        .then(Commands.argument("dinamicas", StringArgumentType.greedyString())
                                .suggests(DynamicCommand::suggestIds)
                                .executes(ctx -> merge(ctx, StringArgumentType.getString(ctx, "dinamicas")))));
        for (String id : DynamicState.ALL) {
            root.then(Commands.literal(id).executes(ctx -> change(ctx, id)));
        }
        root.then(Commands.literal("cs").executes(ctx -> change(ctx, DynamicState.CS4)));   // apelido antigo da CS 4
        dispatcher.register(root);
    }

    private static int status(CommandContext<CommandSourceStack> ctx) {
        String cur = DynamicState.current();
        String msg = "&dECS &7» &fDinâmica atual: &e" + DynamicState.label(cur)
                + (cur == null ? " &7(escolha com /dinamica imdd ou /dinamica cs)" : DynamicState.isMerged() ? " &7(juntadas)" : "");
        ctx.getSource().sendSuccess(() -> TabText.parse(msg), false);
        return 1;
    }

    private static int menu(CommandContext<CommandSourceStack> ctx) {
        status(ctx);
        if (ctx.getSource().getEntity() instanceof ServerPlayer p) DynamicState.sendOpen(p, false);
        return 1;
    }

    private static int change(CommandContext<CommandSourceStack> ctx, String id) {
        CommandSourceStack src = ctx.getSource();
        if (DynamicState.isOnly(id)) {
            src.sendFailure(Component.literal("A dinâmica " + DynamicState.label(id) + " já está ativa."));
            return 0;
        }
        DynamicState.switchTo(src.getServer(), id, src.getTextName());
        return 1;
    }

    private static int usage(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendFailure(Component.literal("Use: /dinamica juntar <dinâmica> <dinâmica> [...]  (ex.: /dinamica juntar cs4 cs3). Disponíveis: " + String.join(", ", DynamicState.ALL)));
        return 0;
    }

    /** /dinamica juntar cs4 cs3: as dinâmicas listadas passam a valer juntas, como uma dinâmica nova. */
    private static int merge(CommandContext<CommandSourceStack> ctx, String raw) {
        CommandSourceStack src = ctx.getSource();
        List<String> ids = new ArrayList<>();
        for (String token : raw.trim().split("\\s+")) {
            if (token.isEmpty()) continue;
            String id = DynamicState.resolve(token);
            if (id == null) {
                src.sendFailure(Component.literal("Dinâmica '" + token + "' não existe. Disponíveis: " + String.join(", ", DynamicState.ALL)));
                return 0;
            }
            if (!ids.contains(id)) ids.add(id);   // repetida (ex.: cs e cs4) conta uma vez
        }
        if (ids.size() < 2) {
            src.sendFailure(Component.literal("Informe pelo menos 2 dinâmicas diferentes. Ex.: /dinamica juntar cs4 cs3"));
            return 0;
        }
        if (!DynamicState.switchTo(src.getServer(), ids, src.getTextName())) {
            src.sendFailure(Component.literal("Essas dinâmicas já estão juntas: " + DynamicState.label(DynamicState.current()) + "."));
            return 0;
        }
        return 1;
    }

    /** Sugere os ids no tab para a última palavra digitada (vale para cada dinâmica da lista). */
    private static CompletableFuture<Suggestions> suggestIds(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        String remaining = builder.getRemaining();
        int space = remaining.lastIndexOf(' ');
        SuggestionsBuilder word = builder.createOffset(builder.getStart() + space + 1);
        String prefix = remaining.substring(space + 1).toLowerCase(Locale.ROOT);
        for (String id : DynamicState.ALL) if (id.startsWith(prefix)) word.suggest(id);
        return word.buildFuture();
    }
}
