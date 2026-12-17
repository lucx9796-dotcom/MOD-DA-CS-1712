package br.com.irmandade.imdd.effects;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.tab.TabText;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Eclipse Effects SMP:
 *  - matar um jogador dá um efeito POSITIVO permanente (sorteado; se já tem todos, um deles sobe de nível);
 *  - morrer (por qualquer causa) dá um efeito NEGATIVO permanente (sorteado; se já tem todos, um deles sobe de nível);
 *  - a ÚNICA forma de tirar um efeito negativo é matar outro jogador (cada kill tira um, sorteado).
 * Os efeitos são aplicados com duração infinita e reaplicados ao renascer, ao entrar e a cada 5s (leite não resolve).
 * Estado salvo em config/imdd/effects_smp.json.
 */
public final class EffectsSmp {
    private record Def(String id, String label, int maxAmp) {}

    private static final List<Def> GOOD = List.of(
            new Def("speed", "Velocidade", 2), new Def("strength", "Força", 2), new Def("resistance", "Resistência", 1),
            new Def("haste", "Pressa", 2), new Def("regeneration", "Regeneração", 1), new Def("jump_boost", "Super Pulo", 2),
            new Def("health_boost", "Vida Extra", 2), new Def("fire_resistance", "Resistência ao Fogo", 0),
            new Def("night_vision", "Visão Noturna", 0), new Def("water_breathing", "Respiração Aquática", 0),
            new Def("luck", "Sorte", 0));
    private static final List<Def> BAD = List.of(
            new Def("slowness", "Lentidão", 1), new Def("weakness", "Fraqueza", 1), new Def("mining_fatigue", "Fadiga", 1),
            new Def("hunger", "Fome", 1), new Def("unluck", "Azar", 0));
    private static final String[] ROMAN = {"I", "II", "III", "IV"};
    private static final String P = "&dECS &7» &f";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** uuid -> (id do efeito -> amplificador). */
    private static final Map<UUID, Map<String, Integer>> good = new LinkedHashMap<>();
    private static final Map<UUID, Map<String, Integer>> bad = new LinkedHashMap<>();
    private static MinecraftServer server;

    private EffectsSmp() {}

    private static boolean on() { return DynamicState.is(DynamicState.EFFECTS); }

