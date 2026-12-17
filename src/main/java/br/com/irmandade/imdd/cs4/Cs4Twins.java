package br.com.irmandade.imdd.cs4;

import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.mixin.TotemAccessor;
import br.com.irmandade.imdd.tab.TabText;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Capacete Lendário dos Gêmeos (CS4): dois jogadores com o capacete equipado ficam ligados:
 * se um morre (ou gasta o totem), o outro leva o mesmo golpe fatal. Dano e cura NÃO são compartilhados.
 *
 * Regras:
 *  - O par se forma por ordem de quem equipou: 1º com 2º, 3º com 4º... Com número ímpar, o último espera um parceiro.
 *  - Pares já formados não mudam quando entra mais gente; se um tira o capacete / sai / está em creativo ou espectador,
 *    o elo se desfaz e o outro volta a esperar.
 *  - Cada um tem a própria vida; só o golpe fatal passa. Quem tem totem se salva, quem não tem morre.
 *  - A Respiração Aquática 2 do capacete está em Cs4Effects.
 */
public final class Cs4Twins {
    private static final Set<UUID> ORDER = new LinkedHashSet<>();     // quem usa o capacete, na ordem em que equipou
    private static final Map<UUID, UUID> PAIR = new HashMap<>();      // nos dois sentidos: A->B e B->A

    private static boolean passing;

    private Cs4Twins() {}

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(Cs4Twins::tick);

        // Morte de um passa para o outro (só o totem do próprio parceiro salva ele)
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(entity instanceof ServerPlayer p)) return;
            onFatal(p, source);
            UUID partnerId = PAIR.remove(p.getUUID());   // quem morreu sai do par
            if (partnerId != null) PAIR.remove(partnerId);
        });
    }

    /**
     * Golpe fatal em um gêmeo (morreu OU gastou o totem): o parceiro leva o mesmo golpe.
     * Com totem ele gasta o totem e sobrevive; sem totem, morre. Também chamado pelo TotemTwinMixin.
     */
    public static void onFatal(ServerPlayer p, DamageSource source) {
        if (passing || !DynamicState.isCs4()) return;
        UUID partnerId = PAIR.get(p.getUUID());
        if (partnerId == null) return;
        ServerPlayer partner = ((ServerLevel) p.level()).getServer().getPlayerList().getPlayer(partnerId);
        if (partner == null || !partner.isAlive()) return;
        passing = true;   // o golpe repassado não volta para quem começou
        try {
            partner.getCombatTracker().recordDamage(source, partner.getHealth());   // sem isto a mensagem sairia só "morreu"
            partner.setHealth(0.0f);
            if (!((TotemAccessor) partner).imdd$checkTotem(source)) partner.die(source);
        } finally {
            passing = false;
        }
    }

    private static boolean eligible(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !p.isCreative()
                && Cs4Relics.is(p.getItemBySlot(EquipmentSlot.HEAD), Cs4Relics.CAPACETE);
    }

    private static void tick(MinecraftServer server) {
        if (!DynamicState.isCs4()) {
            if (!ORDER.isEmpty() || !PAIR.isEmpty()) { ORDER.clear(); PAIR.clear(); }
            return;
        }
        Map<UUID, ServerPlayer> wearers = new LinkedHashMap<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (eligible(p)) wearers.put(p.getUUID(), p);

        ORDER.retainAll(wearers.keySet());   // saiu: perde a vez
        ORDER.addAll(wearers.keySet());      // novos entram no fim da fila

        // desfaz os elos quebrados
        for (Iterator<Map.Entry<UUID, UUID>> it = PAIR.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, UUID> e = it.next();
            if (wearers.containsKey(e.getKey()) && wearers.containsKey(e.getValue())) continue;
            ServerPlayer stayed = wearers.get(e.getKey());
            it.remove();
            if (stayed != null) stayed.sendSystemMessage(TabText.parse("&dECS &7» &fO elo dos gêmeos foi desfeito. Você espera um novo parceiro."));
        }

        // forma pares novos entre quem está sem parceiro (ordem de chegada)
        UUID waiting = null;
        for (UUID id : ORDER) {
            if (PAIR.containsKey(id)) continue;
            if (waiting == null) { waiting = id; continue; }
            form(wearers.get(waiting), wearers.get(id));
            waiting = null;
        }

    }

    private static void form(ServerPlayer a, ServerPlayer b) {
        PAIR.put(a.getUUID(), b.getUUID());
        PAIR.put(b.getUUID(), a.getUUID());
        a.sendSystemMessage(TabText.parse("&dECS &7» &fVocê e &e" + b.getName().getString() + " &festão ligados: se um morrer, o outro morre!"));
        b.sendSystemMessage(TabText.parse("&dECS &7» &fVocê e &e" + a.getName().getString() + " &festão ligados: se um morrer, o outro morre!"));
    }
}
