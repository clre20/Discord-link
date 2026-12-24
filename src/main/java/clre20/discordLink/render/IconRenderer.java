package clre20.discordLink.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 物品圖示：依原版的物品定義（items/*.json）與模型（models/*.json）畫出跟背包裡一樣的圖示。
 * 平面物品直接畫材質層；方塊類用簡單的正交投影畫出每個面。
 * 箱子、界伏盒這類由程式畫的模型，用實體材質組出跟遊戲內一樣的立體外型；床等組合模型會畫出每個部分。
 * 結果依「模型 + 色調」快取（有上限）。只在繪圖執行緒使用。
 */
final class IconRenderer {

    private static final int CACHE = 256;
    private static final int MAX_PARENTS = 16;
    private static final int GRASS = 0x7CBD6B;
    private static final int FOLIAGE = 0x48B518;

    /**
     * @param entity 箱子、界伏盒用的實體材質（例如 entity/chest/normal），一般模型為 null
     * @param shape  chest 或 shulker_box
     * @param offset 組合模型中這個部分的位移（方塊單位）
     * @param parts  組合模型的所有部分
     */
    private record Resolved(String model, int[] tints, String entity, String shape, double[] offset, List<Resolved> parts) {
        Resolved(String model, int[] tints) {
            this(model, tints, null, null, null, null);
        }

        Resolved withOffset(double[] o) {
            return new Resolved(model, tints, entity, shape, o, parts);
        }
    }

    private record Model(Map<String, String> textures, JsonArray elements, JsonObject gui, boolean generated) {
    }

    private record Piece(JsonArray elements, Map<String, String> textures, int[] tints, double[] offset, BufferedImage direct) {

        Piece(JsonArray elements, Map<String, String> textures, int[] tints, double[] offset) {
            this(elements, textures, tints, offset, null);
        }
    }

    private record Face(double[][] screen, double depth, BufferedImage tex, double[] uv, int rotation, float shade, int tint) {
    }