    // ---------- init ----------

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> { server = s; load(); });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> server = null);

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!on() || !(entity instanceof ServerPlayer victim)) return;
            ServerPlayer killer = source.getEntity() instanceof ServerPlayer k && k != victim ? k : null;
            if (killer != null) {
                String freed = removeOneBad(killer);
                String won = grant(good.computeIfAbsent(killer.getUUID(), u -> new LinkedHashMap<>()), GOOD);
                if (won != null) say(killer, "&a+ Efeito permanente: &e" + won);
                else say(killer, "&7Seus efeitos positivos já estão no máximo.");
                if (freed != null) say(killer, "&a- Efeito negativo removido: &e" + freed);
            }
            String lost = grant(bad.computeIfAbsent(victim.getUUID(), u -> new LinkedHashMap<>()), BAD);
            if (lost != null) say(victim, "&c+ Efeito negativo permanente: &e" + lost + "&f. Só mata outro jogador para tirar.");
            else say(victim, "&7Seus efeitos negativos já estão no máximo.");
            save();
        });

        // morrer limpa os efeitos: reaplica tudo ao renascer e ao entrar
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> { if (on()) apply(newPlayer); });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
            ServerPlayer p = handler.getPlayer();
            if (on()) apply(p);
            else clearApplied(p);   // saiu da dinâmica enquanto estava offline
        });
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (!on() || s.getTickCount() % 100 != 0) return;
            for (ServerPlayer p : s.getPlayerList().getPlayers()) if (!p.isSpectator()) apply(p);
        });
    }

    /** Chamado pelo DynamicState quando o Effects SMP deixa de estar ativo: tira os efeitos de quem está online. */
    public static void onLeave(MinecraftServer s) {
        for (ServerPlayer p : s.getPlayerList().getPlayers()) clearApplied(p);
    }

    // ---------- regras ----------

    /** Dá um efeito novo; se o jogador já tem todos, sobe o nível de um. Retorna "Nome nível" ou null se já está no máximo. */
    private static String grant(Map<String, Integer> owned, List<Def> pool) {
        List<Def> fresh = new ArrayList<>();
        for (Def d : pool) if (!owned.containsKey(d.id())) fresh.add(d);
        if (!fresh.isEmpty()) {
            Def d = fresh.get((int) (Math.random() * fresh.size()));
            owned.put(d.id(), 0);
            return d.label() + " " + ROMAN[0];
        }
        List<Def> up = new ArrayList<>();
        for (Def d : pool) if (owned.get(d.id()) < d.maxAmp()) up.add(d);
        if (up.isEmpty()) return null;
        Def d = up.get((int) (Math.random() * up.size()));
        int amp = owned.merge(d.id(), 1, Integer::sum);
        return d.label() + " " + ROMAN[Math.min(amp, ROMAN.length - 1)];
    }

    /** Cada kill tira UM efeito negativo (sorteado). Retorna o nome ou null se não havia nenhum. */
    private static String removeOneBad(ServerPlayer killer) {
        Map<String, Integer> owned = bad.get(killer.getUUID());
        if (owned == null || owned.isEmpty()) return null;
        List<String> ids = new ArrayList<>(owned.keySet());
        String id = ids.get((int) (Math.random() * ids.size()));
        owned.remove(id);
        run("effect clear " + killer.getUUID() + " minecraft:" + id);   // o killer está vivo: tira já
        return label(id);
    }

    private static String label(String id) {
        for (Def d : GOOD) if (d.id().equals(id)) return d.label();
        for (Def d : BAD) if (d.id().equals(id)) return d.label();
        return id;
    }

    // ---------- aplicar ----------

    private static void apply(ServerPlayer p) {
        give(p, good.get(p.getUUID()));
        give(p, bad.get(p.getUUID()));
    }

    private static void give(ServerPlayer p, Map<String, Integer> owned) {
        if (owned == null) return;
        for (Map.Entry<String, Integer> e : owned.entrySet()) {
            run("effect give " + p.getUUID() + " minecraft:" + e.getKey() + " infinite " + e.getValue() + " true");
        }
    }

    private static void clearApplied(ServerPlayer p) {
        clearAll(p, good.get(p.getUUID()));
        clearAll(p, bad.get(p.getUUID()));
    }

    private static void clearAll(ServerPlayer p, Map<String, Integer> owned) {
        if (owned == null) return;
        for (String id : owned.keySet()) run("effect clear " + p.getUUID() + " minecraft:" + id);
    }

    private static void run(String command) {
        if (server == null) return;
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    private static void say(ServerPlayer p, String msg) { p.sendSystemMessage(TabText.parse(P + msg)); }

    // ---------- comandos (op) ----------

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("efeitos")
                .requires(DynamicState.op().and(src -> on()))
                .then(Commands.literal("lista").then(Commands.argument("jogador", EntityArgument.player()).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "jogador");
                    c.getSource().sendSuccess(() -> TabText.parse(P + "&e" + p.getName().getString()
                            + " &7| &aPositivos: &f" + describe(good.get(p.getUUID()))
                            + " &7| &cNegativos: &f" + describe(bad.get(p.getUUID()))), false);
                    return 1;
                })))
                .then(Commands.literal("resetar").then(Commands.argument("jogador", EntityArgument.player()).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "jogador");
                    clearApplied(p);
                    good.remove(p.getUUID());
                    bad.remove(p.getUUID());
                    save();
                    c.getSource().sendSuccess(() -> TabText.parse(P + "Efeitos de &e" + p.getName().getString() + " &fzerados."), true);
                    return 1;
                }))));
    }

    private static String describe(Map<String, Integer> m) {
        if (m == null || m.isEmpty()) return "nenhum";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(label(e.getKey())).append(' ').append(ROMAN[Math.min(e.getValue(), ROMAN.length - 1)]);
        }
        return sb.toString();
    }

    // ---------- persistência ----------

    private static Path file() { return Expurgo.dir().resolve("effects_smp.json"); }

    private static void load() {
        good.clear();
        bad.clear();
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            read(o, "good", good);
            read(o, "bad", bad);
        } catch (Exception e) { Imdd.LOGGER.error("Falha ao ler effects_smp.json", e); }
    }

    private static void read(JsonObject o, String key, Map<UUID, Map<String, Integer>> into) {
        if (!o.has(key)) return;
        for (Map.Entry<String, com.google.gson.JsonElement> e : o.getAsJsonObject(key).entrySet()) {
            try {
                Map<String, Integer> m = new LinkedHashMap<>();
                for (Map.Entry<String, com.google.gson.JsonElement> x : e.getValue().getAsJsonObject().entrySet()) m.put(x.getKey(), x.getValue().getAsInt());
                into.put(UUID.fromString(e.getKey()), m);
            } catch (Exception ignored) {}
        }
    }

    private static void save() {
        try {
            JsonObject o = new JsonObject();
            o.add("good", write(good));
            o.add("bad", write(bad));
            Files.writeString(file(), GSON.toJson(o));
        } catch (Exception e) { Imdd.LOGGER.error("Falha ao salvar effects_smp.json", e); }
    }

    private static JsonObject write(Map<UUID, Map<String, Integer>> from) {
        JsonObject out = new JsonObject();
        from.forEach((id, m) -> {
            JsonObject j = new JsonObject();
            m.forEach(j::addProperty);
            out.add(id.toString(), j);
        });
        return out;
    }
}
