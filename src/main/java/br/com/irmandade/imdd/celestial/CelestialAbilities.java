package br.com.irmandade.imdd.celestial;

import br.com.irmandade.imdd.ItemDrops;
import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.tab.TabText;
import com.google.gson.Gson;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Habilidades próprias: espada, funil, pérola dos gêmeos, tridente e graveto do impostor. */
public final class CelestialAbilities {
    private static final int FUNIL_COOLDOWN = 5 * 60 * 20;
    private static final Set<UUID> UNLUCKY = new HashSet<>(), HERO = new HashSet<>();
    /** Quem morreu pelo graveto e ainda vai recebê-lo ao renascer. */
    private static final Set<String> PENDING = new HashSet<>();

    private CelestialAbilities() {}

    private static boolean on() { return DynamicState.celestialItems(); }

    public static void init() {
        load();
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!on()) return InteractionResult.PASS;
            ItemStack s = player.getItemInHand(hand);
            String id = CelestialItems.idOf(s);
            if (!id.equals("funil") && !id.equals("perola")) return InteractionResult.PASS;
            if (player.getCooldowns().isOnCooldown(s)) return InteractionResult.FAIL;
            if (!world.isClientSide()) use((ServerPlayer) player, s, id);
            return InteractionResult.SUCCESS;   // não coloca o funil nem arremessa a pérola
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            ItemStack s = player.getItemInHand(hand);
            if (!on() || !CelestialItems.is(s, "funil")) return InteractionResult.PASS;
            if (player.getCooldowns().isOnCooldown(s)) return InteractionResult.FAIL;
            if (!world.isClientSide()) use((ServerPlayer) player, s, "funil");
            return InteractionResult.SUCCESS;
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (!on() || blocked || taken <= 0 || !(entity.level() instanceof ServerLevel w)) return;
            ItemStack weapon = source.getWeaponItem();
            if (!CelestialItems.is(weapon, "tridente")) return;
            LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(w, EntitySpawnReason.TRIGGERED);
            if (bolt == null) return;
            bolt.setPos(entity.getX(), entity.getY(), entity.getZ());
            w.addFreshEntity(bolt);
        });

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (on() && entity instanceof ServerPlayer victim && source.getDirectEntity() instanceof ServerPlayer killer
                    && killer != victim && CelestialItems.is(killer.getMainHandItem(), "graveto")) swap(killer, victim);
            return true;
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 10 != 0) return;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (PENDING.contains(p.getUUID().toString()) && p.isAlive()) {
                    give(p, CelestialItems.copyOf("graveto"));
                    PENDING.remove(p.getUUID().toString());
                    save();
                }
                boolean stick = on() && (CelestialItems.is(p.getMainHandItem(), "graveto") || CelestialItems.is(p.getOffhandItem(), "graveto"));
                if (stick) { p.addEffect(new MobEffectInstance(MobEffects.UNLUCK, 60, 99, false, false, true)); UNLUCKY.add(p.getUUID()); }
                else if (UNLUCKY.remove(p.getUUID())) p.removeEffect(MobEffects.UNLUCK);
                boolean sword = on() && CelestialItems.is(p.getMainHandItem(), "espada");
                if (sword) { p.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 60, 2, false, false, true)); HERO.add(p.getUUID()); }
                else if (HERO.remove(p.getUUID())) p.removeEffect(MobEffects.HERO_OF_THE_VILLAGE);
            }
        });
    }

    private static void use(ServerPlayer p, ItemStack s, String id) {
        ServerLevel w = (ServerLevel) p.level();
        if (id.equals("funil")) {
            List<ItemEntity> items = new ArrayList<>();
            for (Entity e : w.getAllEntities()) if (e instanceof ItemEntity ie) items.add(ie);
            for (ItemEntity ie : items) {
                ie.setPos(p.getX(), p.getY(), p.getZ());
                ie.setNoPickUpDelay();
            }
            p.getCooldowns().addCooldown(s, FUNIL_COOLDOWN);
            say(p, "&fO funil puxou &b" + items.size() + " &fpilha(s) de itens.");
            return;
        }
        for (ServerPlayer other : w.getServer().getPlayerList().getPlayers()) {
            if (other == p || other.isSpectator() || !other.isAlive() || !hasPearl(other)) continue;
            other.stopRiding();
            other.teleportTo((ServerLevel) p.level(), p.getX(), p.getY(), p.getZ(), Set.of(), other.getYRot(), other.getXRot(), true);
            p.getCooldowns().addCooldown(s, 200);
            say(other, "&e" + p.getName().getString() + " &fpuxou você.");
            return;
        }
        say(p, "&cSeu gêmeo não está online com a outra pérola.");
    }

    private static boolean hasPearl(ServerPlayer p) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++)
            if (CelestialItems.is(p.getInventory().getItem(i), "perola")) return true;
        return false;
    }

    /** O graveto vai para quem morreu; quem matou fica com um item celestial (sorteado) da vítima. */
    private static void swap(ServerPlayer killer, ServerPlayer victim) {
        killer.getMainHandItem().setCount(0);
        List<Integer> slots = new ArrayList<>();
        var inv = victim.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            String id = CelestialItems.idOf(inv.getItem(i));
            if (!id.isEmpty() && !id.equals("graveto")) slots.add(i);
        }
        if (!slots.isEmpty()) {
            int i = slots.get(killer.getRandom().nextInt(slots.size()));
            ItemStack prize = inv.getItem(i).copy();
            inv.setItem(i, ItemStack.EMPTY);
            give(killer, prize);
        }
        PENDING.add(victim.getUUID().toString());
        save();
        say(killer, "&fO Graveto do Impostor passou para &e" + victim.getName().getString() + "&f.");
        say(victim, "&fVocê vai renascer com o &lGraveto do Impostor&f.");
    }

    private static void give(ServerPlayer p, ItemStack s) {
        if (s.isEmpty()) return;
        p.getInventory().add(s);
        if (!s.isEmpty()) ItemDrops.drop(p, s);
    }

    private static void say(ServerPlayer p, String msg) { p.sendSystemMessage(TabText.parse("&dECS &7» &f" + msg)); }

    private static Path file() { return Expurgo.dir().resolve("celestial_graveto.json"); }

    private static void save() {
        try { Files.writeString(file(), new Gson().toJson(PENDING)); }
        catch (Exception e) { br.com.irmandade.imdd.Imdd.LOGGER.error("Falha ao salvar celestial_graveto.json", e); }
    }

    private static void load() {
        try {
            if (Files.exists(file())) for (String id : new Gson().fromJson(Files.readString(file()), String[].class)) PENDING.add(id);
        } catch (Exception e) { br.com.irmandade.imdd.Imdd.LOGGER.error("Falha ao ler celestial_graveto.json", e); }
    }
}
