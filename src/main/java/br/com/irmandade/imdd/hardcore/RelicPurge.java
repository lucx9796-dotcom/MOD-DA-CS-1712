package br.com.irmandade.imdd.hardcore;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.relic.RelicRegistry;
import br.com.irmandade.imdd.tab.TabText;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Apaga TODAS as relíquias do inventário e do baú do fim de todos os jogadores, inclusive quem está offline.
 * Online: limpa na hora (inventário, armadura, mão secundária, baú do fim e item no cursor).
 * Offline: edita o arquivo do jogador (playerdata/<uuid>.dat) direto. Como rede de segurança, todo arquivo
 * encontrado fica "pendente" e é limpo de novo (ao vivo) quando o jogador entrar, caso a edição do arquivo tenha falhado.
 */
public final class RelicPurge {
    private static final Gson GSON = new Gson();
    private static final Set<UUID> pending = new HashSet<>();

    private RelicPurge() {}

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> load());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
            ServerPlayer p = handler.getPlayer();
            if (pending.remove(p.getUUID())) {
                save();
                if (purge(p) > 0) notify(p);
            }
        });
    }

    /** Limpa todo mundo. Retorna quantas relíquias foram apagadas. */
    public static int purgeAll(MinecraftServer s) {
        int total = 0;
        Set<UUID> online = new HashSet<>();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            online.add(p.getUUID());
            int n = purge(p);
            total += n;
            if (n > 0) notify(p);
        }
        total += purgeOfflineFiles(s, online);
        save();
        Imdd.LOGGER.info("Relíquias apagadas de todos os jogadores: {}", total);
        return total;
    }

    // ---------- online ----------

    private static int purge(ServerPlayer p) {
        int n = clean(p.getInventory()) + clean(p.getEnderChestInventory());
        if (p.containerMenu != null && RelicRegistry.isRelic(p.containerMenu.getCarried())) {
            p.containerMenu.setCarried(ItemStack.EMPTY);
            n++;
        }
        return n;
    }

    private static int clean(Container c) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack st = c.getItem(i);
            if (!st.isEmpty() && RelicRegistry.isRelic(st)) {
                c.setItem(i, ItemStack.EMPTY);
                n += Math.max(1, st.getCount());
            }
        }
        return n;
    }

    private static void notify(ServerPlayer p) {
        p.sendSystemMessage(TabText.parse("&dECS &7» &cAs relíquias foram destruídas."));
    }

    // ---------- offline (arquivos do jogador) ----------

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
                pending.add(id); // confere de novo quando entrar (rede de segurança)
                try {
                    CompoundTag root = NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap());
                    int n = removeRelics(root.getListOrEmpty("Inventory")) + removeRelics(root.getListOrEmpty("EnderItems"));
                    if (n > 0) {
                        Path tmp = f.resolveSibling(name + ".imdd_tmp");
                        NbtIo.writeCompressed(root, tmp);
                        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
                        total += n;
                    }
                } catch (Exception e) {
                    Imdd.LOGGER.warn("Não consegui limpar as relíquias de {} (serão apagadas quando o jogador entrar): {}", name, e.toString());
                }
            }
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao listar os arquivos de jogadores", e);
        }
        return total;
    }

    private static int removeRelics(ListTag list) {
        int n = 0;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (isRelicTag(list.get(i))) { list.remove(i); n++; }
        }
        return n;
    }

    private static boolean isRelicTag(Tag t) {
        if (!(t instanceof CompoundTag item)) return false;
        CompoundTag custom = item.getCompoundOrEmpty("components").getCompoundOrEmpty("minecraft:custom_data");
        return !custom.getStringOr(RelicRegistry.KEY, "").isEmpty();
    }

    // ---------- persistência dos pendentes ----------

    private static Path file() { return Expurgo.dir().resolve("relic_purge_pending.json"); }

    private static void load() {
        pending.clear();
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            for (JsonElement e : GSON.fromJson(Files.readString(f), JsonArray.class)) {
                try { pending.add(UUID.fromString(e.getAsString())); } catch (IllegalArgumentException ignored) {}
            }
        } catch (Exception e) { Imdd.LOGGER.error("Falha ao ler relic_purge_pending.json", e); }
    }

    private static void save() {
        try {
            JsonArray a = new JsonArray();
            pending.forEach(id -> a.add(id.toString()));
            Files.writeString(file(), GSON.toJson(a));
        } catch (Exception e) { Imdd.LOGGER.error("Falha ao salvar relic_purge_pending.json", e); }
    }
}
