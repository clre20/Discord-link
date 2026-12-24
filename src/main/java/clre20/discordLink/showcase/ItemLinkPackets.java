package clre20.discordLink.showcase;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSystemChatMessage;
import net.kyori.adventure.text.Component;

/**
 * 用 PacketEvents 處理送給玩家的所有系統訊息（插件廣播、指令回應、死亡訊息等），讓裡面的物品可以點。
 * 只在有安裝 PacketEvents 時才載入這個類別。
 */
public final class ItemLinkPackets {

    private final PacketListenerCommon listener;

    public ItemLinkPackets(ItemLinks links) {
        listener = PacketEvents.getAPI().getEventManager().registerListener(new PacketListener() {
            @Override
            public void onPacketSend(PacketSendEvent event) {
                if (event.getPacketType() != PacketType.Play.Server.SYSTEM_CHAT_MESSAGE) {
                    return;
                }
                WrapperPlayServerSystemChatMessage w = new WrapperPlayServerSystemChatMessage(event);
                if (w.isOverlay()) {
                    return; // 動作列文字不能點
                }
                Component message = w.getMessage();
                Component out = links.process(message);
                if (out != message) {
                    w.setMessage(out);
                    event.markForReEncode(true);
                }
            }
        }, PacketListenerPriority.NORMAL);
    }

    public void unregister() {
        PacketEvents.getAPI().getEventManager().unregisterListener(listener);
    }
}
