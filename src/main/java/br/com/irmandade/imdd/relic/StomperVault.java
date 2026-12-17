package br.com.irmandade.imdd.relic;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.tab.TabText;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Relíquia do Stomper (a clava) nos Cofres Sinistros (vault ominoso das Câmaras de Provação), com "pity":
 * cada jogador que abre 100 cofres sinistros leva a relíquia (100%) na 101ª abertura.
 *
 * Só sai depois que um admin usar "/relics liberar stomper". Quem já passou de 100 antes da liberação leva na próxima
 * abertura. Ao sair: registrada como entregue, contador do ganhador zera e ela volta a ficar bloqueada.
 *
 * Quando o prêmio é a clava, ela aparece GIRANDO no cofre (o item de exibição do vault) depois dos itens normais,
 * e só então é ejetada, igual aos outros prêmios.
 *
 * Não mexe em loot table (elas viraram registro recarregável no 26.3): detecta os itens que o cofre ejeta.
 */
public final class StomperVault {
    public static final String ID = "stomper";
    /** Aberturas necessárias antes da garantia: na abertura número (OPENINGS_NEEDED + 1) a chance é 100%. */
    private static final int OPENINGS_NEEDED = 100;
    /** Itens do mesmo cofre dentro dessa janela contam como a mesma abertura (o cofre ejeta um item por vez). */
    private static final long SESSION_TICKS = 200;
    /** Silêncio (sem item novo) depois do qual o cofre terminou os prêmios normais e mostramos a clava. */
    private static final long GAP_TICKS = 30;
    /** Quanto tempo a clava gira no cofre antes de ser ejetada. */
    private static final long SHOW_TICKS = 40;

    private static final class Award {
        final ServerLevel level; final BlockPos vault; final ServerPlayer player;
        Vec3 ejectPos; long lastItemTick; long shownAt = -1;
        Award(ServerLevel level, BlockPos vault, ServerPlayer player, Vec3 ejectPos, long now) {
            this.level = level; this.vault = vault; this.player = player; this.ejectPos = ejectPos; this.lastItemTick = now;
        }
    }

    private static final PityStore STORE = new PityStore("stomper_vault_counts.json");
    private static final Map<Long, Long> SESSIONS = new HashMap<>();    // pos do cofre -> último tick visto
    private static final Map<Long, Award> AWARDS = new HashMap<>();     // pos do cofre -> prêmio em andamento
    private static boolean spawning = false;

