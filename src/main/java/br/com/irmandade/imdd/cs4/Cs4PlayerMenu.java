package br.com.irmandade.imdd.cs4;

import br.com.irmandade.imdd.vanish.VanishState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

/** GUI "Selecione um Jogador": cabeças dos jogadores online; 9 slots por linha, cresce até 54. */
public class Cs4PlayerMenu extends ChestMenu {
    private final List<UUID> targets;
    private final BiConsumer<ServerPlayer, ServerPlayer> onPick;

    private Cs4PlayerMenu(MenuType<?> type, int syncId, Inventory inv, Container container, int rows,
                          List<UUID> targets, BiConsumer<ServerPlayer, ServerPlayer> onPick) {
        super(type, syncId, inv, container, rows);
        this.targets = targets;
        this.onPick = onPick;
    }

    public static void open(ServerPlayer viewer, BiConsumer<ServerPlayer, ServerPlayer> onPick) {
        List<ServerPlayer> players = new ArrayList<>(((ServerLevel) viewer.level()).getServer().getPlayerList().getPlayers());
        // desaparecidos (/desaparecer) só aparecem para op
        if (!VanishState.isOp(viewer)) players.removeIf(p -> p != viewer && VanishState.isVanished(p.getUUID()));
        players.sort(Comparator.comparing((ServerPlayer p) -> Cs4Disguise.originalOf(p).name(), String.CASE_INSENSITIVE_ORDER));
        if (players.size() > 54) players = players.subList(0, 54);

        int rows = Math.max(1, (players.size() + 8) / 9);
        MenuType<?> type = switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
        SimpleContainer heads = new SimpleContainer(rows * 9);
        List<UUID> ids = new ArrayList<>();
        for (ServerPlayer p : players) {
            ItemStack head = new ItemStack(Items.PLAYER_HEAD);
            head.set(DataComponents.PROFILE, ResolvableProfile.createResolved(Cs4Disguise.originalOf(p)));
            head.set(DataComponents.CUSTOM_NAME, Component.literal(Cs4Disguise.originalOf(p).name())
                    .setStyle(Style.EMPTY.withColor(0xFFFF55).withItalic(false)));
            heads.setItem(ids.size(), head);
            ids.add(p.getUUID());
        }
        Component title = Component.literal("Selecione um Jogador ").setStyle(Style.EMPTY.withColor(0x2e2e2e).withItalic(false));
        viewer.openMenu(new SimpleMenuProvider((syncId, inv, p) -> new Cs4PlayerMenu(type, syncId, inv, heads, rows, ids, onPick), title));
    }

    @Override
    public void clicked(int slotIndex, int button, ContainerInput clickType, Player player) {
        if (player instanceof ServerPlayer viewer && slotIndex >= 0 && slotIndex < targets.size()
                && clickType == ContainerInput.PICKUP && (button == 0 || button == 1)) {
            ServerPlayer target = ((ServerLevel) viewer.level()).getServer().getPlayerList().getPlayer(targets.get(slotIndex));
            viewer.closeContainer();
            if (target != null) onPick.accept(viewer, target);
            return;
        }
        sendAllDataToRemote();   // nada pode ser tirado da GUI
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
}
