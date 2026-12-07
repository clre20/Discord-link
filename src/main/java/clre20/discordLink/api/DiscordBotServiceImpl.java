package clre20.discordLink.api;

import clre20.discordLink.DiscordLink;
import clre20.discordLink.data.LinkStore;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * DiscordBotService 的實作。
 */
public final class DiscordBotServiceImpl implements DiscordBotService {

    private static class PluginUsage {
        final String name;
        final AtomicInteger dm = new AtomicInteger();
        final AtomicInteger channel = new AtomicInteger();
        final AtomicInteger query = new AtomicInteger();
        volatile long lastActive = System.currentTimeMillis();

        PluginUsage(String name) {
            this.name = name;
        }
    }

    private final DiscordLink plugin;
    private final Map<String, PluginUsage> usageMap = new ConcurrentHashMap<>();

    public DiscordBotServiceImpl(DiscordLink plugin) {
        this.plugin = plugin;
    }

    private PluginUsage getUsage(Plugin caller) {
        String name = caller != null ? caller.getName() : "Unknown";
        PluginUsage u = usageMap.computeIfAbsent(name, PluginUsage::new);
        u.lastActive = System.currentTimeMillis();
        return u;
    }

    @Override
    public boolean isBotReady() {
        return plugin.bot() != null && plugin.bot().ready();
    }

    @Override
    public JDA getJda(Plugin caller) {
        getUsage(caller);
        return plugin.bot() != null ? plugin.bot().jda() : null;
    }

    @Override
    public Optional<String> getDiscordId(Plugin caller, UUID playerUuid) {
        PluginUsage u = getUsage(caller);
        u.query.incrementAndGet();
        LinkStore store = plugin.store();
        if (store == null) {
            return Optional.empty();
        }
        LinkStore.Binding b = store.binding(playerUuid);
        return b != null ? Optional.of(b.discordId()) : Optional.empty();
    }

    @Override
    public boolean isLinked(Plugin caller, UUID playerUuid) {
        return getDiscordId(caller, playerUuid).isPresent();
    }

    @Override
    public Set<UUID> getLinkedPlayers(Plugin caller) {
        PluginUsage u = getUsage(caller);
        u.query.incrementAndGet();
        LinkStore store = plugin.store();
        if (store == null) {
            return Collections.emptySet();
        }
        Set<UUID> set = new HashSet<>();
        for (LinkStore.Binding b : store.allBindings()) {
            set.add(b.uuid());
        }
        return set;
    }

    private static final java.util.regex.Pattern SNOWFLAKE = java.util.regex.Pattern.compile("[0-9]{17,20}");

    @Override
    public CompletableFuture<SendResult> sendDirectMessageResult(Plugin caller, UUID playerUuid, String text, MessageEmbed embed, List<FileUpload> files) {
        PluginUsage u = getUsage(caller);
        u.dm.incrementAndGet();
        int fileCount = files == null ? 0 : files.size();
        plugin.getLogger().info(clre20.discordLink.config.ConsoleText.t(fileCount > 0 ? "audit-dm-files" : "audit-dm",
                "plugin", u.name, "player", playerUuid, "files", fileCount));

        String target = String.valueOf(playerUuid);
        if (plugin.store() == null) {
            return done(u, "dm", target, fail(SendResult.Reason.DATABASE_UNAVAILABLE, "", 0, ""));
        }
        Optional<String> dcIdOpt = playerUuid == null ? Optional.empty() : getDiscordId(null, playerUuid);
        if (dcIdOpt.isEmpty()) {
            return done(u, "dm", target, fail(SendResult.Reason.NOT_LINKED, target, 0, ""));
        }
        JDA jda = plugin.bot() != null ? plugin.bot().jda() : null;
        if (jda == null || !isBotReady()) {
            return done(u, "dm", target, fail(SendResult.Reason.BOT_NOT_READY, "", 0, ""));
        }
        MessageCreateData msg;
        try {
            msg = build(text, embed, files);
        } catch (RuntimeException e) {
            return done(u, "dm", target, fail(SendResult.Reason.INVALID_MESSAGE, detail(e), 0, detail(e)));
        }
        String discordId = dcIdOpt.get();
        CompletableFuture<SendResult> future = new CompletableFuture<>();
        try {
            jda.retrieveUserById(discordId).queue(user -> user.openPrivateChannel().queue(
                    ch -> ch.sendMessage(msg).queue(
                            sent -> future.complete(ok(sent.getId())),
                            err -> future.complete(fromError(err, discordId))),
                    err -> future.complete(fromError(err, discordId))),
                    err -> future.complete(fromError(err, discordId)));
        } catch (RuntimeException e) {
            future.complete(fromError(e, discordId));
        }
        return future.thenApply(r -> log(u, "dm", target, r));
    }

