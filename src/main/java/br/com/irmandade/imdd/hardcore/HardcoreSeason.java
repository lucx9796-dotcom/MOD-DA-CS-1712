package br.com.irmandade.imdd.hardcore;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.relic.RelicRegistry;
import br.com.irmandade.imdd.tab.TabText;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Eclipse Hardcore (dinâmica "hardcore"):
 *  - morrer para o Minecraft (queda, lava, mob...) = renasce normal, sem perder nada;
 *  - morrer para um JOGADOR custa 1 vida (padrão: 1 vida). Com vidas sobrando renasce normal;
 *  - ao perder a última vida: a CABEÇA do jogador cai no chão e ele vira espectador;
 *  - a única forma de voltar ao survival é colocar a cabeça dele no chão (botão direito num bloco com a cabeça na mão)
 *    ou um OP usar /hardcore reviver.
 * /hardcore vida <jogador> <quantidade> soma vidas (número negativo tira). Estado em config/imdd/hardcore_season.json.
 */
public final class HardcoreSeason {
    public static final String HEAD_KEY = "imdd_hc_head";
    public static final int DEFAULT_LIVES = 1;
    private static final String P = "&dECS &7» &f";
    private static final int RED = 0xb30000;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private record Spot(String dim, double x, double y, double z) {}

    /** Só quem teve a vida alterada; o resto tem {@link #DEFAULT_LIVES}. */
    private static final Map<UUID, Integer> lives = new LinkedHashMap<>();
    /** Eliminados (continuam espectadores, mesmo depois de sair e entrar). */
    private static final Map<UUID, String> dead = new LinkedHashMap<>();
    /** Revividos enquanto estavam offline: teleportados para cá ao entrar. */
    private static final Map<UUID, Spot> pending = new LinkedHashMap<>();

    private HardcoreSeason() {}

    private static boolean on() { return DynamicState.is(DynamicState.HARDCORE); }

    public static int lives(UUID id) { return lives.getOrDefault(id, DEFAULT_LIVES); }

    /** Soma (ou tira, se negativo) vidas; mínimo 1. Retorna o novo total. */
    public static int addLives(UUID id, int amount) {
        int now = Math.max(1, Math.min(1000, lives(id) + amount));
        lives.put(id, now);
        save();
        return now;
    }

    public static boolean isDead(UUID id) { return dead.containsKey(id); }

