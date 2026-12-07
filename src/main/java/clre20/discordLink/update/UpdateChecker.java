package clre20.discordLink.update;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.CompletableFuture;

/**
 * 從 GitHub Releases 檢查新版本。
 * 結果快取 10 分鐘（失敗 1 分鐘）、不定時輪詢；同一時間只會有一個查詢在進行。
 * 有裝 HttpHub 時走 HttpHub 的共用 HttpClient；沒有時才自己用一條虛擬執行緒查詢。
 */
public final class UpdateChecker {

    public static final String REPO = "clre20/Discord-link";
    public static final String PAGE = "https://github.com/" + REPO + "/releases";
    private static final long CACHE_MILLIS = 10 * 60 * 1000L;
    /** 檢查失敗時 1 分鐘後才再試。 */
    private static final long FAIL_CACHE_MILLIS = 60 * 1000L;

    public enum Status { NEWER, LATEST, DEV, FAILED }

    /**
     * 檢查結果。FAILED 時 reasonKey 是 messages.yml 的 version.reason-* 鍵，reasonArg 是附帶的變數值。
     */
    public record Result(Status status, String current, String latest, String reasonKey, String reasonArg) {
    }

    private final Plugin plugin;
    private final String current;
    private CompletableFuture<Result> cached;
    private long cachedAt;

    public UpdateChecker(Plugin plugin, String current) {
        this.plugin = plugin;
        this.current = current;
    }

    /** 取得檢查結果（10 分鐘內重複呼叫會直接用快取）。 */
    public synchronized CompletableFuture<Result> check() {
        long now = System.currentTimeMillis();
        if (cached != null) {
            Result last = cached.isDone() ? cached.getNow(null) : null;
            long ttl = last != null && last.status() == Status.FAILED ? FAIL_CACHE_MILLIS : CACHE_MILLIS;
            if (!cached.isDone() || now - cachedAt < ttl) {
                return cached;
            }
        }
        cachedAt = now;
        cached = fetch();
        return cached;
    }

    /** 已經有的結果（沒查過或還在查時回傳 null），不會發出網路請求。 */
    public synchronized Result lastResult() {
        return cached != null && cached.isDone() ? cached.getNow(null) : null;
    }

    public void shutdown() {
        // 無常駐線程，不需關閉
    }

    /** 讀 github.com 的轉址取得最新版本（不走 API，不受每小時 60 次限制）。 */
    private CompletableFuture<Result> fetch() {
        return lookup().handle((latest, err) -> {
            if (err != null) {
                return failed("version.reason-offline", "");
            }
            if (latest == null) {
                return failed("version.reason-no-release", "");
            }
            int cmp = compare(latest, strip(current));
            Status status = cmp > 0 ? Status.NEWER : cmp < 0 ? Status.DEV : Status.LATEST;
            return new Result(status, current, latest, null, null);
        });
    }

    /** 有 HttpHub 時交給它的共用 HttpClient；HttpHub 送不出去時才自己查。 */
    private CompletableFuture<String> lookup() {
        String agent = "DiscordLink/" + current;
        if (usingHttpHub()) {
            try {
                return HubUpdateLookup.latest(plugin, REPO, agent);
            } catch (RuntimeException | LinkageError ignored) {
                // HttpHub 在這一刻被停用：改用自己的查詢
            }
        }
        return UpdateLookup.latest(REPO, agent);
    }

    /** 目前是否透過 HttpHub 查詢（先確認插件啟用，才碰 HttpHub 的類別）。 */
    public static boolean usingHttpHub() {
        if (!Bukkit.getPluginManager().isPluginEnabled("HttpHub")) {
            return false;
        }
        try {
            return HubUpdateLookup.available();
        } catch (LinkageError e) {
            return false;
        }
    }

    private Result failed(String key, String arg) {
        return new Result(Status.FAILED, current, null, key, arg);
    }

    /** 去掉標籤的 v 前綴。 */
    static String strip(String v) {
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1);
        }
        return s;
    }

    /** 比較 1.2.3 格式的版本號。 */
    static int compare(String a, String b) {
        String[] x = a.split("[.\\-+]");
        String[] y = b.split("[.\\-+]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int xi = i < x.length ? num(x[i]) : 0;
            int yi = i < y.length ? num(y[i]) : 0;
            if (xi != yi) {
                return Integer.compare(xi, yi);
            }
        }
        return 0;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
