package br.com.irmandade.imdd.hardcore;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.net.HardcorePayload;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Modo Hardcore por jogador (/hardcore add <jogador|@a>, /hardcore todos).
 * Quem está no Hardcore: corações de hardcore (cliente), tela de morte sem "renascer" e, ao morrer, vira espectador
 * (igual ao hardcore de vanilla). Estado salvo em config/imdd/hardcore.json.
 */
public final class HardcoreState {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int RED = 0xb30000;

    /** uuid -> nome (o nome é só para /hardcore lista). */
    private static final Map<UUID, String> members = new LinkedHashMap<>();
    /** quem já morreu no Hardcore: continua espectador (inclusive depois de sair e entrar). */
    private static final Map<UUID, String> dead = new LinkedHashMap<>();

    /** true = destruir uma relíquia no void do The End coloca no Hardcore (padrão). /hardcore void on|off */
    private static boolean voidTrigger = true;
    /** true = o gatilho do void coloca TODOS no Hardcore (padrão); false = só quem destruiu. /hardcore voidalvo jogador|todos */
    private static boolean voidAll = true;
    /** Modo global: todos os jogadores (online, offline e quem entrar depois) estão no Hardcore, menos os de {@link #exempt}. */
    private static boolean everyone = false;
    private static final Set<UUID> exempt = new HashSet<>();

    private HardcoreState() {}

    public static boolean isVoidTrigger() { return voidTrigger; }

    public static void setVoidTrigger(boolean v) { voidTrigger = v; save(); }

    public static boolean isEveryone() { return everyone; }

    public static boolean isVoidAll() { return voidAll; }

    public static void setVoidAll(boolean v) { voidAll = v; save(); }

    /** Chamado pelo ItemEntityMixin quando uma relíquia cai no void do The End. A relíquia é destruída e o Hardcore é ativado. */
    public static void onRelicVoid(ServerLevel level, ItemEntity item) {
        if (!voidTrigger) return;
        MinecraftServer s = level.getServer();
        ServerPlayer who = item.getOwner() instanceof ServerPlayer sp ? sp : null;
        if (who == null && level.getNearestPlayer(item, 64.0) instanceof ServerPlayer near) who = near;
        item.discard();
        RelicPurge.purgeAll(s); // some TODAS as relíquias (inventário e baú do fim), até de quem está offline
        br.com.irmandade.imdd.relic.RelicDelivery.markRerollPending(); // só voltam num novo sorteio, no próximo Dia do Expurgo
        s.getPlayerList().broadcastSystemMessage(br.com.irmandade.imdd.tab.TabText.parse("&dECS &7» &fAs relíquias só voltam no &cpróximo Dia do Expurgo&f, com um novo sorteio para todos."), false);
        String cause = (who == null ? "Uma relíquia" : who.getName().getString() + " destruiu uma relíquia") + " no void do The End!";
        if (voidAll) { addEveryone(s, cause); return; }
        if (who == null) return;
        add(s, List.of(who), cause);
    }

    public static boolean isHardcore(UUID id) { return (everyone && !exempt.contains(id)) || members.containsKey(id); }

    /**
     * Todos entram no Hardcore: online agora, offline e quem entrar depois (modo global).
     * Retorna quantos jogadores online entraram agora.
     */
    public static int addEveryone(MinecraftServer s, String cause) {
        List<ServerPlayer> added = s.getPlayerList().getPlayers().stream().filter(p -> !isHardcore(p.getUUID())).toList();
        everyone = true;
        exempt.clear();
        for (ServerPlayer p : added) dead.remove(p.getUUID());
        for (ServerPlayer p : s.getPlayerList().getPlayers()) sync(p);
        save();
        if (!added.isEmpty()) announce(s, added, cause);
        return added.size();
    }

    public static Map<UUID, String> members() { return members; }

