package br.com.irmandade.imdd.cs4;

import br.com.irmandade.imdd.Imdd;
import com.mojang.brigadier.StringReader;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Relíquias lendárias da dinâmica CS4. Mesma ideia do RelicRegistry (sintaxe do /give, uma por linha: id|item[componentes]),
 * mas com chave própria (cs4_relic) para NÃO se misturar com as relíquias do IMDD.
 * A ordem das linhas = ordem dos slots da GUI do /relics (18 slots; hoje 13 em uso).
 *
 * Mudanças em relação aos /give originais (sintaxe 1.21.4 -> 26.x):
 *  - enchantments={levels:{..},show_in_tooltip:false}  ->  enchantments={..} + tooltip_display.hidden_components
 *  - níveis 0 (depth_strider:0, respiration:0...) removidos (nível 0 é inválido)
 *  - modificador "luck 0" removido (só servia de enfeite; o id numérico também não é mais válido)
 *  - fire_resistant={}  ->  damage_resistant={types:"#minecraft:is_fire"}
 *  - Poção e Tridente ganharam unbreakable={}
 */
public final class Cs4Relics {
    public static final String KEY = "cs4_relic";
    /** Cor do "CS" no título da GUI (o pedido veio como "#fbf0f", 5 dígitos: assumi #fbf00f; troque aqui se for outra). */
    public static final int TITLE_COLOR = 0xfbf00f;

    // ids usados pelas habilidades (partes 2+)
    public static final String DRAGAO = "dragao_lendario", PENA = "pena", ESCUDO = "escudo", LAMPIAO = "lampiao",
            BATATA = "batata", RELOGIO = "relogio", CAPACETE = "capacete_gemeos", BOTA = "bota",
            PICARETA = "picareta", ESPADA = "espada_cacador", BUSSOLA = "bussola", POCAO = "pocao", TRIDENTE = "tridente";

    private static final List<ItemStack> STACKS = new ArrayList<>();
    private static final Map<String, ItemStack> BY_ID = new LinkedHashMap<>();

    /** Tooltip: esconde encantos, atributos e inquebrável (nome e glint continuam). */
    private static final String HIDE = "tooltip_display={hidden_components:[enchantments,attribute_modifiers,unbreakable]}";
    /** Resistência a fogo (o antigo fire_resistant). Se o nome do componente mudar, o registro tenta de novo sem ele. */
    private static final String FIRE = ",damage_resistant={types:\"#minecraft:is_fire\"}";

    private static String name(String text) {
        return "custom_name=[\"\",{\"text\":\"" + text + "\",\"italic\":false,\"color\":\"#ffff00\",\"underlined\":true,\"bold\":true}]";
    }

    private static final String COMMON = "enchantment_glint_override=true,unbreakable={}," + HIDE;

