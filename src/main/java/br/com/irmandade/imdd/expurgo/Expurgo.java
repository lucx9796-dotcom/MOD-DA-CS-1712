package br.com.irmandade.imdd.expurgo;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.net.ExpurgoPayload;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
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
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;

/** Dia do Expurgo: queimar uma nether star ativa 24h (cada nova estrela soma +24h). */
public final class Expurgo {
    private static final long DAY = 24L * 60 * 60 * 1000;
    private static final Gson GSON = new Gson();
    private static long endMillis = 0;
    /** true = ninguém consegue ativar o Dia do Expurgo (queimar nether star não faz nada). Salvo em expurgo.json. */
    private static boolean blocked = false;
    /** false = com o Expurgo ativo, queimar outra nether star NÃO soma +24h. Salvo em expurgo.json. */
    private static boolean extendAllowed = true;
    /** true = baú do fim bloqueado durante o Expurgo (padrão). /expurgo enderchestblock on|off */
    private static boolean enderChestBlockEnabled = true;
    /** true = nasce NPC quando um jogador sai durante o Expurgo (padrão). /expurgo npcspawn on|off */
    private static boolean npcSpawnEnabled = true;
    /** Quem já ativou um Dia do Expurgo (uuid -> nome): não pode ativar (nem estender) de novo. /expurgo player list|add|remove */
    private static final java.util.Map<java.util.UUID, String> activators = new java.util.LinkedHashMap<>();
    private static MinecraftServer server;

    /** true = o evento em andamento é o Dia do Caus (Itens Celestial): 12h, roxo. */
    private static boolean caus = false;

    private static boolean celestialOnly() {
        return br.com.irmandade.imdd.dynamic.DynamicState.is(br.com.irmandade.imdd.dynamic.DynamicState.CELESTIAL)
                && !br.com.irmandade.imdd.dynamic.DynamicState.isImdd();
    }

    public static boolean isCaus() { return isActive() ? caus : celestialOnly(); }

    /** Troca os textos do Expurgo pelos do Caus quando for o caso. */
    public static String txt(String s) {
        return isCaus() ? s.replace("Expurgo", "Caus").replace("/expurgo", "/caus").replace("24 Horas", "12 Horas").replace("+24h", "+12h") : s;
    }

    private static int color() { return isCaus() ? 0xA12EFF : 0xb30000; }

    private Expurgo() {}

    public static boolean isActive() { return endMillis > System.currentTimeMillis(); }

    public static boolean isBlocked() { return blocked; }

    public static boolean isEnderChestBlockEnabled() { return enderChestBlockEnabled; }

    public static void setEnderChestBlockEnabled(boolean value) {
        enderChestBlockEnabled = value;
        save();
    }

    public static boolean isNpcSpawnEnabled() { return npcSpawnEnabled; }

    public static void setNpcSpawnEnabled(boolean value) {
        npcSpawnEnabled = value;
        save();
    }

    public static boolean isExtendAllowed() { return extendAllowed; }

    public static void setExtendAllowed(boolean value) {
        extendAllowed = value;
        save();
    }

    public static void setBlocked(boolean value) {
        blocked = value;
        save();
    }

    public static long remainingMillis() { return Math.max(0, endMillis - System.currentTimeMillis()); }

    public static java.util.Map<java.util.UUID, String> activators() { return activators; }

    public static boolean hasActivated(java.util.UUID id) { return activators.containsKey(id); }

    public static void addActivator(java.util.UUID id, String name) { activators.put(id, name); save(); }

    /** Remove pelo nome (sem diferenciar maiúsculas); retorna false se não estava na lista. */
    public static boolean removeActivator(String name) {
        boolean removed = activators.values().removeIf(n -> n.equalsIgnoreCase(name));
        if (removed) save();
        return removed;
    }

