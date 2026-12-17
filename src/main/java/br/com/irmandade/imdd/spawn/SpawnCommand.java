package br.com.irmandade.imdd.spawn;

import br.com.irmandade.imdd.tab.TabText;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;

/** /spawn, /spawnold; /player spawn set|get e /player spawnold set|get <jogador> [0-1000] (só op). */
public final class SpawnCommand {
    private SpawnCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("spawn").executes(ctx -> SpawnState.useSpawn(ctx.getSource().getPlayerOrException())));
        d.register(Commands.literal("spawnold").executes(ctx -> SpawnState.useOld(ctx.getSource().getPlayerOrException())));

        d.register(Commands.literal("player")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("spawn")
                        .then(Commands.literal("set")
                                .then(Commands.argument("jogadores", EntityArgument.players())
                                        .then(Commands.argument("quantidade", IntegerArgumentType.integer(0, SpawnState.MAX_SPAWNS))
                                                .executes(ctx -> {
                                                    Collection<ServerPlayer> t = EntityArgument.getPlayers(ctx, "jogadores");
                                                    int n = IntegerArgumentType.getInteger(ctx, "quantidade");
                                                    for (ServerPlayer p : t) {
                                                        SpawnState.set(p.getUUID(), n);
                                                        p.sendSystemMessage(TabText.parse("&dECS &7» &fAgora você tem &b" + n + "&f spawn(s)."));
                                                    }
                                                    ctx.getSource().sendSuccess(() -> TabText.parse("&dECS &7» &fSpawns de &b" + t.size()
                                                            + "&f jogador(es) definidos para &b" + n + "&f."), false);
                                                    return t.size();
                                                }))))
                        .then(Commands.literal("get")
                                .then(Commands.argument("jogador", EntityArgument.player()).executes(ctx -> {
                                    ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
                                    int n = SpawnState.get(p.getUUID());
                                    ctx.getSource().sendSuccess(() -> TabText.parse("&dECS &7» &b" + p.getName().getString()
                                            + "&f tem &b" + n + "&f spawn(s)."), false);
                                    return n;
                                }))))
                .then(Commands.literal("spawnold")
                        .then(Commands.literal("set")
                                .then(Commands.argument("jogadores", EntityArgument.players())
                                        .then(Commands.argument("quantidade", IntegerArgumentType.integer(0, SpawnState.MAX_SPAWNS))
                                                .executes(ctx -> {
                                                    Collection<ServerPlayer> t = EntityArgument.getPlayers(ctx, "jogadores");
                                                    int n = IntegerArgumentType.getInteger(ctx, "quantidade");
                                                    for (ServerPlayer p : t) {
                                                        SpawnState.setOld(p.getUUID(), n);
                                                        p.sendSystemMessage(TabText.parse("&dECS &7» &fAgora você tem &b" + n + "&f uso(s) do /spawnold."));
                                                    }
                                                    ctx.getSource().sendSuccess(() -> TabText.parse("&dECS &7» &fUsos do /spawnold de &b" + t.size()
                                                            + "&f jogador(es) definidos para &b" + n + "&f."), false);
                                                    return t.size();
                                                }))))
                        .then(Commands.literal("get")
                                .then(Commands.argument("jogador", EntityArgument.player()).executes(ctx -> {
                                    ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
                                    int n = SpawnState.getOld(p.getUUID());
                                    ctx.getSource().sendSuccess(() -> TabText.parse("&dECS &7» &b" + p.getName().getString()
                                            + "&f tem &b" + n + "&f uso(s) do /spawnold."), false);
                                    return n;
                                })))));
    }
}
