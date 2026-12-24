package clre20.discordLink.render;

import net.kyori.adventure.text.Component;

import java.util.List;

/**
 * 繪圖用的物品資料（在主執行緒從 ItemStack 取出，之後只在繪圖執行緒讀取）。
 *
 * @param model    物品模型 ID（例如 diamond_sword）
 * @param amount   數量
 * @param glint    是否有附魔光澤
 * @param durability 剩餘耐久比例 0～1；沒有耐久或沒損耗時為 -1
 * @param tooltip  說明框文字（只有 [item] 需要，背包格子為空清單）
 * @param skinUrl  玩家頭顱的皮膚網址（textures.minecraft.net），沒有時為 null
 * @param colors   物品實際的顏色（dye 染色、potion 藥水、firework 煙火之星），沒有時為空
 * @param owner    玩家頭顱只記得主人（UUID 或名稱）、沒有皮膚資料時的主人，畫圖時再查皮膚；其他情況為 null
 * @param layers   旗幟、盾牌的圖案：第一層是底色（材質名稱為 base），其餘依序疊上；不是旗幟、盾牌時為空
 */
public record ItemView(String model, int amount, boolean glint, float durability, List<Component> tooltip, String skinUrl,
                       java.util.Map<String, Integer> colors, String owner, List<Layer> layers) {

    /**
     * 旗幟／盾牌的一層圖案。
     *
     * @param texture 圖案材質名稱（例如 border，對應 entity/banner/border.png）
     * @param rgb     染料顏色
     */
    public record Layer(String texture, int rgb) {
    }

    public ItemView {
        colors = colors == null ? java.util.Map.of() : java.util.Map.copyOf(colors);
        layers = layers == null ? List.of() : List.copyOf(layers);
    }

    public ItemView(String model, int amount, boolean glint, float durability, List<Component> tooltip, String skinUrl,
                    java.util.Map<String, Integer> colors, String owner) {
        this(model, amount, glint, durability, tooltip, skinUrl, colors, owner, List.of());
    }

    public ItemView(String model, int amount, boolean glint, float durability, List<Component> tooltip, String skinUrl) {
        this(model, amount, glint, durability, tooltip, skinUrl, java.util.Map.of(), null);
    }

    public ItemView(String model, int amount, boolean glint, float durability, List<Component> tooltip) {
        this(model, amount, glint, durability, tooltip, null, java.util.Map.of(), null);
    }
}
