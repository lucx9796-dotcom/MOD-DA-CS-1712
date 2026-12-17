package br.com.irmandade.imdd.relic;

import br.com.irmandade.imdd.ItemDrops;
import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.tab.TabText;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.Map;

/**
 * Relíquia lendária ou item celestial largado no chão por muito tempo (1 hora): o ÚLTIMO DONO ganha uma bússola
 * que aponta para o item e se atualiza se ele se mover. Quando o item some (alguém pegou, void...), a bússola é removida.
 * Último dono = quem jogou o item; se foi drop de morte, o jogador que morreu.
 * O relógio de 1h recomeça se o servidor reiniciar (fica só em memória); a bússola em si sobrevive no inventário.
 */
public final class RelicTracker {
    /** 1 hora em ticks. */
    public static final long DELAY_TICKS = 72000L;
    private static final String KEY = "imdd_item_compass";

    private static final class Seen {
        final long since; UUID owner; boolean given;
        Seen(long since) { this.since = since; }
    }
    private static final class Track {
        final UUID item, owner; final ResourceKey<Level> dim; int x, y, z;
        Track(UUID item, UUID owner, ResourceKey<Level> dim, int x, int y, int z) {
            this.item = item; this.owner = owner; this.dim = dim; this.x = x; this.y = y; this.z = z;
        }
    }

    private static final Map<ItemEntity, Seen> SEEN = new WeakHashMap<>();
    private static final List<Track> TRACKS = new ArrayList<>();

    private RelicTracker() {}

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(RelicTracker::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> rejoin(handler.getPlayer()));
    }

    /** Chamado pelo ItemEntityMixin a cada tick do item no chão. */
    public static void onItemTick(ServerLevel level, ItemEntity item) {
        if (item.tickCount % 20 != 0 || !DynamicState.cs4Abilities()) return;
        if (!item.getItem().has(DataComponents.CUSTOM_DATA) || !RelicVoid.isTracked(item.getItem())) return;
        Seen s = SEEN.computeIfAbsent(item, i -> new Seen(level.getGameTime()));
        UUID o = RelicVoid.ownerOf(item);
        if (o != null) s.owner = o;
        if (s.given || s.owner == null || level.getGameTime() - s.since < DELAY_TICKS) return;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(s.owner);
        if (p == null || !p.isAlive()) return;           // dono offline/morto: tenta de novo depois
        s.given = true;
        Track t = new Track(item.getUUID(), s.owner, level.dimension(), (int) Math.floor(item.getX()), (int) Math.floor(item.getY()), (int) Math.floor(item.getZ()));
        TRACKS.add(t);
        giveCompass(p, t, item.getItem().getHoverName().getString());
    }

    // ---------- bússola ----------

    private static String dimName(ResourceKey<Level> d) { return d == Level.NETHER ? "nether" : d == Level.END ? "end" : "overworld"; }
    private static String dimId(ResourceKey<Level> d) { return d == Level.NETHER ? "minecraft:the_nether" : d == Level.END ? "minecraft:the_end" : "minecraft:overworld"; }
    private static ResourceKey<Level> dimOf(String n) { return n.equals("nether") ? Level.NETHER : n.equals("end") ? Level.END : Level.OVERWORLD; }

    private static ItemStack build(Track t) {
        String spec = "compass[custom_data={" + KEY + ":\"" + t.item + "\",imdd_dim:\"" + dimName(t.dim) + "\",imdd_x:" + t.x + ",imdd_y:" + t.y + ",imdd_z:" + t.z + "},"
                + "lodestone_tracker={target:{pos:[I;" + t.x + "," + t.y + "," + t.z + "],dimension:\"" + dimId(t.dim) + "\"},tracked:false},"
                + "custom_name=[\"\",{\"text\":\"Bússola do Item Perdido\",\"italic\":false,\"bold\":true,\"color\":\"#ffff00\"}],"
                + "enchantment_glint_override=true]";
        ItemStack s = RelicRegistry.parseSpec(spec);
        return s.isEmpty() ? new ItemStack(Items.COMPASS) : s;
    }

    private static void giveCompass(ServerPlayer p, Track t, String itemName) {
        ItemStack rest = build(t);
        p.getInventory().add(rest);
        if (!rest.isEmpty()) {
            ItemStack left = p.getEnderChestInventory().addItem(rest);
            if (!left.isEmpty()) ItemDrops.drop(p, left);
        }
        p.sendSystemMessage(TabText.parse("&dECS &7» &f&e" + itemName + " &festá largado há mais de 1 hora. Você ganhou uma &eBússola do Item Perdido &fque aponta até ele."));
    }

    private static String idOf(ItemStack s) {
        if (s.isEmpty() || !s.is(Items.COMPASS)) return "";
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d == null ? "" : d.copyTag().getStringOr(KEY, "");
    }

    private static void replace(ServerPlayer p, Track t, boolean remove) {
        Inventory inv = p.getInventory();
        String id = t.item.toString();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (id.equals(idOf(inv.getItem(i)))) inv.setItem(i, remove ? ItemStack.EMPTY : build(t));
        }
    }

    // ---------- acompanha o item ----------

    private static void tick(MinecraftServer server) {
        if (TRACKS.isEmpty() || server.getTickCount() % 40 != 0) return;
        for (Iterator<Track> it = TRACKS.iterator(); it.hasNext(); ) {
            Track t = it.next();
            ServerPlayer owner = server.getPlayerList().getPlayer(t.owner);
            if (owner == null) continue;                  // dono offline: resolve quando voltar
            ServerLevel level = server.getLevel(t.dim);
            if (level == null) { it.remove(); continue; }
            Entity e = level.getEntity(t.item);
            if (e instanceof ItemEntity ie && !ie.isRemoved()) {
                int x = (int) Math.floor(ie.getX()), y = (int) Math.floor(ie.getY()), z = (int) Math.floor(ie.getZ());
                if (x != t.x || y != t.y || z != t.z) { t.x = x; t.y = y; t.z = z; replace(owner, t, false); }
            } else if (level.hasChunkAt(new BlockPos(t.x, t.y, t.z))) {
                replace(owner, t, true);                  // o item sumiu (pegaram, void...): tira a bússola
                it.remove();
            }                                             // chunk descarregado: mantém a última posição conhecida
        }
    }

    /** Depois de reiniciar o servidor, volta a acompanhar bússolas que ficaram no inventário. */
    private static void rejoin(ServerPlayer p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            String id = idOf(s);
            if (id.isEmpty()) continue;
            UUID item;
            try { item = UUID.fromString(id); } catch (IllegalArgumentException ex) { continue; }
            if (TRACKS.stream().anyMatch(t -> t.item.equals(item))) continue;
            CustomData d = s.get(DataComponents.CUSTOM_DATA);
            var tag = d.copyTag();
            TRACKS.add(new Track(item, p.getUUID(), dimOf(tag.getStringOr("imdd_dim", "overworld")),
                    tag.getIntOr("imdd_x", 0), tag.getIntOr("imdd_y", 0), tag.getIntOr("imdd_z", 0)));
        }
    }
}
