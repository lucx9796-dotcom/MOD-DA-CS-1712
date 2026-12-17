package br.com.irmandade.imdd.relic;

import br.com.irmandade.imdd.ItemDrops;
import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.tab.TabText;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;

/**
 * Entrega de relíquias:
 *  - jogador novo no mapa recebe 1 relíquia aleatória, ainda não entregue, no baú do fim;
 *  - cada relíquia só é entregue uma vez (registro em config/imdd/relics_delivery.json);
 *  - Dragão, machado do Bizonho, Stomper e Warden NÃO entram no sorteio (têm outra forma de conquista);
 *  - Dragão: jogar o ovo de dragão no void do End dá a relíquia ao jogador que jogou.
 */
public final class RelicDelivery {
    /** Relíquias que não são entregues a jogadores novos. */
    public static final Set<String> EXCLUDED = Set.of("dragao", "bizonho_machado", "stomper", "warden", "deus_da_guerra", "impeto");

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, String> DELIVERED = new LinkedHashMap<>(); // id da relíquia -> uuid do dono
    private static final Set<String> RELEASED = new LinkedHashSet<>();           // relíquias liberadas por admin (ex.: Stomper nos cofres)
    private static final Set<String> KNOWN = new HashSet<>();                    // jogadores já avaliados
    private static final Set<String> RESET = new HashSet<>();                    // jogadores liberados por admin para novo sorteio
    private static final Set<String> REROLL_QUEUE = new HashSet<>();                // jogadores offline que ainda vão receber o novo sorteio
    private static boolean rerollPending = false;                                  // relíquias destruídas: só voltam no próximo Dia do Expurgo
    private static final Map<UUID, UUID> EGG_OWNER = new HashMap<>();            // ovo (item) -> quem jogou
    private static final Random RANDOM = new Random();
    private static long lastModified = 0;
    private static final Predicate<CommandSourceStack> OP = Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);

    private RelicDelivery() {}

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> load());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin(handler.getPlayer()));
        ServerEntityEvents.ENTITY_LOAD.register(RelicDelivery::onEntityLoad);
        ServerTickEvents.END_SERVER_TICK.register(RelicDelivery::tick);
    }

    // ---------- jogador novo ----------

    /** Jogadores com OP não recebem relíquia no baú do fim. */
    private static boolean isOp(ServerPlayer p) {
        try { return OP.test(p.createCommandSourceStack()); } catch (Exception e) { return false; }
    }

    private static void onJoin(ServerPlayer p) {
        if (!br.com.irmandade.imdd.dynamic.DynamicState.hasImddRelics()) return; // outra dinâmica: sem entrega de relíquias
        String uuid = p.getUUID().toString();
        boolean queued = REROLL_QUEUE.remove(uuid);
        if (queued) save();
        if (isOp(p)) return;
        if (queued) { KNOWN.add(uuid); giveRandom(p); return; } // novo sorteio do Expurgo: quem estava offline recebe ao entrar
        if (KNOWN.contains(uuid)) return;
        KNOWN.add(uuid);

        // Quem já tinha tempo de jogo antes do mod não é "novo no mapa"
        // (exceto se um admin resetou o jogador: aí ele entra no sorteio de novo)
        int played = p.getStats().getValue(Stats.CUSTOM, Stats.PLAY_TIME);
        if (played > 0 && !RESET.remove(uuid)) { save(); return; }

        giveRandom(p);
    }

    /** Sorteia uma relíquia livre e coloca no baú do fim do jogador (OPs não entram). */
    private static void giveRandom(ServerPlayer p) {
        if (!br.com.irmandade.imdd.dynamic.DynamicState.hasImddRelics()) return;
        String uuid = p.getUUID().toString();
        if (rerollPending) { save(); return; } // relíquias destruídas: só voltam no próximo Dia do Expurgo
        String id = pickFree();
        if (id == null) {
            Imdd.LOGGER.info("Sem relíquias livres para entregar a {}", p.getName().getString());
            save();
            return;
        }
        ItemStack relic = RelicRegistry.copyOf(id);
        ItemStack rest = p.getEnderChestInventory().addItem(relic);
        if (!rest.isEmpty()) {            // baú cheio (não deveria acontecer com jogador novo)
            p.getInventory().add(rest);
            if (!rest.isEmpty()) ItemDrops.drop(p, rest);
        }
        DELIVERED.put(id, uuid);
        save();
        p.sendSystemMessage(TabText.parse("&dECS &7» &fVocê recebeu uma relíquia no seu baú do fim!"));
    }

    private static String pickFree() {
        List<String> free = new ArrayList<>();
        for (String id : RelicRegistry.ids()) {
            if (EXCLUDED.contains(id) || DELIVERED.containsKey(id)) continue;
            if (RelicRegistry.template(id).isEmpty()) continue;
            free.add(id);
        }
        return free.isEmpty() ? null : free.get(RANDOM.nextInt(free.size()));
    }

    // ---------- re-sorteio no próximo Dia do Expurgo ----------

    /** Chamado quando uma relíquia é destruída (void do End): nenhuma relíquia é entregue até o próximo Expurgo. */
    public static void markRerollPending() {
        rerollPending = true;
        save();
    }

    public static boolean isRerollPending() { return rerollPending; }

    /**
     * Chamado quando um Dia do Expurgo COMEÇA. Se relíquias foram destruídas desde o último, faz um novo sorteio:
     * todos (inclusive quem está offline, que recebe ao entrar) ganham 1 relíquia aleatória no baú do fim.
     */
    public static void onExpurgoStart(MinecraftServer server) {
        if (!rerollPending) return;
        redrawAll(server, TabText.parse("&dECS &7» &fO Dia do Expurgo começou e as relíquias foram &asorteadas de novo&f: todos receberam uma no baú do fim!"));
    }

    /**
     * Novo sorteio para todos (online recebem na hora no baú do fim; offline, ao entrar; OPs não recebem).
     * Usado no Dia do Expurgo depois de relíquias destruídas e em /relics sortear.
     */
    public static void redrawAll(MinecraftServer server, net.minecraft.network.chat.Component announce) {
        rerollPending = false;
        DELIVERED.clear(); // as relíquias foram destruídas: todas voltam a estar livres
        Set<String> targets = new LinkedHashSet<>(KNOWN);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) targets.add(p.getUUID().toString());
        try (java.util.stream.Stream<Path> files = Files.list(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR))) {
            for (Path f : (Iterable<Path>) files::iterator) {
                String n = f.getFileName().toString();
                if (n.endsWith(".dat")) {
                    try { targets.add(UUID.fromString(n.substring(0, n.length() - 4)).toString()); } catch (IllegalArgumentException ignored) {}
                }
            }
        } catch (Exception e) {
            Imdd.LOGGER.warn("Não consegui listar os jogadores offline para o re-sorteio: {}", e.toString());
        }
        List<String> order = new ArrayList<>(targets);
        Collections.shuffle(order, RANDOM);
        for (String u : order) {
            ServerPlayer online = server.getPlayerList().getPlayer(UUID.fromString(u));
            if (online == null) { REROLL_QUEUE.add(u); continue; }
            if (isOp(online)) continue;
            KNOWN.add(u);
            giveRandom(online);
        }
        save();
        server.getPlayerList().broadcastSystemMessage(announce, false);
    }

    // ---------- Dragão: ovo jogado no void do End ----------

    private static void onEntityLoad(Entity entity, ServerLevel world) {
        if (!br.com.irmandade.imdd.dynamic.DynamicState.hasImddRelics() || world.dimension() != Level.END) return;
        if (!(entity instanceof ItemEntity item) || !item.getItem().is(Items.DRAGON_EGG)) return;
        if (EGG_OWNER.containsKey(item.getUUID())) return;
        Player near = world.getNearestPlayer(entity, 6.0);
        EGG_OWNER.put(item.getUUID(), near == null ? null : near.getUUID());
    }

    private static void tick(MinecraftServer server) {
        if (server.getTickCount() % 100 == 0) syncFromFile(server);
        if (!br.com.irmandade.imdd.dynamic.DynamicState.hasImddRelics()) { EGG_OWNER.clear(); return; }
        if (EGG_OWNER.isEmpty() || server.getTickCount() % 5 != 0) return;
        ServerLevel end = server.getLevel(Level.END);
        if (end == null) return;
        Iterator<Map.Entry<UUID, UUID>> it = EGG_OWNER.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, UUID> e = it.next();
            Entity ent = end.getEntity(e.getKey());
            if (!(ent instanceof ItemEntity egg) || egg.isRemoved()) { it.remove(); continue; }
            if (egg.getY() >= end.getMinY() - 8) continue;    // ainda não caiu no void

            ServerPlayer p = e.getValue() == null ? null : server.getPlayerList().getPlayer(e.getValue());
            if (p == null) {
                Player near = end.getNearestPlayer(egg.getX(), 0, egg.getZ(), 256, false);
                if (near instanceof ServerPlayer sp) p = sp;
            }
            it.remove();
            egg.discard();
            if (p != null) grantDragon(p);
        }
    }

    private static void grantDragon(ServerPlayer p) {
        if (DELIVERED.containsKey("dragao")) {
            p.sendSystemMessage(TabText.parse("&dECS &7» &cA Relíquia do Dragão já foi conquistada."));
            return;
        }
        ItemStack relic = RelicRegistry.copyOf("dragao");
        if (relic.isEmpty()) return;
        p.getInventory().add(relic);
        if (!relic.isEmpty()) ItemDrops.drop(p, relic);
        DELIVERED.put("dragao", p.getUUID().toString());
        save();
        p.sendSystemMessage(TabText.parse("&dECS &7» &fVocê conquistou uma relíquia!"));
    }

    // ---------- administração (/relics entregues, /relics liberar <id>) ----------

    public static Map<String, String> delivered() { return DELIVERED; }

    /** Marca a relíquia como entregue a um jogador (usado quando ela é achada fora do sorteio, ex.: cofre sinistro). */
    public static void markDelivered(String id, UUID owner) {
        DELIVERED.put(id, owner.toString());
        RELEASED.remove(id); // achada: para sair de novo, o admin precisa liberar outra vez
        save();
    }

    /** Libera uma relíquia (ex.: perdida no void) para poder ser entregue/conquistada de novo. */
    /**
     * /relics liberar: tira a relíquia do dono (se tinha) e a marca como "liberada".
     * Para o Stomper, "liberada" é o que permite sair dos Cofres Sinistros.
     */
    public static void release(String id) {
        DELIVERED.remove(id);
        RELEASED.add(id);
        save();
        UniqueRelics.invalidate(id);                                   // a cópia atual (se única) deixa de valer
        if (id.equals(WardenRelic.ID)) WardenRelic.resetCounts();      // zera as mortes de Warden de todos
        if (id.equals(StomperVault.ID)) StomperVault.resetCounts();    // zera as aberturas de cofres de todos
    }

    /** Relíquia liberada por admin e ainda sem dono. */
    public static boolean isReleased(String id) {
        return RELEASED.contains(id) && !DELIVERED.containsKey(id);
    }

    /**
     * Relê o arquivo (admin editou à mão). Quem era dono de uma relíquia e sumiu do arquivo
     * é tratado como resetado e sorteado de novo (na hora se estiver online).
     */
    private static void syncFromFile(MinecraftServer server) {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            long mod = Files.getLastModifiedTime(f).toMillis();
            if (mod == lastModified) return;
            lastModified = mod;

            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            Map<String, String> fileDelivered = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("delivered").entrySet()) fileDelivered.put(e.getKey(), e.getValue().getAsString());
            Set<String> fileKnown = new HashSet<>();
            for (JsonElement e : o.getAsJsonArray("known")) fileKnown.add(e.getAsString());
            Set<String> fileReleased = new LinkedHashSet<>();
            if (o.has("released")) for (JsonElement e : o.getAsJsonArray("released")) fileReleased.add(e.getAsString());

            // donos que estavam na memória e não estão mais no arquivo
            Set<String> before = new HashSet<>(DELIVERED.values());
            Set<String> after = new HashSet<>(fileDelivered.values());
            before.removeAll(after);

            DELIVERED.clear(); DELIVERED.putAll(fileDelivered);
            KNOWN.clear(); KNOWN.addAll(fileKnown);
            RELEASED.clear(); RELEASED.addAll(fileReleased);

            for (String u : before) {
                KNOWN.remove(u);
                RESET.add(u);
                ServerPlayer online = server.getPlayerList().getPlayer(UUID.fromString(u));
                if (online != null) onJoin(online);
            }
            if (!before.isEmpty()) save();
            lastModified = Files.getLastModifiedTime(f).toMillis();
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao sincronizar relics_delivery.json", e);
        }
    }

    // ---------- persistência ----------

    private static Path file() { return Expurgo.dir().resolve("relics_delivery.json"); }

    private static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            lastModified = Files.getLastModifiedTime(f).toMillis();
            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            DELIVERED.clear();
            KNOWN.clear();
            RELEASED.clear();
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("delivered").entrySet()) DELIVERED.put(e.getKey(), e.getValue().getAsString());
            for (JsonElement e : o.getAsJsonArray("known")) KNOWN.add(e.getAsString());
            if (o.has("released")) for (JsonElement e : o.getAsJsonArray("released")) RELEASED.add(e.getAsString());
            rerollPending = o.has("rerollPending") && o.get("rerollPending").getAsBoolean();
            REROLL_QUEUE.clear();
            if (o.has("rerollQueue")) for (JsonElement e : o.getAsJsonArray("rerollQueue")) REROLL_QUEUE.add(e.getAsString());
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao ler relics_delivery.json", e);
        }
    }

    private static void save() {
        try {
            JsonObject o = new JsonObject(), d = new JsonObject();
            JsonArray k = new JsonArray();
            DELIVERED.forEach(d::addProperty);
            KNOWN.forEach(k::add);
            JsonArray r = new JsonArray();
            RELEASED.forEach(r::add);
            o.add("delivered", d);
            o.add("known", k);
            o.add("released", r);
            o.addProperty("rerollPending", rerollPending);
            JsonArray q = new JsonArray();
            REROLL_QUEUE.forEach(q::add);
            o.add("rerollQueue", q);
            Files.writeString(file(), GSON.toJson(o));
            lastModified = Files.getLastModifiedTime(file()).toMillis();
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao salvar relics_delivery.json", e);
        }
    }
}