    private final AssetPack assets;
    private final Map<String, BufferedImage> cache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
            return size() > CACHE;
        }
    };

    IconRenderer(AssetPack assets) {
        this.assets = assets;
    }

    /**
     * @param itemId 物品 ID（例如 diamond_sword，或 item_model 的路徑）
     * @param size   輸出邊長（像素）
     * @return 圖示；找不到模型時回傳 null
     */
    BufferedImage icon(String itemId, int size) {
        return icon(itemId, size, Map.of());
    }

    /**
     * @param colors 物品實際的顏色，鍵為物品定義 tints 的類型（dye、potion、firework）；沒有的用物品定義的預設色
     */
    BufferedImage icon(String itemId, int size, Map<String, Integer> colors) {
        return icon(itemId, size, colors, List.of());
    }

    /** 物品圖示：顏色與旗幟／盾牌圖案都照物品實際的資料。 */
    BufferedImage icon(ItemView v, int size) {
        return icon(v.model(), size, v.colors(), v.layers());
    }

    /**
     * @param layers 旗幟、盾牌的圖案（第一層是底色）；其他物品為空
     */
    BufferedImage icon(String itemId, int size, Map<String, Integer> colors, List<ItemView.Layer> layers) {
        Map<String, Integer> c = colors == null ? Map.of() : colors;
        List<ItemView.Layer> l = layers == null ? List.of() : layers;
        String key = itemId + "@" + size + (c.isEmpty() ? "" : c.toString()) + (l.isEmpty() ? "" : l.toString());
        BufferedImage cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        BufferedImage img = null;
        try {
            Resolved r = resolveItem(itemId, c);
            if (r != null) {
                img = "banner".equals(r.shape()) || "shield".equals(r.shape())
                        ? entityModel(r.shape(), l, load(r.model()).gui(), size)
                        : renderModel(r, size, itemId.endsWith("shulker_box") || itemId.endsWith("chest"));
            }
        } catch (RuntimeException ignored) {
            img = null;
        }
        if (img != null) {
            cache.put(key, img);
        }
        return img;
    }

    // ---------- 物品定義 ----------

    private Resolved resolveItem(String itemId, Map<String, Integer> colors) {
        if (!itemId.matches("[a-z0-9_./-]{1,128}") || itemId.contains("..")) {
            return null;
        }
        JsonObject def = assets.json("assets/minecraft/items/" + itemId + ".json");
        if (def != null && def.has("model")) {
            Resolved r = resolveNode(def.getAsJsonObject("model"), 0, colors);
            if (r != null) {
                return r;
            }
        }
        // 沒有物品定義時直接找同名模型
        if (assets.json("assets/minecraft/models/item/" + itemId + ".json") != null) {
            return new Resolved("item/" + itemId, new int[0]);
        }
        return null;
    }

    private Resolved resolveNode(JsonObject node, int depth, Map<String, Integer> colors) {
        if (node == null || depth > 8) {
            return null;
        }
        String type = str(node, "type");
        if (type == null) {
            return null;
        }
        type = type.replace("minecraft:", "");
        switch (type) {
            case "model" -> {
                String m = str(node, "model");
                return m == null ? null : new Resolved(strip(m), tints(node.getAsJsonArray("tints"), colors));
            }
            case "special" -> {
                String base = str(node, "base");
                if (base == null) {
                    return null;
                }
                JsonObject sm = obj(node, "model");
                String st = sm == null ? null : str(sm, "type");
                st = st == null ? "" : strip(st);
                String tex = sm == null ? null : str(sm, "texture");
                if (st.equals("chest")) {
                    return new Resolved(strip(base), new int[0], "entity/chest/" + (tex == null ? "normal" : strip(tex)), "chest", null, null);
                }
                if (st.equals("shulker_box")) {
                    return new Resolved(strip(base), new int[0], "entity/shulker/" + (tex == null ? "shulker" : strip(tex)), "shulker_box", null, null);
                }
                if (st.equals("banner") || st.equals("shield")) {
                    // 旗幟、盾牌：圖案在 entityModel 依物品的 layers 疊出來
                    return new Resolved(strip(base), new int[0], null, st, null, null);
                }
                if (st.equals("player_head")) {
                    return new Resolved(strip(base), new int[0], "entity/player/wide/steve", "head:player", null, null);
                }
                if (st.equals("head")) {
                    String kind = sm == null ? null : str(sm, "kind");
                    String headTex = kind == null ? null : switch (kind) {
                        case "skeleton" -> "entity/skeleton/skeleton";
                        case "wither_skeleton" -> "entity/skeleton/wither_skeleton";
                        case "zombie" -> "entity/zombie/zombie";
                        case "creeper" -> "entity/creeper/creeper";
                        case "piglin" -> "entity/piglin/piglin";
                        case "dragon" -> "entity/enderdragon/dragon";
                        default -> null;
                    };
                    if (headTex != null) {
                        return new Resolved(strip(base), new int[0], headTex, "head:" + kind, null, null);
                    }
                }
                return new Resolved(strip(base), new int[0]);
            }
            case "condition" -> {
                // 有染色的物品（例如狼鎧）用染色的模型
                String prop = str(node, "property");
                String comp = str(node, "component");
                boolean dyed = prop != null && strip(prop).equals("has_component") && comp != null
                        && strip(comp).equals("dyed_color") && colors.containsKey("dye");
                return resolveNode(obj(node, dyed ? "on_true" : "on_false"), depth + 1, colors);
            }
            case "select", "range_dispatch" -> {
                // 依顯示位置切換的物品（三叉戟、望遠鏡等）：取背包（gui）用的模型
                String prop = str(node, "property");
                JsonArray cases = node.has("cases") && node.get("cases").isJsonArray() ? node.getAsJsonArray("cases") : null;
                if (prop != null && strip(prop).equals("display_context") && cases != null) {
                    for (JsonElement c : cases) {
                        if (c.isJsonObject() && whenHas(c.getAsJsonObject().get("when"), "gui")) {
                            Resolved r = resolveNode(obj(c.getAsJsonObject(), "model"), depth + 1, colors);
                            if (r != null) {
                                return r;
                            }
                        }
                    }
                }
                JsonObject fb = obj(node, "fallback");
                if (fb != null) {
                    return resolveNode(fb, depth + 1, colors);
                }
                JsonArray list = node.has("cases") ? node.getAsJsonArray("cases") : node.getAsJsonArray("entries");
                if (list != null && !list.isEmpty()) {
                    return resolveNode(obj(list.get(0).getAsJsonObject(), "model"), depth + 1, colors);
                }
                return null;
            }
            case "composite" -> {
                // 床等由多個模型組成：每個部分依 transformation 的位移畫出來
                JsonArray models = node.getAsJsonArray("models");
                if (models == null || models.isEmpty()) {
                    return null;
                }
                List<Resolved> parts = new ArrayList<>();
                for (JsonElement me : models) {
                    if (!me.isJsonObject() || parts.size() >= 8) {
                        continue;
                    }
                    Resolved p = resolveNode(me.getAsJsonObject(), depth + 1, colors);
                    if (p != null) {
                        parts.add(p.withOffset(vec(obj(me.getAsJsonObject(), "transformation"), "translation", 0, 0, 0)));
                    }
                }
                if (parts.isEmpty()) {
                    return null;
                }
                Resolved first = parts.get(0);
                return new Resolved(first.model(), first.tints(), first.entity(), first.shape(), null, parts.size() > 1 ? parts : null);
            }
            default -> {
                return null;
            }
        }
    }

    private static boolean whenHas(JsonElement when, String value) {
        if (when == null) {
            return false;
        }
        if (when.isJsonPrimitive()) {
            return value.equals(when.getAsString());
        }
        if (when.isJsonArray()) {
            for (JsonElement e : when.getAsJsonArray()) {
                if (e.isJsonPrimitive() && value.equals(e.getAsString())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int[] tints(JsonArray arr, Map<String, Integer> colors) {
        if (arr == null) {
            return new int[0];
        }
        int[] out = new int[arr.size()];
        for (int i = 0; i < arr.size(); i++) {
            JsonObject t = arr.get(i).getAsJsonObject();
            String type = String.valueOf(str(t, "type")).replace("minecraft:", "");
            Integer actual = colors.get(type);
            if (actual != null) {
                out[i] = actual & 0xFFFFFF;
            } else if (t.has("value")) {
                out[i] = t.get("value").getAsInt() & 0xFFFFFF;
            } else if (t.has("default")) {
                out[i] = t.get("default").getAsInt() & 0xFFFFFF;
            } else if (type.equals("grass")) {
                out[i] = GRASS;
            } else {
                out[i] = 0xFFFFFF;
            }
        }
        return out;
    }

    // ---------- 模型 ----------

    /** 箱子、界伏盒這類特殊模型沒有可用的面：用 particle 材質畫成立方體。 */
    private static final JsonArray CUBE = com.google.gson.JsonParser.parseString(
            "[{\"from\":[1,0,1],\"to\":[15,14,15],\"faces\":{"
                    + "\"up\":{\"texture\":\"#particle\"},\"north\":{\"texture\":\"#particle\"},"
                    + "\"south\":{\"texture\":\"#particle\"},\"east\":{\"texture\":\"#particle\"},"
                    + "\"west\":{\"texture\":\"#particle\"},\"down\":{\"texture\":\"#particle\"}}}]").getAsJsonArray();

    /** 箱子：底座、蓋子、鎖扣（材質 entity/chest/*.png）。 */
    private static final JsonArray CHEST = com.google.gson.JsonParser.parseString("[{\"from\":[1,0,1],\"to\":[15,10,15],\"faces\":{\"up\":{\"texture\":\"#entity\",\"uv\":[7,4.75,10.5,8.25]},\"down\":{\"texture\":\"#entity\",\"uv\":[3.5,4.75,7,8.25]},\"north\":{\"texture\":\"#entity\",\"uv\":[3.5,10.75,7,8.25]},\"south\":{\"texture\":\"#entity\",\"uv\":[10.5,10.75,14,8.25]},\"west\":{\"texture\":\"#entity\",\"uv\":[0,10.75,3.5,8.25]},\"east\":{\"texture\":\"#entity\",\"uv\":[7,10.75,10.5,8.25]}}},{\"from\":[1,9,1],\"to\":[15,14,15],\"faces\":{\"up\":{\"texture\":\"#entity\",\"uv\":[7,0,10.5,3.5]},\"down\":{\"texture\":\"#entity\",\"uv\":[3.5,0,7,3.5]},\"north\":{\"texture\":\"#entity\",\"uv\":[3.5,4.75,7,3.5]},\"south\":{\"texture\":\"#entity\",\"uv\":[10.5,4.75,14,3.5]},\"west\":{\"texture\":\"#entity\",\"uv\":[0,4.75,3.5,3.5]},\"east\":{\"texture\":\"#entity\",\"uv\":[7,4.75,10.5,3.5]}}},{\"from\":[7,7,15],\"to\":[9,11,16],\"faces\":{\"up\":{\"texture\":\"#entity\",\"uv\":[0.75,0,1.25,0.25]},\"down\":{\"texture\":\"#entity\",\"uv\":[0.25,0,0.75,0.25]},\"north\":{\"texture\":\"#entity\",\"uv\":[0.25,1.25,0.75,0.25]},\"south\":{\"texture\":\"#entity\",\"uv\":[1,1.25,1.5,0.25]},\"west\":{\"texture\":\"#entity\",\"uv\":[0,1.25,0.25,0.25]},\"east\":{\"texture\":\"#entity\",\"uv\":[0.75,1.25,1,0.25]}}}]").getAsJsonArray();

    /** 界伏盒：底座、蓋子（材質 entity/shulker/*.png）。 */
    private static final JsonArray SHULKER_BOX = com.google.gson.JsonParser.parseString("[{\"from\":[0,0,0],\"to\":[16,8,16],\"faces\":{\"up\":{\"texture\":\"#entity\",\"uv\":[4,7,8,11]},\"down\":{\"texture\":\"#entity\",\"uv\":[8,7,12,11]},\"north\":{\"texture\":\"#entity\",\"uv\":[4,11,8,13]},\"south\":{\"texture\":\"#entity\",\"uv\":[12,11,16,13]},\"west\":{\"texture\":\"#entity\",\"uv\":[0,11,4,13]},\"east\":{\"texture\":\"#entity\",\"uv\":[8,11,12,13]}}},{\"from\":[0,4,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#entity\",\"uv\":[4,0,8,4]},\"down\":{\"texture\":\"#entity\",\"uv\":[8,0,12,4]},\"north\":{\"texture\":\"#entity\",\"uv\":[4,4,8,7]},\"south\":{\"texture\":\"#entity\",\"uv\":[12,4,16,7]},\"west\":{\"texture\":\"#entity\",\"uv\":[0,4,4,7]},\"east\":{\"texture\":\"#entity\",\"uv\":[8,4,12,7]}}}]").getAsJsonArray();

    /** 沿著 parent 讀模型：材質、元素、介面顯示設定。 */
    private Model load(String model) {
        Map<String, String> textures = new HashMap<>();
        JsonArray elements = null;
        JsonObject gui = null;
        boolean generated = false;
        String path = model;
        for (int i = 0; i < MAX_PARENTS && path != null; i++) {
            if (path.equals("builtin/generated")) {
                generated = true;
                break;
            }
            JsonObject m = assets.json("assets/minecraft/models/" + path + ".json");
            if (m == null) {
                break;
            }
            JsonObject tex = obj(m, "textures");
            if (tex != null) {
                for (Map.Entry<String, JsonElement> e : tex.entrySet()) {
                    JsonElement v = e.getValue();
                    // 新版可寫成 {"sprite": "...", "force_translucent": true}
                    String ref = v.isJsonPrimitive() ? v.getAsString() : str(v.isJsonObject() ? v.getAsJsonObject() : null, "sprite");
                    if (ref != null) {
                        textures.putIfAbsent(e.getKey(), ref);
                    }
                }
            }
            if (elements == null && m.has("elements")) {
                elements = m.getAsJsonArray("elements");
            }
            JsonObject display = obj(m, "display");
            if (gui == null && display != null) {
                gui = obj(display, "gui");
            }
            String parent = str(m, "parent");
            path = parent == null ? null : strip(parent);
        }
        return new Model(textures, elements, gui, generated);
    }

    private BufferedImage renderModel(Resolved r, int size, boolean cubeFallback) {
        if (r.parts() != null) {
            List<Piece> pieces = new ArrayList<>();
            JsonObject gui = null;
            for (Resolved p : r.parts()) {
                Model m = load(p.model());
                if (m.elements() == null || m.generated()) {
                    continue;
                }
                if (gui == null) {
                    gui = m.gui();
                }
                pieces.add(new Piece(m.elements(), m.textures(), p.tints(), p.offset()));
            }
            if (!pieces.isEmpty()) {
                return renderPieces(pieces, gui, size);
            }
        }
        if (r.shape() != null && r.shape().startsWith("head:") && r.entity() != null) {
            BufferedImage t = assets.texture(r.entity());
            if (t != null) {
                return head(r.shape().substring(5), t, load(r.model()).gui(), size);
            }
        }
        if (r.entity() != null && assets.texture(r.entity()) != null) {
            JsonArray shape = "chest".equals(r.shape()) ? CHEST : SHULKER_BOX;
            return renderPieces(List.of(new Piece(shape, Map.of("entity", r.entity()), new int[0], null)), load(r.model()).gui(), size);
        }
        Model model = load(r.model());
        Map<String, String> textures = model.textures();
        JsonArray elements = model.elements();
        JsonObject gui = model.gui();
        boolean generated = model.generated();

        if (generated || elements == null) {
            List<BufferedImage> layers = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                String ref = resolveTexture(textures, "layer" + i);
                if (ref == null) {
                    break;
                }
                BufferedImage t = assets.texture(ref);
                if (t != null) {
                    layers.add(solidify(tint(t, i < r.tints().length ? r.tints()[i] : 0xFFFFFF, 1f)));
                }
            }
            if (layers.isEmpty() && cubeFallback && resolveTexture(textures, "particle") != null) {
                return renderElements(CUBE, textures, null, new int[0], size);
            }
            if (layers.isEmpty()) {
                // 特殊模型（盾牌、床等）：用 particle 材質代替
                String ref = resolveTexture(textures, "particle");
                BufferedImage t = ref == null ? null : assets.texture(ref);
                if (t == null) {
                    return null;
                }
                layers.add(t);
            }
            BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            for (BufferedImage l : layers) {
                g.drawImage(l, 0, 0, size, size, null);
            }
            g.dispose();
            return out;
        }
        return renderElements(elements, textures, gui, r.tints(), size);
    }

    // ---------- 頭顱 ----------

    /**
     * 玩家頭顱：用皮膚畫成背包裡看到的立體頭顱（含帽子層）。
     *
     * @param skin 64×64 或 64×32 的皮膚
     */
    BufferedImage playerHead(BufferedImage skin, int size) {
        return head("player", skin, load("item/template_skull").gui(), size);
    }

    private BufferedImage head(String kind, BufferedImage tex, JsonObject gui, int size) {
        if (tex == null || tex.getWidth() < 64 || tex.getHeight() < 16) {
            return null;
        }
        JsonArray shape = HeadModels.of(kind, tex.getWidth(), tex.getHeight());
        if (shape == null) {
            return null;
        }
        BufferedImage src = tex;
        if (kind.equals("player")) {
            // 皮膚只留頭與帽子的部分（上面 16 列），邊緣取樣時不會沾到身體的顏色
            src = new BufferedImage(tex.getWidth(), tex.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = src.createGraphics();
            g.drawImage(tex, 0, 0, tex.getWidth(), 16, 0, 0, tex.getWidth(), 16, null);
            g.dispose();
        }
        return renderPieces(List.of(new Piece(shape, Map.of("entity", "skin"), new int[0], null, src)), gui, size);
    }

    // ---------- 旗幟、盾牌 ----------

    /** 原版實體模型的方塊：位置 x, y, z、大小 w, h, d、材質起點 u, v（實體座標，y 向下）。 */
    private static final double[][] BANNER_BOXES = {
            {-1, -42, -1, 2, 42, 2, 44, 0},   // 旗桿
            {-10, -44, -1, 20, 2, 2, 0, 42},  // 橫桿
            {-10, -44, -2, 20, 40, 1, 0, 0},  // 旗面（位移 y -44）
    };
    private static final double[][] SHIELD_BOXES = {
            {-6, -11, -2, 12, 22, 1, 0, 0},   // 盾面
            {-1, -3, -1, 2, 6, 6, 26, 0},     // 握把
    };

    /**
     * 旗幟、盾牌：先把底色與圖案疊成一張材質（同原版逐層乘上染料顏色），再畫出實體模型。
     * 座標換算同物品定義的 transformation：旗幟縮放 (2/3, -2/3, -2/3) 並位移 (0.5, 0, 0.5)；盾牌縮放 (1, -1, -1)。
     */
    private BufferedImage entityModel(String shape, List<ItemView.Layer> layers, JsonObject gui, int size) {
        boolean banner = shape.equals("banner");
        BufferedImage tex = patternTexture(banner, layers);
        if (tex == null) {
            return null;
        }
        double s = banner ? 2 / 3.0 : 1;
        double off = banner ? 8 : 0;
        double[] rot = vec(gui, "rotation", 30, 225, 0);
        double[] tr = vec(gui, "translation", 0, 0, 0);
        double[] sc = vec(gui, "scale", 0.625, 0.625, 0.625);
        double tw = 16.0 / tex.getWidth();
        double th = 16.0 / tex.getHeight();
        List<Face> faces = new ArrayList<>();
        for (double[] b : banner ? BANNER_BOXES : SHIELD_BOXES) {
            double x0 = b[0], y0 = b[1], z0 = b[2], x1 = x0 + b[3], y1 = y0 + b[4], z1 = z0 + b[5];
            double w = b[3], h = b[4], d = b[5], u = b[6], v = b[7];
            double[] t0 = {x0, y0, z0}, t1 = {x1, y0, z0}, t2 = {x1, y1, z0}, t3 = {x0, y1, z0};
            double[] l0 = {x0, y0, z1}, l1 = {x1, y0, z1}, l2 = {x1, y1, z1}, l3 = {x0, y1, z1};
            double u0 = u, u1 = u + d, u2 = u + d + w, u22 = u + d + w + w, u3 = u + d + w + d, u4 = u + d + w + d + w;
            double v0 = v, v1 = v + d, v2 = v + d + h;
            // 同原版 ModelPart.Cube：每個面的頂點順序、材質範圍與方向（實體座標）
            double[][][] verts = {{l1, l0, t0, t1}, {t2, t3, l3, l2}, {t0, l0, l3, t3}, {t1, t0, t3, t2}, {l1, t1, t2, l2}, {l0, l1, l2, l3}};
            double[][] uvs = {{u1, v0, u2, v1}, {u2, v1, u22, v0}, {u0, v1, u1, v2}, {u1, v1, u2, v2}, {u2, v1, u3, v2}, {u3, v1, u4, v2}};
            double[][] normals = {{0, -1, 0}, {0, 1, 0}, {-1, 0, 0}, {0, 0, -1}, {1, 0, 0}, {0, 0, 1}};
            for (int k = 0; k < 6; k++) {
                double[][] vt = verts[k];
                // 頂點 1 對應 (u0, v0)、頂點 0 對應 (u1, v0)、頂點 2 對應 (u0, v1)
                double[][] order = {vt[1], vt[0], vt[3], vt[2]};
                double[][] screen = new double[4][];
                double depth = 0;
                for (int i = 0; i < 4; i++) {
                    double[] q = {off + s * order[i][0], -s * order[i][1], off - s * order[i][2]};
                    double[] p = display(q, rot, tr, sc);
                    screen[i] = new double[]{size / 2.0 + p[0] * size / 16.0, size / 2.0 - p[1] * size / 16.0};
                    depth += p[2];
                }
                double[] n = rotate(new double[]{normals[k][0], -normals[k][1], -normals[k][2]}, rot);
                if (n[2] < -1e-4) {
                    continue; // 背面
                }
                // 原版這兩種物品在介面是正面打光（gui_light: front）
                float shade = n[2] > 0.7 ? 1f : n[1] > 0.5 ? 0.9f : n[1] < -0.5 ? 0.5f : 0.7f;
                double[] r = uvs[k];
                double[] uv = {r[0] * tw, r[1] * th, r[2] * tw, r[3] * th};
                faces.add(new Face(screen, depth / 4, tex, uv, 0, shade, 0xFFFFFF));
            }
        }
        faces.sort((a, b) -> Double.compare(a.depth, b.depth));
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        for (Face f : faces) {
            drawFace(g, f);
        }
        g.dispose();
        return out;
    }

    /** 底材質（木頭部分）加上各層圖案；盾牌沒有圖案時用原版的木盾材質。 */
    private BufferedImage patternTexture(boolean banner, List<ItemView.Layer> layers) {
        String dir = banner ? "entity/banner/" : "entity/shield/";
        BufferedImage base = assets.texture(dir + (banner ? "banner_base" : layers.isEmpty() ? "shield_base_nopattern" : "shield_base"));
        if (base == null) {
            return null;
        }
        BufferedImage out = new BufferedImage(base.getWidth(), base.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(base, 0, 0, null);
        for (ItemView.Layer layer : layers) {
            if (!layer.texture().matches("[a-z0-9_]{1,64}")) {
                continue;
            }
            BufferedImage mask = assets.texture(dir + layer.texture());
            if (mask != null) {
                g.drawImage(tint(mask, layer.rgb() & 0xFFFFFF, 1f), 0, 0, base.getWidth(), base.getHeight(), null);
            }
        }
        g.dispose();
        return out;
    }

    private static String resolveTexture(Map<String, String> textures, String key) {
        String v = textures.get(key);
        for (int i = 0; i < 8 && v != null && v.startsWith("#"); i++) {
            v = textures.get(v.substring(1));
        }
        return v == null || v.startsWith("#") ? null : v;
    }

    private BufferedImage renderElements(JsonArray elements, Map<String, String> textures, JsonObject gui,
                                         int[] tints, int size) {
        return renderPieces(List.of(new Piece(elements, textures, tints, null)), gui, size);
    }

    private BufferedImage renderPieces(List<Piece> pieces, JsonObject gui, int size) {
        double[] rot = vec(gui, "rotation", 30, 225, 0);
        double[] tr = vec(gui, "translation", 0, 0, 0);
        double[] sc = vec(gui, "scale", 0.625, 0.625, 0.625);

        List<Face> faces = new ArrayList<>();
        for (Piece piece : pieces) {
            Map<String, String> textures = piece.textures();
            int[] tints = piece.tints();
            double[] off = piece.offset();
            for (JsonElement ee : piece.elements()) {
                JsonObject el = ee.getAsJsonObject();
                double[] from = vec(el, "from", 0, 0, 0);
                double[] to = vec(el, "to", 16, 16, 16);
                JsonObject er = obj(el, "rotation");
                JsonObject fs = obj(el, "faces");
                if (fs == null) {
                    continue;
                }
                for (Map.Entry<String, JsonElement> fe : fs.entrySet()) {
                    String dir = fe.getKey();
                    JsonObject f = fe.getValue().getAsJsonObject();
                    String texRef = str(f, "texture");
                    if (texRef == null) {
                        continue;
                    }
                    String resolved = texRef.startsWith("#") ? resolveTexture(textures, texRef.substring(1)) : texRef;
                    BufferedImage tex = piece.direct() != null ? piece.direct()
                            : resolved == null ? null : assets.texture(resolved);
                    if (tex == null) {
                        continue;
                    }
                    double[][] corners = corners(dir, from, to);
                    if (corners == null) {
                        continue;
                    }
                    double[] normal = normal(dir);
                    if (er != null) {
                        for (int i = 0; i < 4; i++) {
                            corners[i] = elementRotate(corners[i], er);
                        }
                        normal = elementRotateDir(normal, er);
                    }
                    if (off != null) {
                        for (int i = 0; i < 4; i++) {
                            corners[i] = new double[]{corners[i][0] + off[0] * 16, corners[i][1] + off[1] * 16, corners[i][2] + off[2] * 16};
                        }
                    }
                    double[][] screen = new double[4][];
                    double depth = 0;
                    for (int i = 0; i < 4; i++) {
                        double[] p = display(corners[i], rot, tr, sc);
                        screen[i] = new double[]{size / 2.0 + p[0] * size / 16.0, size / 2.0 - p[1] * size / 16.0};
                        depth += p[2];
                    }
                    double[] n = rotate(normal, rot);
                    if (n[2] < -1e-4) {
                        continue; // 背面
                    }
                    float shade = n[1] > 0.5 ? 1f : n[1] < -0.5 ? 0.5f : n[0] < 0 ? 0.8f : 0.6f;
                    int tintIndex = f.has("tintindex") ? f.get("tintindex").getAsInt() : -1;
                    int tint = tintIndex < 0 ? 0xFFFFFF
                            : tintIndex < tints.length ? tints[tintIndex] : (resolved.contains("leaves") ? FOLIAGE : GRASS);
                    double[] uv = f.has("uv") ? toArray(f.getAsJsonArray("uv")) : defaultUv(dir, from, to);
                    int uvRot = f.has("rotation") ? f.get("rotation").getAsInt() : 0;
                    faces.add(new Face(screen, depth / 4, tex, uv, uvRot, shade, tint));
                }
            }
        }
        faces.sort((a, b) -> Double.compare(a.depth, b.depth));

        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        for (Face f : faces) {
            drawFace(g, f);
        }
        g.dispose();
        return out;
    }

    private static void drawFace(Graphics2D g, Face f) {
        BufferedImage tex = tint(f.tex, f.tint, f.shade);
        double tw = tex.getWidth() / 16.0, th = tex.getHeight() / 16.0;
        double[][] uvc = {
                {f.uv[0] * tw, f.uv[1] * th}, {f.uv[2] * tw, f.uv[1] * th},
                {f.uv[2] * tw, f.uv[3] * th}, {f.uv[0] * tw, f.uv[3] * th}};
        int k = ((f.rotation / 90) % 4 + 4) % 4;
        double[] t0 = uvc[(0 + k) % 4], t1 = uvc[(1 + k) % 4], t3 = uvc[(3 + k) % 4];
        double[] p0 = f.screen[0], p1 = f.screen[1], p3 = f.screen[3];
        double du1 = t1[0] - t0[0], dv1 = t1[1] - t0[1];
        double du3 = t3[0] - t0[0], dv3 = t3[1] - t0[1];
        double det = du1 * dv3 - du3 * dv1;
        if (Math.abs(det) < 1e-9) {
            return;
        }
        double ax = p1[0] - p0[0], ay = p1[1] - p0[1];
        double bx = p3[0] - p0[0], by = p3[1] - p0[1];
        // M * [du dv]^T = [px py]^T
        double m00 = (ax * dv3 - bx * dv1) / det;
        double m01 = (bx * du1 - ax * du3) / det;
        double m10 = (ay * dv3 - by * dv1) / det;
        double m11 = (by * du1 - ay * du3) / det;
        double m02 = p0[0] - m00 * t0[0] - m01 * t0[1];
        double m12 = p0[1] - m10 * t0[0] - m11 * t0[1];
        // 螢幕上面積太小（側面朝向鏡頭）就略過
        double area = Math.abs(ax * by - ay * bx);
        if (area < 0.5) {
            return;
        }
        Polygon poly = new Polygon();
        double cx = 0, cy = 0;
        for (double[] p : f.screen) {
            cx += p[0] / 4;
            cy += p[1] / 4;
        }
        for (double[] p : f.screen) {
            // 往外擴 0.5 像素，避免面與面之間出現縫隙
            double dx = p[0] - cx, dy = p[1] - cy, len = Math.hypot(dx, dy);
            double e = len < 1e-6 ? 0 : 0.5 / len;
            poly.addPoint((int) Math.round(p[0] + dx * e), (int) Math.round(p[1] + dy * e));
        }
        java.awt.Shape oldClip = g.getClip();
        g.setClip(poly);
        g.drawImage(tex, new AffineTransform(m00, m10, m01, m11, m02, m12), null);
        g.setClip(oldClip);
    }

    /** 半透明的平面物品（玻璃片等）在原版介面看起來比較不透明：把半透明像素的 alpha 加倍。 */
    private static BufferedImage solidify(BufferedImage src) {
        BufferedImage out = null;
        for (int y = 0; y < src.getHeight(); y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                int p = src.getRGB(x, y);
                int a = p >>> 24;
                if (a > 0 && a < 255) {
                    if (out == null) {
                        out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
                        out.getGraphics().drawImage(src, 0, 0, null);
                    }
                    out.setRGB(x, y, (Math.min(255, a * 2) << 24) | (p & 0xFFFFFF));
                }
            }
        }
        return out == null ? src : out;
    }

    /** 乘上色調與明暗。 */
    private static BufferedImage tint(BufferedImage src, int rgb, float shade) {
        if (rgb == 0xFFFFFF && shade >= 1f) {
            return src;
        }
        float tr = (rgb >> 16 & 0xFF) / 255f * shade, tg = (rgb >> 8 & 0xFF) / 255f * shade, tb = (rgb & 0xFF) / 255f * shade;
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < src.getHeight(); y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                int p = src.getRGB(x, y);
                int a = p >>> 24;
                if (a == 0) {
                    continue;
                }
                int r = (int) ((p >> 16 & 0xFF) * tr), g = (int) ((p >> 8 & 0xFF) * tg), b = (int) ((p & 0xFF) * tb);
                out.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
            }
        }
        return out;
    }

    // ---------- 幾何 ----------

    /** 四個角：左上、右上、右下、左下（從外面看這個面）。 */
    private static double[][] corners(String dir, double[] f, double[] t) {
        return switch (dir) {
            case "north" -> new double[][]{{t[0], t[1], f[2]}, {f[0], t[1], f[2]}, {f[0], f[1], f[2]}, {t[0], f[1], f[2]}};
            case "south" -> new double[][]{{f[0], t[1], t[2]}, {t[0], t[1], t[2]}, {t[0], f[1], t[2]}, {f[0], f[1], t[2]}};
            case "west" -> new double[][]{{f[0], t[1], f[2]}, {f[0], t[1], t[2]}, {f[0], f[1], t[2]}, {f[0], f[1], f[2]}};
            case "east" -> new double[][]{{t[0], t[1], t[2]}, {t[0], t[1], f[2]}, {t[0], f[1], f[2]}, {t[0], f[1], t[2]}};
            case "up" -> new double[][]{{f[0], t[1], f[2]}, {t[0], t[1], f[2]}, {t[0], t[1], t[2]}, {f[0], t[1], t[2]}};
            case "down" -> new double[][]{{f[0], f[1], t[2]}, {t[0], f[1], t[2]}, {t[0], f[1], f[2]}, {f[0], f[1], f[2]}};
            default -> null;
        };
    }

    private static double[] normal(String dir) {
        return switch (dir) {
            case "north" -> new double[]{0, 0, -1};
            case "south" -> new double[]{0, 0, 1};
            case "west" -> new double[]{-1, 0, 0};
            case "east" -> new double[]{1, 0, 0};
            case "up" -> new double[]{0, 1, 0};
            default -> new double[]{0, -1, 0};
        };
    }

    private static double[] defaultUv(String dir, double[] f, double[] t) {
        return switch (dir) {
            case "down" -> new double[]{f[0], 16 - t[2], t[0], 16 - f[2]};
            case "up" -> new double[]{f[0], f[2], t[0], t[2]};
            case "north" -> new double[]{16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]};
            case "south" -> new double[]{f[0], 16 - t[1], t[0], 16 - f[1]};
            case "west" -> new double[]{f[2], 16 - t[1], t[2], 16 - f[1]};
            default -> new double[]{16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]};
        };
    }

    private static double[] elementRotate(double[] p, JsonObject r) {
        double[] o = vec(r, "origin", 8, 8, 8);
        double[] d = {p[0] - o[0], p[1] - o[1], p[2] - o[2]};
        double[] q = elementRotateDir(d, r);
        return new double[]{q[0] + o[0], q[1] + o[1], q[2] + o[2]};
    }

    private static double[] elementRotateDir(double[] d, JsonObject r) {
        double a = Math.toRadians(r.has("angle") ? r.get("angle").getAsDouble() : 0);
        String axis = str(r, "axis");
        if (axis == null || a == 0) {
            return d;
        }
        return switch (axis) {
            case "x" -> rotX(d, a);
            case "y" -> rotY(d, a);
            default -> rotZ(d, a);
        };
    }

    /** 方塊座標（0～16）→ GUI 座標（以中心為原點，y 向上）。 */
    private static double[] display(double[] p, double[] rot, double[] tr, double[] sc) {
        double[] v = {(p[0] - 8) * sc[0], (p[1] - 8) * sc[1], (p[2] - 8) * sc[2]};
        v = rotate(v, rot);
        return new double[]{v[0] + tr[0], v[1] + tr[1], v[2] + tr[2]};
    }

    /** 與原版相同的順序：先 Z、再 Y、最後 X。 */
    private static double[] rotate(double[] v, double[] rot) {
        double[] r = rotZ(v, Math.toRadians(rot[2]));
        r = rotY(r, Math.toRadians(rot[1]));
        return rotX(r, Math.toRadians(rot[0]));
    }

    private static double[] rotX(double[] v, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[]{v[0], v[1] * c - v[2] * s, v[1] * s + v[2] * c};
    }

    private static double[] rotY(double[] v, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[]{v[0] * c + v[2] * s, v[1], -v[0] * s + v[2] * c};
    }

    private static double[] rotZ(double[] v, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[]{v[0] * c - v[1] * s, v[0] * s + v[1] * c, v[2]};
    }

    // ---------- JSON ----------

    private static String strip(String id) {
        return id.startsWith("minecraft:") ? id.substring(10) : id;
    }

    private static String str(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : null;
    }

    private static JsonObject obj(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : null;
    }

    private static double[] vec(JsonObject o, String k, double a, double b, double c) {
        if (o == null || !o.has(k) || !o.get(k).isJsonArray()) {
            return new double[]{a, b, c};
        }
        return toArray(o.getAsJsonArray(k));
    }

    private static double[] toArray(JsonArray a) {
        double[] out = new double[a.size()];
        for (int i = 0; i < a.size(); i++) {
            out[i] = a.get(i).getAsDouble();
        }
        return out;
    }
}
