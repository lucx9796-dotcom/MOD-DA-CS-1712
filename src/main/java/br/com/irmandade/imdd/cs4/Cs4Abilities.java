package br.com.irmandade.imdd.cs4;

import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.relic.RelicAbilities;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.hurtingprojectile.DragonFireball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Relíquias CS4 ativas (parte 3):
 *  - Dragão Lendário (botão direito): dispara a bola de bafo do Ender Dragon; no impacto fica a nuvem.
 *  - Escudo Lendário (botão direito): rajada sônica do Warden, cooldown 10s. Em cooldown o escudo não bloqueia.
 *  - Poção Lendária (botão direito): lança uma poção persistente (lingering) de Cegueira por 10s, cooldown 5s. A poção não é consumida.
 *  - Tridente Lendário: ao acertar uma entidade (corpo a corpo ou arremessado) dá Fadiga de Mineração 2 por 10s.
 */
public final class Cs4Abilities {
    // Dragão
    private static final int DRAGAO_COOLDOWN = 100;            // 5s (não foi pedido; ajuste aqui)
    private static final float DRAGAO_RADIUS = 3.0f;           // raio inicial da nuvem (igual à bola do dragão)
    private static final float DRAGAO_RADIUS_MAX = 7.0f;       // a nuvem cresce até este raio
    private static final int DRAGAO_DURATION = 200;            // 10s
    private static final int DRAGAO_PULSE = 20;                // dano 1x por segundo
    private static final float DRAGAO_DAMAGE = 6.0f;           // 3 corações

    // Escudo
    private static final int ESCUDO_COOLDOWN = 200;            // 10s

    // Poção
    private static final int POCAO_COOLDOWN = 100;             // 5s
    private static final int POCAO_COR = 15925418;
    /** A nuvem persistente aplica 1/4 da duração: 800 ticks aqui = 10s de Cegueira de verdade. */
    private static final int POCAO_BLIND_TICKS = 800;

    // Tridente
    private static final int TRIDENTE_TICKS = 200, TRIDENTE_AMP = 1;   // Fadiga 2 por 10s

    private record Pool(AreaEffectCloud cloud, UUID owner) {}

    private static final List<Pool> POOLS = new ArrayList<>();

    private Cs4Abilities() {}

