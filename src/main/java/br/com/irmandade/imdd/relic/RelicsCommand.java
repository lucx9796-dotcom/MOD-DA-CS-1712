package br.com.irmandade.imdd.relic;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

public final class RelicsCommand {
    private RelicsCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("relics")
                // Só operadores (nível 2). Para liberar a todos, remova a linha abaixo.
                .requires(br.com.irmandade.imdd.dynamic.DynamicState.relicsOp())
                .executes(ctx -> {
                    ServerPlayer who = ctx.getSource().getPlayerOrException();
                    // CS4: 18 slots, relíquias lendárias. Com IMDD + CS4 juntas, o /relics abre a da CS4; a do IMDD é /relics imdd
                    if (br.com.irmandade.imdd.dynamic.DynamicState.celestialItems()) br.com.irmandade.imdd.celestial.CelestialMenu.open(who);
                    else if (br.com.irmandade.imdd.dynamic.DynamicState.isCs4()) br.com.irmandade.imdd.cs4.Cs4Menu.open(who);
                    else RelicsMenu.open(who);
                    return 1;
                })
                .then(Commands.literal("imdd")
                        .requires(br.com.irmandade.imdd.dynamic.DynamicState.imddOp())
                        .executes(ctx -> { RelicsMenu.open(ctx.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("cs4")
                        .requires(br.com.irmandade.imdd.dynamic.DynamicState.op().and(src -> br.com.irmandade.imdd.dynamic.DynamicState.isCs4()))
                        .executes(ctx -> { br.com.irmandade.imdd.cs4.Cs4Menu.open(ctx.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("entregues").requires(br.com.irmandade.imdd.dynamic.DynamicState.imddOp()).executes(ctx -> {
                    CommandSourceStack src = ctx.getSource();
                    for (String id : RelicRegistry.ids()) {
                        String owner = RelicDelivery.delivered().get(id);
                        String status;
                        if (owner != null) {
                            ServerPlayer online = src.getServer().getPlayerList().getPlayer(UUID.fromString(owner));
                            status = "entregue a " + (online != null ? online.getName().getString() : owner);
                        } else if (RelicDelivery.isReleased(id)) {
                            status = id.equals(StomperVault.ID) ? "liberada (pode sair nos cofres)" : "liberada";
                        } else if (RelicDelivery.EXCLUDED.contains(id)) {
                            status = "conquista especial (não é entregue)";
                        } else {
                            status = "livre";
                        }
                        String line = id + ": " + status;
                        src.sendSuccess(() -> Component.literal(line), false);
                    }
                    return 1;
                }))
                .then(Commands.literal("sortear").requires(br.com.irmandade.imdd.dynamic.DynamicState.imddOp()).executes(ctx -> {
                    // novo sorteio para todos (útil na CS4, onde não há Dia do Expurgo para refazer o sorteio depois de relíquias destruídas)
                    br.com.irmandade.imdd.hardcore.RelicPurge.purgeAll(ctx.getSource().getServer());   // apaga as atuais (sem duplicar)
                    RelicDelivery.redrawAll(ctx.getSource().getServer(), br.com.irmandade.imdd.tab.TabText.parse("&dECS &7» &fAs relíquias foram &asorteadas de novo&f: todos receberam uma no baú do fim!"));
                    ctx.getSource().sendSuccess(() -> Component.literal("Novo sorteio feito: relíquias entregues no baú do fim (offline recebem ao entrar)."), true);
                    return 1;
                }))
                .then(Commands.literal("liberar").requires(br.com.irmandade.imdd.dynamic.DynamicState.imddOp())
                        .then(Commands.argument("id", StringArgumentType.word()).executes(ctx -> {
                            String id = StringArgumentType.getString(ctx, "id");
                            if (!RelicRegistry.ids().contains(id)) {
                                ctx.getSource().sendFailure(Component.literal("Relíquia '" + id + "' não existe. Use /relics entregues para ver os ids."));
                                return 0;
                            }
                            RelicDelivery.release(id);
                            String msg = id.equals(StomperVault.ID)
                                    ? "Relíquia 'stomper' liberada: aberturas de cofres zeradas; sai na 101ª abertura de cada jogador. A cópia antiga foi invalidada."
                                    : id.equals(WardenRelic.ID)
                                    ? "Relíquia 'warden' liberada: mortes de Warden zeradas; sai no 11º Warden de cada jogador. A cópia antiga foi invalidada."
                                    : "Relíquia '" + id + "' liberada.";
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), true);
                            return 1;
                        }))));
    }
}