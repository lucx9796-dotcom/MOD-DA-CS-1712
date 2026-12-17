package br.com.irmandade.imdd.celestial;

import br.com.irmandade.imdd.ItemDrops;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** GUI 9x2 (18 slots) do /relics na Itens Celestial: clique esquerdo ou direito entrega uma cópia. */
public class CelestialMenu extends ChestMenu {
    private static final int SLOTS = 18;

    /** "ECS" em negrito (#a12eff), "»" cinza e " Relíquia" #2e2e2e; nada em itálico (igual ao das outras dinâmicas). */
    private static Component title() {
        MutableComponent t = Component.literal("ECS").setStyle(Style.EMPTY.withColor(CelestialItems.COLOR).withBold(true).withItalic(false));
        t.append(Component.literal("»").setStyle(Style.EMPTY.withColor(0xAAAAAA).withBold(false).withItalic(false)));
        t.append(Component.literal(" Relíquia").setStyle(Style.EMPTY.withColor(0x2e2e2e).withBold(false).withItalic(false)));
        return t;
    }

    private CelestialMenu(int syncId, Inventory inv, Container container) {
        super(MenuType.GENERIC_9x2, syncId, inv, container, 2);
    }

    public static void open(ServerPlayer player) {
        SimpleContainer box = new SimpleContainer(SLOTS);
        List<ItemStack> items = CelestialItems.stacks();
        for (int i = 0; i < Math.min(SLOTS, items.size()); i++) box.setItem(i, items.get(i));
        player.openMenu(new SimpleMenuProvider((syncId, inv, p) -> new CelestialMenu(syncId, inv, box), title()));
    }

    @Override
    public void clicked(int slot, int button, ContainerInput type, Player player) {
        if (slot >= 0 && slot < SLOTS && type == ContainerInput.PICKUP && (button == 0 || button == 1)) {
            ItemStack give = getSlot(slot).getItem().copy();
            if (!give.isEmpty()) {
                player.getInventory().add(give);
                if (!give.isEmpty()) ItemDrops.drop((ServerPlayer) player, give);
            }
        }
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
}
