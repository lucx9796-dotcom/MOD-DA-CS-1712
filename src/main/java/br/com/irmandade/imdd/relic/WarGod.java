package br.com.irmandade.imdd.relic;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.ItemDrops;
import br.com.irmandade.imdd.expurgo.Expurgo;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Relíquia do Deus da Guerra (peitoral de netherite).
 * Enquanto o peitoral estiver VESTIDO: a armadura atual (capacete, calça e botas) é guardada e substituída por uma
 * armadura de netherite com os melhores encantamentos (proteções nível 5 etc.), e o jogador ganha Força II e Velocidade II.
 * Ao tirar o peitoral (ou morrer) a armadura original volta. As peças da guerra são "travadas" no corpo: se saírem
 * do slot, são apagadas (não dá para guardar nem dropar).
 */
public final class WarGod {
    public static final String ID = "deus_da_guerra";
    private static final String PIECE_KEY = "imdd_war_piece";
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    // ---- encantamentos das peças (mude aqui) ----
    private static final String PROT = "protection:5,fire_protection:5,blast_protection:5,projectile_protection:5,thorns:5";
    private static final String HEAD_ENCH = PROT + ",respiration:3,aqua_affinity:1";
    private static final String LEGS_ENCH = PROT + ",swift_sneak:3";
    private static final String FEET_ENCH = PROT + ",feather_falling:5,depth_strider:3,soul_speed:3";
    private static final int STRENGTH_LEVEL = 1; // amplificador 1 = nível II
    private static final int SPEED_LEVEL = 1;    // amplificador 1 = nível II

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<UUID, Map<EquipmentSlot, ItemStack>> SAVED = new HashMap<>();
    private static final List<ItemEntity> TO_DISCARD = new ArrayList<>();
    private static final Map<EquipmentSlot, ItemStack> WAR = new EnumMap<>(EquipmentSlot.class);
    private static HolderLookup.Provider warFor = null;
    private static MinecraftServer server;

    private static final Holder<MobEffect> STRENGTH = effect("STRENGTH", "DAMAGE_BOOST");
    private static final Holder<MobEffect> SPEED = effect("SPEED", "MOVEMENT_SPEED");

