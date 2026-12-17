package br.com.irmandade.imdd.celestial;

import br.com.irmandade.imdd.relic.RelicRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayList;
import java.util.List;

/**
 * Itens da dinâmica "Itens Celestial". custom_data: celestial = id próprio; cs4_relic / imdd_relic = reaproveita a
 * habilidade que já existe na CS4 / IMDD 5.
 */
public final class CelestialItems {
    public static final String KEY = "celestial";
    public static final int COLOR = 0xA12EFF;

    private CelestialItems() {}

    /** {id, item, nome, dados extras, componentes extras}. A ordem é a ordem dos slots do /relics. */
    private static final String[][] DEFS = {
            {"picareta", "diamond_pickaxe", "Picareta Celestial", "", "enchantments={efficiency:10,fortune:3}"},
            {"bussola", "compass", "Bússola Celestial", "cs4_relic:\"bussola\"", ""},
            {"escudo", "shield", "Escudo Celestial", "cs4_relic:\"escudo\"", ""},
            {"peitoral", "iron_chestplate", "Peitoral Celestial", "", "enchantments={protection:7}"},
            {"espada", "golden_sword", "Espada da Vítima Celestial", "", "enchantments={knockback:10}"},
            {"funil", "hopper", "Funil Celestial", "", ""},
            {"tridente", "trident", "Tridente Celestial", "", "enchantments={loyalty:3,sharpness:5,looting:5}"},
            {"graveto", "stick", "Graveto do Impostor Celestial", "", "enchantments={sharpness:50},max_stack_size=1"},
            {"totem", "totem_of_undying", "Totem Celestial", "imdd_relic:\"imortalidade\"", "!death_protection,use_cooldown={seconds:10,cooldown_group:\"imdd:cel_totem\"}"},
            {"perola", "ender_pearl", "Pérola Celestial dos Gêmeos", "", "max_stack_size=1,use_cooldown={seconds:10,cooldown_group:\"imdd:cel_perola\"}"},
            {"bota", "diamond_boots", "Bota Celestial", "cs4_relic:\"bota\",imdd_relic:\"explorador\"",
                    "enchantments={blast_protection:4,feather_falling:4,fire_protection:4,frost_walker:2,projectile_protection:4,protection:4,soul_speed:3,thorns:3},attribute_modifiers=[{type:\"armor\",id:\"imdd:cel_bota_armadura\",amount:3,operation:\"add_value\",slot:\"feet\"},{type:\"armor\",id:\"imdd:cel_bota_base\",amount:3,operation:\"add_value\",slot:\"feet\"}]"},
            {"pocao", "splash_potion", "Poção Celestial", "cs4_relic:\"pocao\"", "potion_contents={custom_color:10563327}"},
            {"biscoito", "cookie", "Biscoito Celestial", "imdd_relic:\"espiao\"", "!food,!consumable,use_cooldown={seconds:1200,cooldown_group:\"imdd:cel_biscoito\"}"},
            {"vento", "wind_charge", "Vento Celestial", "imdd_relic:\"vento\"", "use_cooldown={seconds:0.3,cooldown_group:\"imdd:cel_vento\"}"}};

    public static List<ItemStack> stacks() {
        List<ItemStack> out = new ArrayList<>();
        for (String[] d : DEFS) out.add(make(d));
        return out;
    }

    public static ItemStack copyOf(String id) {
        for (String[] d : DEFS) if (d[0].equals(id)) return make(d);
        return ItemStack.EMPTY;
    }

    private static ItemStack make(String[] d) {
        String spec = d[1] + "[custom_data={" + KEY + ":\"" + d[0] + "\"" + (d[3].isEmpty() ? "" : "," + d[3]) + "},"
                + "custom_name=[\"\",{\"text\":\"" + d[2] + "\",\"color\":\"#a12eff\",\"bold\":true,\"italic\":true}],"
                + "enchantment_glint_override=true,unbreakable={},"
                + "tooltip_display={hidden_components:[enchantments,attribute_modifiers,unbreakable]}"
                + (d[4].isEmpty() ? "" : "," + d[4]) + "]";
        return RelicRegistry.parseSpec(spec);   // inválido: vazio, com o erro no log
    }

    public static String idOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? "" : data.copyTag().getStringOr(KEY, "");
    }

    public static boolean is(ItemStack stack, String id) { return id.equals(idOf(stack)); }
}