    private static final String DEFINITIONS = ("""
espada_cacador|golden_sword[%N_espada%,%C%,enchantments={efficiency:10,knockback:10}%FIRE%]
pena|feather[%N_pena%,%C%,enchantments={efficiency:10}%FIRE%]
escudo|shield[%N_escudo%,%C%,enchantments={efficiency:10}%FIRE%]
pocao|splash_potion[potion_contents={custom_color:15925418},custom_name=["",{"text":"Poção Lendária","italic":false,"bold":true,"underlined":true,"color":"#fff000"}],enchantment_glint_override=true,unbreakable={},tooltip_display={hidden_components:[attribute_modifiers,enchantments,unbreakable]}%FIRE%]
tridente|trident[%N_tridente%,enchantment_glint_override=true,enchantments={channeling:1,loyalty:3},unbreakable={},tooltip_display={hidden_components:[attribute_modifiers,enchantments,unbreakable]}%FIRE%]
picareta|iron_pickaxe[%N_picareta%,%C%,enchantments={efficiency:10}%FIRE%]
capacete_gemeos|turtle_helmet[%N_capacete%,%C%,enchantments={aqua_affinity:1,blast_protection:4,efficiency:10,fire_protection:4,projectile_protection:4,protection:4,respiration:3,thorns:3},attribute_modifiers=[{type:"max_health",id:"imdd:cs4_gemeos_vida",amount:10,operation:"add_value",slot:"head"},{type:"armor",id:"imdd:cs4_gemeos_armadura",amount:3,operation:"add_value",slot:"head"}]%FIRE%]
dragao_lendario|dragon_head[%N_dragao%,%C%,item_model="imdd:dragao_lendario",enchantments={efficiency:10}%FIRE%]
relogio|clock[%N_relogio%,%C%,enchantments={efficiency:10}%FIRE%]
lampiao|soul_lantern[%N_lampiao%,%C%,enchantments={efficiency:10}%FIRE%]
bussola|compass[%N_bussola%,%C%,enchantments={efficiency:10}%FIRE%]
batata|poisonous_potato[%N_batata%,%C%,enchantments={efficiency:10}%FIRE%]
bota|diamond_boots[%N_bota%,%C%,enchantments={blast_protection:4,efficiency:10,feather_falling:4,fire_protection:4,frost_walker:2,projectile_protection:4,protection:4,soul_speed:3,thorns:3},attribute_modifiers=[{type:"armor",id:"imdd:cs4_bota_armadura",amount:3,operation:"add_value",slot:"feet"}]%FIRE%]
""")
            .replace("%N_dragao%", name("Dragão Lendário"))
            .replace("%N_pena%", name("Pena Lendária"))
            .replace("%N_escudo%", name("Escudo Lendário"))
            .replace("%N_lampiao%", name("Lampião Lendário"))
            .replace("%N_batata%", name("Batata do Bobo"))
            .replace("%N_relogio%", name("Relógio Lendário"))
            .replace("%N_capacete%", name("Capacete Lendário dos Gêmeos"))
            .replace("%N_bota%", name("Bota Lendária"))
            .replace("%N_picareta%", name("Picareta Lendária"))
            .replace("%N_espada%", name("Espada do Caçador"))
            .replace("%N_bussola%", name("Bússola Lendária"))
            .replace("%N_tridente%", name("Tridente Lendário"))
            .replace("%C%", COMMON);

    private Cs4Relics() {}

    public static void load(HolderLookup.Provider lookup) {
        STACKS.clear();
        BY_ID.clear();
        ItemParser reader = new ItemParser(lookup);
        for (String raw : DEFINITIONS.split("\n")) {
            String line = raw.strip();
            if (line.isEmpty()) continue;
            int sep = line.indexOf('|');
            String id = line.substring(0, sep);
            String spec = line.substring(sep + 1);
            ItemStack made = parse(reader, id, spec, true);
            if (made.isEmpty()) made = parse(reader, id, spec, false);   // 2ª tentativa sem damage_resistant
            if (made.isEmpty()) {
                Imdd.LOGGER.error("Relíquia CS4 '{}' inválida, slot ficará vazio.", id);
                STACKS.add(ItemStack.EMPTY);
            } else {
                STACKS.add(made);
                BY_ID.put(id, made);
            }
        }
        Imdd.LOGGER.info("{} relíquias CS4 carregadas.", BY_ID.size());
    }

    private static ItemStack parse(ItemParser reader, String id, String spec, boolean withFire) {
        // %FIRE% vira o componente (ou some); o id vira custom_data (identifica a relíquia)
        String full = spec.replace("%FIRE%", withFire ? FIRE : "").replaceFirst("\\[", "[custom_data={" + KEY + ":\"" + id + "\"},");
        try {
            return reader.parse(new StringReader(full)).createItemStack(1);
        } catch (Exception e) {
            Imdd.LOGGER.warn("Relíquia CS4 '{}': {}", id, e.getMessage());
            return ItemStack.EMPTY;
        }
    }

    public static List<ItemStack> stacks() { return STACKS; }

    public static List<String> ids() { return new ArrayList<>(BY_ID.keySet()); }

    /** Id da relíquia CS4 ("" se o item não for uma). */
    public static String idOf(ItemStack stack) {
        if (stack.isEmpty()) return "";
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return "";
        return data.copyTag().getStringOr(KEY, "");
    }

    public static boolean isRelic(ItemStack stack) { return !idOf(stack).isEmpty(); }

    public static boolean is(ItemStack stack, String id) { return id.equals(idOf(stack)); }

    /** Cópia nova para entregar (ItemStack.EMPTY se o id não existir). */
    public static ItemStack copyOf(String id) {
        ItemStack s = BY_ID.get(id);
        return s == null ? ItemStack.EMPTY : s.copy();
    }
}
