package br.com.irmandade.imdd.season;

import br.com.irmandade.imdd.Imdd;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Estado das temporadas, por mundo, em &lt;mundo&gt;/ecs_temporadas.json. As chaves são o UUID do jogador. */
final class SeasonData {
    static final class Banner {
        String color;
        String name;
        long lastSeen;     // última vez que a bandeira esteve no inventário do dono
        transient Boolean blocked;   // só para avisar quando muda
    }

    Map<String, Integer> hearts = new HashMap<>();          // IMDD 2: corações ganhos (+) ou perdidos (-)
    Map<String, Banner> banners = new HashMap<>();          // CS 3
    Set<String> renegades = new HashSet<>();                // CS 5
    Map<String, String> farms = new LinkedHashMap<>();      // CS 1: nome do jogador -> farm
    List<String[]> duos = new ArrayList<>();                // CS 5: {uuid1, uuid2}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path file(MinecraftServer s) { return s.getWorldPath(LevelResource.ROOT).resolve("ecs_temporadas.json"); }

    static SeasonData load(MinecraftServer s) {
        try {
            Path f = file(s);
            if (Files.exists(f)) {
                SeasonData d = GSON.fromJson(Files.readString(f), SeasonData.class);
                if (d != null) return d;
            }
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao ler ecs_temporadas.json", e);
        }
        return new SeasonData();
    }

    void save(MinecraftServer s) {
        try {
            Files.writeString(file(s), GSON.toJson(this));
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao salvar ecs_temporadas.json", e);
        }
    }
}
