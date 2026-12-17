package br.com.irmandade.imdd.cs4;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.mixin.PlayerProfileAccessor;
import br.com.irmandade.imdd.vanish.VanishState;
import com.mojang.authlib.GameProfile;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Disfarce do Relógio Lendário: troca o GameProfile do jogador (nome + skin) e mantém o UUID, então inventário,
 * permissões e dados salvos continuam dele. Nome no tab, chat, /tell, sugestões e painel de report seguem o perfil.
 * No cliente, PlayerInfoMixin e PlayerNameMixin atualizam a skin e o nick acima da cabeça.
 */
public final class Cs4Disguise {
    private static final Map<UUID, GameProfile> ORIGINAL = new HashMap<>();   // perfil verdadeiro de quem está com perfil trocado
    private static final Set<UUID> CLOCK = new HashSet<>();                    // disfarçados pelo Relógio Lendário
    private static final Map<UUID, String> NICKS = new HashMap<>();            // nick definido por /nick (tem prioridade sobre o Relógio)

    private Cs4Disguise() {}

    /** Perfil verdadeiro (mesmo que o jogador esteja disfarçado ou com /nick). */
    public static GameProfile originalOf(ServerPlayer p) {
        return ORIGINAL.getOrDefault(p.getUUID(), p.getGameProfile());
    }

    /** Disfarçado pelo Relógio (o /nick não conta: o Relógio não desfaz o /nick). */
    public static boolean isDisguised(ServerPlayer p) { return CLOCK.contains(p.getUUID()); }

    public static boolean hasNick(UUID id) { return NICKS.containsKey(id); }

    public static String nickOf(UUID id) { return NICKS.get(id); }

    public static void disguise(ServerPlayer p, GameProfile target) {
        GameProfile real = originalOf(p);
        ORIGINAL.put(p.getUUID(), real);
        CLOCK.add(p.getUUID());
        apply(p, new GameProfile(p.getUUID(), target.name(), target.properties()));
        Imdd.LOGGER.info("Relógio Lendário: {} agora aparece como {}", real.name(), target.name());
    }

    /** Desfaz o disfarce do Relógio; se o jogador tem /nick, volta para o nick. */
    public static void reveal(ServerPlayer p) {
        if (!CLOCK.remove(p.getUUID())) return;
        GameProfile real = ORIGINAL.get(p.getUUID());
        if (real == null) return;
        String nick = NICKS.get(p.getUUID());
        if (nick != null) {
            apply(p, new GameProfile(p.getUUID(), nick, real.properties()));
        } else {
            ORIGINAL.remove(p.getUUID());
            apply(p, real);
        }
        Imdd.LOGGER.info("Relógio Lendário: {} voltou ao normal", real.name());
    }

    // ---------------- /nick ----------------

    /** Troca o nome (mantém a skin do próprio jogador). */
    public static void setNick(ServerPlayer p, String nick) {
        GameProfile real = originalOf(p);
        ORIGINAL.put(p.getUUID(), real);
        NICKS.put(p.getUUID(), nick);
        CLOCK.remove(p.getUUID());
        apply(p, new GameProfile(p.getUUID(), nick, real.properties()));
        Imdd.LOGGER.info("/nick: {} agora aparece como {}", real.name(), nick);
    }

    /** @return true se o jogador tinha um nick. */
    public static boolean removeNick(ServerPlayer p) {
        if (NICKS.remove(p.getUUID()) == null) return false;
        CLOCK.remove(p.getUUID());
        GameProfile real = ORIGINAL.remove(p.getUUID());
        if (real != null) apply(p, real);
        Imdd.LOGGER.info("/nick: {} voltou ao nome normal", real == null ? p.getGameProfile().name() : real.name());
        return true;
    }

    /** Ao sair do servidor: devolve o perfil sem mandar pacotes (o disfarce não sobrevive à reconexão; o /nick é reaplicado ao entrar). */
    static void forget(ServerPlayer p) {
        CLOCK.remove(p.getUUID());
        GameProfile real = ORIGINAL.remove(p.getUUID());
        if (real != null) ((PlayerProfileAccessor) p).imdd$setGameProfile(real);
    }

    static void revealAll(MinecraftServer server) {
        if (CLOCK.isEmpty()) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) reveal(p);
    }

    private static void apply(ServerPlayer p, GameProfile profile) {
        ((PlayerProfileAccessor) p).imdd$setGameProfile(profile);
        MinecraftServer server = ((ServerLevel) p.level()).getServer();
        PlayerList list = server.getPlayerList();
        list.broadcastAll(new ClientboundPlayerInfoRemovePacket(List.of(p.getUUID())));
        list.broadcastAll(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(p)));
        if (VanishState.isVanished(p.getUUID())) VanishState.refresh(server, true);
    }
}
