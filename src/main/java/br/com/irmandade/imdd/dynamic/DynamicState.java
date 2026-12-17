package br.com.irmandade.imdd.dynamic;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.net.DynamicChoosePayload;
import br.com.irmandade.imdd.net.DynamicOpenPayload;
import br.com.irmandade.imdd.tab.TabText;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Dinâmica do servidor (por mundo). Uma ou MAIS ficam ativas ao mesmo tempo (/dinamica juntar cs4 cs3):
 *  - IMDD: relíquias, sorteio/entrega e Dia do Expurgo (tudo do mod Irmandade);
 *  - CS4: relíquias lendárias próprias (pacote cs4/), sem eventos e sem as relíquias do IMDD;
 *  - demais temporadas: regras em season/.
 * Juntadas, cada uma continua com as suas regras (é uma dinâmica nova, feita da soma delas).
 * O /hardcore e os utilitários (/pvp, /tab, /desaparecer, /spawn) não dependem da dinâmica.
 *
 * Mundo novo: ninguém sem OP entra (kick) até um ADM escolher a dinâmica na tela "Dinamicas" (ou por /dinamica).
 * Mundo que já tinha jogadores antes desta função: assume IMDD (era o que já rodava).
 * Salvo em &lt;mundo&gt;/imdd_dynamic.json ("dynamic": "cs4" ou, juntadas, "cs4+cs3").
 */
public final class DynamicState {
    public static final String IMDD = "imdd";
    public static final String CS4 = "cs4";
    public static final String IMDD1 = "imdd1", IMDD2 = "imdd2", IMDD4 = "imdd4", CS1 = "cs1", CS3 = "cs3", CS5 = "cs5";
    /** Estruturas: proteção das estruturas das duplas contra invasão e roubo (pacote estruturas/). Pode ser juntada a outras. */
    public static final String ESTRUTURAS = "estruturas";
    /** Temporadas da Eclipse (por enquanto só mudam o tab). */
    public static final String LIFESTEAL = "lifesteal", EFFECTS = "effects", CELESTIAL = "celestial";
    /** Hardcore da Eclipse: morrer para jogador custa vida; sem vidas, a cabeça cai e só colocá-la no chão revive (pacote hardcore/HardcoreSeason). */
    public static final String HARDCORE = "hardcore";
    public static final String COSMO1 = "cosmo1", COSMO2 = "cosmo2";
    public static final String ORIGENS = "origens", AURORA1 = "aurora1", AURORA2 = "aurora2", AURORASMP = "aurorasmp";
    public static final List<String> ALL = List.of(IMDD, CS4, IMDD1, IMDD2, IMDD4, CS1, CS3, CS5, ESTRUTURAS, LIFESTEAL, EFFECTS, CELESTIAL, HARDCORE, COSMO1, COSMO2, ORIGENS, AURORA1, AURORA2, AURORASMP);

