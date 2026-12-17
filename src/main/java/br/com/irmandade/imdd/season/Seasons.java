package br.com.irmandade.imdd.season;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.ItemDrops;
import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.tab.TabText;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Regras das temporadas:
 *  IMDD 2 = Life Steal; CS 1 = sorteio de farms; CS 3 = bandeira obrigatória para usar netherite;
 *  CS 5 = bandeiras dos biomas (totens), duplas e /renegar.
 */
public final class Seasons {
    private static final long BANNER_LIMIT = 24L * 60 * 60 * 1000;   // tempo real
    private static final int MIN_HEARTS = 1, MAX_HEARTS = 20;
    private static final String BANNER_KEY = "ecs_bandeira";
    private static final String FARM_KEY = "ecs_farm";
    private static final String TEAM = "ecs_renegado";
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static final String[] FARMS = {"Guardians", "Ouro", "Mobs", "Cana", "Ferro", "XP", "Esmeralda",
            "Totem", "Comida", "Poção", "Madeira", "Bamboo", "Areia", "Shulker"};

    private static final String[] COLORS = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};

    /** {cor, bioma}. */
    private static final String[][] BIOMES = {
            {"lime", "Planície"}, {"light_gray", "Taiga"}, {"orange", "Mesa"}, {"gray", "Jardim Pálido"},
            {"green", "Floresta Negra"}, {"orange", "Savana"}, {"red", "Florestas"}, {"white", "Picos Congelados"},
            {"yellow", "Deserto"}, {"pink", "Cerejeira"}, {"brown", "Pântano"}, {"green", "Jungle"}};

    private static SeasonData data = new SeasonData();
    private static MinecraftServer server;

    private Seasons() {}

    // ---------- init ----------

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> { server = s; data = SeasonData.load(s); });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> data.save(s));
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> { server = null; data = new SeasonData(); });

        ServerTickEvents.END_SERVER_TICK.register(Seasons::tick);

        // IMDD 2: morte causada por outro jogador transfere 1 coração
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!DynamicState.is(DynamicState.IMDD2) || !(entity instanceof ServerPlayer victim)) return;
            if (!(source.getEntity() instanceof ServerPlayer killer) || killer == victim) return;
            stealHeart(victim, killer);
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (!DynamicState.is(DynamicState.IMDD2)) return;
            applyHearts(newPlayer);
            if (!alive) newPlayer.setHealth(newPlayer.getMaxHealth());
        });

        // netherite bloqueada (armadura: CS 3 e renegados; ferramentas e armas: só CS 3)
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!(player instanceof ServerPlayer p)) return InteractionResult.PASS;
            ItemStack s = p.getItemInHand(hand);
            boolean deny = (isNetheriteArmor(s) && armorBlocked(p)) || (isNetheriteTool(s) && toolsBlocked(p));
            return deny ? InteractionResult.FAIL : InteractionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) ->
                player instanceof ServerPlayer p && isNetheriteTool(p.getItemInHand(hand)) && toolsBlocked(p)
                        ? InteractionResult.FAIL : InteractionResult.PASS);
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) ->
                !(player instanceof ServerPlayer p && isNetheriteTool(p.getMainHandItem()) && toolsBlocked(p)));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                !(source.getDirectEntity() instanceof ServerPlayer p && isNetheriteTool(p.getMainHandItem()) && toolsBlocked(p)));
    }

    /** Chamado pelo DynamicState para cada dinâmica que passa a valer (não para as que já estavam ativas). */
    public static void onSwitch(MinecraftServer s, String id) {
        if (DynamicState.CS3.equals(id)) {   // o prazo de 24h recomeça
            long now = System.currentTimeMillis();
            data.banners.values().forEach(b -> { b.lastSeen = now; b.blocked = null; });
            data.save(s);
        }
    }

    private static void tick(MinecraftServer s) {
        if (s.getTickCount() % 20 != 0) return;
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (DynamicState.is(DynamicState.IMDD2) || data.hearts.containsKey(id(p))) applyHearts(p);
            if (DynamicState.is(DynamicState.CS1)) tickFarm(p);
            if (DynamicState.is(DynamicState.CS3)) tickBanner(p);
            tickRenegade(p);
            if (armorBlocked(p)) removeNetheriteArmor(p);
        }
        if (s.getTickCount() % 1200 == 0) data.save(s);
    }

    // ---------- Life Steal ----------

    private static int hearts(ServerPlayer p) { return 10 + data.hearts.getOrDefault(id(p), 0); }

    private static void stealHeart(ServerPlayer victim, ServerPlayer killer) {
        if (hearts(victim) <= MIN_HEARTS) {
            say(killer, "&e" + name(victim) + " &fjá está no mínimo: nenhum coração transferido.");
            return;
        }
        data.hearts.merge(id(victim), -1, Integer::sum);
        if (hearts(killer) < MAX_HEARTS) data.hearts.merge(id(killer), 1, Integer::sum);
        applyHearts(killer);
        data.save(server);
        say(killer, "&a+1 coração &7(" + hearts(killer) + ")");
        say(victim, "&c-1 coração &7(" + hearts(victim) + ")");
    }

    /** Fora do IMDD 2 volta aos 10 corações (o saldo fica salvo). */
    private static void applyHearts(ServerPlayer p) {
        var attr = p.getAttribute(Attributes.MAX_HEALTH);
        if (attr == null) return;
        double want = DynamicState.is(DynamicState.IMDD2) ? hearts(p) * 2.0 : 20.0;
        if (attr.getBaseValue() != want) attr.setBaseValue(want);
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    // ---------- CS 1: farms ----------

    /** Quem ainda não tem farm recebe o papel na hora (ao entrar ou quando a CS 1 é escolhida). */
    private static void tickFarm(ServerPlayer p) {
        if (p.isSpectator() || data.farms.containsKey(name(p))) return;
        // sorteia entre as farms menos usadas: só repete depois que as 14 saírem
        List<String> options = new ArrayList<>(List.of(FARMS));
        Collections.shuffle(options);
        String farm = Collections.min(options, java.util.Comparator.comparingInt(
                (String f) -> Collections.frequency(data.farms.values(), f)));
        giveFarm(p, farm);
        data.save(p.level().getServer());
        p.level().getServer().getPlayerList().broadcastSystemMessage(TabText.parse("&dECS &7» &e" + name(p) + " &7- &f" + farm), false);
    }

    private static void giveFarm(ServerPlayer p, String farm) {
        var inv = p.getInventory();
        for (int k = 0; k < inv.getContainerSize(); k++) {   // tira o papel do sorteio anterior
            if (!tag(inv.getItem(k), FARM_KEY).isEmpty()) inv.setItem(k, ItemStack.EMPTY);
        }
        ItemStack paper = item(p.level().getServer(), "minecraft:paper", "Farm de " + farm);
        setTag(paper, FARM_KEY, farm);
        give(p, paper);
        data.farms.put(name(p), farm);
    }

    // ---------- CS 3: bandeiras ----------

    private static void tickBanner(ServerPlayer p) {
        long now = System.currentTimeMillis();
        SeasonData.Banner b = data.banners.get(id(p));
        if (b == null) {
            b = new SeasonData.Banner();
            b.color = COLORS[p.getRandom().nextInt(COLORS.length)];
            b.name = name(p);
            b.lastSeen = now;
            data.banners.put(id(p), b);
            giveBanner(p, b);
            data.save(p.level().getServer());
            say(p, "&fVocê recebeu sua bandeira. Ela precisa passar pelo seu inventário &ea cada 24h&f, senão a netherite é bloqueada.");
        }
        // não pode ficar no baú do fim: volta para o jogador
        var ender = p.getEnderChestInventory();
        for (int i = 0; i < ender.getContainerSize(); i++) {
            ItemStack s = ender.getItem(i);
            if (bannerOwner(s).isEmpty()) continue;
            ender.setItem(i, ItemStack.EMPTY);
            give(p, s);
        }
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (id(p).equals(bannerOwner(inv.getItem(i)))) { b.lastSeen = now; break; }
        }
        boolean blocked = now - b.lastSeen > BANNER_LIMIT;
        if (b.blocked != null && b.blocked != blocked) {
            say(p, blocked ? "&cPrazo da bandeira vencido: netherite bloqueada até ela voltar ao seu inventário."
                    : "&aBandeira de volta: netherite liberada.");
        } else if (b.blocked == null && blocked) {
            say(p, "&cSua netherite está bloqueada: coloque sua bandeira no inventário.");
        }
        b.blocked = blocked;
    }

    private static void giveBanner(ServerPlayer p, SeasonData.Banner b) {
        ItemStack s = banner(p.level().getServer(), b.color, "Bandeira de " + b.name);
        setTag(s, BANNER_KEY, id(p));
        give(p, s);
    }

    /** UUID do dono se o item for uma bandeira da CS 3, ou "". */
    public static String bannerOwner(ItemStack s) { return tag(s, BANNER_KEY); }

    private static String bannerStatus(SeasonData.Banner b) {
        long left = BANNER_LIMIT - (System.currentTimeMillis() - b.lastSeen);
        if (left <= 0) return "&cBLOQUEADO";
        return "&a" + (left / 3_600_000) + "h " + ((left / 60_000) % 60) + "min restantes";
    }

    // ---------- netherite ----------

    public static boolean armorBlocked(Player p) {
        // CS5 (renegado) e CS3 (bandeira vencida) bloqueiam a armadura de netherite; juntas, vale qualquer uma
        if (DynamicState.is(DynamicState.CS5) && data.renegades.contains(p.getUUID().toString())) return true;
        return toolsBlocked(p);
    }

    private static boolean toolsBlocked(Player p) {
        if (!DynamicState.is(DynamicState.CS3)) return false;
        SeasonData.Banner b = data.banners.get(p.getUUID().toString());
        return b != null && System.currentTimeMillis() - b.lastSeen > BANNER_LIMIT;
    }

    private static String path(ItemStack s) {
        return s.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
    }

    public static boolean isNetheriteArmor(ItemStack s) {
        String n = path(s);
        return n.startsWith("netherite_") && (n.endsWith("_helmet") || n.endsWith("_chestplate") || n.endsWith("_leggings") || n.endsWith("_boots"));
    }

    private static boolean isNetheriteTool(ItemStack s) {
        String n = path(s);
        return n.startsWith("netherite_") && (n.endsWith("_sword") || n.endsWith("_pickaxe") || n.endsWith("_axe")
                || n.endsWith("_shovel") || n.endsWith("_hoe") || n.endsWith("_spear"));
    }

    /** Garantia: cobre dispensador, /item e armadura que já estava vestida. */
    private static void removeNetheriteArmor(ServerPlayer p) {
        for (EquipmentSlot slot : ARMOR) {
            ItemStack s = p.getItemBySlot(slot);
            if (!isNetheriteArmor(s)) continue;
            ItemStack copy = s.copy();
            p.setItemSlot(slot, ItemStack.EMPTY);
            give(p, copy);
            say(p, "&cVocê não pode usar armadura de netherite.");
        }
    }

    // ---------- CS 5: renegados ----------

    private static void tickRenegade(ServerPlayer p) {
        boolean want = DynamicState.is(DynamicState.CS5) && data.renegades.contains(id(p));
        boolean has = p.getTeam() != null && TEAM.equals(p.getTeam().getName());
        if (want == has) return;
        if (want) {
            run(p.level().getServer(), "team add " + TEAM);
            run(p.level().getServer(), "team modify " + TEAM + " color red");
            run(p.level().getServer(), "team join " + TEAM + " " + p.getScoreboardName());
        } else {
            run(p.level().getServer(), "team leave " + p.getScoreboardName());
        }
    }

    private static void run(MinecraftServer s, String command) {
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), command);
    }

    // ---------- itens ----------

    private static String id(Player p) { return p.getUUID().toString(); }

    private static String name(Player p) { return p.getName().getString(); }

    private static void say(ServerPlayer p, String msg) { p.sendSystemMessage(TabText.parse("&dECS &7» &f" + msg)); }

    private static void give(ServerPlayer p, ItemStack s) {
        if (s.isEmpty()) return;
        p.getInventory().add(s);
        if (!s.isEmpty()) ItemDrops.drop(p, s);
    }

    private static ItemStack item(MinecraftServer s, String itemId, String title) {
        try {
            ItemStack stack = new ItemParser(s.registryAccess()).parse(new StringReader(itemId)).createItemStack(1);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(title).withStyle(st -> st.withItalic(false).withBold(false)));
            return stack;
        } catch (Exception e) {
            Imdd.LOGGER.error("Falha ao criar item {}", itemId, e);
            return ItemStack.EMPTY;
        }
    }

    private static ItemStack banner(MinecraftServer s, String color, String title) {
        return item(s, "minecraft:" + color + "_banner", title);
    }

    private static void setTag(ItemStack stack, String key, String value) {
        if (stack.isEmpty()) return;
        CompoundTag tag = new CompoundTag();
        tag.putString(key, value);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    private static String tag(ItemStack stack, String key) {
        if (stack.isEmpty()) return "";
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d == null ? "" : d.copyTag().getStringOr(key, "");
    }

    // ---------- comandos ----------

    private static Predicate<CommandSourceStack> op(String dynamic) {
        return DynamicState.op().and(src -> DynamicState.is(dynamic));
    }

    private static int reply(CommandSourceStack src, String msg) {
        src.sendSuccess(() -> TabText.parse("&dECS &7» &f" + msg), false);
        return 1;
    }

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("farms").requires(op(DynamicState.CS1))
                .then(Commands.literal("sortear").executes(c -> drawFarms(c.getSource())))
                .then(Commands.literal("lista").executes(c -> {
                    if (data.farms.isEmpty()) return reply(c.getSource(), "Nenhum sorteio ainda.");
                    data.farms.forEach((who, farm) -> reply(c.getSource(), "&e" + who + " &7- &f" + farm));
                    return 1;
                })));

        d.register(Commands.literal("bandeira").requires(src -> DynamicState.is(DynamicState.CS3))
                .executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    SeasonData.Banner b = data.banners.get(id(p));
                    return reply(c.getSource(), b == null ? "Você ainda não tem bandeira." : bannerStatus(b));
                })
                .then(Commands.literal("lista").requires(DynamicState.op()).executes(c -> {
                    if (data.banners.isEmpty()) return reply(c.getSource(), "Ninguém recebeu bandeira ainda.");
                    data.banners.values().forEach(b -> reply(c.getSource(), "&e" + b.name + " &7- " + bannerStatus(b)));
                    return 1;
                }))
                .then(Commands.literal("dar").requires(DynamicState.op())
                        .then(Commands.argument("jogador", EntityArgument.player()).executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "jogador");
                            SeasonData.Banner b = data.banners.get(id(p));
                            if (b == null) return reply(c.getSource(), "Esse jogador ainda não tem bandeira.");
                            giveBanner(p, b);
                            return reply(c.getSource(), "Bandeira entregue a &e" + name(p) + "&f.");
                        }))));

        d.register(Commands.literal("totens").requires(op(DynamicState.CS5))
                .executes(c -> {
                    ServerPlayer adm = c.getSource().getPlayerOrException();
                    for (String[] b : BIOMES) give(adm, banner(c.getSource().getServer(), b[0], "Totem " + b[1]));
                    return reply(c.getSource(), "Você recebeu as " + BIOMES.length + " bandeiras dos biomas.");
                })
                .then(Commands.literal("sortear").executes(c -> drawTotems(c.getSource()))));

        d.register(Commands.literal("dupla").requires(op(DynamicState.CS5))
                .then(Commands.literal("limpar").executes(c -> {
                    data.duos.clear();
                    data.save(c.getSource().getServer());
                    return reply(c.getSource(), "Duplas apagadas.");
                }))
                .then(Commands.argument("jogador1", EntityArgument.player())
                        .then(Commands.argument("jogador2", EntityArgument.player()).executes(c -> {
                            ServerPlayer a = EntityArgument.getPlayer(c, "jogador1"), b = EntityArgument.getPlayer(c, "jogador2");
                            if (a == b) return reply(c.getSource(), "&cEscolha dois jogadores diferentes.");
                            data.duos.removeIf(x -> x[0].equals(id(a)) || x[1].equals(id(a)) || x[0].equals(id(b)) || x[1].equals(id(b)));
                            data.duos.add(new String[]{id(a), id(b)});
                            data.save(c.getSource().getServer());
                            return reply(c.getSource(), "Dupla: &e" + name(a) + " &f+ &e" + name(b));
                        }))));

        d.register(Commands.literal("renegar").requires(op(DynamicState.CS5))
                .then(Commands.argument("jogador", EntityArgument.player()).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "jogador");
                    data.renegades.add(id(p));
                    data.save(c.getSource().getServer());
                    tickRenegade(p);
                    removeNetheriteArmor(p);
                    c.getSource().getServer().getPlayerList().broadcastSystemMessage(TabText.parse("&dECS &7» &c" + name(p) + " &ffoi renegado."), false);
                    return 1;
                })));
        d.register(Commands.literal("perdoar").requires(op(DynamicState.CS5))
                .then(Commands.argument("jogador", EntityArgument.player()).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "jogador");
                    if (!data.renegades.remove(id(p))) return reply(c.getSource(), "Esse jogador não é renegado.");
                    data.save(c.getSource().getServer());
                    tickRenegade(p);
                    return reply(c.getSource(), "&e" + name(p) + " &ffoi perdoado.");
                })));
    }

    private static int drawFarms(CommandSourceStack src) {
        MinecraftServer s = src.getServer();
        List<ServerPlayer> players = new ArrayList<>(s.getPlayerList().getPlayers());
        players.removeIf(Player::isSpectator);
        if (players.isEmpty()) return reply(src, "Ninguém online para sortear.");
        List<String> farms = new ArrayList<>(List.of(FARMS));
        Collections.shuffle(players);
        Collections.shuffle(farms);
        data.farms.clear();
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer p = players.get(i);
            String farm = farms.get(i % farms.size());   // mais de 14 jogadores: as farms repetem
            giveFarm(p, farm);
            s.getPlayerList().broadcastSystemMessage(TabText.parse("&dECS &7» &e" + name(p) + " &7- &f" + farm), false);
        }
        data.save(s);
        return 1;
    }

    /** Um bioma para cada dupla. Sem duplas registradas com /dupla, forma duplas aleatórias (sem quem rodou o comando). */
    private static int drawTotems(CommandSourceStack src) {
        MinecraftServer s = src.getServer();
        List<List<ServerPlayer>> duos = new ArrayList<>();
        if (!data.duos.isEmpty()) {
            for (String[] x : data.duos) {
                List<ServerPlayer> online = new ArrayList<>();
                for (String u : x) {
                    ServerPlayer p = s.getPlayerList().getPlayer(UUID.fromString(u));
                    if (p != null) online.add(p);
                }
                if (online.size() < 2) return reply(src, "&cHá dupla com jogador offline. Espere entrar ou refaça com /dupla.");
                duos.add(online);
            }
        } else {
            List<ServerPlayer> players = new ArrayList<>(s.getPlayerList().getPlayers());
            players.removeIf(p -> p == src.getEntity() || p.isSpectator());
            if (players.isEmpty() || players.size() % 2 != 0) return reply(src, "&cPreciso de um número par de jogadores (ou registre com /dupla).");
            Collections.shuffle(players);
            for (int i = 0; i < players.size(); i += 2) duos.add(List.of(players.get(i), players.get(i + 1)));
        }
        if (duos.size() > BIOMES.length) return reply(src, "&cSó há " + BIOMES.length + " biomas.");
        List<String[]> biomes = new ArrayList<>(List.of(BIOMES));
        Collections.shuffle(biomes);
        for (int i = 0; i < duos.size(); i++) {
            String[] b = biomes.get(i);
            List<ServerPlayer> duo = duos.get(i);
            for (ServerPlayer p : duo) give(p, banner(s, b[0], "Totem " + b[1]));
            s.getPlayerList().broadcastSystemMessage(TabText.parse("&dECS &7» &e" + name(duo.get(0)) + " &f+ &e" + name(duo.get(1)) + " &7- &f" + b[1]), false);
        }
        return 1;
    }
}
