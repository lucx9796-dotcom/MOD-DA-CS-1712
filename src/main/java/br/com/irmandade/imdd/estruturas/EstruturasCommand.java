package br.com.irmandade.imdd.estruturas;

import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.tab.TabText;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

/**
 * Comandos da dinâmica de estruturas (só existem com ela ativa):
 *  /ally add (jogador) | remove (nome) | lista     quem pode entrar na sua estrutura
 *  /estruturas set (jogador1) (jogador2) [raio]    OP: cria a estrutura da dupla onde o OP está
 *  /estruturas remover (nome)                      OP: apaga a estrutura da dupla desse jogador
 *  /estruturalista                                 mostra as duplas com estrutura
 */
public final class EstruturasCommand {
    private static final Predicate<CommandSourceStack> ACTIVE = src -> DynamicState.is(DynamicState.ESTRUTURAS);

    private EstruturasCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("ally").requires(ACTIVE)
                .then(Commands.literal("add")
                        .then(Commands.argument("jogador", EntityArgument.player()).executes(EstruturasCommand::allyAdd)))
                .then(Commands.literal("remove")
                        .then(Commands.argument("nome", StringArgumentType.word())
                                .suggests(EstruturasCommand::suggestAllies)
                                .executes(EstruturasCommand::allyRemove)))
                .then(Commands.literal("lista").executes(EstruturasCommand::allyList)));

        d.register(Commands.literal("estruturas").requires(DynamicState.op().and(ACTIVE))
                .then(Commands.literal("set")
                        .then(Commands.argument("jogador1", EntityArgument.player())
                                .then(Commands.argument("jogador2", EntityArgument.player())
                                        .executes(ctx -> set(ctx, Estruturas.DEFAULT_RADIUS))
                                        .then(Commands.argument("raio", IntegerArgumentType.integer(Estruturas.MIN_RADIUS, Estruturas.MAX_RADIUS))
                                                .executes(ctx -> set(ctx, IntegerArgumentType.getInteger(ctx, "raio")))))))
                .then(Commands.literal("remover")
                        .then(Commands.argument("nome", StringArgumentType.word())
                                .suggests(EstruturasCommand::suggestOwners)
                                .executes(EstruturasCommand::remover))));

        d.register(Commands.literal("estruturalista").requires(ACTIVE).executes(EstruturasCommand::lista));
    }

    // ---------- /ally ----------

    private static int allyAdd(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer me = ctx.getSource().getPlayerOrException();
        ServerPlayer target = EntityArgument.getPlayer(ctx, "jogador");
        if (target == me) return fail(ctx, "&cVocê não pode adicionar a si mesmo.");
        if (!Estruturas.addAlly(me, target)) return fail(ctx, "&e" + name(target) + " &cjá é seu aliado.");
        reply(ctx, "&e" + name(target) + " &fagora pode entrar na sua estrutura (mas não pode pegar itens).");
        target.sendSystemMessage(TabText.parse("&dECS &7» &e" + name(me) + " &fliberou a entrada na estrutura dele(a) para você."));
        return 1;
    }

    private static int allyRemove(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer me = ctx.getSource().getPlayerOrException();
        String n = StringArgumentType.getString(ctx, "nome");
        if (!Estruturas.removeAlly(me.getUUID(), n)) return fail(ctx, "&e" + n + " &cnão está na sua lista de aliados.");
        reply(ctx, "&e" + n + " &fnão pode mais entrar na sua estrutura.");
        return 1;
    }

    private static int allyList(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer me = ctx.getSource().getPlayerOrException();
        List<String> names = Estruturas.allyNames(me.getUUID());
        reply(ctx, names.isEmpty() ? "Você não tem aliados." : "Seus aliados: &e" + String.join("&f, &e", names));
        return names.size();
    }

    // ---------- /estruturas ----------

    private static int set(CommandContext<CommandSourceStack> ctx, int radius) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer adm = ctx.getSource().getPlayerOrException();
        ServerPlayer a = EntityArgument.getPlayer(ctx, "jogador1");
        ServerPlayer b = EntityArgument.getPlayer(ctx, "jogador2");
        if (a == b) return fail(ctx, "&cEscolha dois jogadores diferentes.");
        Estruturas.setStruct(a, b, (ServerLevel) adm.level(), adm.getX(), adm.getY(), adm.getZ(), radius);
        reply(ctx, "Estrutura de &e" + name(a) + " &f+ &e" + name(b) + " &fcriada aqui (raio &b" + radius + "&f).");
        return 1;
    }

    private static int remover(CommandContext<CommandSourceStack> ctx) {
        String n = StringArgumentType.getString(ctx, "nome");
        Estruturas.Struct s = Estruturas.removeStruct(n);
        if (s == null) return fail(ctx, "&cNenhuma estrutura de &e" + n + "&c.");
        reply(ctx, "Estrutura de &e" + Estruturas.nameOf(s.a) + " &f+ &e" + Estruturas.nameOf(s.b) + " &fremovida.");
        return 1;
    }

    // ---------- /estruturalista ----------

    private static int lista(CommandContext<CommandSourceStack> ctx) {
        List<Estruturas.Struct> all = Estruturas.list();
        if (all.isEmpty()) return fail(ctx, "&cNenhuma dupla tem estrutura ainda.");
        boolean showCoords = DynamicState.op().test(ctx.getSource());   // só OP vê onde ficam as estruturas
        reply(ctx, "&bEstruturas (&f" + all.size() + "&b):");
        for (Estruturas.Struct s : all) {
            String line = "&7- &e" + Estruturas.nameOf(s.a) + " &f+ &e" + Estruturas.nameOf(s.b);
            if (showCoords) line += " &7(" + s.dim + " " + s.x + " " + s.y + " " + s.z + ", raio " + s.radius + ")";
            final String out = line;
            ctx.getSource().sendSuccess(() -> TabText.parse(out), false);
        }
        return all.size();
    }

    // ---------- sugestões no tab ----------

    private static CompletableFuture<Suggestions> suggestAllies(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder b) {
        try {
            String prefix = b.getRemaining().toLowerCase(Locale.ROOT);
            for (String n : Estruturas.allyNames(ctx.getSource().getPlayerOrException().getUUID()))
                if (n.toLowerCase(Locale.ROOT).startsWith(prefix)) b.suggest(n);
        } catch (Exception ignored) {}
        return b.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestOwners(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder b) {
        String prefix = b.getRemaining().toLowerCase(Locale.ROOT);
        for (Estruturas.Struct s : Estruturas.list()) {
            for (String n : new String[]{Estruturas.nameOf(s.a), Estruturas.nameOf(s.b)})
                if (n.toLowerCase(Locale.ROOT).startsWith(prefix)) b.suggest(n);
        }
        return b.buildFuture();
    }

    // ---------- util ----------

    private static String name(ServerPlayer p) { return p.getName().getString(); }

    private static void reply(CommandContext<CommandSourceStack> ctx, String msg) {
        ctx.getSource().sendSuccess(() -> TabText.parse("&dECS &7» &f" + msg), false);
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String msg) {
        ctx.getSource().sendFailure(TabText.parse("&dECS &7» &f" + msg));
        return 0;
    }
}
