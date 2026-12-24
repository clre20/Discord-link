package clre20.discordLink.showcase;

import clre20.discordLink.DiscordLink;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.TranslationArgument;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 聊天訊息中的物品（滑鼠移上去會顯示物品說明的文字，例如死亡訊息的武器、其他插件廣播的物品）加上點擊動作：
 * 點了開啟 3×3 的唯讀介面，物品在正中間。
 * <p>
 * 點擊時執行 /dclink view 代碼；代碼對應訊息裡的物品資料，在 snapshot-minutes 分鐘內有效。
 * 已經有點擊動作的文字（例如 [item] 展示）不會變動。
 */
public final class ItemLinks implements Listener {

    private static final int MAX = 2000;
    private static final int MAX_NODES = 512;
    private static final int MAX_DEPTH = 32;
    private static final Pattern TOKEN = Pattern.compile("[a-z0-9]{10}");
    private static final char[] ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789".toCharArray();

    private record Link(HoverEvent.ShowItem item, long expires) {
    }

    private final DiscordLink plugin;
    private final SnapshotMenu menu;
    private final SecureRandom random = new SecureRandom();
    /** 代碼 → 物品（最舊的先移除）。 */
    private final Map<String, Link> byToken = new LinkedHashMap<>(64, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Link> eldest) {
            return size() > MAX;
        }
    };
    /** 同一則廣播會送給每位玩家：同樣的物品共用代碼。 */
    private final Map<HoverEvent.ShowItem, String> byItem = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<HoverEvent.ShowItem, String> eldest) {
            return size() > MAX;
        }
    };

    public ItemLinks(DiscordLink plugin, SnapshotMenu menu) {
        this.plugin = plugin;
        this.menu = menu;
    }

    private boolean enabled() {
        return plugin.config().showcaseEnabled() && plugin.config().clickableItems() && !plugin.interactiveChat();
    }

    /**
     * 幫訊息中的物品加上點擊動作。任何執行緒都可以呼叫。
     *
     * @return 沒有需要變更的地方時回傳原本的物件
     */
    public Component process(Component message) {
        if (message == null || !enabled()) {
            return message;
        }
        return walk(message, 0, new int[]{0});
    }

    private Component walk(Component c, int depth, int[] nodes) {
        if (depth > MAX_DEPTH || ++nodes[0] > MAX_NODES) {
            return c;
        }
        Component out = c;
        HoverEvent<?> hover = c.hoverEvent();
        if (hover != null && hover.action() == HoverEvent.Action.SHOW_ITEM && c.clickEvent() == null
                && hover.value() instanceof HoverEvent.ShowItem item) {
            out = out.clickEvent(ClickEvent.runCommand("/dclink view " + token(item)));
        }
        // 死亡訊息等可翻譯文字：物品放在參數裡
        if (out instanceof TranslatableComponent tc && !tc.arguments().isEmpty()) {
            List<TranslationArgument> args = tc.arguments();
            List<TranslationArgument> changed = null;
            for (int i = 0; i < args.size(); i++) {
                if (args.get(i).value() instanceof Component arg) {
                    Component w = walk(arg, depth + 1, nodes);
                    if (w != arg) {
                        if (changed == null) {
                            changed = new ArrayList<>(args);
                        }
                        changed.set(i, TranslationArgument.component(w));
                    }
                }
            }
            if (changed != null) {
                out = tc.arguments(changed);
            }
        }
        List<Component> children = out.children();
        List<Component> changed = null;
        for (int i = 0; i < children.size(); i++) {
            Component child = children.get(i);
            Component w = walk(child, depth + 1, nodes);
            if (w != child) {
                if (changed == null) {
                    changed = new ArrayList<>(children);
                }
                changed.set(i, w);
            }
        }
        if (changed != null) {
            out = out.children(changed);
        }
        return out;
    }

    private synchronized String token(HoverEvent.ShowItem item) {
        long now = System.currentTimeMillis();
        long expires = now + plugin.config().snapshotMinutes() * 60_000L;
        String t = byItem.get(item);
        Link e = t == null ? null : byToken.get(t);
        if (e != null && e.expires() > now) {
            byToken.put(t, new Link(item, expires)); // 再次出現時延長
            return t;
        }
        char[] buf = new char[10];
        for (int i = 0; i < buf.length; i++) {
            buf[i] = ALPHABET[random.nextInt(ALPHABET.length)];
        }
        t = new String(buf);
        byToken.put(t, new Link(item, expires));
        byItem.put(item, t);
        return t;
    }

    /** /dclink view 代碼：開啟物品預覽。主執行緒呼叫。 */
    public void open(Player viewer, String token) {
        Link e;
        synchronized (this) {
            e = token != null && TOKEN.matcher(token).matches() ? byToken.get(token) : null;
        }
        ItemStack item = null;
        if (e != null && e.expires() > System.currentTimeMillis()) {
            try {
                item = Bukkit.getUnsafe().deserializeItemHover(e.item());
            } catch (RuntimeException ignored) {
                item = null;
            }
        }
        if (ItemCapture.empty(item)) {
            plugin.messages().send(viewer, "showcase.view-expired");
            return;
        }
        menu.openItem(viewer, item);
    }

    /** 沒有 PacketEvents 時至少讓死亡訊息可以點（有的話在封包層處理所有訊息，這裡先處理也不會重複）。 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Component m = event.deathMessage();
        Component out = process(m);
        if (out != m) {
            event.deathMessage(out);
        }
    }

    public synchronized void clear() {
        byToken.clear();
        byItem.clear();
    }
}