    public static Path dir() {
        Path d = FabricLoader.getInstance().getConfigDir().resolve("imdd");
        try { Files.createDirectories(d); } catch (Exception ignored) {}
        return d;
    }

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> { server = s; load(); ExpurgoNpcs.load(); br.com.irmandade.imdd.tab.TabConfig.load(); });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());
        ServerTickEvents.END_SERVER_TICK.register(Expurgo::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
            ServerPlayer p = handler.getPlayer();
            ExpurgoNpcs.onJoin(p, s);
            sync(p);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, s) -> ExpurgoNpcs.onDisconnect(handler.getPlayer(), s));
        ServerLivingEntityEvents.AFTER_DEATH.register(ExpurgoNpcs::onDeath);
        ServerEntityEvents.ENTITY_LOAD.register(ExpurgoNpcs::onEntityLoad);
        ExpurgoSpawns.init();
    }

    // ---------- ativação ----------

    /** @param who quem queimou a estrela (dono do item); null se não der para saber (aí a trava de 1 vez por pessoa não vale). */
    public static void onNetherStarBurned(ServerLevel world, Vec3 pos, int count, ServerPlayer who) {
        if (!br.com.irmandade.imdd.dynamic.DynamicState.isImdd() && !celestialOnly()) return; // outra dinâmica: queimar nether star não ativa nada
        if (blocked) return; // /expurgo proibir: a estrela queima, mas não ativa nada
        MinecraftServer s = world.getServer();
        long now = System.currentTimeMillis();
        boolean was = isActive();
        if (was && !extendAllowed) return; // /relics extender off: já está ativo, não soma tempo
        if (who != null && hasActivated(who.getUUID())) { // cada pessoa só ativa o Expurgo 1 vez
            who.sendSystemMessage(Component.literal(txt("Você já ativou um Dia do Expurgo e não pode ativar de novo.")).withStyle(st -> st.withColor(color())));
            return;
        }
        if (who != null) addActivator(who.getUUID(), who.getName().getString());
        if (!was) caus = celestialOnly();
        endMillis = (was ? endMillis : now) + (caus ? DAY / 2 : DAY) * Math.max(1, count);
        save();

        if (!was) run(s, "execute in minecraft:overworld run time set 18000"); // meia-noite de lua cheia
        showTitle(s, was ? "O Tempo foi Extendido!" : txt("24 Horas Sem Regras ativado!"));

        LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(world, EntitySpawnReason.TRIGGERED);
        if (bolt != null) {
            bolt.setPos(pos.x, pos.y, pos.z);
            bolt.setVisualOnly(true);
            world.addFreshEntity(bolt);
        }
        for (ServerPlayer p : s.getPlayerList().getPlayers()) sync(p);
        if (!was && !caus) br.com.irmandade.imdd.relic.RelicDelivery.onExpurgoStart(s); // relíquias destruídas voltam num novo sorteio
    }

    public static void end(MinecraftServer s) {
        endMillis = System.currentTimeMillis() + 1;   // textos abaixo ainda usam o tipo do evento que acabou
        String fim = txt("☠ O Dia do Expurgo terminou.");
        int cor = color();
        endMillis = 0;
        save();
        ExpurgoNpcs.discardAll(s);
        run(s, "execute in minecraft:overworld run time set 0");
        s.getPlayerList().broadcastSystemMessage(Component.literal(fim).withStyle(st -> st.withColor(cor)), false);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) sync(p);
    }

    private static void tick(MinecraftServer s) {
        int t = s.getTickCount();
        if (endMillis != 0 && !isActive()) end(s);
        if (isActive() && t % 100 == 0) run(s, "execute in minecraft:overworld run time set 18000"); // mantém a noite de lua cheia
        if (t % 20 == 0) for (ServerPlayer p : s.getPlayerList().getPlayers()) TabList.update(s, p);
    }

    // ---------- mensagens ----------

    private static void showTitle(MinecraftServer s, String subtitle) {
        MutableComponent title = Component.empty()
                .append(Component.literal("☠").withStyle(st -> st.withColor(color())))
                .append(Component.literal(" "))
                .append(Component.literal(txt("Dia do Expurgo")).withStyle(st -> st.withColor(color()).withBold(true)))
                .append(Component.literal(" "))
                .append(Component.literal("☠").withStyle(st -> st.withColor(color())));
        Component sub = Component.literal(subtitle).withStyle(st -> st.withColor(0x757575));
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
            p.connection.send(new ClientboundSetSubtitleTextPacket(sub));
            p.connection.send(new ClientboundSetTitleTextPacket(title));
        }
    }

    public static Component enderChestMessage() {
        return Component.empty()
                .append(Component.literal("ECS").withStyle(st -> st.withColor(0xFF55FF)))
                .append(Component.literal(" "))
                .append(Component.literal("»").withStyle(st -> st.withColor(0xa096b2)))
                .append(Component.literal(" "))
                .append(Component.literal("Você não pode abrir o baú do fim durante o").withStyle(st -> st.withColor(0xdc5663)))
                .append(Component.literal(" "))
                .append(Component.literal(txt("Dia do Expurgo")).withStyle(st -> st.withColor(color()).withBold(true)));
    }

    // ---------- util ----------

    public static void sync(ServerPlayer p) {
        if (ServerPlayNetworking.canSend(p, ExpurgoPayload.TYPE)) ServerPlayNetworking.send(p, new ExpurgoPayload(remainingMillis(), caus));
    }

    static void run(MinecraftServer s, String command) {
        try {
            s.getCommands().getDispatcher().execute(command, s.createCommandSourceStack().withSuppressedOutput());
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao executar comando interno '{}': {}", command, e.getMessage());
        }
    }

    private static void load() {
        try {
            Path f = dir().resolve("expurgo.json");
            if (Files.exists(f)) {
                JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
                if (o.has("endMillis")) endMillis = o.get("endMillis").getAsLong();
                if (o.has("caus")) caus = o.get("caus").getAsBoolean();
                if (o.has("blocked")) blocked = o.get("blocked").getAsBoolean();
                if (o.has("extendAllowed")) extendAllowed = o.get("extendAllowed").getAsBoolean();
                if (o.has("enderChestBlockEnabled")) enderChestBlockEnabled = o.get("enderChestBlockEnabled").getAsBoolean();
                if (o.has("npcSpawnEnabled")) npcSpawnEnabled = o.get("npcSpawnEnabled").getAsBoolean();
                activators.clear();
                if (o.has("activators")) o.getAsJsonObject("activators").entrySet().forEach(e -> {
                    try { activators.put(java.util.UUID.fromString(e.getKey()), e.getValue().getAsString()); } catch (IllegalArgumentException ignored) {}
                });
            }
        } catch (Exception e) { Imdd.LOGGER.error("Falha ao ler expurgo.json", e); }
    }

    private static void save() {
        try {
            JsonObject o = new JsonObject();
            o.addProperty("endMillis", endMillis);
            o.addProperty("blocked", blocked);
            o.addProperty("caus", caus);
            o.addProperty("extendAllowed", extendAllowed);
            o.addProperty("enderChestBlockEnabled", enderChestBlockEnabled);
            o.addProperty("npcSpawnEnabled", npcSpawnEnabled);
            JsonObject act = new JsonObject();
            activators.forEach((k, v) -> act.addProperty(k.toString(), v));
            o.add("activators", act);
            Files.writeString(dir().resolve("expurgo.json"), GSON.toJson(o));
        } catch (Exception e) { Imdd.LOGGER.error("Falha ao salvar expurgo.json", e); }
    }
}
