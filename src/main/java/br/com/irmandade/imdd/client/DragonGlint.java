package br.com.irmandade.imdd.client;

import br.com.irmandade.imdd.cs4.Cs4Relics;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.object.skull.SkullModelBase;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.NoDataSpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.SkullBlock;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.lang.reflect.Field;
import java.util.function.Consumer;

/**
 * Brilho da cabeça do Dragão Lendário (o vanilla não faz cabeça brilhar):
 *  - na cabeça de quem usa: ArmorRenderer da Fabric desenha o modelo + glint;
 *  - na mão / inventário / chão: modelo de item "imdd:dragon_glint" (assets/imdd/items/dragao_lendario.json).
 * Cabeças de dragão comuns continuam como no vanilla.
 */
public final class DragonGlint {
    private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/entity/enderdragon/dragon.png");
    private static final float HEAD_SCALE = 1.1875f;   // mesma escala do vanilla para cabeças vestidas

    private DragonGlint() {}

    public static void init() {
        SpecialModelRenderers.ID_MAPPER.put(Identifier.fromNamespaceAndPath("imdd", "dragon_glint"), Unbaked.MAP_CODEC);
        ArmorRenderer.register(context -> new Worn(SkullBlockRenderer.createModel(context.getModelSet(), SkullBlock.Types.DRAGON)), Items.DRAGON_HEAD);
    }

    public static boolean isRelic(ItemStack stack) { return Cs4Relics.is(stack, Cs4Relics.DRAGAO); }

    /** Zera o tipo de cabeça no render state (procura pelo tipo do campo, sem depender do nome). */
    public static void hideVanillaSkull(Object state) {
        for (Class<?> c = state.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType() != SkullBlock.Type.class) continue;
                try { f.setAccessible(true); f.set(state, null); } catch (Exception ignored) {}
            }
        }
    }

    private static void submit(SkullModelBase model, PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
        // No 26.3 o armorCutoutNoCullGlint já desenha a textura E o brilho juntos (como a armadura do vanilla).
        // É um OU outro: desenhar os dois fazia a cabeça sem brilho cobrir a encantada.
        collector.order(0).submitModel(model, new SkullModelBase.State(), pose,
                foil ? RenderTypes.armorCutoutNoCullGlint(TEXTURE) : RenderTypes.armorCutoutNoCull(TEXTURE), light, overlay, outline);
    }

    private record Worn(SkullModelBase model) implements ArmorRenderer {
        @Override
        public void render(PoseStack pose, SubmitNodeCollector collector, ItemStack stack, HumanoidRenderState state,
                           EquipmentSlot slot, int light, HumanoidModel<HumanoidRenderState> parent) {
            if (slot != EquipmentSlot.HEAD || !isRelic(stack)) return;   // cabeça comum: o vanilla desenha
            pose.pushPose();
            parent.root().translateAndRotate(pose);
            parent.head.translateAndRotate(pose);
            pose.scale(HEAD_SCALE, HEAD_SCALE, HEAD_SCALE);
            submit(model, pose, collector, light, OverlayTexture.NO_OVERLAY, stack.hasFoil(), 0);
            pose.popPose();
        }
    }

    private record Hand(SkullModelBase model) implements NoDataSpecialModelRenderer {
        @Override
        public void submit(PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
            DragonGlint.submit(model, pose, collector, light, overlay, foil, outline);
        }

        @Override
        public void getExtents(Consumer<Vector3fc> output) {
            for (float x : new float[]{-0.5f, 0.5f})
                for (float y : new float[]{-0.6f, 0.1f})
                    for (float z : new float[]{-0.8f, 0.5f}) output.accept(new Vector3f(x, y, z));
        }
    }

    private record Unbaked() implements NoDataSpecialModelRenderer.Unbaked {
        static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(new Unbaked());

        @Override
        public MapCodec<Unbaked> type() { return MAP_CODEC; }

        @Override
        public Hand bake(SpecialModelRenderer.BakingContext context) {
            return new Hand(SkullBlockRenderer.createModel(context.entityModelSet(), SkullBlock.Types.DRAGON));
        }
    }
}