    private StomperVault() {}

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> STORE.load());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> STORE.save());
        ServerEntityEvents.ENTITY_LOAD.register(StomperVault::onLoad);
        ServerTickEvents.END_SERVER_TICK.register(StomperVault::tick);
    }

    /** /relics liberar stomper: zera as aberturas de cofres de todos os jogadores e cancela prêmio em andamento. */
    public static void resetCounts() {
        STORE.resetAll();
        AWARDS.clear();
    }

    private static void onLoad(Entity entity, ServerLevel level) {
        if (!br.com.irmandade.imdd.dynamic.DynamicState.hasImddRelics() || spawning || !(entity instanceof ItemEntity item) || item.tickCount != 0) return;
        if (RelicRegistry.isRelic(item.getItem())) return;                       // relíquias nunca disparam
        BlockPos vault = findOminousVault(level, item.blockPosition());
        if (vault == null) return;

        long now = level.getGameTime();
        Award running = AWARDS.get(vault.asLong());
        if (running != null) {                                                   // prêmio em andamento: ainda saem itens normais
            running.lastItemTick = now;
            running.ejectPos = item.position();
        }
        Long last = SESSIONS.put(vault.asLong(), now);
        if (SESSIONS.size() > 64) SESSIONS.values().removeIf(t -> now - t > 1200);
        if (last != null && now - last < SESSION_TICKS) return;                  // mesma abertura: já contou

        Player nearest = level.getNearestPlayer(item.getX(), item.getY(), item.getZ(), 16.0, false);
        if (!(nearest instanceof ServerPlayer sp)) return;

        int before = STORE.increment(sp.getUUID());                              // conta a abertura (sempre)
        boolean anyPending = !AWARDS.isEmpty();                                  // só uma clava por vez
        if (before >= OPENINGS_NEEDED && RelicDelivery.isReleased(ID) && !anyPending) {
            AWARDS.put(vault.asLong(), new Award(level, vault, sp, item.position(), now));
        }
    }

    private static void tick(MinecraftServer server) {
        if (AWARDS.isEmpty()) return;
        if (!br.com.irmandade.imdd.dynamic.DynamicState.hasImddRelics()) { AWARDS.clear(); return; }
        Iterator<Map.Entry<Long, Award>> it = AWARDS.entrySet().iterator();
        while (it.hasNext()) {
            Award a = it.next().getValue();
            long now = a.level.getGameTime();
            if (!RelicDelivery.isReleased(ID)) { it.remove(); continue; }        // alguém mexeu (liberar/entregar): cancela

            if (a.shownAt < 0) {
                if (now - a.lastItemTick >= GAP_TICKS) {                         // itens normais acabaram: mostra a clava girando
                    showOnVault(server, a);
                    a.shownAt = now;
                }
            } else if (now - a.shownAt >= SHOW_TICKS) {                          // hora de ejetar
                eject(server, a);
                it.remove();
            }
        }
    }

    /** Põe a relíquia como item de exibição (o que gira) do vault, por comando: não depende dos nomes da API. */
    private static void showOnVault(MinecraftServer server, Award a) {
        ItemStack relic = RelicRegistry.template(ID);
        if (relic.isEmpty()) return;
        try {
            RegistryOps<net.minecraft.nbt.Tag> ops = RegistryOps.create(NbtOps.INSTANCE, server.registryAccess());
            String snbt = ItemStack.CODEC.encodeStart(ops, relic).getOrThrow().toString();
            runCommand(server, String.format(Locale.ROOT,
                    "execute in minecraft:overworld run data modify block %d %d %d shared_data.display_item set value %s",
                    a.vault.getX(), a.vault.getY(), a.vault.getZ(), snbt));
        } catch (Exception e) {
            Imdd.LOGGER.warn("Não consegui mostrar a clava girando no cofre: {}", e.getMessage());
        }
    }

    private static void eject(MinecraftServer server, Award a) {
        ItemStack relic = RelicRegistry.copyOf(ID);
        if (relic.isEmpty()) return;
        spawning = true;
        try {
            ItemEntity e = new ItemEntity(a.level, a.ejectPos.x, a.ejectPos.y, a.ejectPos.z, relic);
            e.setDefaultPickUpDelay();
            e.setDeltaMovement(0.0, 0.25, 0.0);
            a.level.addFreshEntity(e);
        } finally {
            spawning = false;
        }
        runCommand(server, String.format(Locale.ROOT, "playsound minecraft:block.vault.eject_item block @a %.2f %.2f %.2f 1 1",
                a.ejectPos.x, a.ejectPos.y, a.ejectPos.z));
        runCommand(server, String.format(Locale.ROOT,
                "execute in minecraft:overworld run data remove block %d %d %d shared_data.display_item",
                a.vault.getX(), a.vault.getY(), a.vault.getZ()));

        RelicDelivery.markDelivered(ID, a.player.getUUID());
        STORE.reset(a.player.getUUID());                                         // zera o contador de quem ganhou
        a.player.sendSystemMessage(TabText.parse("&dECS &7» &fO cofre sinistro revelou uma relíquia!"));
    }

    /** O cofre solta o item um pouco acima dele: procura um vault ominoso até 3 blocos abaixo. */
    private static BlockPos findOminousVault(ServerLevel level, BlockPos from) {
        for (int dy = 0; dy <= 3; dy++) {
            BlockPos pos = from.below(dy);
            BlockState st = level.getBlockState(pos);
            if (st.is(Blocks.VAULT) && st.getValue(BlockStateProperties.OMINOUS)) return pos;
        }
        return null;
    }

    private static void runCommand(MinecraftServer s, String cmd) {
        try {
            s.getCommands().getDispatcher().execute(cmd, s.createCommandSourceStack().withSuppressedOutput());
        } catch (Exception e) {
            Imdd.LOGGER.warn("Comando falhou ({}): {}", cmd, e.getMessage());
        }
    }
}
