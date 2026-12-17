package br.com.irmandade.imdd.estruturas;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.ItemDrops;
import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.pvp.PvpState;
import br.com.irmandade.imdd.tab.TabText;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Dinâmica de ESTRUTURAS (id "estruturas"): proteção das estruturas das duplas contra invasão e roubo.
 *  - Cada estrutura é um cubo (centro + raio) que pertence a uma dupla. Quem não é da dupla, nem aliado, nem OP
 *    é "espirrado" para fora assim que entra.
 *  - Aliados (/ally add) entram, mas não podem tirar itens dos containers.
 *  - Item tirado de um container da estrutura por quem não é dono volta direto para o dono (sai do ladrão).
 *  - Combate (15s): quem foge para a própria estrutura não consegue trancar o caçador; ele entra e ganha Speed I.
 * Estado em config/imdd/estruturas.json.
 */
public final class Estruturas {
    public static final int DEFAULT_RADIUS = 30;
    public static final int MIN_RADIUS = 5;
    public static final int MAX_RADIUS = 250;

    /** Tempo de combate depois do último golpe entre dois jogadores (15s). */
    private static final int COMBAT_TICKS = 15 * 20;
    private static final int SPEED_TICKS = 60;
    /** Depois de tantos ticks sendo empurrado sem sair, teleporta para fora. */
    private static final int FORCE_OUT_AFTER = 20;
    private static final int MESSAGE_GAP = 60;
    /** Distância máxima entre o jogador e o container aberto para valer a checagem de roubo. */
    private static final double REACH_SQ = 10.0 * 10.0;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Predicate<CommandSourceStack> OP = Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);
    private static final Holder<MobEffect> SPEED = effect("SPEED", "MOVEMENT_SPEED");

    /** Estrutura de uma dupla: cubo de lado 2*radius+1 centrado em (x, y, z). */
    public static final class Struct {
        public UUID a, b;
        public String dim;
        public int x, y, z, radius;
    }

    private static final List<Struct> structs = new ArrayList<>();
    /** dono -> aliados que ele deixou entrar. */
    private static final Map<UUID, Set<UUID>> allies = new HashMap<>();
    /** uuid -> último nome conhecido (para listar jogadores offline). */
    private static final Map<UUID, String> names = new HashMap<>();

    // ----- estado só de execução -----
    private static final Map<UUID, Map<UUID, Integer>> combat = new HashMap<>();
    private record UsePos(String dim, BlockPos pos) {}
    private static final Map<UUID, UsePos> lastUse = new HashMap<>();
    private static final Map<UUID, Watch> watches = new HashMap<>();
    private static final Map<UUID, Integer> pushTicks = new HashMap<>();
    private static final Map<UUID, Integer> lastMessage = new HashMap<>();

    /** Acompanha o inventário de quem está com um container da estrutura aberto. */
    private static final class Watch {
        List<ItemStack> prev;
        /** itens que o próprio jogador guardou no container (se pegar de volta, não é roubo). */
        final List<ItemStack> credit = new ArrayList<>();
        Watch(List<ItemStack> prev) { this.prev = prev; }
    }

    private Estruturas() {}

    public static boolean active() { return DynamicState.is(DynamicState.ESTRUTURAS); }

    // ---------- init ----------

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> load());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer p = handler.getPlayer();
            if (!p.getName().getString().equals(names.get(p.getUUID()))) {
                names.put(p.getUUID(), p.getName().getString());
                save();
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.getPlayer().getUUID()));
        ServerTickEvents.END_SERVER_TICK.register(Estruturas::tick);

        // combate: quem bate ou apanha de outro jogador fica 15s "em combate" com ele
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (active() && PvpState.isEnabled() && entity instanceof ServerPlayer victim
                    && source.getEntity() instanceof ServerPlayer attacker && attacker != victim) {
                int now = victim.level().getServer().getTickCount();
                combat.computeIfAbsent(victim.getUUID(), k -> new HashMap<>()).put(attacker.getUUID(), now);
                combat.computeIfAbsent(attacker.getUUID(), k -> new HashMap<>()).put(victim.getUUID(), now);
            }
            return true;
        });

        // qual bloco o jogador usou por último (é o container que ele abriu)
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!world.isClientSide() && player instanceof ServerPlayer sp && active()) {
                lastUse.put(sp.getUUID(), new UsePos(dimId(world.dimension()), hit.getBlockPos()));
            }
            return InteractionResult.PASS;
        });

        // não deixa quebrar o container de uma estrutura alheia (os itens cairiam no chão)
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (world.isClientSide() || !active() || !(player instanceof ServerPlayer p)) return true;
            if (!(blockEntity instanceof BaseContainerBlockEntity)) return true;
            Struct s = structAt(dimId(world.dimension()), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (s == null || isOp(p) || isOwner(p.getUUID(), s)) return true;
            say(p, "&cVocê não pode quebrar containers da estrutura de &e" + nameOf(s.a) + " &ce &e" + nameOf(s.b) + "&c.", 0);
            return false;
        });
    }

    // ---------- consulta ----------

    public static boolean isOwner(UUID id, Struct s) { return id.equals(s.a) || id.equals(s.b); }

    public static boolean isAlly(UUID id, Struct s) {
        return allies.getOrDefault(s.a, Set.of()).contains(id) || allies.getOrDefault(s.b, Set.of()).contains(id);
    }

    private static boolean isOp(ServerPlayer p) {
        try { return OP.test(p.createCommandSourceStack()); } catch (Exception e) { return false; }
    }

    private static boolean contains(Struct s, String dim, double px, double py, double pz) {
        return s.dim.equals(dim)
                && Math.abs(px - (s.x + 0.5)) <= s.radius + 0.5
                && Math.abs(py - (s.y + 0.5)) <= s.radius + 0.5
                && Math.abs(pz - (s.z + 0.5)) <= s.radius + 0.5;
    }

    private static boolean contains(Struct s, ServerPlayer p) {
        return contains(s, dimId(p.level().dimension()), p.getX(), p.getY(), p.getZ());
    }

    private static Struct structAt(String dim, double x, double y, double z) {
        for (Struct s : structs) if (contains(s, dim, x, y, z)) return s;
        return null;
    }

    private static boolean inCombat(UUID a, UUID b, int now) {
        Integer t = combat.getOrDefault(a, Map.of()).get(b);
        return t != null && now - t <= COMBAT_TICKS;
    }

    public static String nameOf(UUID id) { return names.getOrDefault(id, id.toString().substring(0, 8)); }

    // ---------- dados (usados pelos comandos) ----------

    public static void remember(ServerPlayer p) { names.put(p.getUUID(), p.getName().getString()); }

    /** Cria/troca a estrutura da dupla; qualquer estrutura antiga de um dos dois é apagada. */
    public static void setStruct(ServerPlayer a, ServerPlayer b, ServerLevel level, double x, double y, double z, int radius) {
        remember(a); remember(b);
        structs.removeIf(s -> isOwner(a.getUUID(), s) || isOwner(b.getUUID(), s));
        Struct s = new Struct();
        s.a = a.getUUID(); s.b = b.getUUID();
        s.dim = dimId(level.dimension());
        s.x = (int) Math.floor(x); s.y = (int) Math.floor(y); s.z = (int) Math.floor(z);
        s.radius = radius;
        structs.add(s);
        save();
    }

    /** Remove a estrutura da dupla de quem tem esse nome; devolve a estrutura removida (ou null). */
    public static Struct removeStruct(String name) {
        for (Struct s : structs) {
            if (nameOf(s.a).equalsIgnoreCase(name) || nameOf(s.b).equalsIgnoreCase(name)) {
                structs.remove(s);
                save();
                return s;
            }
        }
        return null;
    }

    public static List<Struct> list() { return List.copyOf(structs); }

    public static boolean addAlly(ServerPlayer owner, ServerPlayer target) {
        remember(owner); remember(target);
        boolean added = allies.computeIfAbsent(owner.getUUID(), k -> new LinkedHashSet<>()).add(target.getUUID());
        if (added) save();
        return added;
    }

    /** Remove o aliado pelo nome (funciona com o jogador offline). */
    public static boolean removeAlly(UUID owner, String name) {
        Set<UUID> set = allies.get(owner);
        if (set == null) return false;
        boolean removed = set.removeIf(id -> nameOf(id).equalsIgnoreCase(name));
        if (removed) save();
        return removed;
    }

    public static List<String> allyNames(UUID owner) {
        List<String> out = new ArrayList<>();
        for (UUID id : allies.getOrDefault(owner, Set.of())) out.add(nameOf(id));
        return out;
    }

    private static void forget(UUID id) {
        watches.remove(id); pushTicks.remove(id); lastUse.remove(id); lastMessage.remove(id);
    }

    // ---------- tick ----------

    private static void tick(MinecraftServer server) {
        if (!active()) {
            if (!watches.isEmpty() || !pushTicks.isEmpty() || !combat.isEmpty()) { watches.clear(); pushTicks.clear(); combat.clear(); }
            return;
        }
        int now = server.getTickCount();
        if (now % 200 == 0) combat.values().forEach(m -> m.values().removeIf(t -> now - t > COMBAT_TICKS));

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.isSpectator() || isOp(p)) { watches.remove(p.getUUID()); pushTicks.remove(p.getUUID()); continue; }
            guardArea(server, p, now);
            guardItems(p);
        }
    }

    // ---------- área: expulsar invasores ----------

    private static void guardArea(MinecraftServer server, ServerPlayer p, int now) {
        UUID id = p.getUUID();
        Struct blocking = null;
        for (Struct s : structs) {
            if (!contains(s, p)) continue;
            if (isOwner(id, s) || isAlly(id, s)) continue;
            if (huntingFugitive(server, p, s, now)) {   // caçador: entra e ganha velocidade
                if (SPEED != null) p.addEffect(new MobEffectInstance(SPEED, SPEED_TICKS, 0, false, true, true));
                continue;
            }
            blocking = s;
            break;
        }
        if (blocking == null) { pushTicks.remove(id); return; }
        eject(p, blocking, now);
    }

    /** true se p está em combate com um dono que se escondeu dentro da própria estrutura. */
    private static boolean huntingFugitive(MinecraftServer server, ServerPlayer p, Struct s, int now) {
        for (UUID owner : new UUID[]{s.a, s.b}) {
            if (!inCombat(p.getUUID(), owner, now)) continue;
            ServerPlayer o = server.getPlayerList().getPlayer(owner);
            if (o != null && contains(s, o)) return true;
        }
        return false;
    }

    private static void eject(ServerPlayer p, Struct s, int now) {
        double dx = p.getX() - (s.x + 0.5), dz = p.getZ() - (s.z + 0.5);
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-3) { dx = 1; dz = 0; len = 1; }
        dx /= len; dz /= len;

        int n = pushTicks.merge(p.getUUID(), 1, Integer::sum);
        if (n > FORCE_OUT_AFTER) {   // o empurrão não bastou (voando, elytra, barco...): teleporta para a borda
            pushTicks.remove(p.getUUID());
            teleportOut(p, s, dx, dz);
        } else {
            if (p.isPassenger()) p.stopRiding();
            p.setDeltaMovement(dx * 1.1, 0.35, dz * 1.1);
            p.connection.send(new ClientboundSetEntityMotionPacket(p));
        }
        say(p, "&cEssa é a estrutura de &e" + nameOf(s.a) + " &ce &e" + nameOf(s.b) + "&c. Você não pode entrar.", now);
    }

    private static void teleportOut(ServerPlayer p, Struct s, double dx, double dz) {
        try {
            double m = Math.max(Math.abs(dx), Math.abs(dz));
            double t = (s.radius + 3.5) / (m < 1.0E-3 ? 1 : m);
            double tx = s.x + 0.5 + dx * t, tz = s.z + 0.5 + dz * t;
            ServerLevel level = (ServerLevel) p.level();
            double ty = p.getY();
            if (level.dimension().toString().contains("overworld")) {
                ty = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(tx), (int) Math.floor(tz));
            }
            MinecraftServer server = level.getServer();
            if (p.isPassenger()) p.stopRiding();
            String cmd = String.format(Locale.ROOT, "execute in %s run tp %s %.1f %.1f %.1f", s.dim, p.getUUID(), tx, ty, tz);
            server.getCommands().getDispatcher().execute(cmd, server.createCommandSourceStack().withSuppressedOutput());
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao tirar jogador da estrutura", e);
        }
    }

    // ---------- itens: roubo volta para o dono ----------

    private static void guardItems(ServerPlayer p) {
        UUID id = p.getUUID();
        Struct s = openedStruct(p);
        if (s == null || isOwner(id, s)) { watches.remove(id); return; }

        List<ItemStack> cur = snapshot(p);
        Watch w = watches.get(id);
        if (w == null) { watches.put(id, new Watch(cur)); return; }

        // o que o jogador guardou no container vira "crédito": se pegar de volta, não é roubo
        for (ItemStack before : w.prev) {
            int d = before.getCount() - countOf(cur, before);
            if (d > 0) add(w.credit, before.copyWithCount(d));
        }
        List<ItemStack> stolen = new ArrayList<>();
        for (ItemStack now : cur) {
            int d = now.getCount() - countOf(w.prev, now);
            if (d <= 0) continue;
            d -= useCredit(w.credit, now, d);
            if (d > 0) stolen.add(now.copyWithCount(d));
        }
        if (stolen.isEmpty()) { w.prev = cur; return; }

        for (ItemStack st : stolen) {
            int removed = removeFromPlayer(p, st, st.getCount());
            if (removed > 0) deliver(p, s, st.copyWithCount(removed));
        }
        p.containerMenu.broadcastChanges();
        p.inventoryMenu.broadcastChanges();
        w.prev = snapshot(p);
    }

    /** Estrutura do container que o jogador está com aberto (ou null). */
    private static Struct openedStruct(ServerPlayer p) {
        if (p.containerMenu == p.inventoryMenu) return null;
        UsePos u = lastUse.get(p.getUUID());
        if (u == null) return null;
        if (p.distanceToSqr(u.pos().getX() + 0.5, u.pos().getY() + 0.5, u.pos().getZ() + 0.5) > REACH_SQ) return null;
        return structAt(u.dim(), u.pos().getX() + 0.5, u.pos().getY() + 0.5, u.pos().getZ() + 0.5);
    }

    private static List<ItemStack> snapshot(ServerPlayer p) {
        List<ItemStack> out = new ArrayList<>();
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) add(out, inv.getItem(i));
        add(out, p.containerMenu.getCarried());
        return out;
    }

    private static void add(List<ItemStack> list, ItemStack stack) {
        if (stack.isEmpty()) return;
        for (ItemStack e : list) {
            if (ItemStack.isSameItemSameComponents(e, stack)) { e.grow(stack.getCount()); return; }
        }
        list.add(stack.copy());
    }

    private static int countOf(List<ItemStack> list, ItemStack like) {
        for (ItemStack e : list) if (ItemStack.isSameItemSameComponents(e, like)) return e.getCount();
        return 0;
    }

    private static int useCredit(List<ItemStack> credit, ItemStack like, int max) {
        for (ItemStack e : credit) {
            if (!ItemStack.isSameItemSameComponents(e, like)) continue;
            int used = Math.min(max, e.getCount());
            e.shrink(used);
            return used;
        }
        return 0;
    }

    /** Tira até n itens iguais a like do jogador (cursor primeiro, depois o inventário). Retorna quantos tirou. */
    private static int removeFromPlayer(ServerPlayer p, ItemStack like, int n) {
        int left = n;
        ItemStack carried = p.containerMenu.getCarried();
        if (!carried.isEmpty() && ItemStack.isSameItemSameComponents(carried, like)) {
            int t = Math.min(left, carried.getCount());
            carried.shrink(t);
            left -= t;
        }
        Inventory inv = p.getInventory();
        for (int i = inv.getContainerSize() - 1; i >= 0 && left > 0; i--) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty() || !ItemStack.isSameItemSameComponents(st, like)) continue;
            int t = Math.min(left, st.getCount());
            st.shrink(t);
            left -= t;
        }
        return n - left;
    }

    private static void deliver(ServerPlayer thief, Struct s, ItemStack stack) {
        MinecraftServer server = thief.level().getServer();
        String what = stack.getCount() + "x " + stack.getHoverName().getString();
        ServerPlayer owner = server.getPlayerList().getPlayer(s.a);
        if (owner == null) owner = server.getPlayerList().getPlayer(s.b);

        say(thief, "&cVocê tentou roubar &e" + what + "&c: o item voltou para o dono da estrutura.", 0);
        if (owner != null) {
            owner.getInventory().add(stack);
            if (!stack.isEmpty()) ItemDrops.drop(owner, stack);   // inventário cheio: cai no chão
            say(owner, "&e" + thief.getName().getString() + " &ftentou roubar &e" + what + " &fda sua estrutura. O item foi enviado para você.", 0);
        } else {
            // os dois donos estão offline: o item cai ao lado do container
            UsePos u = lastUse.get(thief.getUUID());
            ServerLevel level = (ServerLevel) thief.level();
            double x = u != null ? u.pos().getX() + 0.5 : thief.getX();
            double y = u != null ? u.pos().getY() + 1.0 : thief.getY();
            double z = u != null ? u.pos().getZ() + 0.5 : thief.getZ();
            ItemEntity e = new ItemEntity(level, x, y, z, stack);
            e.setPickUpDelay(40);
            level.addFreshEntity(e);
        }
    }

    // ---------- mensagem com intervalo ----------

    private static void say(ServerPlayer p, String msg, int now) {
        int t = p.level().getServer().getTickCount();
        Integer last = lastMessage.get(p.getUUID());
        if (now != 0 && last != null && t - last < MESSAGE_GAP) return;
        lastMessage.put(p.getUUID(), t);
        p.sendSystemMessage(TabText.parse("&dECS &7» &f" + msg));
    }

    // ---------- util ----------

    /** ResourceKey#toString = "ResourceKey[minecraft:dimension / minecraft:overworld]" -> "minecraft:overworld". */
    public static String dimId(ResourceKey<?> k) {
        String str = k.toString();
        int i = str.lastIndexOf(" / ");
        return i >= 0 && str.endsWith("]") ? str.substring(i + 3, str.length() - 1) : "minecraft:overworld";
    }

    private static Holder<MobEffect> effect(String... names) {
        for (String n : names) {
            try {
                Object o = MobEffects.class.getField(n).get(null);
                if (o instanceof Holder<?> h) {
                    @SuppressWarnings("unchecked") Holder<MobEffect> r = (Holder<MobEffect>) h;
                    return r;
                }
            } catch (Exception ignored) {}
        }
        Imdd.LOGGER.error("Efeito {} não encontrado; o caçador ficará sem Speed.", Arrays.toString(names));
        return null;
    }

    // ---------- persistência ----------

    private static Path file() { return Expurgo.dir().resolve("estruturas.json"); }

    private static void load() {
        try {
            structs.clear(); allies.clear(); names.clear();
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject o = GSON.fromJson(Files.readString(f), JsonObject.class);
            if (o == null) return;
            if (o.has("names")) o.getAsJsonObject("names").entrySet().forEach(e -> names.put(UUID.fromString(e.getKey()), e.getValue().getAsString()));
            if (o.has("structs")) {
                for (var el : o.getAsJsonArray("structs")) {
                    JsonObject j = el.getAsJsonObject();
                    Struct s = new Struct();
                    s.a = UUID.fromString(j.get("a").getAsString());
                    s.b = UUID.fromString(j.get("b").getAsString());
                    s.dim = j.get("dim").getAsString();
                    s.x = j.get("x").getAsInt(); s.y = j.get("y").getAsInt(); s.z = j.get("z").getAsInt();
                    s.radius = j.get("radius").getAsInt();
                    structs.add(s);
                }
            }
            if (o.has("allies")) {
                o.getAsJsonObject("allies").entrySet().forEach(e -> {
                    Set<UUID> set = new LinkedHashSet<>();
                    e.getValue().getAsJsonArray().forEach(x -> set.add(UUID.fromString(x.getAsString())));
                    allies.put(UUID.fromString(e.getKey()), set);
                });
            }
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao ler estruturas.json", e);
        }
    }

    private static void save() {
        try {
            JsonObject o = new JsonObject();
            JsonObject n = new JsonObject();
            names.forEach((k, v) -> n.addProperty(k.toString(), v));
            o.add("names", n);
            JsonArray arr = new JsonArray();
            for (Struct s : structs) {
                JsonObject j = new JsonObject();
                j.addProperty("a", s.a.toString()); j.addProperty("b", s.b.toString());
                j.addProperty("dim", s.dim);
                j.addProperty("x", s.x); j.addProperty("y", s.y); j.addProperty("z", s.z);
                j.addProperty("radius", s.radius);
                arr.add(j);
            }
            o.add("structs", arr);
            JsonObject al = new JsonObject();
            allies.forEach((k, set) -> {
                JsonArray a = new JsonArray();
                set.forEach(u -> a.add(u.toString()));
                al.add(k.toString(), a);
            });
            o.add("allies", al);
            Files.writeString(file(), GSON.toJson(o));
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao salvar estruturas.json", e);
        }
    }
}