    private static final Gson GSON = new Gson();
    private static final Predicate<CommandSourceStack> OP = Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);
    /** Separador das dinâmicas juntadas no texto salvo/enviado ao cliente (ex.: "cs4+cs3"). */
    public static final String SEP = "+";

    private static volatile String current = null;                 // null = ainda não escolhida; juntadas: "cs4+cs3"
    private static volatile List<String> active = List.of();       // ids ativos, na ordem de ALL
    private static MinecraftServer server;

    private DynamicState() {}

    // ---------- consulta ----------

    /** Dinâmica ativa como texto ("cs4" ou, juntadas, "cs4+cs3"), ou null se o servidor ainda não escolheu. */
    public static String current() { return current; }

    /** Ids das dinâmicas ativas (vazio se ainda não escolheu). */
    public static List<String> active() { return active; }

    public static boolean isSet() { return !active.isEmpty(); }

    /** true se a dinâmica está ativa (sozinha ou juntada com outras). */
    public static boolean is(String id) { return active.contains(id); }

    /** true se há mais de uma dinâmica ativa (/dinamica juntar). */
    public static boolean isMerged() { return active.size() > 1; }

    /** true se é a única dinâmica ativa. */
    public static boolean isOnly(String id) { return active.size() == 1 && active.get(0).equals(id); }

    /** true se o IMDD está ativo (sozinho ou juntado): Dia do Expurgo e demais eventos. */
    public static boolean isImdd() { return is(IMDD); }

    /** true se a CS4 está ativa (sozinha ou juntada): relíquias lendárias do pacote CS4 (pacote cs4/). */
    public static boolean isCs4() { return is(CS4); }

    /** true se os itens celestiais (/relics "ECS» Relíquia", 18 slots) estão ativos: Itens Celestial e Life-Steal. */
    public static boolean celestialItems() { return is(CELESTIAL) || is(LIFESTEAL); }

    /** Habilidades da CS4 valem também para os itens celestiais. */
    public static boolean cs4Abilities() { return is(CS4) || celestialItems(); }

    /** Habilidades das relíquias do IMDD valem também para os itens celestiais (sem entrega/sorteio). */
    public static boolean imddAbilities() { return is(IMDD) || celestialItems(); }

    /** true se o IMDD está ativo: relíquias do IMDD (entrega, sorteio, habilidades). Sem o IMDD elas ficam inativas. */
    public static boolean hasImddRelics() { return is(IMDD); }

    /** Nome de uma dinâmica ("CS 4") ou de várias juntadas ("CS 4 + CS 3"). */
    public static String label(String ids) {
        if (ids == null || ids.isEmpty()) return "nenhuma";
        StringBuilder sb = new StringBuilder();
        for (String id : ids.split("\\" + SEP)) {
            if (id.isEmpty()) continue;
            if (sb.length() > 0) sb.append(" + ");
            sb.append(labelOne(id));
        }
        return sb.length() == 0 ? "nenhuma" : sb.toString();
    }

    private static String labelOne(String id) {
        return switch (id) {
            case IMDD -> "IMDD 5";
            case IMDD1 -> "IMDD 1";
            case IMDD2 -> "IMDD 2 (Life Steal)";
            case IMDD4 -> "IMDD 4";
            case CS1 -> "CS 1";
            case CS3 -> "CS 3";
            case CS4 -> "CS 4";
            case CS5 -> "CS 5";
            case ESTRUTURAS -> "Estruturas";
            case COSMO1 -> "Cosmo 1";
            case COSMO2 -> "Cosmo 2";
            case ORIGENS -> "Guardians Origens";
            case AURORA1 -> "Aurora I";
            case AURORA2 -> "Aurora II";
            case AURORASMP -> "Aurora SMP";
            case LIFESTEAL -> "Eclipse Life-Steal";
            case EFFECTS -> "Eclipse Effects SMP";
            case CELESTIAL -> "Eclipse Itens Celestial";
            case HARDCORE -> "Eclipse Hardcore";
            default -> "nenhuma";
        };
    }

    /** Converte o que o ADM digitou (cs4, cs, imdd, imdd5...) no id da dinâmica; null se não existe. */
    public static String resolve(String token) {
        if (token == null) return null;
        String t = token.trim().toLowerCase(Locale.ROOT);
        if (t.equals("cs")) return CS4;       // /dinamica cs sempre foi a CS 4
        if (t.equals("imdd5")) return IMDD;
        return ALL.contains(t) ? t : null;
    }

    /** Ordena na ordem de ALL e tira repetidos: "cs3 cs4 cs4" e "cs4 cs3" viram a mesma dinâmica. */
    private static List<String> canonical(List<String> ids) {
        List<String> out = new ArrayList<>();
        for (String id : ALL) if (ids.contains(id)) out.add(id);
        return List.copyOf(out);
    }

    private static void setActive(List<String> ids) {
        active = ids;
        current = ids.isEmpty() ? null : String.join(SEP, ids);
    }

    /** /expurgo: só para OP e só na dinâmica IMDD. */
    public static Predicate<CommandSourceStack> imddOp() { return OP.and(src -> isImdd()); }

    /** /relics: só para OP e nas dinâmicas com relíquias (IMDD 5 ou CS4). */
    public static Predicate<CommandSourceStack> relicsOp() { return OP.and(src -> isImdd() || isCs4() || celestialItems()); }

    public static Predicate<CommandSourceStack> op() { return OP; }

    public static boolean isAdmin(ServerPlayer p) {
        try { if (OP.test(p.createCommandSourceStack())) return true; } catch (Exception ignored) {}
        // mundo local (host): o dono sempre consegue escolher
        return server != null && !server.isDedicatedServer() && server.getPlayerList().getPlayerCount() <= 1;
    }

    // ---------- init ----------

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(DynamicState::load);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> { server = null; setActive(List.of()); });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> onJoin(handler.getPlayer()));
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            // enquanto não escolhida, reabre a tela dos ADMs a cada 2s (a tela de carregamento do mundo pode fechá-la)
            if (isSet() || s.getTickCount() % 40 != 0) return;
            for (ServerPlayer p : s.getPlayerList().getPlayers()) if (isAdmin(p)) sendOpen(p, false);
        });
        ServerPlayNetworking.registerGlobalReceiver(DynamicChoosePayload.TYPE, (payload, context) -> {
            ServerPlayer p = context.player();
            if (server == null || !isAdmin(p) || !ALL.contains(payload.id())) return;
            if (isOnly(payload.id())) return;   // clicar numa temporada separa as juntadas e fica só com ela
            switchTo(server, payload.id(), p.getName().getString());
        });
    }

    private static void onJoin(ServerPlayer p) {
        if (isSet()) return;
        if (!isAdmin(p)) {
            p.connection.disconnect(Component.literal("O servidor ainda não foi configurado.\nUm ADM precisa entrar e escolher a dinâmica. Tente de novo em instantes."));
            return;
        }
        sendOpen(p, true);
    }

    /** Abre a tela "Dinamicas" para um ADM. Sem o mod no cliente, avisa no chat. */
    public static void sendOpen(ServerPlayer p, boolean chatFallback) {
        if (ServerPlayNetworking.canSend(p, DynamicOpenPayload.TYPE)) {
            ServerPlayNetworking.send(p, new DynamicOpenPayload(current == null ? "" : current, true));
        } else if (chatFallback) {
            p.sendSystemMessage(TabText.parse("&dECS &7» &fEscolha a dinâmica: &e/dinamica imdd &fou &e/dinamica cs &f(ou junte: &e/dinamica juntar cs4 cs3&f)"));
        }
    }

    // ---------- troca ----------

    /** Troca para UMA dinâmica (separa se havia várias juntadas). */
    public static boolean switchTo(MinecraftServer s, String id, String by) {
        return switchTo(s, List.of(id), by);
    }

    /**
     * Troca a dinâmica ativa por uma ou mais (juntar). Saindo do IMDD o Dia do Expurgo é encerrado; as relíquias
     * NÃO são apagadas. Temporadas que entram agora são avisadas (Seasons.onSwitch); as que já estavam ativas
     * seguem sem reiniciar. Retorna false se algum id for inválido, a lista for vazia ou já for exatamente a atual.
     */
    public static boolean switchTo(MinecraftServer s, List<String> ids, String by) {
        if (ids.isEmpty() || !ALL.containsAll(ids)) return false;
        List<String> next = canonical(ids);
        if (next.equals(active)) return false;
        List<String> old = active;
        setActive(next);   // já vale: os ganchos das dinâmicas que saíram passam a ficar inativos antes da limpeza
        save();
        Imdd.LOGGER.info("Dinâmica: {} -> {} (por {})", old, next, by);

        if ((old.contains(IMDD) && !next.contains(IMDD)) || (old.contains(CELESTIAL) && !next.contains(CELESTIAL))) leaveImdd(s);   // as relíquias continuam: só os eventos acabam
        if (old.contains(EFFECTS) && !next.contains(EFFECTS)) br.com.irmandade.imdd.effects.EffectsSmp.onLeave(s);   // tira os efeitos permanentes
        if (old.contains(HARDCORE) && !next.contains(HARDCORE)) br.com.irmandade.imdd.hardcore.HardcoreSeason.onLeave(s);   // eliminados voltam ao survival
        for (String id : next) if (!old.contains(id)) br.com.irmandade.imdd.season.Seasons.onSwitch(s, id);

        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            s.getCommands().sendCommands(p);   // /relics, /expurgo, /farms... aparecem/somem
            if (ServerPlayNetworking.canSend(p, DynamicOpenPayload.TYPE)) ServerPlayNetworking.send(p, new DynamicOpenPayload(current, false)); // fecha a tela
        }
        String msg = next.size() > 1 ? "&dECS &7» &fDinâmicas juntas: &e" : "&dECS &7» &fDinâmica do servidor: &e";
        s.getPlayerList().broadcastSystemMessage(TabText.parse(msg + label(current) + "&f."), false);
        return true;
    }

    /** Saindo do IMDD: o Dia do Expurgo (evento) é encerrado. Relíquias e entregas seguem valendo na CS4. */
    private static void leaveImdd(MinecraftServer s) {
        if (Expurgo.isActive()) Expurgo.end(s);
    }

    // ---------- persistência (na pasta do mundo) ----------

    private static Path file(MinecraftServer s) { return s.getWorldPath(LevelResource.ROOT).resolve("imdd_dynamic.json"); }

    private static void load(MinecraftServer s) {
        server = s;
        setActive(List.of());
        try {
            Path f = file(s);
            if (Files.exists(f)) {
                JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
                if (o != null && o.has("dynamic") && !o.get("dynamic").isJsonNull()) {
                    // um id ("cs4") ou vários juntados ("cs4+cs3"); ids que não existem mais são ignorados
                    List<String> ids = new ArrayList<>();
                    for (String id : o.get("dynamic").getAsString().split("\\" + SEP)) if (ALL.contains(id.trim())) ids.add(id.trim());
                    setActive(canonical(ids));
                }
                return;
            }
            // primeira vez neste mundo: se já havia jogadores, o mundo rodava o IMDD; se é novo, o ADM escolhe
            if (worldHasPlayers(s)) setActive(List.of(IMDD));
            save();
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao ler imdd_dynamic.json", e);
        }
    }

    private static boolean worldHasPlayers(MinecraftServer s) {
        Path dir = s.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        if (!Files.isDirectory(dir)) return false;
        try (Stream<Path> files = Files.list(dir)) {
            return files.anyMatch(p -> p.getFileName().toString().endsWith(".dat"));
        } catch (Exception e) {
            return false;
        }
    }

    private static void save() {
        if (server == null) return;
        try {
            JsonObject o = new JsonObject();
            o.addProperty("dynamic", current);
            Files.writeString(file(server), GSON.toJson(o));
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao salvar imdd_dynamic.json", e);
        }
    }
}
