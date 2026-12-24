package com.korur.oba.apps.chat.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.projection.ChatReadReceiptProjection;
import com.korur.oba.apps.chat.dto.projection.ChatUnreadCountProjection;
import com.korur.oba.apps.chat.dto.response.ChatConversationUnreadResponse;
import com.korur.oba.apps.chat.dto.response.ChatReadReceiptResponse;
import com.korur.oba.apps.chat.dto.response.ChatReadReceiptsResponse;
import com.korur.oba.apps.chat.dto.response.ChatUnreadResponse;

/**
 * Maps the rows of the unread query to a user's unread counts, and the rows
 * of the read receipt queries to a conversation's read receipts.
 *
 * The query returns one row per readable channel and one row per thread with
 * unread messages; {@link com.korur.oba.apps.chat.service.impl.ChatReadStateQueryServiceImpl} splits them and adds up the
 * totals, then passes the parts in.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ChatReadStateMapper {

    /**
     * Maps a channel row to its unread count; the channel is its own channelId.
     *
     * @param row a row of the unread query without a thread ID
     * @return the channel's unread count and read position
     */
    @Mapping(target = "id", source = "channelId")
    @Mapping(target = "channelId", source = "channelId")
    @Mapping(target = "spaceId", source = "spaceId")
    @Mapping(target = "unread", source = "unread", defaultValue = "0")
    @Mapping(target = "mentionCount", source = "mentionCount", defaultValue = "0")
    @Mapping(target = "lastReadMessageId", source = "lastReadMessageId")
    @Mapping(target = "lastReadAt", source = "lastReadAt")
    ChatConversationUnreadResponse toChannelUnreadResponse(ChatUnreadCountProjection row);

    /**
     * Maps a thread row to its unread count, with the thread's channel.
     *
     * @param row a row of the unread query with a thread ID
     * @return the thread's unread count and read position
     */
    @Mapping(target = "id", source = "threadId")
    @Mapping(target = "channelId", source = "channelId")
    @Mapping(target = "spaceId", source = "spaceId")
    @Mapping(target = "unread", source = "unread", defaultValue = "0")
    @Mapping(target = "mentionCount", source = "mentionCount", defaultValue = "0")
    @Mapping(target = "lastReadMessageId", source = "lastReadMessageId")
    @Mapping(target = "lastReadAt", source = "lastReadAt")
    ChatConversationUnreadResponse toThreadUnreadResponse(ChatUnreadCountProjection row);

    /**
     * Maps a user's unread counts.
     *
     * @param channels     the user's channel counts
     * @param threads      the user's thread counts
     * @param total        every channel count plus every thread count
     * @param mentionTotal every channel notification count plus every thread notification count
     * @return the unread counts
     */
    @Mapping(target = "channels", source = "channels")
    @Mapping(target = "threads", source = "threads")
    @Mapping(target = "total", source = "total")
    @Mapping(target = "mentionTotal", source = "mentionTotal")
    ChatUnreadResponse toUnreadResponse(List<ChatConversationUnreadResponse> channels,
                                        List<ChatConversationUnreadResponse> threads, int total, int mentionTotal);

    /**
     * Maps one reader's row of a read receipt query.
     *
     * @param row a row of {@link com.korur.oba.apps.chat.repository.ChatReadStateRepository#findChannelReadReceipts} or
     *            {@link com.korur.oba.apps.chat.repository.ChatReadStateRepository#findThreadReadReceipts}
     * @return the reader's read position
     */
    @Mapping(target = "userId", source = "userId")
    @Mapping(target = "memberSince", source = "memberSince")
    @Mapping(target = "lastReadMessageId", source = "lastReadMessageId")
    @Mapping(target = "lastReadAt", source = "lastReadAt")
    ChatReadReceiptResponse toReadReceiptResponse(ChatReadReceiptProjection row);

    /**
     * Maps the read receipts of a conversation.
     *
     * @param channelId the channel, or the channel of the thread
     * @param threadId  the thread; null for the channel
     * @param readers   the rows of the conversation's read receipt query
     * @return the read receipts
     */
    @Mapping(target = "channelId", source = "channelId")
    @Mapping(target = "threadId", source = "threadId")
    @Mapping(target = "readers", source = "readers")
    ChatReadReceiptsResponse toReadReceiptsResponse(UUID channelId, UUID threadId,
                                                    List<ChatReadReceiptProjection> readers);
}
