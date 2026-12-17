package br.com.irmandade.imdd.cs4;

import br.com.irmandade.imdd.dynamic.DynamicState;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Relíquias CS4 passivas (parte 2): Batata do Bobo, Espada do Caçador, Bota Lendária, Pena Lendária, Lampião Lendário e (efeito) Capacete dos Gêmeos.
 * Os efeitos são efeitos NORMAIS (ícone e partículas visíveis, não "de beacon").
 * Nível N do pedido = amplificador N-1 (slowness 5 = amp 4...). Todos os números estão nas constantes abaixo.
 */
public final class Cs4Effects {
    // ---- Batata do Bobo: lentidão enquanto estiver em QUALQUER slot do inventário ----
    private static final int BATATA_AMP = 4;                 // lentidão 5

    // ---- Espada do Caçador: na mão, Bad Omen 6 por 4s (renova enquanto segurar) ----
    private static final int ESPADA_AMP = 5, ESPADA_TICKS = 4 * 20;

    // ---- Bota Lendária: equipada, após 15 ticks, Speed 5 por 5s em loop ----
    private static final int BOTA_DELAY = 15, BOTA_AMP = 4, BOTA_TICKS = 5 * 20;

    // ---- Pena Lendária: na mão principal ou secundária, após 13 ticks, Levitação 15 por 3s ----
    private static final int PENA_DELAY = 13, PENA_AMP = 14, PENA_TICKS = 3 * 20;
    /** true = renova a levitação enquanto segurar a pena (voo contínuo); false = só uma vez a cada vez que pegar. */
    private static final boolean PENA_LOOP = true;

    // ---- Lampião Lendário: Invisibilidade 11. Armadura/itens da mão somem na hora (cliente), 10 ticks depois some o jogador;
    //      ao tirar da mão a armadura volta na hora e o efeito acaba 10 ticks depois. ----
    private static final int LAMP_DELAY = 10, LAMP_AMP = 10;

    // ---- Capacete dos Gêmeos: equipado, Respiração Aquática 2 por 4s em loop (a vida compartilhada está em Cs4Twins) ----
    private static final int CAPACETE_AMP = 1, CAPACETE_TICKS = 4 * 20;

    private static final Map<String, Map<UUID, Integer>> START = new HashMap<>();   // desde quando a condição vale
    private static final Map<String, Set<UUID>> GRANTED = new HashMap<>();          // quem recebeu o efeito de cada relíquia
    private static final Map<UUID, Integer> LAMP_END = new HashMap<>();

