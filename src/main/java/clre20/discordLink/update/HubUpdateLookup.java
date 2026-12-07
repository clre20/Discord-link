package clre20.discordLink.update;

import clre20.httpHub.api.HttpHubAPI;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * 透過 HttpHub 的共用 HttpClient 查 GitHub 最新發布版本（不另開執行緒，請求會出現在 HttpHub 的稽核日誌）。
 * 只有在 HttpHub 啟用時才會載入這個類別（沒裝 HttpHub 時不會 NoClassDefFoundError）。
 * <p>
 * HttpHub 的 HttpClient 會跟隨轉址：/releases/latest 會轉到 /releases/tag/&lt;標籤&gt;，
 * 沒有任何發布時轉到 /releases，所以讀最後的網址就知道最新標籤，不走 api.github.com。
 */
final class HubUpdateLookup {

    private static final String TAG_PATH = "/releases/tag/";
    /** 標籤只接受版本號常用字元（避免換行等字元進到後台與聊天）。 */
    private static final java.util.regex.Pattern SAFE_TAG = java.util.regex.Pattern.compile("[A-Za-z0-9._+\\-]{1,64}");

    private HubUpdateLookup() {
    }

    /**
     * 向 HttpHub 登記集中版本檢查（HttpHub 會讀 config.yml 的 update-checker 開關、負責管理員登入提醒）。
     *
     * @param result 查詢完成時呼叫（在背景執行緒）：最新版本（已去掉 v），查不到時為 null；第二個參數是 HttpHub 給的說明
     */
    static void register(Plugin plugin, String repo, String current, String permission,
                         java.util.function.BiConsumer<String, String> result) {
        HttpHubAPI.registerUpdateCheck(plugin, repo, current, permission, info -> {
            String latest = info.latestVersion();
            boolean version = latest != null && !latest.isBlank() && Character.isDigit(UpdateLookup.strip(latest).charAt(0))
                    && SAFE_TAG.matcher(UpdateLookup.strip(latest)).matches();
            result.accept(version ? UpdateLookup.strip(latest) : null, version ? info.reason() : latest);
        });
    }

    /** HttpHub 目前能不能用。 */
    static boolean available() {
        return HttpHubAPI.isAvailable();
    }

    /**
     * 最新發布的標籤（已去掉 v 前綴）；沒有任何發布時結果為 null；連線失敗時以例外結束。
     *
     * @param repo 已驗證格式的 owner/repo
     */
    static CompletableFuture<String> latest(Plugin plugin, String repo, String userAgent) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://github.com/" + repo + "/releases/latest"))
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", userAgent)
                .build();
        return HttpHubAPI.sendAsync(plugin, request).thenApply(res -> {
            int code = res.statusCode();
            if (code == 404) {
                return null;
            }
            if (code / 100 != 2) {
                throw new CompletionException(new IOException("HTTP " + code));
            }
            String path = res.uri().getRawPath();
            int i = path == null ? -1 : path.indexOf(TAG_PATH);
            if (i < 0) {
                return null; // 停在 /releases：還沒有任何發布
            }
            String tag = URLDecoder.decode(path.substring(i + TAG_PATH.length()), StandardCharsets.UTF_8);
            int slash = tag.indexOf('/');
            if (slash >= 0) {
                tag = tag.substring(0, slash);
            }
            String v = UpdateLookup.strip(tag);
            if (!SAFE_TAG.matcher(v).matches()) {
                throw new CompletionException(new IOException("invalid tag"));
            }
            return v;
        });
    }
}