    private WarGod() {}

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> { server = s; load(s); });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (!TO_DISCARD.isEmpty()) { for (ItemEntity e : TO_DISCARD) e.discard(); TO_DISCARD.clear(); }
            if (s.getTickCount() % 10 != 0) return;
            for (ServerPlayer p : s.getPlayerList().getPlayers()) tickPlayer(p);
        });
        // Morreu vestindo: a armadura original volta ANTES do drop (as peças da guerra nunca caem)
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer p && SAVED.containsKey(p.getUUID())) deactivate(p);
            return true;
        });
        // Peça da guerra solta no chão some
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ItemEntity ie && isWarPiece(ie.getItem())) TO_DISCARD.add(ie);
        });
    }

    // ---------------- lógica ----------------

    private static void tickPlayer(ServerPlayer p) {
        boolean worn = br.com.irmandade.imdd.dynamic.DynamicState.hasImddRelics() && RelicRegistry.is(p.getItemBySlot(EquipmentSlot.CHEST), ID);   // sem dinâmica: desativa e devolve a armadura original
        boolean active = SAVED.containsKey(p.getUUID());
        if (worn && !active) { SAVED.put(p.getUUID(), new EnumMap<>(EquipmentSlot.class)); lock(p); save(); }
        else if (!worn && active) deactivate(p);

        if (worn) {
            lock(p);
            if (STRENGTH != null) p.addEffect(new MobEffectInstance(STRENGTH, 220, STRENGTH_LEVEL, false, false, true));
            if (SPEED != null) p.addEffect(new MobEffectInstance(SPEED, 220, SPEED_LEVEL, false, false, true));
        }
        sweep(p, worn);
    }

    /** Garante que capacete/calça/botas sejam as peças da guerra; o que estava lá é guardado. */
    private static void lock(ServerPlayer p) {
        Map<EquipmentSlot, ItemStack> saved = SAVED.get(p.getUUID());
        if (saved == null) return;
        boolean changed = false;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack cur = p.getItemBySlot(slot);
            if (isWarPiece(cur)) continue;
            ItemStack war = war(slot);
            if (war.isEmpty()) continue; // item inválido: não mexe na armadura do jogador
            if (!cur.isEmpty()) {
                if (saved.containsKey(slot)) giveBack(p, cur.copy());   // já tinha uma guardada: devolve a nova
                else { saved.put(slot, cur.copy()); changed = true; }
            }
            p.setItemSlot(slot, war.copy());
        }
        if (changed) save();
    }

    private static void deactivate(ServerPlayer p) {
        Map<EquipmentSlot, ItemStack> saved = SAVED.remove(p.getUUID());
        if (saved == null) return;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack cur = p.getItemBySlot(slot);
            ItemStack original = saved.getOrDefault(slot, ItemStack.EMPTY);
            if (isWarPiece(cur) || cur.isEmpty()) {
                p.setItemSlot(slot, original);
            } else if (!original.isEmpty()) {
                giveBack(p, original);   // slot ocupado por outra coisa: devolve a armadura pelo inventário
            }
        }
        if (STRENGTH != null) p.removeEffect(STRENGTH);
        if (SPEED != null) p.removeEffect(SPEED);
        save();
    }

    private static void giveBack(ServerPlayer p, ItemStack stack) {
        if (stack.isEmpty()) return;
        p.getInventory().add(stack);
        if (!stack.isEmpty()) ItemDrops.drop(p, stack);
    }

    /** Apaga peças da guerra fora do corpo (inventário, mão secundária, cursor). */
    private static void sweep(ServerPlayer p, boolean worn) {
        for (int i = 0; i < 36; i++) {
            if (isWarPiece(p.getInventory().getItem(i))) p.getInventory().setItem(i, ItemStack.EMPTY);
        }
        if (isWarPiece(p.getOffhandItem())) p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        if (p.containerMenu != null && isWarPiece(p.containerMenu.getCarried())) p.containerMenu.setCarried(ItemStack.EMPTY);
        if (!worn) { // sem o peitoral, não pode sobrar nenhuma peça no corpo (ex.: arquivo de guardados perdido)
            for (EquipmentSlot slot : SLOTS) {
                if (isWarPiece(p.getItemBySlot(slot))) p.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
    }

    public static boolean isWarPiece(ItemStack s) {
        if (s == null || s.isEmpty()) return false;
        CustomData data = s.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains(PIECE_KEY);
    }

    // ---------------- as peças ----------------

    private static ItemStack war(EquipmentSlot slot) {
        HolderLookup.Provider lookup = RelicRegistry.lookup();
        if (lookup == null) return ItemStack.EMPTY;
        if (warFor != lookup) {
            WAR.clear();
            WAR.put(EquipmentSlot.HEAD, piece("netherite_helmet", "Elmo", HEAD_ENCH));
            WAR.put(EquipmentSlot.LEGS, piece("netherite_leggings", "Calça", LEGS_ENCH));
            WAR.put(EquipmentSlot.FEET, piece("netherite_boots", "Botas", FEET_ENCH));
            warFor = lookup;
        }
        return WAR.getOrDefault(slot, ItemStack.EMPTY);
    }

    /** Tenta com todos os encantamentos; se algum nome for inválido, cai só nas proteções (a peça nunca fica de fora). */
    private static ItemStack piece(String item, String nome, String enchants) {
        ItemStack st = build(item, nome, enchants);
        if (st.isEmpty() && !enchants.equals(PROT)) st = build(item, nome, PROT);
        return st;
    }

    private static ItemStack build(String item, String nome, String enchants) {
        return RelicRegistry.parseSpec(item + "[custom_data={" + PIECE_KEY + ":1b},"
                + "custom_name=[\"\",{\"text\":\"" + nome + " do Deus da Guerra\",\"bold\":true,\"color\":\"#b70101\"}],"
                + "enchantments={" + enchants + "},unbreakable={},"
                + "tooltip_display={hidden_components:[unbreakable]}]");
    }

    private static Holder<MobEffect> effect(String... names) {
        for (String n : names) {
            try {
                Object o = MobEffects.class.getField(n).get(null);
                if (o instanceof Holder<?> h) {
                    @SuppressWarnings("unchecked") Holder<MobEffect> r = (Holder<MobEffect>) h;
                    return r;
                }
            } catch (Exception ignored) {}
        }
        Imdd.LOGGER.error("Efeito {} não encontrado; Deus da Guerra ficará sem ele.", Arrays.toString(names));
        return null;
    }

    // ---------------- persistência (armadura guardada de quem está vestindo) ----------------

    private static Path file() { return Expurgo.dir().resolve("war_god_saved.json"); }

    private static String slotName(EquipmentSlot s) { return s == EquipmentSlot.HEAD ? "head" : s == EquipmentSlot.LEGS ? "legs" : "feet"; }

    private static void save() {
        if (server == null) return;
        try {
            RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
            JsonObject root = new JsonObject();
            for (Map.Entry<UUID, Map<EquipmentSlot, ItemStack>> e : SAVED.entrySet()) {
                JsonObject o = new JsonObject();
                for (Map.Entry<EquipmentSlot, ItemStack> it : e.getValue().entrySet()) {
                    if (it.getValue().isEmpty()) continue;
                    o.add(slotName(it.getKey()), ItemStack.CODEC.encodeStart(ops, it.getValue()).getOrThrow());
                }
                root.add(e.getKey().toString(), o);
            }
            Files.writeString(file(), GSON.toJson(root));
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao salvar war_god_saved.json", e);
        }
    }

    private static void load(MinecraftServer s) {
        SAVED.clear();
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, s.registryAccess());
            JsonObject root = GSON.fromJson(Files.readString(f), JsonObject.class);
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                Map<EquipmentSlot, ItemStack> map = new EnumMap<>(EquipmentSlot.class);
                for (EquipmentSlot slot : SLOTS) {
                    JsonElement j = e.getValue().getAsJsonObject().get(slotName(slot));
                    if (j == null) continue;
                    ItemStack st = ItemStack.CODEC.parse(ops, j).resultOrPartial(err -> Imdd.LOGGER.error("Item guardado inválido: {}", err)).orElse(ItemStack.EMPTY);
                    if (!st.isEmpty()) map.put(slot, st);
                }
                SAVED.put(UUID.fromString(e.getKey()), map);
            }
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao carregar war_god_saved.json", e);
        }
    }
}
