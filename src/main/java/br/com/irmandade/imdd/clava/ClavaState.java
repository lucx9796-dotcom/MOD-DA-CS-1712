package br.com.irmandade.imdd.clava;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.tab.TabText;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * /clava remover: tira a Clava (mace) e o Núcleo Pesado (heavy core) do servidor de vez.
 *  - apaga os dois itens de todos os jogadores (inventário, baú do fim, cursor), inclusive offline (arquivo do jogador);
 *  - apaga os itens que estão caídos no chão e impede que apareçam de novo (drops, cofres, baús abertos...);
 *  - o Núcleo Pesado deixa de servir de ingrediente, então a Clava não pode mais ser fabricada;
 *  - tira as conquistas ligadas à Clava (online e offline).
 * Fica ligado até o /clava liberar (que NÃO devolve o que foi apagado). Estado em config/imdd/clava.json.
 */
public final class ClavaState {
    /** Conquistas ligadas à Clava. Para apagar mais alguma, é só incluir o id aqui. */
    public static final List<String> ADVANCEMENTS = List.of("minecraft:adventure/overoverkill");
    private static final String MACE = "minecraft:mace";
    private static final String CORE = "minecraft:heavy_core";

    private static final Gson GSON = new Gson();
    private static boolean enabled = false;
    /** Jogadores offline já limpos pelo arquivo, conferidos de novo quando entrarem (rede de segurança). */
    private static final Set<UUID> pending = new HashSet<>();

    private ClavaState() {}

    public static boolean isEnabled() { return enabled; }

