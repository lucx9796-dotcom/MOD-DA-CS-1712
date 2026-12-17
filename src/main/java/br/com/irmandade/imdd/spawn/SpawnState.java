package br.com.irmandade.imdd.spawn;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.tab.TabText;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * /spawn (gasta 1 "spawn" do jogador; padrão = 1), /spawnold (teleporta para 0 ~ 0; tem contagem própria, padrão = 1) e
 * /player spawn set <jogador> <0-1000> e /player spawnold set <jogador> <0-1000>. Também mostra um aviso na tela na 1ª vez que cada jogador entra
 * depois que o recurso foi adicionado. Estado em config/imdd/spawn.json.
 */
public final class SpawnState {
    public static final int DEFAULT_SPAWNS = 1;
    public static final int MAX_SPAWNS = 1000;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** uuid -> spawns restantes (quem não está aqui tem {@link #DEFAULT_SPAWNS}). */
    private static final Map<UUID, Integer> counts = new HashMap<>();
    /** uuid -> usos restantes do /spawnold (quem não está aqui tem {@link #DEFAULT_SPAWNS}). */
    private static final Map<UUID, Integer> oldCounts = new HashMap<>();
    /** quem já viu o aviso da primeira entrada. */
    private static final Set<UUID> seen = new HashSet<>();

    private SpawnState() {}

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> load());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin(handler.getPlayer()));
    }

    // ---------- contagem ----------

    public static int get(UUID id) { return counts.getOrDefault(id, DEFAULT_SPAWNS); }

    public static void set(UUID id, int n) {
        counts.put(id, Math.max(0, Math.min(MAX_SPAWNS, n)));
        save();
    }

    public static int getOld(UUID id) { return oldCounts.getOrDefault(id, DEFAULT_SPAWNS); }

    public static void setOld(UUID id, int n) {
        oldCounts.put(id, Math.max(0, Math.min(MAX_SPAWNS, n)));
        save();
    }

    // ---------- /spawn e /spawnold ----------

    public static int useSpawn(ServerPlayer p) {
        int left = get(p.getUUID());
        if (left <= 0) {
            p.sendSystemMessage(TabText.parse("&dECS &7» &cVocê não tem mais spawns."));
            return 0;
        }
        Point target = worldSpawn(p.level().getServer());
        if (target == null || !teleport(p, target)) {
            p.sendSystemMessage(TabText.parse("&dECS &7» &cNão consegui encontrar o spawn do mundo."));
            return 0;
        }
        set(p.getUUID(), left - 1);
        p.sendSystemMessage(TabText.parse("&dECS &7» &fTeleportado ao spawn. Spawns restantes: &b" + (left - 1) + "&f."));
        return 1;
    }

    /** /spawnold: teleporta para 0 ~ 0 (X=0, Z=0, mantém o Y e a dimensão em que o jogador está). */
    public static int useOld(ServerPlayer p) {
        int left = getOld(p.getUUID());
        if (left <= 0) {
            p.sendSystemMessage(TabText.parse("&dECS &7» &cVocê não tem mais usos do /spawnold."));
            return 0;
        }
        try {
            MinecraftServer s = p.level().getServer();
            if (p.isPassenger()) p.stopRiding();
            String cmd = "execute as " + p.getUUID() + " at " + p.getUUID() + " run tp @s 0 ~ 0";
            s.getCommands().getDispatcher().execute(cmd, s.createCommandSourceStack().withSuppressedOutput());
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha no /spawnold", e);
            p.sendSystemMessage(TabText.parse("&dECS &7» &cNão consegui te teleportar."));
            return 0;
        }
        setOld(p.getUUID(), left - 1);
        p.sendSystemMessage(TabText.parse("&dECS &7» &fTeleportado para &b0 ~ 0&f. Usos restantes do /spawnold: &b" + (left - 1) + "&f."));
        return 1;
    }

    // ---------- aviso na primeira entrada ----------

    private static void onJoin(ServerPlayer p) {
        if (!seen.add(p.getUUID())) return;
        save();
        int n = get(p.getUUID());
        Component title = Component.literal("Novo: /spawn").withStyle(st -> st.withColor(0xFF55FF).withBold(true));
        Component sub = Component.literal("Você tem " + n + (n == 1 ? " spawn" : " spawns") + " • /spawnold: " + get2(p))
                .withStyle(st -> st.withColor(0xAAAAAA));
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 100, 20));
        p.connection.send(new ClientboundSetSubtitleTextPacket(sub));
        p.connection.send(new ClientboundSetTitleTextPacket(title));
        p.sendSystemMessage(TabText.parse("&dECS &7» &fAgora existe o &b/spawn&f (você tem &b" + n
                + "&f) e o &b/spawnold&f (você tem &b" + get2(p) + "&f)."));
    }

    private static int get2(ServerPlayer p) { return getOld(p.getUUID()); }

    // ---------- localizar e teleportar ----------

    /** Dimensão (id, ex.: minecraft:overworld) + posição. */
    private record Point(String dim, BlockPos pos) {}

    private static Point worldSpawn(MinecraftServer s) {
        Object level = s.overworld();
        // 1.21.9+: getRespawnData(); antes: getSharedSpawnPos()
        Point p = fromData(call(level, "getRespawnData"));
        if (p != null) return p;
        Object bp = call(level, "getSharedSpawnPos");
        if (bp instanceof BlockPos b) return new Point("minecraft:overworld", b);
        return null;
    }

    /** Lê RespawnData (pos() pode ser GlobalPos ou BlockPos). */
    private static Point fromData(Object data) {
        if (data == null) return null;
        Object pos = call(data, "pos");
        if (pos instanceof GlobalPos g) return new Point(dimId(g.dimension()), g.pos());
        if (pos instanceof BlockPos b) {
            Object dim = call(data, "dimension");
            return new Point(dim instanceof ResourceKey<?> k ? dimId(k) : "minecraft:overworld", b);
        }
        return null;
    }

    private static boolean teleport(ServerPlayer p, Point t) {
        try {
            MinecraftServer s = p.level().getServer();
            if (p.isPassenger()) p.stopRiding();
            String cmd = String.format(Locale.ROOT, "execute in %s run tp %s %.1f %d %.1f",
                    t.dim(), p.getUUID(), t.pos().getX() + 0.5, t.pos().getY(), t.pos().getZ() + 0.5);
            s.getCommands().getDispatcher().execute(cmd, s.createCommandSourceStack().withSuppressedOutput());
            return true;
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao teleportar para o spawn", e);
            return false;
        }
    }

    /** ResourceKey#toString = "ResourceKey[minecraft:dimension / minecraft:overworld]" -> "minecraft:overworld". */
    private static String dimId(ResourceKey<?> k) {
        String str = k.toString();
        int i = str.lastIndexOf(" / ");
        return i >= 0 && str.endsWith("]") ? str.substring(i + 3, str.length() - 1) : "minecraft:overworld";
    }

    private static Object call(Object target, String name) {
        try {
            Method m = target.getClass().getMethod(name);
            return m.invoke(target);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- persistência ----------

    private static Path file() { return Expurgo.dir().resolve("spawn.json"); }

    private static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            counts.clear(); oldCounts.clear(); seen.clear();
            if (o.has("counts")) o.getAsJsonObject("counts").entrySet().forEach(e -> counts.put(UUID.fromString(e.getKey()), e.getValue().getAsInt()));
            if (o.has("oldCounts")) o.getAsJsonObject("oldCounts").entrySet().forEach(e -> oldCounts.put(UUID.fromString(e.getKey()), e.getValue().getAsInt()));
            if (o.has("oldUsed")) o.getAsJsonArray("oldUsed").forEach(e -> oldCounts.put(UUID.fromString(e.getAsString()), 0)); // formato antigo
            if (o.has("seen")) o.getAsJsonArray("seen").forEach(e -> seen.add(UUID.fromString(e.getAsString())));
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao ler spawn.json", e);
        }
    }

    private static void save() {
        try {
            JsonObject o = new JsonObject();
            JsonObject c = new JsonObject();
            counts.forEach((k, v) -> c.addProperty(k.toString(), v));
            o.add("counts", c);
            JsonObject oc = new JsonObject();
            oldCounts.forEach((k, v) -> oc.addProperty(k.toString(), v));
            o.add("oldCounts", oc);
            com.google.gson.JsonArray b = new com.google.gson.JsonArray();
            seen.forEach(u -> b.add(u.toString()));
            o.add("seen", b);
            Files.writeString(file(), GSON.toJson(o));
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao salvar spawn.json", e);
        }
    }
}
