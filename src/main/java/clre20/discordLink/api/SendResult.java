package clre20.discordLink.api;

/**
 * 透過 DiscordLink 發送訊息的結果。
 *
 * @param success      是否送達
 * @param reason       結果代碼（成功時為 {@link Reason#SUCCESS}）
 * @param message      給人看的詳細原因（messages.yml 的 api-error.*，已帶入細節）
 * @param discordCode  Discord 回傳的錯誤代碼（例如 50007 = 對方關閉私訊）；不是 Discord 回的錯誤時為 0
 * @param discordError Discord 或 JDA 回傳的原始錯誤訊息；沒有時為空字串
 * @param messageId    成功時送出的訊息 ID；失敗時為 null
 */
public record SendResult(boolean success, Reason reason, String message, int discordCode, String discordError, String messageId) {

    /** 結果代碼。 */
    public enum Reason {
        /** 已送出。 */
        SUCCESS,
        /** DiscordLink 沒有安裝或沒有啟用。 */
        PLUGIN_DISABLED,
        /** 機器人尚未連線（沒有設定 Token、正在連線或已斷線）。 */
        BOT_NOT_READY,
        /** 綁定資料庫無法使用。 */
        DATABASE_UNAVAILABLE,
        /** 玩家沒有綁定 Discord。 */
        NOT_LINKED,
        /** 頻道 ID 格式不正確。 */
        INVALID_CHANNEL_ID,
        /** 機器人看不到這個頻道（不存在、不是文字頻道，或機器人不在那個伺服器）。 */
        CHANNEL_NOT_FOUND,
        /** 訊息是空的（沒有文字、嵌入或附件）或格式不符合 Discord 限制（例如超過 2000 字）。 */
        INVALID_MESSAGE,
        /** 找不到綁定的 Discord 帳號（帳號已刪除或 ID 錯誤）。 */
        USER_NOT_FOUND,
        /** 對方不接受私訊（關閉了伺服器成員私訊、封鎖機器人，或與機器人沒有共同伺服器）。 */
        DM_BLOCKED,
        /** 機器人在該頻道缺少權限（例如傳送訊息、嵌入連結、附加檔案）。 */
        MISSING_PERMISSIONS,
        /** 附件太大。 */
        FILE_TOO_LARGE,
        /** 被 Discord 限速。 */
        RATE_LIMITED,
        /** 其他 Discord 回傳的錯誤（看 discordCode 與 discordError）。 */
        DISCORD_ERROR,
        /** DiscordLink 內部錯誤或連線問題（看 discordError）。 */
        INTERNAL_ERROR
    }
}
