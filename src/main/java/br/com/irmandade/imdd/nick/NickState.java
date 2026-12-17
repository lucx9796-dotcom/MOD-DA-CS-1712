package br.com.irmandade.imdd.nick;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.cs4.Cs4Disguise;
import br.com.irmandade.imdd.expurgo.Expurgo;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/**
 * /nick: troca o nome do jogador (tab, chat, /tell, nick acima da cabeça) usando o mesmo disfarce do Relógio Lendário,
 * mas com qualquer nome. A skin continua a do próprio jogador. Os nicks ficam salvos em config/imdd/nicks.json
 * e voltam sozinhos quando o jogador reconecta.
 */
public final class NickState {
    /** Mesmas regras de nome do jogo: 1 a 16 caracteres ASCII visíveis, sem espaço. */
    private static final Pattern VALID = Pattern.compile("^[\\x21-\\x7E]{1,16}$");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<UUID, String> SAVED = new LinkedHashMap<>();

    private static final String[] POOL = {
            "Steve", "Alex", "Herobrine", "Creeper", "Enderman", "Zumbi", "Esqueleto", "Aldeao", "Pillager", "Wither",
            "mosquinhas054", "pao_de_queijo", "xX_Mineiro_Xx", "tio_do_pave", "Batata_Frita", "Jorginho_PVP", "Zeca_Urubu",
            "lucas123", "gabriel_br", "mestre_dos_cubos", "Noob_Master", "ProPlayer_2009", "Dono_da_Farm", "Cabeca_de_Ovo",
            "sem_nome", "Ze_Ninguem", "Fantasma", "Sapo_Cururu", "Coxinha", "Mandioca", "Pamonha", "Tapioca", "Brigadeiro",
            "Jabuticaba", "Goiabada", "Queijadinha", "Mortadela", "Pernilongo", "Muricoca", "Pernalonga", "Capivara",
            "Tartaruga_Ninja", "Pinguim_Bravo", "Gato_Preto", "Lobo_Solitario", "AFK_Eterno", "Lag_Master", "Ping999",
            "Sono_Profundo", "Cafeteira", "Ventilador", "Geladeira", "Controle_Remoto", "Chinelo_Voador", "Bolacha",
            "Pedra_Filosofal", "Bloco_de_Terra", "Tocha_Apagada", "Picareta_Quebrada", "Lava_Fria", "Diamante_Falso"
    };
    private static final String[] A = {"Super", "Mega", "Ultra", "Dark", "Pro", "Noob", "Tio", "Seu", "Mestre", "Rei", "Ze", "Dr", "Mini", "Big", "Sr"};
    private static final String[] B = {"Mosquito", "Pao", "Queijo", "Mineiro", "Dragao", "Ninja", "Pato", "Zumbi", "Cubo", "Creeper", "Lobo", "Gato", "Urso", "Sapo", "Bolo"};

    private NickState() {}

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> load());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer p = handler.getPlayer();
            String nick = SAVED.get(p.getUUID());
            if (nick != null) Cs4Disguise.setNick(p, nick);
        });
    }

    public static boolean isValid(String nick) { return nick != null && VALID.matcher(nick).matches(); }

    public static void set(ServerPlayer p, String nick) {
        SAVED.put(p.getUUID(), nick);
        Cs4Disguise.setNick(p, nick);
        save();
    }

    public static boolean remove(ServerPlayer p) {
        boolean had = SAVED.remove(p.getUUID()) != null;
        boolean applied = Cs4Disguise.removeNick(p);
        if (had) save();
        return had || applied;
    }

    /** Nick aleatório que não é o de nenhum jogador online. */
    public static String random(net.minecraft.server.MinecraftServer server) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 50; i++) {
            String n;
            if (r.nextBoolean()) {
                n = POOL[r.nextInt(POOL.length)];
            } else {
                n = A[r.nextInt(A.length)] + B[r.nextInt(B.length)] + (r.nextInt(3) == 0 ? "" : String.valueOf(r.nextInt(1000)));
            }
            if (n.length() > 16) n = n.substring(0, 16);
            if (!isValid(n)) continue;
            final String name = n;
            boolean taken = server.getPlayerList().getPlayers().stream()
                    .anyMatch(o -> o.getGameProfile().name().equalsIgnoreCase(name) || Cs4Disguise.originalOf(o).name().equalsIgnoreCase(name));
            if (!taken) return n;
        }
        return "Jogador" + r.nextInt(10000);
    }

    // ---------- arquivo ----------

    private static Path file() { return Expurgo.dir().resolve("nicks.json"); }

    private static void load() {
        SAVED.clear();
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            if (o == null) return;
            for (var e : o.entrySet()) {
                try {
                    String nick = e.getValue().getAsString();
                    if (isValid(nick)) SAVED.put(UUID.fromString(e.getKey()), nick);
                } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            Imdd.LOGGER.warn("Não consegui ler nicks.json", e);
        }
    }

    private static void save() {
        try {
            JsonObject o = new JsonObject();
            for (var e : SAVED.entrySet()) o.addProperty(e.getKey().toString(), e.getValue());
            Files.writeString(file(), GSON.toJson(o));
        } catch (Exception e) {
            Imdd.LOGGER.warn("Não consegui salvar nicks.json", e);
        }
    }
}