    @Override
    public CompletableFuture<SendResult> sendChannelMessageResult(Plugin caller, String channelId, String text, MessageEmbed embed, List<FileUpload> files) {
        PluginUsage u = getUsage(caller);
        u.channel.incrementAndGet();
        int fileCount = files == null ? 0 : files.size();
        plugin.getLogger().info(clre20.discordLink.config.ConsoleText.t(fileCount > 0 ? "audit-channel-files" : "audit-channel",
                "plugin", u.name, "channel", channelId, "files", fileCount));

        String target = String.valueOf(channelId);
        if (channelId == null || !SNOWFLAKE.matcher(channelId).matches()) {
            return done(u, "channel", target, fail(SendResult.Reason.INVALID_CHANNEL_ID, target, 0, ""));
        }
        JDA jda = plugin.bot() != null ? plugin.bot().jda() : null;
        if (jda == null || !isBotReady()) {
            return done(u, "channel", target, fail(SendResult.Reason.BOT_NOT_READY, "", 0, ""));
        }
        GuildMessageChannel ch = jda.getChannelById(GuildMessageChannel.class, channelId);
        if (ch == null) {
            return done(u, "channel", target, fail(SendResult.Reason.CHANNEL_NOT_FOUND, channelId, 0, ""));
        }
        MessageCreateData msg;
        try {
            msg = build(text, embed, files);
        } catch (RuntimeException e) {
            return done(u, "channel", target, fail(SendResult.Reason.INVALID_MESSAGE, detail(e), 0, detail(e)));
        }
        CompletableFuture<SendResult> future = new CompletableFuture<>();
        try {
            ch.sendMessage(msg).queue(
                    sent -> future.complete(ok(sent.getId())),
                    err -> future.complete(fromError(err, channelId)));
        } catch (RuntimeException e) {
            // JDA 送出前就檢查到缺少權限等
            future.complete(fromError(e, channelId));
        }
        return future.thenApply(r -> log(u, "channel", target, r));
    }

    /** 組訊息；空訊息、超過長度等會丟出 IllegalArgumentException／IllegalStateException。 */
    private static MessageCreateData build(String text, MessageEmbed embed, List<FileUpload> files) {
        MessageCreateBuilder mb = new MessageCreateBuilder();
        if (text != null && !text.isBlank()) {
            mb.setContent(text);
        }
        if (embed != null) {
            mb.setEmbeds(embed);
        }
        if (files != null && !files.isEmpty()) {
            mb.setFiles(files);
        }
        return mb.build();
    }

    private SendResult ok(String messageId) {
        return new SendResult(true, SendResult.Reason.SUCCESS, plugin.messages().raw("api-error.success"), 0, "", messageId);
    }

    private SendResult fail(SendResult.Reason reason, String detail, int code, String raw) {
        String key = "api-error." + reason.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
        String message = clre20.discordLink.util.Text.plainReplace(plugin.messages().raw(key),
                "detail", detail == null ? "" : detail, "code", code);
        return new SendResult(false, reason, message, code, raw == null ? "" : raw, null);
    }

    /** 把 JDA／Discord 的錯誤轉成結果代碼。 */
    private SendResult fromError(Throwable t, String target) {
        Throwable e = t instanceof java.util.concurrent.CompletionException && t.getCause() != null ? t.getCause() : t;
        if (e instanceof net.dv8tion.jda.api.exceptions.InsufficientPermissionException ip) {
            return fail(SendResult.Reason.MISSING_PERMISSIONS, ip.getPermission().getName(), 0, detail(e));
        }
        if (e instanceof net.dv8tion.jda.api.exceptions.ErrorResponseException er) {
            int code = er.getErrorCode();
            String raw = code + " " + er.getMeaning();
            SendResult.Reason reason = switch (code) {
                case 50007 -> SendResult.Reason.DM_BLOCKED;
                case 10013 -> SendResult.Reason.USER_NOT_FOUND;
                case 10003 -> SendResult.Reason.CHANNEL_NOT_FOUND;
                case 50001, 50013 -> SendResult.Reason.MISSING_PERMISSIONS;
                case 40005 -> SendResult.Reason.FILE_TOO_LARGE;
                case 50006, 50035, 50109 -> SendResult.Reason.INVALID_MESSAGE;
                default -> er.getResponse() != null && er.getResponse().code == 413 ? SendResult.Reason.FILE_TOO_LARGE
                        : er.getResponse() != null && er.getResponse().code == 429 ? SendResult.Reason.RATE_LIMITED
                        : SendResult.Reason.DISCORD_ERROR;
            };
            String detail = switch (reason) {
                case USER_NOT_FOUND, CHANNEL_NOT_FOUND -> target;
                default -> er.getMeaning();
            };
            return fail(reason, detail, code, raw);
        }
        if (e instanceof net.dv8tion.jda.api.exceptions.RateLimitedException) {
            return fail(SendResult.Reason.RATE_LIMITED, detail(e), 0, detail(e));
        }
        if (e instanceof IllegalArgumentException || e instanceof IllegalStateException) {
            return fail(SendResult.Reason.INVALID_MESSAGE, detail(e), 0, detail(e));
        }
        return fail(SendResult.Reason.INTERNAL_ERROR, detail(e), 0, detail(e));
    }

    private static String detail(Throwable e) {
        String m = e.getMessage();
        m = m == null || m.isBlank() ? e.getClass().getSimpleName() : m;
        m = m.replaceAll("[\\r\\n\\t]+", " ");
        return m.length() > 300 ? m.substring(0, 300) + "…" : m;
    }

    private CompletableFuture<SendResult> done(PluginUsage u, String kind, String target, SendResult r) {
        return CompletableFuture.completedFuture(log(u, kind, target, r));
    }

    /** 失敗時在後台記下來源插件、對象與原因。 */
    private SendResult log(PluginUsage u, String kind, String target, SendResult r) {
        if (!r.success()) {
            plugin.getLogger().warning(clre20.discordLink.config.ConsoleText.t(kind.equals("dm") ? "audit-dm-fail" : "audit-channel-fail",
                    "plugin", u.name, "target", target, "reason", r.reason().name(), "detail", r.message()));
        }
        return r;
    }

    @Override
    public List<PluginDiscordInfo> getConnectedPlugins() {
        List<PluginDiscordInfo> list = new ArrayList<>();
        for (PluginUsage u : usageMap.values()) {
            list.add(new PluginDiscordInfo(u.name, u.dm.get(), u.channel.get(), u.query.get(), u.lastActive));
        }
        return list;
    }
}
