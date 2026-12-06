package com.korur.oba.apps.kazan.chat.dto.signal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.event.ChatReadStateChangedEvent;
import com.korur.oba.connect.realtime.dto.RealtimeSignal;

/**
 * A reader's read position moved forward, on the channel's read receipt topic, so the
 * open clients of the conversation update its read receipts without reading
 * them again.
 *
 * @param type              READ_RECEIPT
 * @param channelId         the channel read, or the channel of the thread
 * @param threadId          the thread read; null for the channel
 * @param userId            the reader
 * @param lastReadMessageId newest message the reader has read
 * @param lastReadAt        created_at of that message, the reader's position (UTC)
 */
public record ChatReadReceiptSignal(String type,
                                    UUID channelId,
                                    UUID threadId,
                                    UUID userId,
                                    UUID lastReadMessageId,
                                    Instant lastReadAt) implements RealtimeSignal {

    /**
     * Builds the signal of a moved read position.
     *
     * @param event the committed read position; its lastReadAt is not null
     * @return the signal
     */
    public static ChatReadReceiptSignal of(ChatReadStateChangedEvent event) {
        return new ChatReadReceiptSignal(ChatConstant.SIGNAL_READ_RECEIPT, event.channelId(), event.threadId(),
                event.userId(), event.lastReadMessageId(), event.lastReadAt());
    }
}