    // ---------- init ----------

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> load());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());

        ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
            ServerPlayer p = handler.getPlayer();
            UUID id = p.getUUID();
            if (!on()) {   // saiu da dinâmica enquanto estava offline: não fica preso no espectador
                if (dead.remove(id) != null) { p.setGameMode(GameType.SURVIVAL); save(); }
                return;
            }
            Spot spot = pending.remove(id);
            if (spot != null) {
                dead.remove(id);
                p.setGameMode(GameType.SURVIVAL);
                teleport(s, id, spot);
                save();
                say(p, "&aVocê foi revivido! Bem-vindo de volta.");
            } else if (dead.containsKey(id)) {
                p.setGameMode(GameType.SPECTATOR);
            }
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!on() || !(entity instanceof ServerPlayer victim)) return;
            // morte para o Minecraft (queda, lava, mob...): renasce normal
            if (!(source.getEntity() instanceof ServerPlayer killer) || killer == victim) return;

            UUID id = victim.getUUID();
            int left = lives(id) - 1;
            MinecraftServer s = victim.level().getServer();
            if (left > 0) {
                lives.put(id, left);
                save();
                say(victim, "&cVocê morreu para &e" + killer.getName().getString() + "&c e perdeu &b1 vida&f. Vidas restantes: &b" + left + "&f.");
                say(killer, "&fVocê tirou &b1 vida &fde &e" + victim.getName().getString() + "&f (restam &b" + left + "&f).");
                return;
            }
            // última vida: cabeça no chão e espectador
            lives.remove(id);
            dead.put(id, victim.getName().getString());
            save();
            dropHead(victim);
            s.getPlayerList().broadcastSystemMessage(Component.empty()
                    .append(Component.literal("☠ ").withStyle(st -> st.withColor(RED)))
                    .append(Component.literal(victim.getName().getString()).withStyle(st -> st.withColor(0xFFFFFF)))
                    .append(Component.literal(" foi eliminado por " + killer.getName().getString() + " e deixou a cabeça no chão.").withStyle(st -> st.withColor(RED))), false);
        });

        // depois de eliminado, ao renascer vira espectador
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (on() && dead.containsKey(newPlayer.getUUID())) newPlayer.setGameMode(GameType.SPECTATOR);
        });

        // colocar a cabeça no chão revive o dono
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!on() || !(player instanceof ServerPlayer p) || !(world instanceof ServerLevel level)) return InteractionResult.PASS;
            ItemStack held = p.getItemInHand(hand);
            String owner = headOwner(held);
            if (owner.isEmpty()) return InteractionResult.PASS;
            UUID id;
            try { id = UUID.fromString(owner); } catch (IllegalArgumentException e) { return InteractionResult.PASS; }
            if (!dead.containsKey(id)) return InteractionResult.PASS;   // dono já voltou: é só uma cabeça comum
            BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
            if (!p.isCreative()) held.shrink(1);
            revive(level.getServer(), id, level.dimension().identifier().toString(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, p.getName().getString());
            return InteractionResult.SUCCESS;
        });
    }

    /** Chamado pelo DynamicState quando o Hardcore deixa de estar ativo: quem estava eliminado volta ao survival. */
    public static void onLeave(MinecraftServer s) {
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (dead.remove(p.getUUID()) != null) p.setGameMode(GameType.SURVIVAL);
        }
        save();   // quem está offline é solto ao entrar (JOIN)
    }

    // ---------- cabeça ----------

    /** Cabeça do jogador, marcada com o uuid dele (é isso que revive). */
    public static ItemStack makeHead(String name, UUID id) {
        String safe = name.replace("\"", "").replace("\\", "");
        ItemStack s = RelicRegistry.parseSpec("player_head[profile=\"" + safe + "\",custom_data={" + HEAD_KEY + ":\"" + id + "\"},unbreakable={},tooltip_display={hidden_components:[unbreakable]},"
                + "custom_name=[\"\",{\"text\":\"Cabeça de " + safe + "\",\"bold\":true,\"italic\":false,\"color\":\"#a12eff\"}]]");
        if (s.isEmpty()) {   // garantia se o parser falhar
            s = new ItemStack(Items.PLAYER_HEAD);
            CompoundTag tag = new CompoundTag();
            tag.putString(HEAD_KEY, id.toString());
            s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            s.set(DataComponents.CUSTOM_NAME, Component.literal("Cabeça de " + safe));
        }
        return s;
    }

    /** uuid do dono se o item for uma cabeça do Hardcore, ou "". */
    public static String headOwner(ItemStack stack) {
        if (stack.isEmpty()) return "";
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d == null ? "" : d.copyTag().getStringOr(HEAD_KEY, "");
    }

    private static void dropHead(ServerPlayer victim) {
        if (!(victim.level() instanceof ServerLevel level)) return;
        ItemEntity e = new ItemEntity(level, victim.getX(), victim.getY() + 0.5, victim.getZ(), makeHead(victim.getName().getString(), victim.getUUID()));
        e.setPickUpDelay(20);
        e.setUnlimitedLifetime();   // não some com o tempo
        // não queima nem explode: a cabeça é unbreakable e o ItemEntityMixin bloqueia o dano nesses itens
        e.setGlowingTag(true);      // fácil de achar
        level.addFreshEntity(e);
    }

    // ---------- reviver ----------

    /** Revive o jogador no ponto dado (offline: teleporta quando entrar). Retorna false se ele não estava eliminado. */
    public static boolean revive(MinecraftServer s, UUID id, String dim, double x, double y, double z, String by) {
        String name = dead.remove(id);
        if (name == null) return false;
        lives.remove(id);   // volta com a vida padrão
        Spot spot = new Spot(dim, x, y, z);
        ServerPlayer t = s.getPlayerList().getPlayer(id);
        if (t != null) {
            t.setGameMode(GameType.SURVIVAL);
            teleport(s, id, spot);
            say(t, "&aVocê foi revivido por &e" + by + "&a!");
        } else {
            pending.put(id, spot);
        }
        run(s, "execute in " + dim + " run particle minecraft:totem_of_undying " + fmt(x) + " " + fmt(y + 1) + " " + fmt(z) + " 0.5 1 0.5 0.1 80");
        s.getPlayerList().broadcastSystemMessage(TabText.parse(P + "&e" + name + " &afoi revivido &fpor &e" + by + "&f!"), false);
        save();
        return true;
    }

    private static void teleport(MinecraftServer s, UUID id, Spot spot) {
        run(s, "execute in " + spot.dim() + " run tp " + id + " " + fmt(spot.x()) + " " + fmt(spot.y()) + " " + fmt(spot.z()));
    }

    private static String fmt(double v) { return String.format(Locale.ROOT, "%.2f", v); }

    private static void run(MinecraftServer s, String command) {
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), command);
    }

    private static void say(ServerPlayer p, String msg) { p.sendSystemMessage(TabText.parse(P + msg)); }

    // ---------- persistência ----------

    private static Path file() { return Expurgo.dir().resolve("hardcore_season.json"); }

    private static void load() {
        lives.clear();
        dead.clear();
        pending.clear();
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            if (o.has("lives")) for (Map.Entry<String, com.google.gson.JsonElement> e : o.getAsJsonObject("lives").entrySet()) {
                try { lives.put(UUID.fromString(e.getKey()), e.getValue().getAsInt()); } catch (IllegalArgumentException ignored) {}
            }
            if (o.has("dead")) for (Map.Entry<String, com.google.gson.JsonElement> e : o.getAsJsonObject("dead").entrySet()) {
                try { dead.put(UUID.fromString(e.getKey()), e.getValue().getAsString()); } catch (IllegalArgumentException ignored) {}
            }
            if (o.has("pending")) for (Map.Entry<String, com.google.gson.JsonElement> e : o.getAsJsonObject("pending").entrySet()) {
                try {
                    JsonArray a = e.getValue().getAsJsonArray();
                    pending.put(UUID.fromString(e.getKey()), new Spot(a.get(0).getAsString(), a.get(1).getAsDouble(), a.get(2).getAsDouble(), a.get(3).getAsDouble()));
                } catch (Exception ignored) {}
            }
        } catch (Exception e) { Imdd.LOGGER.error("Falha ao ler hardcore_season.json", e); }
    }

    private static void save() {
        try {
            JsonObject o = new JsonObject();
            JsonObject l = new JsonObject();
            lives.forEach((id, n) -> l.addProperty(id.toString(), n));
            JsonObject d = new JsonObject();
            dead.forEach((id, n) -> d.addProperty(id.toString(), n));
            JsonObject pe = new JsonObject();
            pending.forEach((id, sp) -> {
                JsonArray a = new JsonArray();
                a.add(sp.dim());
                a.add(sp.x());
                a.add(sp.y());
                a.add(sp.z());
                pe.add(id.toString(), a);
            });
            o.add("lives", l);
            o.add("dead", d);
            o.add("pending", pe);
            Files.writeString(file(), GSON.toJson(o));
        } catch (Exception e) { Imdd.LOGGER.error("Falha ao salvar hardcore_season.json", e); }
    }
}
