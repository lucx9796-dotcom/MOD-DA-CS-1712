package br.com.irmandade.imdd.mixin;

import br.com.irmandade.imdd.axolotl.AxolotlCores;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Mantém a cor no balde e passa para o filhote. */
@Mixin(Axolotl.class)
public abstract class AxolotlCorMixin {
    @Inject(method = "saveToBucketTag", at = @At("TAIL"))
    private void imdd$salvarNoBalde(ItemStack stack, CallbackInfo ci) {
        String cor = ((Axolotl) (Object) this).getAttachedOrElse(AxolotlCores.COR, "");
        CustomData.update(DataComponents.BUCKET_ENTITY_DATA, stack, tag -> tag.putString("imdd_cor", cor));
    }

    @Inject(method = "loadFromBucketTag", at = @At("TAIL"))
    private void imdd$carregarDoBalde(CompoundTag tag, CallbackInfo ci) {
        tag.getString("imdd_cor").ifPresent(cor -> ((Axolotl) (Object) this).setAttached(AxolotlCores.COR, cor));
    }

    @Inject(method = "getBreedOffspring", at = @At("RETURN"))
    private void imdd$herdar(ServerLevel level, AgeableMob par, CallbackInfoReturnable<AgeableMob> cir) {
        if (!(cir.getReturnValue() instanceof Axolotl filhote)) return;
        Axolotl eu = (Axolotl) (Object) this;
        Axolotl pai = eu.getRandom().nextBoolean() && par instanceof Axolotl outro ? outro : eu;
        // só herda se o filhote nasceu com a mesma variante do pai escolhido
        if (filhote.getVariant() == pai.getVariant())
            filhote.setAttached(AxolotlCores.COR, pai.getAttachedOrElse(AxolotlCores.COR, ""));
    }
}
