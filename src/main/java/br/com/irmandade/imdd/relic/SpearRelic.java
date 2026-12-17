package br.com.irmandade.imdd.relic;

import br.com.irmandade.imdd.Imdd;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Relíquia do Ímpeto (lança).
 * Botão DIREITO: impulso do Lunge IV (empurrão horizontal na direção do olhar) com o som do Lunge.
 * O item tem Sharpness 7, Looting 4 e Lunge 4 (escondidos no tooltip). O Lunge de vanilla (ataque com o botão esquerdo)
 * cobra fome; para não gastar, enquanto a relíquia está na mão a fome/saturação do jogador não diminui.
 */
public final class SpearRelic {
    public static final String ID = "impeto";

    // ---- ajuste fino ----
    private static final double LUNGE_HORIZONTAL = 1.8;  // força do impulso (Lunge III de vanilla é bem menor)
    private static final double LUNGE_VERTICAL = 0.15;   // pulinho pra não travar no atrito do chão
    private static final int LUNGE_COOLDOWN = 5;         // ticks entre impulsos
    private static final String LUNGE_SOUND = "minecraft:item.spear.lunge_3";

    private SpearRelic() {}

    /** fome e saturação do tick anterior, de quem está segurando a relíquia */
    private static final Map<UUID, int[]> FOOD = new HashMap<>();
    /** exaustão do tick anterior (o Lunge de vanilla cobra fome por exaustão) */
    private static final Map<UUID, Float> EXHAUSTION = new HashMap<>();
    private static Field exhaustionField;
    private static boolean exhaustionLookedUp = false;

    public static void init() {
        UseItemCallback.EVENT.register(SpearRelic::onUse);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!br.com.irmandade.imdd.dynamic.DynamicState.hasImddRelics()) { FOOD.clear(); EXHAUSTION.clear(); return; }
            for (ServerPlayer p : server.getPlayerList().getPlayers()) freezeHunger(p);
        });
    }

    /** Segurando a relíquia: a fome (e a saturação) nunca diminui. Comer continua funcionando. */
    private static void freezeHunger(ServerPlayer p) {
        UUID id = p.getUUID();
        if (!RelicRegistry.is(p.getMainHandItem(), ID)) { FOOD.remove(id); EXHAUSTION.remove(id); return; }
        var food = p.getFoodData();
        blockExhaustion(id, food);
        int level = food.getFoodLevel();
        int sat = (int) (food.getSaturationLevel() * 100);
        int[] last = FOOD.get(id);
        if (last != null) {
            if (level < last[0]) { food.setFoodLevel(last[0]); level = last[0]; }
            if (sat < last[1]) { food.setSaturation(last[1] / 100f); sat = last[1]; }
        }
        FOOD.put(id, new int[]{level, sat});
    }

    /**
     * O Lunge de vanilla (e correr, pular, atacar) soma "exaustão", que depois vira perda de fome.
     * Segurando a relíquia a exaustão nunca sobe: assim nada cobra fome, nem depois de largar a relíquia.
     * Acessa o campo por reflexão (o nome/visibilidade pode mudar); se não achar, só o bloqueio de fome/saturação vale.
     */
    private static void blockExhaustion(UUID id, Object food) {
        if (!exhaustionLookedUp) {
            exhaustionLookedUp = true;
            for (String name : new String[]{"exhaustionLevel", "exhaustion"}) {
                try {
                    Field f = food.getClass().getDeclaredField(name);
                    if (f.getType() == float.class) { f.setAccessible(true); exhaustionField = f; break; }
                } catch (Exception ignored) {}
            }
            if (exhaustionField == null) Imdd.LOGGER.warn("Campo de exaustão não encontrado; Ímpeto só trava fome/saturação.");
        }
        if (exhaustionField == null) return;
        try {
            float now = exhaustionField.getFloat(food);
            Float last = EXHAUSTION.get(id);
            if (last != null && now > last) { exhaustionField.setFloat(food, last); now = last; }
            EXHAUSTION.put(id, now);
        } catch (Exception ignored) {}
    }

    private static InteractionResult onUse(Player player, Level world, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!RelicRegistry.is(stack, ID)) return InteractionResult.PASS;
        if (player.getCooldowns().isOnCooldown(stack)) return InteractionResult.FAIL;
        if (world.isClientSide()) return InteractionResult.SUCCESS;

        ServerPlayer sp = (ServerPlayer) player;
        ServerLevel level = (ServerLevel) world;
        lunge(sp, level);
        sp.getCooldowns().addCooldown(stack, LUNGE_COOLDOWN);
        return InteractionResult.SUCCESS;
    }

    private static void lunge(ServerPlayer p, ServerLevel level) {
        Vec3 look = p.getLookAngle();
        double len = Math.sqrt(look.x * look.x + look.z * look.z);
        double hx = len < 1.0E-4 ? 0 : look.x / len;
        double hz = len < 1.0E-4 ? 0 : look.z / len;
        p.setDeltaMovement(hx * LUNGE_HORIZONTAL, LUNGE_VERTICAL, hz * LUNGE_HORIZONTAL);
        p.connection.send(new ClientboundSetEntityMotionPacket(p));
        playSound(level, LUNGE_SOUND, p.getX(), p.getY(), p.getZ());
    }

    // som por comando, para não depender do nome da constante em SoundEvents
    private static void playSound(ServerLevel level, String sound, double x, double y, double z) {
        MinecraftServer s = level.getServer();
        String cmd = String.format(Locale.ROOT, "playsound %s player @a %.2f %.2f %.2f 1 1", sound, x, y, z);
        try {
            s.getCommands().getDispatcher().execute(cmd, s.createCommandSourceStack().withSuppressedOutput());
        } catch (Exception e) {
            Imdd.LOGGER.warn("Não consegui tocar o som {}: {}", sound, e.getMessage());
        }
    }
}
