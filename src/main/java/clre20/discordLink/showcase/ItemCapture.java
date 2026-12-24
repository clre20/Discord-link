package clre20.discordLink.showcase;

import clre20.discordLink.render.ItemView;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.inventory.tooltip.TooltipContext;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.inventory.ItemRarity;
import org.bukkit.inventory.meta.SkullMeta;

import java.net.URL;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** 從 ItemStack 取出繪圖資料。只能在主執行緒呼叫。 */
public final class ItemCapture {

    private ItemCapture() {
    }

    /** 給其他套件用：物品圖示資料（不含說明框），物品是空的時回傳 null。主執行緒呼叫。 */
    public static ItemView publicView(ItemStack item, Player viewer) {
        return view(item, viewer, false, false);
    }

    static boolean empty(ItemStack item) {
        return item == null || item.getType().isAir() || item.getAmount() <= 0;
    }

    /** 物品名稱：自訂名稱保留原本顏色，沒有顏色時用稀有度顏色。 */
    static Component name(ItemStack item) {
        if (empty(item)) {
            return Component.translatable("block.minecraft.air");
        }
        Component n = item.effectiveName();
        if (n.color() == null) {
            ItemRarity rarity = item.getData(DataComponentTypes.RARITY);
            if (rarity != null) {
                n = n.color(rarity.color());
            }
        }
        return n;
    }

    /** 空手時的「空氣」說明框。 */
    static ItemView air(boolean advanced) {
        List<Component> lines = advanced
                ? List.of(Component.translatable("block.minecraft.air"), Component.text("minecraft:air", NamedTextColor.DARK_GRAY))
                : List.of(Component.translatable("block.minecraft.air"));
        return new ItemView("air", 1, false, -1, lines);
    }

    /**
     * @param withTooltip 是否計算說明框文字（只有 [item] 需要）
     * @param advanced    說明框是否包含進階資訊（物品 ID、元件數量，同 F3+H）
     */
    static ItemView view(ItemStack item, Player viewer, boolean withTooltip, boolean advanced) {
        if (empty(item)) {
            return null;
        }
        String model = item.getType().getKey().getKey();
        Key custom = item.getData(DataComponentTypes.ITEM_MODEL);
        if (custom != null && custom.namespace().equals(Key.MINECRAFT_NAMESPACE)) {
            model = custom.value();
        }
        Boolean glintOverride = item.getData(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE);
        boolean glint = glintOverride != null ? glintOverride
                : !item.getEnchantments().isEmpty() || item.getType() == Material.ENCHANTED_BOOK;
        float durability = -1;
        Integer max = item.getData(DataComponentTypes.MAX_DAMAGE);
        Integer dmg = item.getData(DataComponentTypes.DAMAGE);
        if (max != null && max > 0 && dmg != null && dmg > 0) {
            durability = Math.max(0f, (max - dmg) / (float) max);
        }
        List<Component> tooltip = List.of();
        if (withTooltip) {
            try {
                tooltip = List.copyOf(item.computeTooltipLines(
                        TooltipContext.create(advanced, viewer.getGameMode() == GameMode.CREATIVE), viewer));
            } catch (RuntimeException e) {
                tooltip = List.of(item.effectiveName());
            }
        }
        String skin = null;
        String owner = null;
        if (item.getType() == Material.PLAYER_HEAD && item.getItemMeta() instanceof SkullMeta sm && sm.getPlayerProfile() != null) {
            var profile = sm.getPlayerProfile();
            if (profile.hasTextures()) {
                URL url = profile.getTextures().getSkin();
                skin = url == null ? null : url.toString();
            } else if (profile.getId() != null) {
                // 只記得主人（例如 /give 指定名稱的頭顱）：原版客戶端會自己查皮膚，畫圖時也去查
                owner = profile.getId().toString();
            } else if (profile.getName() != null && profile.getName().matches("[A-Za-z0-9_]{1,16}")) {
                owner = profile.getName();
            }
        }
        return new ItemView(model, item.getAmount(), glint, durability, tooltip, skin, colors(item), owner, layers(item));
    }

    /**
     * 旗幟與盾牌的圖案：第一層是底色，之後照順序疊上圖案。
     * 沒有底色的盾牌（沒染色、沒圖案）回傳空清單，畫成原版的木盾。
     */
    private static List<ItemView.Layer> layers(ItemStack item) {
        Material type = item.getType();
        boolean shield = type == Material.SHIELD;
        String name = type.name();
        if (!shield && !name.endsWith("_BANNER")) {
            return List.of();
        }
        org.bukkit.DyeColor base = null;
        if (shield) {
            base = item.getData(DataComponentTypes.BASE_COLOR);
        } else {
            try {
                base = org.bukkit.DyeColor.valueOf(name.substring(0, name.length() - "_BANNER".length()));
            } catch (IllegalArgumentException ignored) {
                return List.of();
            }
        }
        var patterns = item.getData(DataComponentTypes.BANNER_PATTERNS);
        if (base == null && (patterns == null || patterns.patterns().isEmpty())) {
            return List.of();
        }
        List<ItemView.Layer> out = new java.util.ArrayList<>();
        out.add(new ItemView.Layer("base", (base == null ? org.bukkit.DyeColor.WHITE : base).getColor().asRGB()));
        if (patterns != null) {
            // 原版最多畫 16 層
            for (var p : patterns.patterns()) {
                if (out.size() > 16) {
                    break;
                }
                var key = io.papermc.paper.registry.RegistryAccess.registryAccess()
                        .getRegistry(io.papermc.paper.registry.RegistryKey.BANNER_PATTERN).getKey(p.getPattern());
                if (key != null && key.namespace().equals(Key.MINECRAFT_NAMESPACE)) {
                    out.add(new ItemView.Layer(key.value(), p.getColor().getColor().asRGB()));
                }
            }
        }
        return out;
    }

    /** 物品實際的顏色：染色（皮革裝備、狼鎧等）、藥水（藥水、藥水箭）、煙火之星。 */
    private static java.util.Map<String, Integer> colors(ItemStack item) {
        java.util.Map<String, Integer> out = new java.util.HashMap<>(2);
        var dyed = item.getData(DataComponentTypes.DYED_COLOR);
        if (dyed != null) {
            out.put("dye", dyed.color().asRGB());
        }
        var potion = item.getData(DataComponentTypes.POTION_CONTENTS);
        if (potion != null) {
            try {
                out.put("potion", potion.computeEffectiveColor().asRGB());
            } catch (RuntimeException ignored) {
                // 算不出顏色時用物品定義的預設色
            }
        }
        var firework = item.getData(DataComponentTypes.FIREWORK_EXPLOSION);
        if (firework != null && !firework.getColors().isEmpty()) {
            // 同原版：多個顏色取平均
            int r = 0, g = 0, b = 0;
            for (org.bukkit.Color c : firework.getColors()) {
                r += c.getRed();
                g += c.getGreen();
                b += c.getBlue();
            }
            int n = firework.getColors().size();
            out.put("firework", (r / n) << 16 | (g / n) << 8 | (b / n));
        }
        return out;
    }

    static ItemView[] views(ItemStack[] items, Player viewer) {
        ItemView[] out = new ItemView[items.length];
        for (int i = 0; i < items.length; i++) {
            out[i] = view(items[i], viewer, false, false);
        }
        return out;
    }
}
