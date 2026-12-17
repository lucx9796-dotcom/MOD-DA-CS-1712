package br.com.irmandade.imdd.cs4;

import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.tab.TabText;
import br.com.irmandade.imdd.vanish.VanishState;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.LodestoneTracker;

import java.util.Optional;
import java.util.UUID;

/**
 * CS4 parte 5:
 *  - Relógio Lendário (botão direito): escolhe um jogador e vira ele (a própria cabeça desfaz o disfarce).
 *  - Bússola Lendária (botão direito): escolhe um jogador e o ponteiro passa a apontar para ele.
 * O alvo da bússola fica no próprio item (custom_data cs4_target).
 */
public final class Cs4Players {
    private static final String TARGET = "cs4_target";
    private static final int TRACK_EVERY = 10;   // ticks entre atualizações do ponteiro
    private static final String PREFIX = "&dECS &7» &f";

    private Cs4Players() {}

    public static void init() {
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!DynamicState.cs4Abilities()) return InteractionResult.PASS;
            String id = Cs4Relics.idOf(player.getItemInHand(hand));
            boolean clock = id.equals(Cs4Relics.RELOGIO);
            if (!clock && !id.equals(Cs4Relics.BUSSOLA)) return InteractionResult.PASS;
            if (!world.isClientSide()) {
                Cs4PlayerMenu.open((ServerPlayer) player, clock ? Cs4Players::become : Cs4Players::track);
            }
            return InteractionResult.SUCCESS;
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Cs4Disguise.forget(handler.getPlayer()));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!DynamicState.cs4Abilities()) { Cs4Disguise.revealAll(server); return; }
            if (server.getTickCount() % TRACK_EVERY != 0) return;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) updateCompasses(server, p);
        });
    }

    // ---------------- Relógio ----------------

    private static void become(ServerPlayer p, ServerPlayer target) {
        if (held(p, Cs4Relics.RELOGIO).isEmpty()) return;
        if (target == p) {
            if (!Cs4Disguise.isDisguised(p)) return;
            Cs4Disguise.reveal(p);
            p.sendSystemMessage(TabText.parse(PREFIX + "Você voltou a ser &evocê mesmo&f."));
            return;
        }
        Cs4Disguise.disguise(p, Cs4Disguise.originalOf(target));
        p.sendSystemMessage(TabText.parse(PREFIX + "Agora você é &e" + Cs4Disguise.originalOf(target).name()
                + "&f. Clique na sua própria cabeça no relógio para voltar."));
    }

    // ---------------- Bússola ----------------

    private static void track(ServerPlayer p, ServerPlayer target) {
        ItemStack compass = held(p, Cs4Relics.BUSSOLA);
        if (compass.isEmpty() || target == p) return;
        CustomData data = compass.get(DataComponents.CUSTOM_DATA);
        if (data == null) return;
        CompoundTag tag = data.copyTag();
        tag.putString(TARGET, target.getUUID().toString());
        compass.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        point(compass, target);

        ServerLevel w = (ServerLevel) p.level();
        w.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 1.0f, 1.0f);
        selected(p, Cs4Disguise.originalOf(target).name());
    }

    /** [cabeça] Você selecionou o jogador X como alvo! (verde, nome em branco). */
    private static void selected(ServerPlayer p, String target) {
        String json = "[\"\",{\"object\":\"player\",\"player\":{\"name\":\"" + target + "\"}},"
                + "{\"text\":\" Você selecionou o jogador \",\"color\":\"green\"},"
                + "{\"text\":\"" + target + "\",\"color\":\"white\"},"
                + "{\"text\":\" como alvo!\",\"color\":\"green\"}]";
        MinecraftServer s = ((ServerLevel) p.level()).getServer();
        try {
            s.getCommands().getDispatcher().execute("tellraw " + p.getScoreboardName() + " " + json,
                    s.createCommandSourceStack().withSuppressedOutput());
        } catch (Exception e) {   // sem a cabeça, se o formato não for aceito
            p.sendSystemMessage(TabText.parse("&aVocê selecionou o jogador &f" + target + " &acomo alvo!"));
        }
    }

    private static ItemStack held(ServerPlayer p, String id) {
        if (Cs4Relics.is(p.getMainHandItem(), id)) return p.getMainHandItem();
        if (Cs4Relics.is(p.getOffhandItem(), id)) return p.getOffhandItem();
        return ItemStack.EMPTY;
    }

    private static void updateCompasses(MinecraftServer server, ServerPlayer p) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!Cs4Relics.is(s, Cs4Relics.BUSSOLA)) continue;
            CustomData data = s.get(DataComponents.CUSTOM_DATA);
            String raw = data == null ? "" : data.copyTag().getStringOr(TARGET, "");
            if (raw.isEmpty()) continue;
            ServerPlayer target;
            try { target = server.getPlayerList().getPlayer(UUID.fromString(raw)); }
            catch (IllegalArgumentException e) { continue; }
            // offline ou desaparecido: o ponteiro fica na última posição conhecida
            if (target == null || (VanishState.isVanished(target.getUUID()) && !VanishState.isOp(p))) continue;
            point(s, target);
        }
    }

    /** Só mexe no item quando o alvo muda de bloco (evita a animação de troca de item sem necessidade). */
    private static void point(ItemStack compass, ServerPlayer target) {
        LodestoneTracker next = new LodestoneTracker(Optional.of(GlobalPos.of(target.level().dimension(), target.blockPosition())), false);
        if (!next.equals(compass.get(DataComponents.LODESTONE_TRACKER))) compass.set(DataComponents.LODESTONE_TRACKER, next);
    }
}