    public static Map<UUID, String> dead() { return dead; }

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> load());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());

        ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
            ServerPlayer p = handler.getPlayer();
            sync(p);
            if (dead.containsKey(p.getUUID()) && isHardcore(p.getUUID())) p.setGameMode(GameType.SPECTATOR);
        });

        // morreu no Hardcore: mensagem para todos e marca como "morto" (vira espectador ao renascer)
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (br.com.irmandade.imdd.dynamic.DynamicState.is(br.com.irmandade.imdd.dynamic.DynamicState.HARDCORE)) return;   // a temporada Hardcore tem regras próprias (HardcoreSeason)
            if (!(entity instanceof ServerPlayer p) || !isHardcore(p.getUUID())) return;
            dead.put(p.getUUID(), p.getName().getString());
            save();
            MinecraftServer s = p.level().getServer();
            s.getPlayerList().broadcastSystemMessage(Component.empty()
                    .append(Component.literal("☠ ").withStyle(st -> st.withColor(RED)))
                    .append(Component.literal(p.getName().getString()).withStyle(st -> st.withColor(0xFFFFFF)))
                    .append(Component.literal(" morreu no Hardcore e foi eliminado.").withStyle(st -> st.withColor(RED))), false);
        });

        // ao renascer, quem morreu no Hardcore vira espectador (a tela de morte já não oferece "renascer" normal)
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (!br.com.irmandade.imdd.dynamic.DynamicState.is(br.com.irmandade.imdd.dynamic.DynamicState.HARDCORE) && isHardcore(newPlayer.getUUID()) && dead.containsKey(newPlayer.getUUID())) {
                newPlayer.setGameMode(GameType.SPECTATOR);
            }
            sync(newPlayer);
        });
    }

    // ---------- adicionar / remover ----------

    /** Coloca os jogadores no Hardcore (quem já estava é ignorado). Retorna quantos entraram agora. */
    public static int add(MinecraftServer s, Collection<ServerPlayer> targets) { return add(s, targets, null); }

    /** {@code cause} (opcional) vira o subtítulo do anúncio para quem não entrou. */
    public static int add(MinecraftServer s, Collection<ServerPlayer> targets, String cause) {
        List<ServerPlayer> added = targets.stream().filter(p -> !isHardcore(p.getUUID())).toList();
        if (added.isEmpty()) return 0;
        for (ServerPlayer p : added) {
            members.put(p.getUUID(), p.getName().getString());
            exempt.remove(p.getUUID());
            dead.remove(p.getUUID());
            sync(p);
        }
        save();
        announce(s, added, cause);
        return added.size();
    }

    /** Tira os jogadores do Hardcore; quem estava espectador por ter morrido volta ao survival. */
    public static int remove(MinecraftServer s, Collection<ServerPlayer> targets) {
        int n = 0;
        for (ServerPlayer p : targets) {
            boolean was = isHardcore(p.getUUID());
            members.remove(p.getUUID());
            if (everyone) exempt.add(p.getUUID());
            if (!was) continue;
            n++;
            if (dead.remove(p.getUUID()) != null) p.setGameMode(GameType.SURVIVAL);
            sync(p);
        }
        if (n > 0) save();
        return n;
    }

    /** Tira todo mundo (inclusive quem está offline: eles saem da lista e voltam ao normal ao entrar). */
    public static int removeAll(MinecraftServer s) {
        int n = members.size();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (isHardcore(p.getUUID()) && dead.containsKey(p.getUUID())) p.setGameMode(GameType.SURVIVAL);
        }
        everyone = false;
        exempt.clear();
        members.clear();
        dead.clear();
        save();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) sync(p);
        return n;
    }

    // ---------- anúncio (igual ao do Dia do Expurgo: título + subtítulo + raio) ----------

    private static void announce(MinecraftServer s, List<ServerPlayer> added, String cause) {
        MutableComponent title = Component.empty()
                .append(Component.literal("❤").withStyle(st -> st.withColor(RED)))
                .append(Component.literal(" "))
                .append(Component.literal("Modo Hardcore").withStyle(st -> st.withColor(RED).withBold(true)))
                .append(Component.literal(" "))
                .append(Component.literal("❤").withStyle(st -> st.withColor(RED)));
        String names = added.size() == 1 ? added.get(0).getName().getString() : added.size() + " jogadores";
        Component subAll = Component.literal(cause != null ? cause : names + " entrou no Hardcore!").withStyle(st -> st.withColor(0x757575));
        Component subSelf = Component.literal("Você está no Hardcore: uma vida só!").withStyle(st -> st.withColor(0x757575));

        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
            p.connection.send(new ClientboundSetSubtitleTextPacket(added.contains(p) ? subSelf : subAll));
            p.connection.send(new ClientboundSetTitleTextPacket(title));
        }
        // raio só visual em cima de cada jogador que entrou (como o Expurgo)
        for (ServerPlayer p : added) {
            ServerLevel w = (ServerLevel) p.level();
            LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(w, EntitySpawnReason.TRIGGERED);
            if (bolt != null) {
                bolt.setPos(p.getX(), p.getY(), p.getZ());
                bolt.setVisualOnly(true);
                w.addFreshEntity(bolt);
            }
        }
    }

    // ---------- rede ----------

    public static void sync(ServerPlayer p) {
        if (ServerPlayNetworking.canSend(p, HardcorePayload.TYPE)) {
            ServerPlayNetworking.send(p, new HardcorePayload(isHardcore(p.getUUID())));
        }
    }

    // ---------- persistência ----------

    private static Path file() { return Expurgo.dir().resolve("hardcore.json"); }

    private static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            members.clear();
            dead.clear();
            if (o.has("voidTrigger")) voidTrigger = o.get("voidTrigger").getAsBoolean();
            if (o.has("voidAll")) voidAll = o.get("voidAll").getAsBoolean();
            everyone = o.has("everyone") && o.get("everyone").getAsBoolean();
            exempt.clear();
            if (o.has("exempt")) for (com.google.gson.JsonElement e : o.getAsJsonArray("exempt")) {
                try { exempt.add(UUID.fromString(e.getAsString())); } catch (IllegalArgumentException ignored) {}
            }
            if (o.has("members")) for (Map.Entry<String, com.google.gson.JsonElement> e : o.getAsJsonObject("members").entrySet()) {
                try { members.put(UUID.fromString(e.getKey()), e.getValue().getAsString()); } catch (IllegalArgumentException ignored) {}
            }
            if (o.has("dead")) for (Map.Entry<String, com.google.gson.JsonElement> e : o.getAsJsonObject("dead").entrySet()) {
                try { dead.put(UUID.fromString(e.getKey()), e.getValue().getAsString()); } catch (IllegalArgumentException ignored) {}
            }
        } catch (Exception e) { Imdd.LOGGER.error("Falha ao ler hardcore.json", e); }
    }

    private static void save() {
        try {
            JsonObject o = new JsonObject();
            JsonObject m = new JsonObject();
            members.forEach((id, n) -> m.addProperty(id.toString(), n));
            JsonObject d = new JsonObject();
            dead.forEach((id, n) -> d.addProperty(id.toString(), n));
            o.addProperty("voidTrigger", voidTrigger);
            o.addProperty("voidAll", voidAll);
            o.addProperty("everyone", everyone);
            com.google.gson.JsonArray ex = new com.google.gson.JsonArray();
            exempt.forEach(id -> ex.add(id.toString()));
            o.add("exempt", ex);
            o.add("members", m);
            o.add("dead", d);
            Files.writeString(file(), GSON.toJson(o));
        } catch (Exception e) { Imdd.LOGGER.error("Falha ao salvar hardcore.json", e); }
    }
}
