package br.com.irmandade.imdd.relic;

import br.com.irmandade.imdd.ItemDrops;
import br.com.irmandade.imdd.tab.TabText;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;

/**
 * Relíquia do Warden com "pity": quem mata 10 Wardens leva a relíquia (100%) no 11º.
 *
 * Só vale depois de "/relics liberar warden" (igual ao Stomper). Quem já passou de 10 antes da liberação leva no
 * próximo Warden que matar. Ao sair: registrada como entregue, o contador do ganhador zera e ela volta a ficar bloqueada.
 * A contagem fica em config/imdd/warden_kill_counts.json (conta sempre, mesmo antes da liberação).
 */
public final class WardenRelic {
    public static final String ID = "warden";
    /** Wardens mortos antes da garantia: no de número (KILLS_NEEDED + 1) a chance é 100%. */
    private static final int KILLS_NEEDED = 10;

    private static final PityStore STORE = new PityStore("warden_kill_counts.json");

    private WardenRelic() {}

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> STORE.load());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> STORE.save());
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!br.com.irmandade.imdd.dynamic.DynamicState.hasImddRelics() || entity.getType() != EntityTypes.WARDEN) return;
            Entity killer = source.getEntity();
            if (!(killer instanceof ServerPlayer sp)) return;

            int before = STORE.increment(sp.getUUID());
            if (before >= KILLS_NEEDED && RelicDelivery.isReleased(ID)) give(sp);
        });
    }

    /** /relics liberar warden: zera as mortes de Warden de todos os jogadores. */
    public static void resetCounts() { STORE.resetAll(); }

    private static void give(ServerPlayer p) {
        ItemStack relic = RelicRegistry.copyOf(ID);
        if (relic.isEmpty()) return;
        RelicDelivery.markDelivered(ID, p.getUUID());
        STORE.reset(p.getUUID());
        p.getInventory().add(relic);
        if (!relic.isEmpty()) ItemDrops.drop(p, relic);   // inventário cheio: cai no chão
        p.sendSystemMessage(TabText.parse("&dECS &7» &fO Warden deixou uma relíquia para você!"));
    }
}