    /** true se o item é a Clava ou o Núcleo Pesado e a remoção está ligada. */
    public static boolean isBlocked(ItemStack s) {
        return enabled && s != null && !s.isEmpty() && (s.is(Items.MACE) || s.is(Items.HEAVY_CORE));
    }

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> load());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
            if (!enabled) return;
            ServerPlayer p = handler.getPlayer();
            purge(p);
            revokeAdvancements(s, p.getUUID().toString());
            pending.remove(p.getUUID());
        });
        // enquanto ligado: ninguém fica com os itens (pegou do chão, de um cofre, do criativo...)
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (!enabled || s.getTickCount() % 10 != 0) return;
            for (ServerPlayer p : s.getPlayerList().getPlayers()) purge(p);
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (enabled && entity instanceof ItemEntity ie && isBlocked(ie.getItem())) world.getServer().execute(ie::discard);
        });
    }

    // ---------- liga / desliga ----------

    /** Liga a remoção e limpa tudo. Retorna quantos itens e itens no chão foram apagados. */
    public static int[] enable(MinecraftServer s) {
        enabled = true;
        int items = 0, ground = 0;
        Set<UUID> online = new HashSet<>();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            online.add(p.getUUID());
            int n = purge(p);
            items += n;
            if (n > 0) p.sendSystemMessage(TabText.parse("&dECS &7» &cA Clava e o Núcleo Pesado foram removidos do servidor."));
            revokeAdvancements(s, p.getUUID().toString());
        }
        items += purgeOfflineFiles(s, online);
        for (ServerLevel level : s.getAllLevels()) {
            List<Entity> drop = new ArrayList<>();
            for (Entity e : level.getAllEntities()) if (e instanceof ItemEntity ie && isBlocked(ie.getItem())) drop.add(e);
            for (Entity e : drop) { e.discard(); ground++; }
        }
        save();
        Imdd.LOGGER.info("Clava removida: {} itens de jogadores, {} no chão.", items, ground);
        return new int[]{items, ground};
    }

    public static void disable() {
        enabled = false;
        save();
    }

    // ---------- jogadores online ----------

    private static int purge(ServerPlayer p) {
        int n = clean(p.getInventory()) + clean(p.getEnderChestInventory());
        if (p.containerMenu != null && isBlocked(p.containerMenu.getCarried())) {
            n += Math.max(1, p.containerMenu.getCarried().getCount());
            p.containerMenu.setCarried(ItemStack.EMPTY);
        }
        return n;
    }

    private static int clean(Container c) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack st = c.getItem(i);
            if (isBlocked(st)) {
                c.setItem(i, ItemStack.EMPTY);
                n += Math.max(1, st.getCount());
            }
        }
        return n;
    }

    // ---------- conquistas ----------

    /** Online: pelo comando /advancement revoke. Offline: tira a entrada do arquivo advancements/&lt;uuid&gt;.json. */
    private static void revokeAdvancements(MinecraftServer s, String uuid) {
        for (String adv : ADVANCEMENTS) {
            try {
                s.getCommands().getDispatcher().execute("advancement revoke " + uuid + " only " + adv,
                        s.createCommandSourceStack().withSuppressedOutput());
            } catch (Exception ignored) {}   // jogador offline ou sem a conquista: tratado pelo arquivo
        }
    }

    private static int revokeOfflineAdvancements(MinecraftServer s, UUID id) {
        Path f = s.getWorldPath(LevelResource.ROOT).resolve("advancements").resolve(id + ".json");
        if (!Files.exists(f)) return 0;
        try {
            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            if (o == null) return 0;
            int n = 0;
            for (String adv : ADVANCEMENTS) if (o.remove(adv) != null) n++;
            if (n > 0) {
                Path tmp = f.resolveSibling(f.getFileName() + ".imdd_tmp");
                Files.writeString(tmp, GSON.toJson(o));
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            }
            return n;
        } catch (Exception e) {
            Imdd.LOGGER.warn("Não consegui limpar as conquistas de {}: {}", id, e.toString());
            return 0;
        }
    }

    // ---------- jogadores offline (arquivo do jogador) ----------

    private static int purgeOfflineFiles(MinecraftServer s, Set<UUID> online) {
        int total = 0;
        Path dir = s.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        if (!Files.isDirectory(dir)) return 0;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : (Iterable<Path>) files::iterator) {
                String name = f.getFileName().toString();
                if (!name.endsWith(".dat")) continue;
                UUID id;
                try { id = UUID.fromString(name.substring(0, name.length() - 4)); } catch (IllegalArgumentException e) { continue; }
                if (online.contains(id)) continue;
                pending.add(id);   // confere de novo quando entrar
                revokeOfflineAdvancements(s, id);
                try {
                    CompoundTag root = NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap());
                    int n = removeTags(root.getListOrEmpty("Inventory")) + removeTags(root.getListOrEmpty("EnderItems"));
                    if (n > 0) {
                        Path tmp = f.resolveSibling(name + ".imdd_tmp");
                        NbtIo.writeCompressed(root, tmp);
                        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
                        total += n;
                    }
                } catch (Exception e) {
                    Imdd.LOGGER.warn("Não consegui limpar a clava de {} (será apagada quando entrar): {}", name, e.toString());
                }
            }
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao listar os arquivos de jogadores", e);
        }
        return total;
    }

    private static int removeTags(ListTag list) {
        int n = 0;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (isBlockedTag(list.get(i))) { list.remove(i); n++; }
        }
        return n;
    }

    private static boolean isBlockedTag(Tag t) {
        if (!(t instanceof CompoundTag item)) return false;
        String id = item.getStringOr("id", "");
        return id.equals(MACE) || id.equals(CORE);
    }

    // ---------- persistência ----------

    private static Path file() { return Expurgo.dir().resolve("clava.json"); }

    private static void load() {
        enabled = false;
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            if (o != null && o.has("enabled")) enabled = o.get("enabled").getAsBoolean();
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao ler clava.json", e);
        }
    }

    private static void save() {
        try {
            JsonObject o = new JsonObject();
            o.addProperty("enabled", enabled);
            Files.writeString(file(), GSON.toJson(o));
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao salvar clava.json", e);
        }
    }
}