    private Cs4Effects() {}

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!DynamicState.cs4Abilities()) {
                if (!START.isEmpty() || !GRANTED.isEmpty() || !LAMP_END.isEmpty()) { START.clear(); GRANTED.clear(); LAMP_END.clear(); }
                return;
            }
            int tick = server.getTickCount();
            for (ServerPlayer p : server.getPlayerList().getPlayers()) tickPlayer(p, tick);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.getPlayer().getUUID();
            START.values().forEach(m -> m.remove(id));
            GRANTED.values().forEach(s -> s.remove(id));
            LAMP_END.remove(id);
        });
    }

    private static void tickPlayer(ServerPlayer p, int tick) {
        ItemStack main = p.getMainHandItem(), off = p.getOffhandItem();

        // Batata: qualquer slot (hotbar, mochila, mão secundária). Varre o inventário só a cada 10 ticks.
        if (tick % 10 == 0) {
            boolean has = false;
            for (int i = 0; i < p.getInventory().getContainerSize() && !has; i++) has = Cs4Relics.is(p.getInventory().getItem(i), Cs4Relics.BATATA);
            grant(p, "batata", has, MobEffects.SLOWNESS, BATATA_AMP, 100, 60);
        }

        // Espada: só na mão principal. Não ativa por cima de Raid Omen/Trial Omen (o Bad Omen já virou raide).
        boolean sword = Cs4Relics.is(main, Cs4Relics.ESPADA);
        boolean omenBusy = p.hasEffect(MobEffects.RAID_OMEN) || p.hasEffect(MobEffects.TRIAL_OMEN);
        grant(p, "espada", sword && !omenBusy, MobEffects.BAD_OMEN, ESPADA_AMP, ESPADA_TICKS, 0);

        // Bota: equipada há 15+ ticks
        boolean boots = Cs4Relics.is(p.getItemBySlot(EquipmentSlot.FEET), Cs4Relics.BOTA);
        grant(p, "bota", held("bota", p, boots, tick, BOTA_DELAY), MobEffects.SPEED, BOTA_AMP, BOTA_TICKS, 0);

        // Capacete dos Gêmeos: Respiração Aquática 2 em loop
        grant(p, "capacete", Cs4Relics.is(p.getItemBySlot(EquipmentSlot.HEAD), Cs4Relics.CAPACETE), MobEffects.WATER_BREATHING, CAPACETE_AMP, CAPACETE_TICKS, 0);

        // Pena: em qualquer mão há 13+ ticks
        boolean feather = Cs4Relics.is(main, Cs4Relics.PENA) || Cs4Relics.is(off, Cs4Relics.PENA);
        boolean featherOn = held("pena", p, feather, tick, PENA_DELAY);
        boolean featherDone = !PENA_LOOP && featherOn && GRANTED.getOrDefault("pena", Set.of()).contains(p.getUUID());   // sem loop: já recebeu nesta pegada
        if (!featherDone) grant(p, "pena", featherOn, MobEffects.LEVITATION, PENA_AMP, PENA_TICKS, 0);

        lamp(p, tick, Cs4Relics.is(main, Cs4Relics.LAMPIAO) || Cs4Relics.is(off, Cs4Relics.LAMPIAO));
    }

    // ---------------- Lampião ----------------

    private static void lamp(ServerPlayer p, int tick, boolean equipped) {
        UUID id = p.getUUID();
        Map<UUID, Integer> start = START.computeIfAbsent("lampiao", k -> new HashMap<>());
        if (equipped) {
            LAMP_END.remove(id);
            Integer s = start.get(id);
            if (s == null) start.put(id, tick);                                   // armadura e itens somem já (cliente)
            else if (tick - s >= LAMP_DELAY) grant(p, "lampiao", true, MobEffects.INVISIBILITY, LAMP_AMP, 220, 100);   // 10 ticks depois: o jogador some
        } else if (start.remove(id) != null) {
            LAMP_END.put(id, tick + LAMP_DELAY);                                  // armadura volta já; o efeito acaba em 10 ticks
        }
        Integer end = LAMP_END.get(id);
        if (end != null && tick >= end) {
            LAMP_END.remove(id);
            grant(p, "lampiao", false, MobEffects.INVISIBILITY, LAMP_AMP, 0, 0);
        }
    }

    // ---------------- utilitários ----------------

    /** true quando a condição vale há pelo menos {@code delay} ticks seguidos. */
    private static boolean held(String key, ServerPlayer p, boolean cond, int tick, int delay) {
        Map<UUID, Integer> m = START.computeIfAbsent(key, k -> new HashMap<>());
        if (!cond) { m.remove(p.getUUID()); return false; }
        int since = m.computeIfAbsent(p.getUUID(), k -> tick);
        return tick - since >= delay;
    }

    /**
     * Mantém o efeito enquanto {@code active}. Só renova quando não há o efeito, ele é mais fraco ou falta menos que
     * {@code refreshBelow} ticks (0 = só quando acaba: "loop"). Ao parar, remove o efeito se for o nosso (mesmo nível).
     */
    private static void grant(ServerPlayer p, String key, boolean active, Holder<MobEffect> effect, int amp, int ticks, int refreshBelow) {
        Set<UUID> set = GRANTED.computeIfAbsent(key, k -> new HashSet<>());
        MobEffectInstance cur = p.getEffect(effect);
        if (active) {
            if (cur == null || cur.getAmplifier() < amp || cur.getDuration() <= refreshBelow) {
                boolean particles = !key.equals("lampiao");   // o Lampião não solta partícula
                p.addEffect(new MobEffectInstance(effect, ticks, amp, false, particles, true));
            }
            set.add(p.getUUID());
        } else if (set.remove(p.getUUID()) && cur != null && cur.getAmplifier() == amp) {
            p.removeEffect(effect);
        }
    }
}
