package br.com.irmandade.imdd.relic;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.expurgo.Expurgo;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Contador por jogador salvo em config/imdd/<arquivo>.json (usado nas garantias "pity"). */
final class PityStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final String fileName;
    private final Map<UUID, Integer> counts = new HashMap<>();

    PityStore(String fileName) { this.fileName = fileName; }

    /** Soma 1 e devolve o valor ANTERIOR (quantos já tinha antes desta). */
    int increment(UUID u) {
        int before = counts.getOrDefault(u, 0);
        counts.put(u, before + 1);
        save();
        return before;
    }

    void reset(UUID u) { counts.put(u, 0); save(); }

    /** Zera o contador de TODOS os jogadores. */
    void resetAll() { counts.clear(); save(); }

    private Path file() { return Expurgo.dir().resolve(fileName); }

    void save() {
        try {
            JsonObject o = new JsonObject();
            counts.forEach((u, c) -> o.addProperty(u.toString(), c));
            Files.writeString(file(), GSON.toJson(o));
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao salvar {}", fileName, e);
        }
    }

    void load() {
        counts.clear();
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            for (Map.Entry<String, JsonElement> e : o.entrySet()) counts.put(UUID.fromString(e.getKey()), e.getValue().getAsInt());
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao ler {}", fileName, e);
        }
    }
}
