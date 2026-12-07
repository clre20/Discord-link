package clre20.discordLink.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * 原版頭顱的立體模型（取自 26.x 客戶端的 SkullModel、PiglinHeadModel、DragonHeadModel），
 * 轉成方塊模型的 elements，交給 IconRenderer 用頭顱物品的 gui 視角畫出來。
 * <p>
 * 實體模型座標（y 向下）轉成方塊座標的方式與原版物品定義相同：
 * translation [0.5, 0, 0.5]、繞 X 軸轉 180°，也就是 (x, y, z) → (x + 8, -y, 8 - z)。
 * 所以臉（實體的北面）會朝南。
 */
final class HeadModels {

    private HeadModels() {
    }

    /** 頭顱種類對應的模型；不認得時回傳 null。 */
    static JsonArray of(String kind, int texW, int texH) {
        Builder b = new Builder(texW, texH);
        switch (kind) {
            case "player" -> {
                b.box(-4, -8, -4, 8, 8, 8, 0, 0, false, 0);
                b.box(-4, -8, -4, 8, 8, 8, 32, 0, false, 0.25); // 帽子層
            }
            case "skeleton", "wither_skeleton", "zombie", "creeper" -> b.box(-4, -8, -4, 8, 8, 8, 0, 0, false, 0);
            case "piglin" -> {
                b.box(-5, -8, -4, 10, 8, 8, 0, 0, false, 0);
                b.box(-2, -4, -5, 4, 4, 1, 31, 1, false, 0);   // 鼻子
                b.box(2, -2, -5, 1, 2, 1, 2, 4, false, 0);     // 獠牙
                b.box(-3, -2, -5, 1, 2, 1, 2, 0, false, 0);
                // 耳朵：繞 Z 軸往外張開（物品動畫第 0 格：±(cos 0 + 2.5) × 0.2 弧度）
                b.part(4.5, -6, 0, 1, 'z', -0.7);
                b.box(0, 0, -2, 1, 5, 4, 51, 6, false, 0);
                b.part(-4.5, -6, 0, 1, 'z', 0.7);
                b.box(-1, 0, -2, 1, 5, 4, 39, 6, false, 0);
            }
            case "dragon" -> {
                // 整個頭往上移並縮成 0.75 倍
                double hy = -7.986666;
                b.part(0, hy, 0, 0.75, 'x', 0);
                b.box(-6, -1, -24, 12, 5, 16, 176, 44, false, 0);   // 上唇
                b.box(-8, -8, -10, 16, 16, 16, 112, 30, false, 0);  // 頭
                b.box(-5, -12, -4, 2, 4, 6, 0, 0, true, 0);         // 鱗片
                b.box(-5, -3, -22, 2, 2, 4, 112, 0, true, 0);       // 鼻孔
                b.box(3, -12, -4, 2, 4, 6, 0, 0, false, 0);
                b.box(3, -3, -22, 2, 2, 4, 112, 0, false, 0);
                // 下顎：頭的子部件，位移 (0, 4, -8)，物品動畫第 0 格張開 0.2 弧度
                b.part(0, hy + 4 * 0.75, -8 * 0.75, 0.75, 'x', 0.2);
                b.box(-6, 0, -16, 12, 4, 16, 176, 65, false, 0);
            }
            default -> {
                return null;
            }
        }
        return b.out;
    }

    private static final class Builder {

        private final JsonArray out = new JsonArray();
        private final double tw;
        private final double th;
        /** 目前部件的位移、縮放與旋轉（實體座標）。 */
        private double px, py, pz, scale = 1;
        private char axis = 'x';
        private double angle;

        Builder(int texW, int texH) {
            this.tw = 16.0 / texW;
            this.th = 16.0 / texH;
        }

        void part(double x, double y, double z, double s, char axis, double radians) {
            this.px = x;
            this.py = y;
            this.pz = z;
            this.scale = s;
            this.axis = axis;
            this.angle = radians;
        }

        /** 實體座標的一個方塊（同 CubeListBuilder.addBox），g 為外擴（CubeDeformation）。 */
        void box(double x, double y, double z, int w, int h, int d, int u, int v, boolean mirror, double g) {
            double x0 = px + scale * (x - g), x1 = px + scale * (x + w + g);
            double y0 = py + scale * (y - g), y1 = py + scale * (y + h + g);
            double z0 = pz + scale * (z - g), z1 = pz + scale * (z + d + g);
            JsonObject el = new JsonObject();
            // (x, y, z) → (x + 8, -y, 8 - z)
            el.add("from", vec(x0 + 8, -y1, 8 - z1));
            el.add("to", vec(x1 + 8, -y0, 8 - z0));
            if (angle != 0) {
                JsonObject r = new JsonObject();
                r.add("origin", vec(px + 8, -py, 8 - pz));
                r.addProperty("axis", String.valueOf(axis));
                // 繞 X 軸方向不變；繞 Z 軸因為 z 反向，角度變號
                r.addProperty("angle", Math.toDegrees(axis == 'z' ? -angle : angle));
                el.add("rotation", r);
            }
            JsonObject faces = new JsonObject();
            // 展開圖：上排「頂、底」，下排「右側（-X）、正面（-Z）、左側（+X）、背面」
            int[] right = {u, v + d, u + d, v + d + h};
            int[] left = {u + d + w, v + d, u + d + w + d, v + d + h};
            if (mirror) {
                int[] t = right;
                right = left;
                left = t;
            }
            face(faces, "up", u + d, v, u + d + w, v + d, mirror);
            face(faces, "down", u + d + w, v + d, u + d + w + w, v, mirror);
            face(faces, "south", u + d, v + d, u + d + w, v + d + h, mirror);
            face(faces, "north", u + d + w + d, v + d, u + d + w + d + w, v + d + h, mirror);
            face(faces, "west", right[0], right[1], right[2], right[3], mirror);
            face(faces, "east", left[0], left[1], left[2], left[3], mirror);
            el.add("faces", faces);
            out.add(el);
        }

        private void face(JsonObject faces, String dir, int u1, int v1, int u2, int v2, boolean mirror) {
            // 往內縮一點點，避免取樣到旁邊的區塊
            double e = 0.02;
            double a = u1 < u2 ? e : -e, b = v1 < v2 ? e : -e;
            double fu1 = (u1 + a) * tw, fu2 = (u2 - a) * tw;
            if (mirror) {
                double t = fu1;
                fu1 = fu2;
                fu2 = t;
            }
            JsonObject f = new JsonObject();
            f.addProperty("texture", "#entity");
            JsonArray uv = new JsonArray();
            uv.add(fu1);
            uv.add((v1 + b) * th);
            uv.add(fu2);
            uv.add((v2 - b) * th);
            f.add("uv", uv);
            faces.add(dir, f);
        }

        private static JsonArray vec(double x, double y, double z) {
            JsonArray a = new JsonArray();
            a.add(x);
            a.add(y);
            a.add(z);
            return a;
        }
    }
}
