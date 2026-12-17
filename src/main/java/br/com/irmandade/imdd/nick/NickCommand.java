package br.com.irmandade.imdd.nick;

import br.com.irmandade.imdd.cs4.Cs4Disguise;
import br.com.irmandade.imdd.tab.TabText;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * /nick set (jogador) (nick)  |  /nick remove (jogador)  |  /nick random (jogador)
 * Igual ao Relógio Lendário, mas com qualquer nome. Só op.
 */
public final class NickCommand {
    private static final String PREFIX = "&dECS &7» &f";

    private NickCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("nick")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("set")
                        .then(Commands.argument("jogador", EntityArgument.player())
                                .then(Commands.argument("nick", StringArgumentType.word()).executes(ctx -> {
                                    ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
                                    String nick = StringArgumentType.getString(ctx, "nick");
                                    if (!NickState.isValid(nick)) {
                                        ctx.getSource().sendFailure(Component.literal("Nick inválido: use de 1 a 16 caracteres, sem espaços."));
                                        return 0;
                                    }
                                    return apply(ctx.getSource(), p, nick);
                                }))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("jogador", EntityArgument.player()).executes(ctx -> {
                            ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
                            String real = Cs4Disguise.originalOf(p).name();
                            if (!NickState.remove(p)) {
                                ctx.getSource().sendFailure(Component.literal(real + " não tem nick."));
                                return 0;
                            }
                            ctx.getSource().sendSuccess(() -> TabText.parse(PREFIX + "Nick de &e" + real + " &fremovido."), true);
                            p.sendSystemMessage(TabText.parse(PREFIX + "Seu nick voltou ao normal."));
                            return 1;
                        })))
                .then(Commands.literal("random")
                        .then(Commands.argument("jogador", EntityArgument.player()).executes(ctx -> {
                            ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
                            return apply(ctx.getSource(), p, NickState.random(ctx.getSource().getServer()));
                        }))));
    }

    private static int apply(CommandSourceStack src, ServerPlayer p, String nick) {
        String real = Cs4Disguise.originalOf(p).name();
        NickState.set(p, nick);
        src.sendSuccess(() -> TabText.parse(PREFIX + "&e" + real + " &fagora aparece como &b" + nick + "&f."), true);
        p.sendSystemMessage(TabText.parse(PREFIX + "Seu nick agora é &b" + nick + "&f."));
        return 1;
    }
}
