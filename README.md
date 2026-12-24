# DiscordLink

DiscordLink 是 Paper 伺服器用的一站式 Discord 整合插件：帳號綁定、聊天互通、控制台頻道、各種通知、線上玩家清單，以及聊天中的 `[item]`、`[inv]`、`[ender]` 物品展示（Discord 端附上渲染圖片）。一個插件、一個機器人連線，可以取代 DiscordSRV、InteractiveChat 與 InteractiveChat DiscordSRV Addon。

其他插件（例如 AetherMart、Cmail）可以透過 **DiscordLinkAPI** 共用同一個機器人連線，發送私訊、附件與頻道訊息，或查詢綁定資料。

> **版本檢查提示**：若伺服器有安裝 [HttpHub](https://github.com/clre20/HttpHub)，本插件自動由 HttpHub 集中處理版本檢查與管理員登入通知；`/dclink version` 也改用 HttpHub 的共用連線查詢，避免各插件自開連線與背景執行緒。

## 功能特性

* **帳號綁定**：
  * **強制綁定**：未綁定的玩家連線時被擋下，畫面直接顯示 5 位數驗證碼。
  * **自由綁定**：玩家可以進服，用 `/dclink link` 取得驗證碼。
  * 防止亂猜代碼、免驗證名單（Bypass）、綁定後自動給身分組與同步 Discord 暱稱。
* **聊天互通**：
  * 遊戲聊天透過 Webhook 送到 Discord，顯示玩家頭像與名稱。
  * Discord 的網址、圖片、影片、檔案、貼圖在遊戲內變成可點擊的 `[連結]`、`[圖片]` 等標籤。
  * Discord 訊息在遊戲內顯示為 `[Discord] [最高身分組] 名稱 >> 訊息`（身分組套用 Discord 顏色）。
  * 所有訊息都不會觸發 `@everyone` 或 `@here`；被禁言插件取消的發言不會轉送。
* **控制台頻道**：後台訊息合併分批送到 Discord（自動遮蔽 IP 與 Token）；指定身分組可以在頻道輸入指令，但只能執行白名單（`console.command-allowlist`，預設是空的，要自己列出允許的指令，例如 `list`、`tps`）裡的指令，黑名單再擋一次。
* **伺服器事件通知**：開服、關服、加入、離開、首次加入、死亡、成就（附原版圖示，含 [CustomMilestone](https://github.com/clre20/CustomMilestone) 的自訂成就）；每一種都可以分別開關、分別指定頻道。
* **機器人狀態**：機器人狀態顯示線上人數，也可以在聊天頻道主題顯示人數與 TPS。
* **線上玩家清單**：在聊天頻道輸入 `playerlist` 或使用斜線指令 `/playerlist`，回覆與遊戲內 Tab 清單相同的渲染圖片（半透明黑框、頭像、延遲、前後綴）；寬度固定，一列一位往下排（高度跟著人數變），沒有玩家時留 1 列顯示「目前沒有玩家在線上」（`chat.playerlist-image-width`、`chat.playerlist-image-min-rows`）；預設不刪除（`chat.playerlist-delete-seconds` 可設定秒數）。
* **管理員查詢**：Discord 斜線指令 `/querydc` 輸入時會列出已綁定的玩家可以直接選；`/querymc` 直接選 Discord 用戶，不需複製 ID（需要「管理員」或「管理伺服器」權限）。
* **物品展示**：
  * 聊天輸入 `[item]` 顯示懸浮預覽，點擊開啟物品介面。
  * `[inv]`、`[ender]` 點擊開啟背包／終界箱快照；可預覽界伏盒與束口袋的內容物。
  * 物品圖示和遊戲內背包看到的一樣：方塊類（原木、樓梯、箱子、界伏盒、床等）畫成立體，劍、三叉戟等畫成平面；頭顱（玩家、殭屍、骷髏、凋零骷髏、苦力怕、豬布林、終界龍）畫成立體，玩家頭顱用該玩家的皮膚；皮革裝備、狼鎧、藥水、藥水箭、煙火之星顯示實際顏色；旗幟與盾牌畫出實際的底色和圖案。
  * 其他聊天訊息中的物品（死亡訊息的武器、其他插件廣播的物品等）也可以點開 3×3 預覽；有安裝 PacketEvents 時處理所有訊息，沒有時只處理死亡訊息（`showcase.clickable-items`）。
  * Discord 端附上嵌入卡片與渲染圖片；`[item]` 拿著界伏盒或束口袋時，另外附上內容物圖片。
* **提及玩家**：聊天中打出玩家名稱（或 `@名稱`）時，被提及的玩家會聽到提示音。
* **開發者 API（DiscordLinkAPI）**：其他插件直接共用機器人連線，非同步發送私訊（可附 PDF、圖片等檔案）與頻道訊息，查詢綁定狀態與 Discord ID；不必自己打包 JDA 或另開連線（AetherMart 因此小了 12 MB 以上、少了 15 條執行緒）。
  * 每次外部插件發送訊息時，後台都會記錄 `[Audit]` 日誌，寫明來源插件與對象。
  * `/dclink status` 顯示機器人狀態、Gateway 延遲、綁定人數，以及正在使用 API 的插件與呼叫次數。
* **HTTP API（需要 HttpHub）**：透過 HttpHub 提供 `/discordlink/api/query`，讓網站或外部程式查詢綁定資料（需要金鑰）。
* **資料庫**：預設 SQLite，可以改用 MySQL（`database.type`）；換類型後啟動時會先升級舊資料庫，再自動把綁定與免驗證名單搬過去。MySQL 連線每 30 秒最多確認一次；寫入失敗後下一次存取會立即重新確認並重連。

## 支援環境

* **伺服器核心**：Paper 26.1 以上（Java 25）
* **相容核心**：Purpur 等 Paper 分支（不支援 Spigot、Folia）
* **選用**：[HttpHub](https://github.com/clre20/HttpHub)（集中版本檢查、HTTP API）

## 指令與權限

主指令為 `/discordlink`，別名 `/dclink`。

| 指令 | 說明 | 執行端 | 權限節點 | 預設 |
| :--- | :--- | :--- | :--- | :--- |
| `/dclink`、`/dclink help` | 顯示有權限的指令 | 遊戲內／控制台 | `discordlink.help` | 所有人 |
| `/dclink link` | 取得綁定代碼（自由綁定模式） | 玩家 | `discordlink.use` | 所有人 |
| `/dclink status` | 機器人狀態、延遲、綁定人數與外部插件呼叫統計 | 遊戲內／控制台 | `discordlink.admin` | OP |
| `/dclink version` | 查看版本並檢查更新 | 遊戲內／控制台 | `discordlink.version` | OP |
| `/dclink admin query <玩家>` | 查詢玩家的 Discord 綁定資訊 | 遊戲內／控制台 | `discordlink.admin` | OP |
| `/dclink admin unbind <玩家>` | 解除玩家的 Discord 綁定 | 遊戲內／控制台 | `discordlink.admin` | OP |
| `/dclink admin list [頁數]` | 列出所有已綁定的玩家 | 遊戲內／控制台 | `discordlink.admin` | OP |
| `/dclink bypass add/remove/list` | 管理免綁定名單 | 遊戲內／控制台 | `discordlink.admin` | OP |
| `/dclink reload` | 重新載入並補齊 config.yml、messages.yml | 遊戲內／控制台 | `discordlink.admin` | OP |

> `discordlink.admin` 包含 `discordlink.help`、`discordlink.use`、`discordlink.version`。有 `discordlink.version` 的玩家在有新版本時，登入 3 秒後會收到提醒。

### 聊天功能權限

| 功能 | 說明 | 權限節點 | 預設 |
| :--- | :--- | :--- | :--- |
| `[item]` | 在聊天室展示手上的物品 | `discordlink.showcase.item` | 所有人 |
| `[inv]` | 在聊天室展示背包快照 | `discordlink.showcase.inventory` | 所有人 |
| `[ender]` | 在聊天室展示終界箱快照 | `discordlink.showcase.ender` | 所有人 |
| 提及玩家 | 在聊天室打出玩家名稱，讓對方聽到提示音 | `discordlink.mention` | 所有人 |

## 設定檔

| 區段 | 說明 |
| :--- | :--- |
| `database` | `sqlite` 或 `mysql`（改了要重開服）、SQLite 檔名、MySQL 連線 |
| `discord` | 機器人 Token、驗證頻道、綁定私訊、管理員日誌頻道、綁定後身分組、暱稱同步 |
| `verification` | 強制綁定、每個 Discord 可綁幾個帳號、代碼有效時間、防亂猜代碼 |
| `chat` | 聊天頻道、Webhook、頭像網址、Markdown 跳脫、字數上限、線上玩家清單 |
| `console` | 控制台頻道、合併間隔、遮蔽 IP、過濾、允許指令的身分組、指令白名單與黑名單 |
| `notifications` | 開服、關服、加入、離開、首次加入、死亡、成就通知的開關與頻道 |
| `status` | 機器人狀態顯示人數、頻道主題顯示人數與 TPS |
| `showcase` | 觸發文字、冷卻、快照保留時間、Discord 圖片、圖片倍率、物品名稱語言 |
| `mention` | 是否需要 `@`、提示音、冷卻 |
| `api` | HTTP API 開關、金鑰（`GENERATE` 會在第一次啟動時自動產生）、是否允許 `?key=` |
| `update-checker` | `check-on-startup` 啟動時檢查更新、`notify-on-join` 管理員登入提醒 |

所有顯示文字都在 `messages.yml`；`config.yml` 與 `messages.yml` 缺少的項目會在啟動與重載時自動補上，保留你的值。

## HTTP API

安裝 HttpHub 後可以用 `GET http://<IP>:<HttpHub 端口>/discordlink/api/query?action=<動作>` 查詢。金鑰放在 `Authorization: Bearer <金鑰>` 標頭；`api.allow-query-key` 開啟時也可以用 `?key=`（會出現在網址與記錄中，建議改用標頭後關閉）。

| `action` | 參數 | 說明 |
| :--- | :--- | :--- |
| `check` | `target`＝玩家名稱或 UUID | 玩家是否已綁定、是否在線 |
| `bound`（或 `all`） | — | 所有已綁定的玩家與 Discord ID |
| `unbound` | `scope`＝`all`（預設）或 `online` | 尚未綁定的玩家 |
| `query_dc` | `target`＝玩家名稱或 UUID | 玩家綁定的 Discord ID |
| `query_mc` | `target`＝Discord ID | 綁定到這個 Discord 帳號的玩家 |

## 開發者 API（供其他插件使用）

### 1. Maven 依賴

```xml
<dependency>
    <groupId>clre20</groupId>
    <artifactId>DiscordLink</artifactId>
    <version>x.y.z</version>
    <scope>provided</scope>
</dependency>
```

發送訊息會用到 JDA 的 `MessageEmbed`、`FileUpload`，請另外以 `provided` 加入 JDA；執行時使用 DiscordLink 內建的 JDA。

### 2. plugin.yml

```yaml
softdepend: [ DiscordLink ]
```

### 3. 範例

```java
import clre20.discordLink.api.DiscordLinkAPI;
import net.dv8tion.jda.api.utils.FileUpload;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class MyDiscordService {

    private final Plugin plugin;

    public MyDiscordService(Plugin plugin) {
        this.plugin = plugin;
    }

    public void sendReceipt(UUID player, File pdf) {
        // 沒裝 DiscordLink、或玩家沒綁定就跳過
        if (!DiscordLinkAPI.isAvailable() || !DiscordLinkAPI.isLinked(plugin, player)) {
            return;
        }
        // 私訊：文字、embed（可為 null）、附件
        DiscordLinkAPI.sendDirectMessageResult(plugin, player, "感謝您的購買，明細在附件。", null,
                        List.of(FileUpload.fromData(pdf)))
                .thenAccept(result -> {
                    if (!result.success()) {
                        // 例如：DM_BLOCKED「對方不接受機器人的私訊…」、Discord 錯誤代碼 50007
                        plugin.getLogger().warning("私訊失敗（" + result.reason() + "）：" + result.message()
                                + (result.discordCode() != 0 ? "，Discord " + result.discordError() : ""));
                    }
                });
    }

    public void announce(String channelId, String text) {
        if (DiscordLinkAPI.isAvailable()) {
            DiscordLinkAPI.sendChannelMessage(plugin, channelId, text, null, List.of());
        }
    }

    public void lookup(UUID player) {
        Optional<String> discordId = DiscordLinkAPI.getDiscordId(plugin, player);
        Set<UUID> linked = DiscordLinkAPI.getLinkedPlayers(plugin);
    }
}
```

| 方法 | 說明 |
| :--- | :--- |
| `isAvailable()` | DiscordLink 是否已啟用 |
| `isBotReady()` | 機器人是否已連線完成 |
| `isLinked(plugin, uuid)`、`getDiscordId(plugin, uuid)` | 玩家是否已綁定、綁定的 Discord ID |
| `getLinkedPlayers(plugin)` | 所有已綁定玩家的 UUID |
| `sendDirectMessageResult(plugin, uuid, text, embed, files)` | 私訊玩家，回傳 `CompletableFuture<SendResult>`（成功與否、原因代碼、詳細說明、Discord 錯誤代碼） |
| `sendChannelMessageResult(plugin, channelId, text, embed, files)` | 發送頻道訊息，回傳 `CompletableFuture<SendResult>` |
| `sendDirectMessage(...)`、`sendChannelMessage(...)` | 舊版，只回傳 `CompletableFuture<Boolean>`（失敗原因只記在後台） |
| `getJda(plugin)` | 直接取得 JDA（進階用途） |

> 外部插件每次發送私訊或頻道訊息時，DiscordLink 後台會記錄 `[Audit]` 日誌（來源插件、對象、附件數量）；失敗時另外記下原因。

`SendResult.reason()` 的代碼：

| 代碼 | 意思 |
| :--- | :--- |
| `SUCCESS` | 已送出（`messageId()` 是訊息 ID） |
| `PLUGIN_DISABLED` | DiscordLink 沒有安裝或沒有啟用 |
| `BOT_NOT_READY` | 機器人尚未連線 |
| `DATABASE_UNAVAILABLE` | 綁定資料庫無法使用 |
| `NOT_LINKED` | 玩家沒有綁定 Discord |
| `INVALID_CHANNEL_ID`、`CHANNEL_NOT_FOUND` | 頻道 ID 格式錯誤、機器人找不到頻道 |
| `INVALID_MESSAGE` | 空訊息或超過 Discord 限制（例如超過 2000 字） |
| `USER_NOT_FOUND` | 找不到綁定的 Discord 帳號 |
| `DM_BLOCKED` | 對方不接受機器人的私訊（Discord 50007） |
| `MISSING_PERMISSIONS` | 機器人在頻道缺少權限（`message()` 會寫出缺少的權限） |
| `FILE_TOO_LARGE` | 附件太大 |
| `RATE_LIMITED` | 被 Discord 限速 |
| `DISCORD_ERROR` | 其他 Discord 錯誤（看 `discordCode()`、`discordError()`） |
| `INTERNAL_ERROR` | DiscordLink 內部錯誤或連線問題 |

說明文字在 `messages.yml` 的 `api-error`，可以自己改。

---

# DiscordLink

DiscordLink is an all-in-one Discord integration plugin for Paper servers: account linking, two-way chat, a console channel, event notices, an online player list, and `[item]`, `[inv]` and `[ender]` showcases in chat (with rendered images on Discord). One plugin and one bot connection can replace DiscordSRV, InteractiveChat and InteractiveChat DiscordSRV Addon.

Other plugins (such as AetherMart and Cmail) can share the same bot connection through **DiscordLinkAPI** to send DMs, attachments and channel messages, or to look up links.

> **Update Checker**: When [HttpHub](https://github.com/clre20/HttpHub) is installed, update checks and admin join notices are handled centrally by HttpHub, so each plugin doesn't open its own connections and background threads.

## Features

* **Account linking**:
  * **Forced linking**: unlinked players are stopped at login, and the screen shows a 5-digit code.
  * **Optional linking**: players can join and get a code with `/dclink link`.
  * Protection against code guessing, a bypass list, and an automatic role and Discord nickname sync after linking.
* **Two-way chat**:
  * Game chat goes to Discord through a webhook, with the player's head and name.
  * Links, images, videos, files and stickers from Discord become clickable tags such as `[Link]` and `[Image]` in game.
  * Discord messages show in game as `[Discord] [top role] name >> message` (the role uses its Discord colour).
  * Nothing ever pings `@everyone` or `@here`; messages cancelled by mute plugins aren't forwarded.
* **Console channel**: console output is batched to Discord (IPs and tokens masked); chosen roles can run commands in the channel, but only those on the allowlist (`console.command-allowlist`, empty by default; list the commands you allow, e.g. `list`, `tps`), with a blacklist as a second check.
* **Event notices**: server start, stop, join, quit, first join, death and advancements (with the vanilla icon, including [CustomMilestone](https://github.com/clre20/CustomMilestone) custom advancements); each can be toggled and sent to its own channel.
* **Bot status**: the bot's status shows the player count, and the chat channel topic can show the player count and TPS.
* **Online player list**: type `playerlist` in the chat channel or use the `/playerlist` slash command to get an image matching the in-game Tab list (heads, ping, prefixes and suffixes); not deleted by default (`chat.playerlist-delete-seconds` sets a delay).
* **Admin lookups**: the Discord slash command `/querydc` lists linked players while you type; `/querymc` lets you pick a Discord user, no ID copying needed (requires Administrator or Manage Server).
* **Item showcase**:
  * Type `[item]` in chat for a hover preview; click it to open the item.
  * Click `[inv]` or `[ender]` to open an inventory or ender chest snapshot; shulker box and bundle contents can be previewed.
  * Item icons look like they do in your inventory: blocks (logs, stairs, chests, shulker boxes, beds, etc.) are drawn in 3D, swords and tridents flat; banners and shields show their real colors and patterns.
  * Items in other chat messages (the weapon in a death message, items announced by other plugins, etc.) can also be clicked to open a 3×3 preview. With PacketEvents installed this covers every message; without it, only death messages (`showcase.clickable-items`).
  * Discord gets an embed card with a rendered image; with a shulker box or bundle in hand, `[item]` also attaches an image of its contents.
* **Player mentions**: typing a player's name (or `@name`) in chat plays a sound for that player.
* **Developer API (DiscordLinkAPI)**: other plugins share the bot connection to send DMs (with PDFs, images and other files) and channel messages asynchronously and to look up links and Discord IDs, without bundling JDA or opening another connection (this made AetherMart 12 MB+ smaller and saved 15 threads).
  * Every message sent by another plugin is logged in the console as `[Audit]`, with the source plugin and target.
  * `/dclink status` shows the bot's state, gateway ping, link count, and the plugins using the API with their call counts.
* **HTTP API (needs HttpHub)**: HttpHub serves `/discordlink/api/query` so websites and external tools can look up links (a key is required).
* **Database**: SQLite by default, or MySQL (`database.type`); after switching types, the old database is upgraded on start and links and the bypass list are copied over. The MySQL connection is checked at most every 30 seconds; after a failed write, the next access checks it again and reconnects right away.

## Requirements

* **Server**: Paper 26.1+ (Java 25)
* **Compatible**: Paper forks such as Purpur (Spigot and Folia are not supported)
* **Optional**: [HttpHub](https://github.com/clre20/HttpHub) (central update checks, HTTP API)

## Commands & Permissions

Main command `/discordlink`, alias `/dclink`.

| Command | Description | Executor | Permission Node | Default |
| :--- | :--- | :--- | :--- | :--- |
| `/dclink`, `/dclink help` | List the commands you can use | In-game / Console | `discordlink.help` | Everyone |
| `/dclink link` | Get a linking code (optional linking mode) | Player | `discordlink.use` | Everyone |
| `/dclink status` | Bot status, ping, link count and API call statistics | In-game / Console | `discordlink.admin` | OP |
| `/dclink version` | Show the version and check for updates | In-game / Console | `discordlink.version` | OP |
| `/dclink admin query <player>` | Show a player's Discord link | In-game / Console | `discordlink.admin` | OP |
| `/dclink admin unbind <player>` | Unlink a player | In-game / Console | `discordlink.admin` | OP |
| `/dclink admin list [page]` | List all linked players | In-game / Console | `discordlink.admin` | OP |
| `/dclink bypass add/remove/list` | Manage the bypass list | In-game / Console | `discordlink.admin` | OP |
| `/dclink reload` | Reload and fill in config.yml and messages.yml | In-game / Console | `discordlink.admin` | OP |

> `discordlink.admin` includes `discordlink.help`, `discordlink.use` and `discordlink.version`. Players with `discordlink.version` get a notice 3 seconds after joining when a new version is out.

### Chat Permissions

| Feature | Description | Permission Node | Default |
| :--- | :--- | :--- | :--- |
| `[item]` | Show the item in your hand in chat | `discordlink.showcase.item` | Everyone |
| `[inv]` | Show an inventory snapshot in chat | `discordlink.showcase.inventory` | Everyone |
| `[ender]` | Show an ender chest snapshot in chat | `discordlink.showcase.ender` | Everyone |
| Mentions | Type a player's name in chat to play a sound for them | `discordlink.mention` | Everyone |

## Configuration

| Section | Description |
| :--- | :--- |
| `database` | `sqlite` or `mysql` (needs a restart), SQLite file name, MySQL connection |
| `discord` | Bot token, verification channel, DM on link, admin log channel, role on link, nickname sync |
| `verification` | Forced linking, accounts per Discord user, code lifetime, code-guessing protection |
| `chat` | Chat channel, webhook, avatar URL, Markdown escaping, length limit, online player list |
| `console` | Console channel, batching interval, IP masking, filters, roles allowed to run commands, command allowlist and blacklist |
| `notifications` | On/off and channel for start, stop, join, quit, first join, death and advancement notices |
| `status` | Player count in the bot status, player count and TPS in the channel topic |
| `showcase` | Trigger words, cooldown, snapshot lifetime, Discord images, image scale, item name language |
| `mention` | Whether `@` is required, sound, cooldown |
| `api` | HTTP API on/off, key (`GENERATE` creates one on first start), whether `?key=` is allowed |
| `update-checker` | `check-on-startup` checks for updates on start, `notify-on-join` notifies admins on join |

Every piece of display text is in `messages.yml`; missing keys in `config.yml` and `messages.yml` are added on start and reload, keeping your values.

## HTTP API

With HttpHub installed, query `GET http://<IP>:<HttpHub port>/discordlink/api/query?action=<action>`. Send the key as `Authorization: Bearer <key>`; with `api.allow-query-key` on, `?key=` also works (it shows up in URLs and logs, so switch to the header and turn it off).

| `action` | Parameters | Description |
| :--- | :--- | :--- |
| `check` | `target` = player name or UUID | Whether the player is linked and online |
| `bound` (or `all`) | — | All linked players and their Discord IDs |
| `unbound` | `scope` = `all` (default) or `online` | Players who haven't linked |
| `query_dc` | `target` = player name or UUID | The Discord ID the player is linked to |
| `query_mc` | `target` = Discord ID | Players linked to that Discord account |

## Developer API (For Other Plugins)

### 1. Maven Dependency

```xml
<dependency>
    <groupId>clre20</groupId>
    <artifactId>DiscordLink</artifactId>
    <version>x.y.z</version>
    <scope>provided</scope>
</dependency>
```

Sending messages uses JDA's `MessageEmbed` and `FileUpload`, so add JDA as `provided` too; at runtime the JDA bundled in DiscordLink is used.

### 2. plugin.yml

```yaml
softdepend: [ DiscordLink ]
```

### 3. Example

```java
import clre20.discordLink.api.DiscordLinkAPI;
import net.dv8tion.jda.api.utils.FileUpload;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class MyDiscordService {

    private final Plugin plugin;

    public MyDiscordService(Plugin plugin) {
        this.plugin = plugin;
    }

    public void sendReceipt(UUID player, File pdf) {
        // Skip when DiscordLink isn't installed or the player isn't linked
        if (!DiscordLinkAPI.isAvailable() || !DiscordLinkAPI.isLinked(plugin, player)) {
            return;
        }
        // DM: text, embed (may be null), attachments
        DiscordLinkAPI.sendDirectMessageResult(plugin, player, "Thanks for your purchase, the receipt is attached.", null,
                        List.of(FileUpload.fromData(pdf)))
                .thenAccept(result -> {
                    if (!result.success()) {
                        // e.g. DM_BLOCKED, Discord error code 50007
                        plugin.getLogger().warning("DM failed (" + result.reason() + "): " + result.message()
                                + (result.discordCode() != 0 ? ", Discord " + result.discordError() : ""));
                    }
                });
    }

    public void announce(String channelId, String text) {
        if (DiscordLinkAPI.isAvailable()) {
            DiscordLinkAPI.sendChannelMessage(plugin, channelId, text, null, List.of());
        }
    }

    public void lookup(UUID player) {
        Optional<String> discordId = DiscordLinkAPI.getDiscordId(plugin, player);
        Set<UUID> linked = DiscordLinkAPI.getLinkedPlayers(plugin);
    }
}
```

| Method | Description |
| :--- | :--- |
| `isAvailable()` | Whether DiscordLink is enabled |
| `isBotReady()` | Whether the bot has finished connecting |
| `isLinked(plugin, uuid)`, `getDiscordId(plugin, uuid)` | Whether the player is linked, and their Discord ID |
| `getLinkedPlayers(plugin)` | UUIDs of all linked players |
| `sendDirectMessageResult(plugin, uuid, text, embed, files)` | DM a player; returns `CompletableFuture<SendResult>` (success, reason code, detailed message, Discord error code) |
| `sendChannelMessageResult(plugin, channelId, text, embed, files)` | Send a channel message; returns `CompletableFuture<SendResult>` |
| `sendDirectMessage(...)`, `sendChannelMessage(...)` | Legacy; return only `CompletableFuture<Boolean>` (the reason is only logged) |
| `getJda(plugin)` | Get JDA directly (advanced use) |

> Every DM or channel message sent by another plugin is logged in DiscordLink's console as `[Audit]` (source plugin, target, attachment count); failures are logged with their reason.

`SendResult.reason()` codes: `SUCCESS`, `PLUGIN_DISABLED`, `BOT_NOT_READY`, `DATABASE_UNAVAILABLE`, `NOT_LINKED`, `INVALID_CHANNEL_ID`, `CHANNEL_NOT_FOUND`, `INVALID_MESSAGE`, `USER_NOT_FOUND`, `DM_BLOCKED` (Discord 50007), `MISSING_PERMISSIONS`, `FILE_TOO_LARGE`, `RATE_LIMITED`, `DISCORD_ERROR`, `INTERNAL_ERROR`. The messages are in `api-error` in `messages.yml`.
