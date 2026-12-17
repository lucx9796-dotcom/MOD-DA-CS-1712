package br.com.irmandade.imdd.expurgo;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.Command;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * /expurgo parar (ou encerrar): termina o Dia do Expurgo na hora.
 * /expurgo proibir: ninguém consegue ativar o Expurgo (queimar nether star não faz nada).
 * /expurgo extender on|off: com o Expurgo ativo, queimar outra nether star soma (on) ou não soma (off) +24h.
 * /expurgo enderchestblock on|off: on = baú do fim bloqueado durante o Expurgo (padrão); off = baú liberado.
 * /expurgo npcspawn on|off: on = nasce NPC quando alguém sai durante o Expurgo (padrão); off = não nasce.
 * /expurgo player list|add <jogador>|remove <jogador>: lista de quem já ativou o Expurgo (cada pessoa só ativa 1 vez).
 * /expurgo permitir: volta a poder ativar. /expurgo status: mostra se está proibido e se está ativo.
 */
public final class ExpurgoCommand {
    private ExpurgoCommand() {}

    /** literal <nome> [on|off]; sem argumento mostra o estado. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> toggle(
            String name, String label, java.util.function.BooleanSupplier get,
            java.util.function.Consumer<Boolean> set, String onMsg, String offMsg) {
        return Commands.literal(name)
                .executes(ctx -> {
                    String msg = label + ": " + (get.getAsBoolean() ? "ON" : "OFF");
                    ctx.getSource().sendSuccess(() -> txt(msg), false);
                    return 1;
                })
                .then(Commands.literal("on").executes(ctx -> {
                    set.accept(true);
                    ctx.getSource().sendSuccess(() -> txt(onMsg), true);
                    return 1;
                }))
                .then(Commands.literal("off").executes(ctx -> {
                    set.accept(false);
                    ctx.getSource().sendSuccess(() -> txt(offMsg), true);
                    return 1;
                }));
    }

    private static Component txt(String s) { return Component.literal(Expurgo.txt(s)); }

    /** /expurgo (IMDD) e /caus (Itens Celestial) têm os mesmos subcomandos. */
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        register(dispatcher, "expurgo", br.com.irmandade.imdd.dynamic.DynamicState.imddOp());
        register(dispatcher, "caus", br.com.irmandade.imdd.dynamic.DynamicState.op()
                .and(src -> br.com.irmandade.imdd.dynamic.DynamicState.is(br.com.irmandade.imdd.dynamic.DynamicState.CELESTIAL)));
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher, String name, java.util.function.Predicate<CommandSourceStack> who) {
        Command<CommandSourceStack> stop = ctx -> {
            CommandSourceStack src = ctx.getSource();
            if (!Expurgo.isActive()) {
                src.sendFailure(txt("O Dia do Expurgo não está ativo."));
                return 0;
            }
            Expurgo.end(src.getServer());
            src.sendSuccess(() -> txt("Dia do Expurgo encerrado."), true);
            return 1;
        };
        dispatcher.register(Commands.literal(name)
                .requires(who)
                .then(Commands.literal("proibir").executes(ctx -> {
                    Expurgo.setBlocked(true);
                    ctx.getSource().sendSuccess(() -> txt("Dia do Expurgo proibido: ninguém consegue ativar. Se estiver ativo agora, use /expurgo parar."), true);
                    return 1;
                }))
                .then(Commands.literal("permitir").executes(ctx -> {
                    Expurgo.setBlocked(false);
                    ctx.getSource().sendSuccess(() -> txt("Dia do Expurgo permitido: queimar uma nether star volta a ativar."), true);
                    return 1;
                }))
                .then(Commands.literal("extender")
                        .executes(ctx -> {
                            String msg = "Estender o Dia do Expurgo: " + (Expurgo.isExtendAllowed() ? "ON" : "OFF");
                            ctx.getSource().sendSuccess(() -> txt(msg), false);
                            return 1;
                        })
                        .then(Commands.literal("on").executes(ctx -> {
                            Expurgo.setExtendAllowed(true);
                            ctx.getSource().sendSuccess(() -> txt("Extender ON: queimar outra nether star com o Expurgo ativo soma +24h."), true);
                            return 1;
                        }))
                        .then(Commands.literal("off").executes(ctx -> {
                            Expurgo.setExtendAllowed(false);
                            ctx.getSource().sendSuccess(() -> txt("Extender OFF: com o Expurgo ativo, queimar outra nether star não soma tempo."), true);
                            return 1;
                        })))
                .then(toggle("enderchestblock", "Bloqueio do baú do fim",
                        Expurgo::isEnderChestBlockEnabled, Expurgo::setEnderChestBlockEnabled,
                        "Bloqueio do baú do fim ON: o baú do fim fica bloqueado durante o Expurgo.",
                        "Bloqueio do baú do fim OFF: o baú do fim funciona durante o Expurgo."))
                .then(toggle("npcspawn", "Spawn de NPC",
                        Expurgo::isNpcSpawnEnabled, Expurgo::setNpcSpawnEnabled,
                        "Spawn de NPC ON: quem sair durante o Expurgo deixa um NPC.",
                        "Spawn de NPC OFF: quem sair durante o Expurgo não deixa NPC."))
                .then(Commands.literal("status").executes(ctx -> {
                    String msg = "Ativação: " + (Expurgo.isBlocked() ? "PROIBIDA" : "permitida")
                            + " | Bloqueio do baú do fim: " + (Expurgo.isEnderChestBlockEnabled() ? "ON" : "OFF")
                            + " | Spawn de NPC: " + (Expurgo.isNpcSpawnEnabled() ? "ON" : "OFF")
                            + " | Estender: " + (Expurgo.isExtendAllowed() ? "ON" : "OFF")
                            + " | Dia do Expurgo: " + (Expurgo.isActive() ? "ativo" : "inativo");
                    ctx.getSource().sendSuccess(() -> txt(msg), false);
                    return 1;
                }))
                .then(Commands.literal("player")
                        .then(Commands.literal("list").executes(ctx -> {
                            var map = Expurgo.activators();
                            String msg = map.isEmpty() ? "Ninguém ativou o Dia do Expurgo ainda."
                                    : "Quem já ativou o Expurgo (" + map.size() + "): " + String.join(", ", map.values());
                            ctx.getSource().sendSuccess(() -> txt(msg), false);
                            return map.size();
                        }))
                        .then(Commands.literal("add")
                                .then(Commands.argument("jogador", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                c.getSource().getServer().getPlayerList().getPlayers().stream().map(p -> p.getName().getString()).toList(), b))
                                        .executes(ctx -> {
                                            String nome = StringArgumentType.getString(ctx, "jogador");
                                            ServerPlayer p = ctx.getSource().getServer().getPlayerList().getPlayerByName(nome);
                                            if (p == null) {
                                                ctx.getSource().sendFailure(txt("O jogador precisa estar online para ser adicionado."));
                                                return 0;
                                            }
                                            if (Expurgo.hasActivated(p.getUUID())) {
                                                ctx.getSource().sendFailure(txt(p.getName().getString() + " já está na lista."));
                                                return 0;
                                            }
                                            Expurgo.addActivator(p.getUUID(), p.getName().getString());
                                            ctx.getSource().sendSuccess(() -> txt(p.getName().getString() + " não pode mais ativar o Dia do Expurgo."), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("jogador", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Expurgo.activators().values(), b))
                                        .executes(ctx -> {
                                            String nome = StringArgumentType.getString(ctx, "jogador");
                                            if (!Expurgo.removeActivator(nome)) {
                                                ctx.getSource().sendFailure(txt(nome + " não está na lista."));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(() -> txt(nome + " pode ativar o Dia do Expurgo de novo."), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("parar").executes(stop))
                .then(Commands.literal("encerrar").executes(stop)));
    }
}
