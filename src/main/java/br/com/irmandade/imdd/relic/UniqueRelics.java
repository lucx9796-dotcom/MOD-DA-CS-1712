package br.com.irmandade.imdd.relic;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.tab.TabText;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Relíquias ÚNICAS (Stomper e Warden): só existe uma cópia válida por vez.
 *
 * Cada vez que uma relíquia única é criada (prêmio do cofre/Warden ou cópia do menu /relics) ela recebe um número de
 * série novo e esse passa a ser o único válido. Cópias com outro número (ou sem número) são apagadas do inventário,
 * do baú do fim e do chão. O "/relics liberar" invalida a cópia atual, então a relíquia pode ser conquistada de novo
 * sem ficar duplicada.
 */
public final class UniqueRelics {
    /** Ids das relíquias únicas (acrescente aqui para tornar outra única). */
    public static final Set<String> UNIQUE = Set.of("stomper", "warden");
    private static final String SERIAL_KEY = "imdd_serial";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final Map<String, String> SERIALS = new HashMap<>();   // id -> número de série válido
    private static final List<ItemEntity> TO_DISCARD = new ArrayList<>();

    private UniqueRelics() {}

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> load());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ItemEntity ie && !isValid(ie.getItem())) TO_DISCARD.add(ie);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!TO_DISCARD.isEmpty()) { for (ItemEntity e : TO_DISCARD) e.discard(); TO_DISCARD.clear(); }
            if (server.getTickCount() % 20 != 0) return;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) sweep(p);
        });
    }

    // ---------------- série ----------------

    /** Dá um número de série novo a uma relíquia única (invalida as cópias antigas). Outras relíquias passam intactas. */
    public static ItemStack stamp(ItemStack stack, String id) {
        if (stack.isEmpty() || !UNIQUE.contains(id)) return stack;
        String serial = UUID.randomUUID().toString();
        CustomData old = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = old == null ? new CompoundTag() : old.copyTag();
        tag.putString(SERIAL_KEY, serial);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        SERIALS.put(id, serial);
        save();
        return stack;
    }

    /** Chamado pelo /relics liberar: a cópia atual deixa de valer. */
    public static void invalidate(String id) {
        if (SERIALS.remove(id) != null) save();
    }

    /** Relíquia comum ou única com o número de série atual. */
    public static boolean isValid(ItemStack stack) {
        String id = RelicRegistry.idOf(stack);
        if (!UNIQUE.contains(id)) return true;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        String serial = data == null ? "" : data.copyTag().getStringOr(SERIAL_KEY, "");
        return !serial.isEmpty() && serial.equals(SERIALS.get(id));
    }

    // ---------------- limpeza ----------------

    private static void sweep(ServerPlayer p) {
        int removed = clean(p.getInventory()) + clean(p.getEnderChestInventory());
        if (p.containerMenu != null && !isValid(p.containerMenu.getCarried())) {
            p.containerMenu.setCarried(ItemStack.EMPTY);
            removed++;
        }
        if (removed > 0) {
            p.sendSystemMessage(TabText.parse("&dECS &7» &cUma relíquia única que você tinha foi invalidada (só existe uma cópia)."));
        }
    }

    private static int clean(Container c) {
        int removed = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty() && !isValid(s)) { c.setItem(i, ItemStack.EMPTY); removed++; }
        }
        return removed;
    }

    // ---------------- persistência ----------------

    private static Path file() { return Expurgo.dir().resolve("unique_relics.json"); }

    private static void save() {
        try {
            JsonObject o = new JsonObject();
            SERIALS.forEach(o::addProperty);
            Files.writeString(file(), GSON.toJson(o));
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao salvar unique_relics.json", e);
        }
    }

    private static void load() {
        SERIALS.clear();
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            for (Map.Entry<String, JsonElement> e : o.entrySet()) SERIALS.put(e.getKey(), e.getValue().getAsString());
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao ler unique_relics.json", e);
        }
    }
}
