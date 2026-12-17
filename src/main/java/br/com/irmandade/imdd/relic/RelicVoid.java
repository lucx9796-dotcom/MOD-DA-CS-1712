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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Relíquias lendárias (CS4) e itens celestiais que caem no void:
 *  - quem JOGOU o item (Q) recebe de volta;
 *  - se o dono MORREU e o item caiu dele no void, vai para quem o matou (inclui quem o empurrou para o void:
 *    vale o último atacante); morte sem jogador (mob, queda, void sozinho) devolve ao próprio dono;
 *  - o item vai para o inventário; sem espaço, vai para o Ender Chest (com aviso); Ender Chest cheio, cai no chão.
 */
public final class RelicVoid {
    private record Mark(UUID victim, UUID killer) {}
    private record Pending(ServerLevel level, Vec3 pos, UUID victim, UUID killer) {}

    /** Drops de morte já identificados (a entidade some da memória sozinha quando é descartada). */
    private static final Map<ItemEntity, Mark> MARKS = new WeakHashMap<>();
    private static final List<Pending> PENDING = new ArrayList<>();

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
        ServerLivingEntityEvents.AFTER_DEATH.register(RelicVoid::onDeath);
        ServerTickEvents.END_SERVER_TICK.register(RelicVoid::markDrops);
    }

    private static void onDeath(net.minecraft.world.entity.LivingEntity entity, DamageSource source) {
        if (!(entity instanceof ServerPlayer victim) || !(victim.level() instanceof ServerLevel level)) return;
        ServerPlayer killer = null;
        if (source != null && source.getEntity() instanceof ServerPlayer k && k != victim) killer = k;
        else if (victim.getKillCredit() instanceof ServerPlayer k && k != victim) killer = k;   // empurrou para o void
        PENDING.add(new Pending(level, victim.position(), victim.getUUID(), killer == null ? null : killer.getUUID()));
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
