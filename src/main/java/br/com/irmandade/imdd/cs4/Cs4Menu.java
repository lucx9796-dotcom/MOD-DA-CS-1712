package br.com.irmandade.imdd.cs4;

import br.com.irmandade.imdd.ItemDrops;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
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

import java.util.List;

/** GUI 9x2 (18 slots) do /relics na CS4: clique esquerdo ou direito entrega uma cópia; o item continua na GUI. */
public class Cs4Menu extends ChestMenu {
    private static final int SLOTS = 18;

    /** "CS" em negrito (cor Cs4Relics.TITLE_COLOR), "»" cinza e " Relíquia" #2e2e2e; nada em itálico. */
    private static Component title() {
        MutableComponent t = Component.literal("CS").setStyle(Style.EMPTY.withColor(Cs4Relics.TITLE_COLOR).withBold(true).withItalic(false));
        t.append(Component.literal("»").setStyle(Style.EMPTY.withColor(0xAAAAAA).withBold(false).withItalic(false)));
        t.append(Component.literal(" Relíquia").setStyle(Style.EMPTY.withColor(0x2e2e2e).withBold(false).withItalic(false)));
        return t;
    }

    public Cs4Menu(int syncId, Inventory playerInv, Container container) {
        super(MenuType.GENERIC_9x2, syncId, playerInv, container, 2);
    }

    public static void open(ServerPlayer player) {
        SimpleContainer inv = new SimpleContainer(SLOTS);
        List<ItemStack> relics = Cs4Relics.stacks();
        for (int i = 0; i < Math.min(SLOTS, relics.size()); i++) inv.setItem(i, relics.get(i).copy());
        player.openMenu(new SimpleMenuProvider((syncId, pInv, p) -> new Cs4Menu(syncId, pInv, inv), title()));
    }

    @Override
    public void clicked(int slotIndex, int button, ContainerInput clickType, Player player) {
        if (slotIndex >= 0 && slotIndex < SLOTS && clickType == ContainerInput.PICKUP && (button == 0 || button == 1)) {
            ItemStack shown = getSlot(slotIndex).getItem();
            if (!shown.isEmpty()) {
                String id = Cs4Relics.idOf(shown);
                ItemStack give = id.isEmpty() ? shown.copy() : Cs4Relics.copyOf(id);
                if (give.isEmpty()) give = shown.copy();
                player.getInventory().add(give);
                if (!give.isEmpty()) ItemDrops.drop(player, give);   // inventário cheio: o que sobrou cai no chão
            }
        }
        // Nenhuma outra interação é permitida; ressincroniza o cliente (cursor/slots)
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
}
