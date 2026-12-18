package br.com.irmandade.imdd.tab;

import br.com.irmandade.imdd.expurgo.TabList;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * /tab escolha [creative|eclipse|celestial|cosmo|guardians]   (só na CS 4) abre a tela de escolha do tab
 * /tab list | reset | reload
 * /tab header|footer add <texto> | set <linha> <texto> | insert <linha> <texto> | remove <linha> | clear
 */
public final class TabCommand {
    private TabCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("tab")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(section("header", TabConfig.HEADER))
                .then(section("footer", TabConfig.FOOTER))
                .then(Commands.literal("list").executes(ctx -> {
                    list(ctx.getSource(), "header", TabConfig.HEADER);
                    list(ctx.getSource(), "footer", TabConfig.FOOTER);
                    return 1;
                }))
                .then(escolha())
                .then(Commands.literal("reset").executes(ctx -> {
                    TabConfig.defaults();
                    return done(ctx.getSource(), "Tab restaurado para o padrão.");
                }))
                .then(Commands.literal("reload").executes(ctx -> {
                    TabConfig.load();
                    return done(ctx.getSource(), "Tab recarregado do arquivo tab.json.");
                })));
    }

    /** /tab escolha: tela de escolha (CS 4). Também aceita o id direto, para quem está sem o mod no cliente. */
    private static LiteralArgumentBuilder<CommandSourceStack> escolha() {
        LiteralArgumentBuilder<CommandSourceStack> c = Commands.literal("escolha").executes(ctx -> {
            CommandSourceStack src = ctx.getSource();
            if (!br.com.irmandade.imdd.dynamic.DynamicState.is(br.com.irmandade.imdd.dynamic.DynamicState.CS4)) {
                src.sendFailure(Component.literal("O /tab escolha só funciona na dinâmica CS 4."));
                return 0;
            }
            if (src.getEntity() instanceof ServerPlayer p) TabChoice.open(p);
            return 1;
        });
        for (String id : TabTheme.IDS) {
            c.then(Commands.literal(id).executes(ctx -> {
                CommandSourceStack src = ctx.getSource();
                if (!br.com.irmandade.imdd.dynamic.DynamicState.is(br.com.irmandade.imdd.dynamic.DynamicState.CS4)) {
                    src.sendFailure(Component.literal("O /tab escolha só funciona na dinâmica CS 4."));
                    return 0;
                }
                TabChoice.apply(src.getServer(), id, null);
                src.sendSuccess(() -> Component.literal("Tab alterado para " + TabTheme.label(id) + "."), false);
                return 1;
            }));
        }
        return c;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> section(String name, List<String> lines) {
        return Commands.literal(name)
                .then(Commands.literal("add")
                        .then(Commands.argument("texto", StringArgumentType.greedyString()).executes(ctx -> {
                            lines.add(StringArgumentType.getString(ctx, "texto"));
                            return done(ctx.getSource(), "Linha adicionada ao " + name + ".");
                        })))
                .then(Commands.literal("set")
                        .then(Commands.argument("linha", IntegerArgumentType.integer(1))
                                .then(Commands.argument("texto", StringArgumentType.greedyString()).executes(ctx -> {
                                    int n = IntegerArgumentType.getInteger(ctx, "linha");
                                    if (n > lines.size()) return error(ctx.getSource(), name, lines);
                                    lines.set(n - 1, StringArgumentType.getString(ctx, "texto"));
                                    return done(ctx.getSource(), "Linha " + n + " do " + name + " alterada.");
                                }))))
                .then(Commands.literal("insert")
                        .then(Commands.argument("linha", IntegerArgumentType.integer(1))
                                .then(Commands.argument("texto", StringArgumentType.greedyString()).executes(ctx -> {
                                    int n = IntegerArgumentType.getInteger(ctx, "linha");
                                    if (n > lines.size() + 1) return error(ctx.getSource(), name, lines);
                                    lines.add(n - 1, StringArgumentType.getString(ctx, "texto"));
                                    return done(ctx.getSource(), "Linha inserida na posição " + n + " do " + name + ".");
                                }))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("linha", IntegerArgumentType.integer(1)).executes(ctx -> {
                            int n = IntegerArgumentType.getInteger(ctx, "linha");
                            if (n > lines.size()) return error(ctx.getSource(), name, lines);
                            lines.remove(n - 1);
                            return done(ctx.getSource(), "Linha " + n + " removida do " + name + ".");
                        })))
                .then(Commands.literal("clear").executes(ctx -> {
                    lines.clear();
                    return done(ctx.getSource(), name + " limpo.");
                }));
    }

    private static int done(CommandSourceStack src, String msg) {
        TabConfig.save();
        TabList.updateAll(src.getServer());
        src.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    private static int error(CommandSourceStack src, String name, List<String> lines) {
        src.sendFailure(Component.literal("Linha inválida. O " + name + " tem " + lines.size() + " linha(s)."));
        return 0;
    }

    private static void list(CommandSourceStack src, String name, List<String> lines) {
        src.sendSuccess(() -> Component.literal("— " + name + " (" + lines.size() + ") —"), false);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int n = i + 1;
            src.sendSuccess(() -> Component.literal(n + ": " + line), false);
        }
    }
}
