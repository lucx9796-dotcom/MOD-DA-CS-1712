package br.com.irmandade.imdd.tab;

import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.expurgo.TabList;
import br.com.irmandade.imdd.net.TabChoosePayload;
import br.com.irmandade.imdd.net.TabOpenPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** /tab escolha: na dinâmica CS 4 o ADM escolhe qual tab usar (tela igual à do /dinamica). */
public final class TabChoice {
    private TabChoice() {}

    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(TabChoosePayload.TYPE, (payload, context) -> {
            ServerPlayer p = context.player();
            MinecraftServer server = p.level().getServer();
            if (server == null || !DynamicState.isAdmin(p) || !DynamicState.is(DynamicState.CS4)) return;
            apply(server, payload.id(), p);
        });
    }

    /** Abre a tela; sem o mod no cliente, lista as opções no chat. */
    public static void open(ServerPlayer p) {
        if (ServerPlayNetworking.canSend(p, TabOpenPayload.TYPE)) {
            ServerPlayNetworking.send(p, new TabOpenPayload(TabConfig.THEME));
        } else {
            p.sendSystemMessage(TabText.parse("&dECS &7» &fEscolha o tab: &e/tab escolha <" + String.join("|", TabTheme.IDS) + ">"));
        }
    }

    /** Troca o tab e atualiza para todos. */
    public static boolean apply(MinecraftServer server, String id, ServerPlayer by) {
        if (!TabTheme.IDS.contains(id)) return false;
        TabConfig.THEME = id;
        TabConfig.save();
        TabList.updateAll(server);
        if (by != null) by.sendSystemMessage(TabText.parse("&dECS &7» &fTab alterado para &e" + TabTheme.label(id) + "&f."));
        return true;
    }
}
