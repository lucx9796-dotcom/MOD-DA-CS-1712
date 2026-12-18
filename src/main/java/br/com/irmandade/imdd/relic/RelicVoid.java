package br.com.irmandade.imdd.relic;

import br.com.irmandade.imdd.ItemDrops;
import br.com.irmandade.imdd.celestial.CelestialItems;
import br.com.irmandade.imdd.cs4.Cs4Relics;
import br.com.irmandade.imdd.tab.TabText;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Relíquias lendárias (CS4) e itens celestiais que caem no void:
 *  - quem JOGOU o item (Q) recebe de volta;
 *  - se o dono MORREU e o item caiu dele no void, vai para quem o atingiu nos ÚLTIMOS 30 SEGUNDOS (mesmo que a
 *    mensagem de morte não cite o jogador); se ninguém o atingiu nesse tempo, volta para o próprio dono;
 *  - o item vai para o inventário; sem espaço, vai para o Ender Chest (com aviso); Ender Chest cheio, cai no chão.
 */
public final class RelicVoid {
    private record Mark(UUID victim, UUID killer) {}
    private record Pending(ServerLevel level, Vec3 pos, UUID victim, UUID killer) {}

    /** Drops de morte já identificados (a entidade some da memória sozinha quando é descartada). */
    private static final Map<ItemEntity, Mark> MARKS = new WeakHashMap<>();
    private static final List<Pending> PENDING = new ArrayList<>();

    /** Janela em que o último golpe de um jogador ainda conta para a morte: 30 segundos (600 ticks). */
    private static final int HIT_WINDOW_TICKS = 30 * 20;
    private record Hit(UUID attacker, int tick) {}
    /** Último jogador que atingiu cada jogador (vítima -> atacante + momento do golpe). */
    private static final Map<UUID, Hit> LAST_HIT = new HashMap<>();

    private RelicVoid() {}

    /** Último dono do item no chão: quem jogou; drop de morte = quem morreu. null se não dá para saber. */
    public static UUID ownerOf(ItemEntity item) {
        if (item.getOwner() != null) return item.getOwner().getUUID();
        Mark m = MARKS.get(item);
        return m == null ? null : m.victim();
    }

    public static boolean isTracked(ItemStack s) {
        return Cs4Relics.isRelic(s) || !CelestialItems.idOf(s).isEmpty();
    }

    public static void init() {
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> onDamage(entity, source));
        ServerLivingEntityEvents.AFTER_DEATH.register(RelicVoid::onDeath);
        ServerTickEvents.END_SERVER_TICK.register(RelicVoid::markDrops);
    }

    /** Guarda quem atingiu o jogador por último (corpo a corpo, flecha, tridente etc.: vale o dono do projétil). */
    private static void onDamage(net.minecraft.world.entity.LivingEntity entity, DamageSource source) {
        if (!(entity instanceof ServerPlayer victim) || source == null) return;
        if (source.getEntity() instanceof ServerPlayer attacker && attacker != victim && victim.level().getServer() != null) {
            LAST_HIT.put(victim.getUUID(), new Hit(attacker.getUUID(), victim.level().getServer().getTickCount()));
        }
    }

    /** Atacante dos últimos 30 segundos, ou null se ninguém atingiu a vítima nesse tempo. */
    private static UUID recentAttacker(ServerPlayer victim) {
        Hit h = LAST_HIT.remove(victim.getUUID());
        if (h == null || victim.level().getServer() == null) return null;
        return victim.level().getServer().getTickCount() - h.tick() <= HIT_WINDOW_TICKS ? h.attacker() : null;
    }

    private static void onDeath(net.minecraft.world.entity.LivingEntity entity, DamageSource source) {
        if (!(entity instanceof ServerPlayer victim) || !(victim.level() instanceof ServerLevel level)) return;
        UUID killer = null;
        if (source != null && source.getEntity() instanceof ServerPlayer k && k != victim) killer = k.getUUID();
        if (killer == null) killer = recentAttacker(victim);                       // qualquer golpe nos últimos 30 s
        else LAST_HIT.remove(victim.getUUID());
        PENDING.add(new Pending(level, victim.position(), victim.getUUID(), killer));
    }

    /** No fim do tick da morte os drops já existem: marca as relíquias que caíram do morto. */
    private static void markDrops(MinecraftServer server) {
        if (PENDING.isEmpty()) return;
        for (Pending p : PENDING) {
            AABB box = new AABB(p.pos().x - 5, p.pos().y - 5, p.pos().z - 5, p.pos().x + 5, p.pos().y + 5, p.pos().z + 5);
            for (ItemEntity e : p.level().getEntitiesOfClass(ItemEntity.class, box)) {
                if (e.tickCount <= 3 && e.getOwner() == null && isTracked(e.getItem())) {
                    MARKS.put(e, new Mark(p.victim(), p.killer()));
                }
            }
        }
        PENDING.clear();
    }

    /**
     * Chamado quando o item está no void. Devolve true se entregou (e descartou o item);
     * false = ninguém a quem entregar, o chamador usa o comportamento antigo (jogador mais próximo).
     */
    public static boolean handleVoid(ServerLevel level, ItemEntity item) {
        MinecraftServer server = level.getServer();
        ServerPlayer to = null;
        boolean fromKill = false;
        Mark mark = MARKS.get(item);
        if (mark != null) {
            if (mark.killer() != null) { to = alive(server, mark.killer()); fromKill = to != null; }
            if (to == null) to = alive(server, mark.victim());
        } else if (item.getOwner() instanceof ServerPlayer thrower) {
            to = alive(server, thrower.getUUID());
        }
        if (to == null) return false;

        ItemStack stack = item.getItem().copy();
        MARKS.remove(item);
        item.discard();
        give(to, stack, fromKill);
        return true;
    }

    private static ServerPlayer alive(MinecraftServer server, UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        return p != null && p.isAlive() && !p.isRemoved() ? p : null;
    }

    private static void give(ServerPlayer to, ItemStack stack, boolean fromKill) {
        String name = stack.getHoverName().getString();
        String prefix = "&dECS &7» &f";
        ItemStack rest = stack.copy();
        to.getInventory().add(rest);
        if (rest.isEmpty()) {
            to.sendSystemMessage(TabText.parse(prefix + (fromKill
                    ? "&e" + name + " &fcaiu no void e foi para o seu &binventário&f."
                    : "&e" + name + " &fcaiu no void e voltou para o seu &binventário&f.")));
            return;
        }
        ItemStack left = to.getEnderChestInventory().addItem(rest);
        if (left.isEmpty()) {
            to.sendSystemMessage(TabText.parse(prefix + "Seu inventário está cheio: &e" + name
                    + " &fcaiu no void e foi para o seu &dEnder Chest&f."));
        } else {
            ItemDrops.drop(to, left);
            to.sendSystemMessage(TabText.parse(prefix + "Inventário e Ender Chest cheios: &e" + name
                    + " &fcaiu no void e foi largada aos seus pés."));
        }
    }
}
