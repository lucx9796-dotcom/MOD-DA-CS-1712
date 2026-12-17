package br.com.irmandade.imdd.hardcore;

import br.com.irmandade.imdd.tab.TabText;
import br.com.irmandade.imdd.dynamic.DynamicState;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Temporada Hardcore (dinâmica "hardcore"): /hardcore vida <jogador> [quantidade] | reviver <jogador> | cabeca <jogador>
 *
 * /hardcore add <jogador>       -> só uma pessoa (ou vários, com @a, @a[team=...] etc.)
 * /hardcore todos               -> TODOS (online, offline e quem entrar depois)
 * /hardcore remover <jogador>   -> tira o jogador (quem morreu volta ao survival)
 * /hardcore remover todos       -> tira todo mundo
 * /hardcore lista               -> quem está no Hardcore e quem já morreu
 * /hardcore void on|off         -> liga/desliga o gatilho: destruir uma relíquia no void do The End ativa o Hardcore
 * /hardcore voidalvo jogador|todos -> o gatilho pega só quem destruiu (padrão) ou todos os online
 */
public final class HardcoreCommand {
    private HardcoreCommand() {}

    private static final String P = "&dECS &7» &f";

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("hardcore")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("add")
                        .then(Commands.argument("jogadores", EntityArgument.players()).executes(ctx -> {
                            Collection<ServerPlayer> t = EntityArgument.getPlayers(ctx, "jogadores");
                            return add(ctx.getSource(), t);
                        })))
                .then(Commands.literal("todos").executes(ctx -> {
                    int n = HardcoreState.addEveryone(ctx.getSource().getServer(), null);
                    ctx.getSource().sendSuccess(() -> TabText.parse(P + "&bTodos &fos jogadores (online, offline e quem entrar depois) estão no &cHardcore&f."), true);
                    return Math.max(1, n);
                }))
                .then(Commands.literal("remover")
                        .then(Commands.literal("todos").executes(ctx -> {
                            int n = HardcoreState.removeAll(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> TabText.parse(P + "Hardcore removido de &b" + n + " &fjogador(es)."), true);
                            return n;
                        }))
                        .then(Commands.argument("jogadores", EntityArgument.players()).executes(ctx -> {
                            int n = HardcoreState.remove(ctx.getSource().getServer(), EntityArgument.getPlayers(ctx, "jogadores"));
                            if (n == 0) {
                                ctx.getSource().sendFailure(TabText.parse(P + "Ninguém dessa seleção estava no Hardcore."));
                                return 0;
                            }
                            ctx.getSource().sendSuccess(() -> TabText.parse(P + "Hardcore removido de &b" + n + " &fjogador(es)."), true);
                            return n;
                        })))
                .then(Commands.literal("void")
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> TabText.parse(P + "Gatilho do void: " + (HardcoreState.isVoidTrigger() ? "&aON" : "&cOFF")
                                    + " &7| &fAlvo: &b" + (HardcoreState.isVoidAll() ? "todos" : "quem destruiu")), false);
                            return 1;
                        })
                        .then(Commands.literal("on").executes(ctx -> {
                            HardcoreState.setVoidTrigger(true);
                            ctx.getSource().sendSuccess(() -> TabText.parse(P + "Gatilho do void &aON&f: destruir uma relíquia no void do The End ativa o Hardcore."), true);
                            return 1;
                        }))
                        .then(Commands.literal("off").executes(ctx -> {
                            HardcoreState.setVoidTrigger(false);
                            ctx.getSource().sendSuccess(() -> TabText.parse(P + "Gatilho do void &cOFF&f: a relíquia no void não ativa mais o Hardcore."), true);
                            return 1;
                        })))
                .then(Commands.literal("voidalvo")
                        .then(Commands.literal("jogador").executes(ctx -> {
                            HardcoreState.setVoidAll(false);
                            ctx.getSource().sendSuccess(() -> TabText.parse(P + "Gatilho do void: só &bquem destruiu&f a relíquia entra no Hardcore."), true);
                            return 1;
                        }))
                        .then(Commands.literal("todos").executes(ctx -> {
                            HardcoreState.setVoidAll(true);
                            ctx.getSource().sendSuccess(() -> TabText.parse(P + "Gatilho do void: &btodos&f os jogadores online entram no Hardcore."), true);
                            return 1;
                        })))
                // ---- temporada Hardcore (dinâmica "hardcore") ----
                .then(Commands.literal("vida")
                        .requires(src -> DynamicState.is(DynamicState.HARDCORE))
                        .then(Commands.argument("jogador", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer t = EntityArgument.getPlayer(ctx, "jogador");
                                    ctx.getSource().sendSuccess(() -> TabText.parse(P + "&b" + t.getName().getString() + " &ftem &b"
                                            + HardcoreSeason.lives(t.getUUID()) + " &fvida(s)" + (HardcoreSeason.isDead(t.getUUID()) ? " &c(eliminado)" : "") + "&f."), false);
                                    return 1;
                                })
                                .then(Commands.argument("quantidade", IntegerArgumentType.integer(-100, 100)).executes(ctx -> {
                                    ServerPlayer t = EntityArgument.getPlayer(ctx, "jogador");
                                    int q = IntegerArgumentType.getInteger(ctx, "quantidade");
                                    int now = HardcoreSeason.addLives(t.getUUID(), q);
                                    ctx.getSource().sendSuccess(() -> TabText.parse(P + "&b" + t.getName().getString() + " &fagora tem &b" + now + " &fvida(s)."), true);
                                    t.sendSystemMessage(TabText.parse(P + (q >= 0 ? "&aVocê ganhou &b" + q + " &avida(s)" : "&cVocê perdeu &b" + (-q) + " &cvida(s)") + "&f. Vidas: &b" + now + "&f."));
                                    return 1;
                                }))))
                .then(Commands.literal("reviver")
                        .requires(src -> DynamicState.is(DynamicState.HARDCORE))
                        .then(Commands.argument("jogador", EntityArgument.player()).executes(ctx -> {
                            ServerPlayer t = EntityArgument.getPlayer(ctx, "jogador");
                            boolean ok = HardcoreSeason.revive(ctx.getSource().getServer(), t.getUUID(), t.level().dimension().identifier().toString(),
                                    t.getX(), t.getY(), t.getZ(), ctx.getSource().getTextName());
                            if (!ok) { ctx.getSource().sendFailure(TabText.parse(P + "Esse jogador não está eliminado.")); return 0; }
                            return 1;
                        })))
                .then(Commands.literal("cabeca")
                        .requires(src -> DynamicState.is(DynamicState.HARDCORE))
                        .then(Commands.argument("jogador", EntityArgument.player()).executes(ctx -> {
                            // nova cabeça (se a original foi perdida, ex.: void)
                            ServerPlayer t = EntityArgument.getPlayer(ctx, "jogador");
                            ServerPlayer adm = ctx.getSource().getPlayerOrException();
                            br.com.irmandade.imdd.ItemDrops.drop(adm, HardcoreSeason.makeHead(t.getName().getString(), t.getUUID()));
                            ctx.getSource().sendSuccess(() -> TabText.parse(P + "Cabeça de &b" + t.getName().getString() + " &fentregue."), true);
                            return 1;
                        })))
                .then(Commands.literal("lista").executes(ctx -> {
                    CommandSourceStack src = ctx.getSource();
                    if (HardcoreState.isEveryone()) {
                        src.sendSuccess(() -> TabText.parse(P + "&bTodos &festão no Hardcore (modo global)."), false);
                    }
                    if (HardcoreState.members().isEmpty()) {
                        if (HardcoreState.isEveryone()) return 1;
                        src.sendSuccess(() -> TabText.parse(P + "Ninguém está no Hardcore."), false);
                        return 1;
                    }
                    src.sendSuccess(() -> TabText.parse(P + "No Hardcore:"), false);
                    for (Map.Entry<UUID, String> e : HardcoreState.members().entrySet()) {
                        boolean dead = HardcoreState.dead().containsKey(e.getKey());
                        String line = "&7- &b" + e.getValue() + (dead ? " &c(morto)" : "");
                        src.sendSuccess(() -> TabText.parse(line), false);
                    }
                    return 1;
                })));
    }

    private static int add(CommandSourceStack src, Collection<ServerPlayer> targets) {
        int n = HardcoreState.add(src.getServer(), targets);
        if (n == 0) {
            src.sendFailure(TabText.parse(P + "Esses jogadores já estão no Hardcore."));
            return 0;
        }
        src.sendSuccess(() -> TabText.parse(P + "&b" + n + " &fjogador(es) agora no &cHardcore&f."), true);
        return n;
    }
}
