package clre20.discordLink.update;

import clre20.discordLink.DiscordLink;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.UUID;

/** 版本檢查結果的顯示，以及有新版時管理員登入 3 秒後的提醒。 */
public final class UpdateNotifier implements Listener {

    public static final String PERMISSION = "discordlink.version";

    private final DiscordLink plugin;

    public UpdateNotifier(DiscordLink plugin) {
        this.plugin = plugin;
    }

    /** 啟動時在後台檢查一次。 */
    public void checkOnStartup() {
        if (!plugin.config().updateCheckOnStartup()) {
            return;
        }
        plugin.updates().check().thenAccept(r -> sync(() -> {
            switch (r.status()) {
                case NEWER -> plugin.getLogger().warning(plugin.messages().console("update-newer",
                        "latest", r.latest(), "current", r.current(), "url", UpdateChecker.PAGE));
                case LATEST -> plugin.getLogger().info(plugin.messages().console("update-latest"));
                case DEV -> plugin.getLogger().info(plugin.messages().console("update-dev"));
                case FAILED -> plugin.getLogger().info(plugin.messages().console("update-failed", "reason", reason(r)));
            }
        }));
    }

    /**
     * 有 HttpHub 時改向它登記，啟動時的檢查結果一樣印在後台。
     *
     * @return false 表示登記失敗（呼叫端改用自己的檢查）
     */
    public boolean registerWithHttpHub() {
        try {
            HubUpdateLookup.register(plugin, UpdateChecker.REPO, plugin.getPluginMeta().getVersion(), PERMISSION,
                    (latest, note) -> sync(() -> {
                        if (latest == null) {
                            plugin.getLogger().info(plugin.messages().console("update-failed",
                                    "reason", note == null || note.isBlank() ? plugin.messages().raw("version.reason-offline") : note));
                            return;
                        }
                        String current = plugin.getPluginMeta().getVersion();
                        int cmp = UpdateLookup.compare(latest, current);
                        if (cmp > 0) {
                            plugin.getLogger().warning(plugin.messages().console("update-newer",
                                    "latest", latest, "current", current, "url", UpdateChecker.PAGE));
                        } else if (cmp < 0) {
                            plugin.getLogger().info(plugin.messages().console("update-dev"));
                        } else {
                            plugin.getLogger().info(plugin.messages().console("update-latest"));
                        }
                    }));
            return true;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** /dclink version。 */
    public void showTo(CommandSender sender) {
        plugin.messages().send(sender, "version.current", "version", plugin.getPluginMeta().getVersion());
        plugin.messages().send(sender, UpdateChecker.usingHttpHub() ? "version.checking-httphub" : "version.checking");
        plugin.updates().check().thenAccept(r -> sync(() -> {
            switch (r.status()) {
                case NEWER -> plugin.messages().send(sender, "version.newer",
                        "latest", r.latest(), "current", r.current(), "url", UpdateChecker.PAGE);
                case LATEST -> plugin.messages().send(sender, "version.latest");
                case DEV -> plugin.messages().send(sender, "version.dev");
                case FAILED -> plugin.messages().send(sender, "version.failed", "reason", reason(r));
            }
        }));
    }

    private String reason(UpdateChecker.Result r) {
        return plugin.messages().raw(r.reasonKey()).replace("{code}", r.reasonArg() == null ? "" : r.reasonArg());
    }

    private void sync(Runnable task) {
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // 有 HttpHub 時由它統一提醒，避免重複；關閉檢查更新時也不提醒
        if (!plugin.config().updateNotifyOnJoin() || !player.hasPermission(PERMISSION)
                || !plugin.config().updateCheckOnStartup() || org.bukkit.Bukkit.getPluginManager().isPluginEnabled("HttpHub")) {
            return;
        }
        UUID id = player.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> plugin.updates().check().thenAccept(r -> {
            if (r.status() != UpdateChecker.Status.NEWER) {
                return;
            }
            sync(() -> {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    plugin.messages().send(p, "version.join-notify",
                            "latest", r.latest(), "current", r.current(), "url", UpdateChecker.PAGE);
                }
            });
        }), 60L);
    }
}