    public static void init() {
        UseItemCallback.EVENT.register((player, world, hand) -> onUseItem(player, world, hand));
        ServerTickEvents.END_SERVER_TICK.register(Cs4Abilities::tickBreath);
        ServerTickEvents.END_SERVER_TICK.register(Cs4Abilities::tickEscudo);

        // Cabeça de dragão é bloco: clicar em um bloco também solta o bafo (em vez de colocar a cabeça)
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!DynamicState.cs4Abilities() || !Cs4Relics.is(player.getItemInHand(hand), Cs4Relics.DRAGAO)) return InteractionResult.PASS;
            if (!world.isClientSide()) breath((ServerPlayer) player, (ServerLevel) world, player.getItemInHand(hand));
            return InteractionResult.SUCCESS;
        });

        // Tridente: fadiga ao acertar
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (!DynamicState.cs4Abilities() || blocked || damageTaken <= 0) return;
            ItemStack weapon = source.getWeaponItem();   // corpo a corpo: item da mão; arremessado: o tridente que foi lançado
            if ((weapon == null || weapon.isEmpty()) && source.getDirectEntity() == source.getEntity() && source.getEntity() instanceof LivingEntity le) {
                weapon = le.getMainHandItem();
            }
            if (weapon != null && Cs4Relics.is(weapon, Cs4Relics.TRIDENTE)) {
                entity.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, TRIDENTE_TICKS, TRIDENTE_AMP, false, true, true));
            }
        });
    }

    // ---------------- botão direito ----------------

    private static InteractionResult onUseItem(Player p, Level w, InteractionHand hand) {
        if (!DynamicState.cs4Abilities()) return InteractionResult.PASS;
        ItemStack s = p.getItemInHand(hand);
        String id = Cs4Relics.idOf(s);
        if (id.equals(Cs4Relics.BATATA)) return InteractionResult.FAIL;   // indestrutível: não pode ser comida
        if (!id.equals(Cs4Relics.DRAGAO) && !id.equals(Cs4Relics.ESCUDO) && !id.equals(Cs4Relics.POCAO)) return InteractionResult.PASS;

        if (id.equals(Cs4Relics.ESCUDO)) {
            // Cooldown de escudo desativado (igual ao do machado): não levanta nem defende até acabar; depois volta ao normal.
            if (p.getCooldowns().isOnCooldown(s)) return InteractionResult.FAIL;
            // SUCCESS também no cliente: é isso que manda o clique ao servidor (com FAIL o cliente nunca avisava e nada acontecia)
            if (w.isClientSide()) return InteractionResult.SUCCESS;
            ServerPlayer sp = (ServerPlayer) p;
            sp.getCooldowns().addCooldown(s, ESCUDO_COOLDOWN);   // cooldown vanilla do escudo: sombra no item, 10s
            sp.stopUsingItem();
            RelicAbilities.sonicBoom(sp, (ServerLevel) w);       // a mesma rajada do Warden da Relíquia do Warden
            return InteractionResult.SUCCESS;
        }

        if (p.getCooldowns().isOnCooldown(s)) return InteractionResult.FAIL;
        if (w.isClientSide()) return InteractionResult.SUCCESS;   // SUCCESS cancela o arremesso normal da poção
        ServerPlayer sp = (ServerPlayer) p;
        ServerLevel sw = (ServerLevel) w;
        if (id.equals(Cs4Relics.DRAGAO)) breath(sp, sw, s);
        else throwLingering(sp, sw, s);
        return InteractionResult.SUCCESS;
    }

    // ---------------- Dragão ----------------

    private static void breath(ServerPlayer p, ServerLevel w, ItemStack stack) {
        if (p.getCooldowns().isOnCooldown(stack)) return;
        p.getCooldowns().addCooldown(stack, DRAGAO_COOLDOWN);
        Vec3 look = p.getViewVector(1.0f);
        BreathBall ball = new BreathBall(w, p, look);
        Vec3 mouth = p.getEyePosition().add(look.scale(0.8));
        ball.setPos(mouth.x, mouth.y - 0.25, mouth.z);
        w.addFreshEntity(ball);
        w.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.PLAYERS, 1.5f, 1.0f);
    }

    /** A mesma bola roxa do Ender Dragon, mas a nuvem dela não fere quem atirou. */
    private static final class BreathBall extends DragonFireball {
        BreathBall(ServerLevel w, ServerPlayer owner, Vec3 direction) {
            super(w, owner, direction);
        }

        @Override
        public boolean shouldBeSaved() { return false; }   // se fosse salva, voltaria como bola comum

        @Override
        protected void onHit(HitResult hit) {   // sem super: a nuvem do vanilla feriria o dono
            if (hit.getType() == HitResult.Type.ENTITY && ((EntityHitResult) hit).getEntity() == getOwner()) return;
            if (DynamicState.cs4Abilities() && getOwner() instanceof ServerPlayer owner && level() instanceof ServerLevel w) {
                spawnCloud(w, owner, this);
            }
            discard();
        }
    }

    private static void spawnCloud(ServerLevel w, ServerPlayer owner, DragonFireball ball) {
        AreaEffectCloud cloud = new AreaEffectCloud(w, ball.getX(), ball.getY(), ball.getZ());   // sem efeito: o dano é nosso
        cloud.setOwner(owner);
        cloud.setRadius(DRAGAO_RADIUS);
        cloud.setDuration(DRAGAO_DURATION);
        cloud.setRadiusPerTick((DRAGAO_RADIUS_MAX - DRAGAO_RADIUS) / DRAGAO_DURATION);
        cloud.setWaitTime(0);
        setCloudParticle(cloud, dragonParticle());
        // como no vanilla: se acertou perto de alguém, a nuvem se centraliza na pessoa
        for (LivingEntity e : w.getEntitiesOfClass(LivingEntity.class, ball.getBoundingBox().inflate(4, 2, 4))) {
            if (e != owner && !e.isSpectator() && ball.distanceToSqr(e) < 16) {
                cloud.setPos(e.getX(), e.getY(), e.getZ());
                break;
            }
        }
        w.levelEvent(2006, ball.blockPosition(), ball.isSilent() ? -1 : 1);   // estouro e som da bola do dragão
        w.addFreshEntity(cloud);
        POOLS.add(new Pool(cloud, owner.getUUID()));
    }

    /** Dano das nuvens no chão. */
    /** Segurança: se o escudo lendário estiver levantado durante o cooldown, abaixa. */
    private static void tickEscudo(MinecraftServer server) {
        if (!DynamicState.cs4Abilities()) return;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            if (!sp.isUsingItem()) continue;
            ItemStack u = sp.getUseItem();
            if (Cs4Relics.is(u, Cs4Relics.ESCUDO) && sp.getCooldowns().isOnCooldown(u)) sp.stopUsingItem();
        }
    }

    private static void tickBreath(MinecraftServer server) {
        if (!DynamicState.cs4Abilities()) {
            POOLS.forEach(pool -> pool.cloud().discard());
            POOLS.clear();
            return;
        }
        int now = server.getTickCount();

        for (Iterator<Pool> it = POOLS.iterator(); it.hasNext(); ) {
            Pool pool = it.next();
            AreaEffectCloud cloud = pool.cloud();
            if (cloud.isRemoved()) { it.remove(); continue; }
            ServerPlayer owner = server.getPlayerList().getPlayer(pool.owner());
            if (owner == null || owner.level() != cloud.level() || now % DRAGAO_PULSE != 0) continue;
            ServerLevel w = (ServerLevel) cloud.level();
            for (LivingEntity e : w.getEntitiesOfClass(LivingEntity.class, cloud.getBoundingBox().inflate(0, 1, 0))) {
                double dx = e.getX() - cloud.getX(), dz = e.getZ() - cloud.getZ();
                if (e != owner && dx * dx + dz * dz <= cloud.getRadius() * cloud.getRadius()) hurt(w, owner, e);
            }
        }
    }

    private static void hurt(ServerLevel w, ServerPlayer owner, LivingEntity target) {
        if (!target.isSpectator()) target.hurtServer(w, w.damageSources().indirectMagic(owner, owner), DRAGAO_DAMAGE);
    }

    /** DRAGON_BREATH virou PowerParticleOption em versões novas; tenta o formato novo e cai no antigo. */
    private static ParticleOptions dragonParticle() {
        try {
            Class<?> c = Class.forName("net.minecraft.core.particles.PowerParticleOption");
            for (Method m : c.getMethods()) {
                if (m.getName().equals("create") && m.getParameterCount() == 2 && m.getParameterTypes()[1] == float.class) {
                    Object o = m.invoke(null, ParticleTypes.DRAGON_BREATH, 1.0f);
                    if (o instanceof ParticleOptions po) return po;
                }
            }
        } catch (Throwable ignored) {}
        Object plain = ParticleTypes.DRAGON_BREATH;
        return plain instanceof ParticleOptions po ? po : null;
    }

    private static void setCloudParticle(AreaEffectCloud cloud, ParticleOptions option) {
        if (option == null) return;
        for (String name : new String[]{"setCustomParticle", "setParticle"}) {
            for (Method m : AreaEffectCloud.class.getMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == 1 && m.getParameterTypes()[0].isAssignableFrom(option.getClass())) {
                    try { m.invoke(cloud, option); return; } catch (Exception ignored) {}
                }
            }
        }
    }

    // ---------------- Poção ----------------

    /** Cria a poção persistente por comando (/summon lingering_potion), igual a uma lançada à mão (-20° de inclinação, velocidade 0,5). */
    private static void throwLingering(ServerPlayer p, ServerLevel w, ItemStack stack) {
        p.getCooldowns().addCooldown(stack, POCAO_COOLDOWN);
        Vec3 dir = Vec3.directionFromRotation(p.getXRot() - 20.0f, p.getYRot()).scale(0.5);
        Vec3 eye = p.getEyePosition().add(p.getViewVector(1.0f).scale(0.4));
        String item = "{id:\"minecraft:lingering_potion\",count:1,components:{\"minecraft:potion_contents\":{custom_color:" + (br.com.irmandade.imdd.celestial.CelestialItems.is(stack, "pocao") ? 0xA12EFF : POCAO_COR)
                + ",custom_effects:[{id:\"minecraft:blindness\",duration:" + POCAO_BLIND_TICKS + ",amplifier:0}]}}}";
        String cmd = String.format(Locale.ROOT, "summon minecraft:lingering_potion %.4f %.4f %.4f {Item:%s,Motion:[%.4fd,%.4fd,%.4fd]}",
                eye.x, eye.y - 0.2, eye.z, item, dir.x, dir.y, dir.z);
        MinecraftServer s = w.getServer();
        try {
            s.getCommands().getDispatcher().execute("execute in " + w.dimension().identifier() + " run " + cmd,
                    s.createCommandSourceStack().withSuppressedOutput());
        } catch (Exception e) {
            br.com.irmandade.imdd.Imdd.LOGGER.error("Poção Lendária: falha ao lançar: {}", e.getMessage());
        }
        w.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.LINGERING_POTION_THROW, SoundSource.PLAYERS, 0.5f, 0.4f / (p.getRandom().nextFloat() * 0.4f + 0.8f));
    }
}
