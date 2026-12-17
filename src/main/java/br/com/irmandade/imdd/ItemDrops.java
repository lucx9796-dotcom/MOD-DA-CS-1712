package br.com.irmandade.imdd;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Joga um item na frente do jogador. Substitui {@code player.drop(stack, false)}: no 26.3 o drop() ganhou um
 * parâmetro "Prediction" (previsão do cliente) e aqui só queremos soltar o item no mundo, pelo servidor.
 */
public final class ItemDrops {
    private ItemDrops() {}

    public static void drop(Player p, ItemStack stack) {
        if (stack.isEmpty() || !(p.level() instanceof ServerLevel level)) return;
        ItemEntity e = new ItemEntity(level, p.getX(), p.getEyeY() - 0.3, p.getZ(), stack.copy());
        e.setPickUpDelay(40);
        Vec3 look = p.getLookAngle();
        e.setDeltaMovement(look.x * 0.3, 0.1, look.z * 0.3);
        level.addFreshEntity(e);
    }
}
