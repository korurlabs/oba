package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.projection.ChatUnreadCountProjection;
import com.korur.oba.apps.chat.dto.response.ChatConversationUnreadResponse;
import com.korur.oba.apps.chat.dto.response.ChatReadReceiptsResponse;
import com.korur.oba.apps.chat.dto.response.ChatUnreadResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatThread;
import com.korur.oba.apps.chat.mapper.ChatReadStateMapper;
import com.korur.oba.apps.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.chat.repository.ChatReadStateRepository;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatReadStateQueryService;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implementation of unread count and read receipt reads.
 *
 * Every count comes from one native query over the channel and thread
 * indexes, also for many users at once, so the realtime fan-out after a
 * message costs one query whatever the number of online members. The query
 * works out each user's readable channels itself, so a private channel
 * counts only for its members; it already caps each count and drops closed
 * and archived threads and threads without unread messages. The app rule is
 * applied to its rows afterwards: a row of the daily updates or pull requests
 * channel counts only for a user who may open Kazan, every other row only
 * for a user who may open Chat.
 *
 * The read receipts of a conversation are likewise one query: every reader's
 * position, which the client compares with each message, so a conversation
 * costs one request when it opens however many messages it shows.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatReadStateQueryServiceImpl implements ChatReadStateQueryService {

    private final ChatMessageRepository chatMessageRepository;
    private final ChatReadStateRepository chatReadStateRepository;
    private final ChatChannelQueryService chatChannelQueryService;
    private final ChatValidator chatValidator;
    private final ChatReadStateMapper chatReadStateMapper;
    private final AppAccessQueryService appAccessQueryService;

    @Override
    public ChatUnreadResponse getUnread(User user, UUID organizationId) {
        // Count the user's unread messages in every readable conversation.
        List<ChatUnreadCountProjection> rows = chatMessageRepository.findUnreadCounts(user.getId(),
                organizationId);
        // Only the conversations of the apps the user may open count.
        return toResponse(selectRowsOfOpenApps(organizationId, rows));
    }

    @Override
    public Map<UUID, ChatUnreadResponse> getUnreadByUsers(UUID organizationId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        List<ChatUnreadCountProjection> unreadRows = chatMessageRepository.findUnreadCountsByUsers(organizationId,
                new LinkedHashSet<>(userIds));
        Map<UUID, List<ChatUnreadCountProjection>> rowsByUser = new LinkedHashMap<>();
        for (ChatUnreadCountProjection row : selectRowsOfOpenApps(organizationId, unreadRows)) {
            rowsByUser.computeIfAbsent(row.getUserId(), userId -> new ArrayList<>()).add(row);
        }
        Map<UUID, ChatUnreadResponse> unreadByUser = new LinkedHashMap<>();
        rowsByUser.forEach((userId, rows) -> unreadByUser.put(userId, toResponse(rows)));
        return unreadByUser;
    }

    @Override
    public ChatReadReceiptsResponse getReadReceipts(User user, UUID organizationId, UUID channelId, UUID threadId) {
        ChatChannel channel = chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channelId);
        if (threadId == null) {
            return chatReadStateMapper.toReadReceiptsResponse(channel.getId(), null,
                    chatReadStateRepository.findChannelReadReceipts(organizationId, channel.getId()));
        }
        ChatThread thread = chatValidator.ensureThreadExists(organizationId, threadId);
        chatValidator.ensureThreadInChannel(thread, channel.getId());
        return chatReadStateMapper.toReadReceiptsResponse(channel.getId(), thread.getId(),
                chatReadStateRepository.findThreadReadReceipts(organizationId, thread.getId()));
    }

    /**
     * Keeps the rows whose conversation belongs to an app their user may
     * open: the daily updates and pull requests channels, and their threads,
     * belong to Kazan, every other channel and direct conversation to Chat.
     * Each app is read once for all the users of the rows.
     */
    private List<ChatUnreadCountProjection> selectRowsOfOpenApps(UUID organizationId,
                                                                 List<ChatUnreadCountProjection> rows) {
        if (rows.isEmpty()) {
            return rows;
        }
        Set<UUID> purposeChannelIds = new HashSet<>();
        Optional<UUID> dailyUpdateChannelId = chatChannelQueryService.findDailyUpdateChannelId(organizationId);
        if (dailyUpdateChannelId.isPresent()) {
            purposeChannelIds.add(dailyUpdateChannelId.get());
        }
        Optional<UUID> pullRequestChannelId = chatChannelQueryService.findPullRequestChannelId(organizationId);
        if (pullRequestChannelId.isPresent()) {
            purposeChannelIds.add(pullRequestChannelId.get());
        }
        Set<UUID> userIds = new LinkedHashSet<>();
        for (ChatUnreadCountProjection row : rows) {
            userIds.add(row.getUserId());
        }
        Set<UUID> kazanUserIds = appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, userIds);
        Set<UUID> chatUserIds = appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT, userIds);
        List<ChatUnreadCountProjection> readable = new ArrayList<>();
        for (ChatUnreadCountProjection row : rows) {
            boolean purpose = purposeChannelIds.contains(row.getChannelId());
            if ((purpose && kazanUserIds.contains(row.getUserId()))
                    || (!purpose && chatUserIds.contains(row.getUserId()))) {
                readable.add(row);
            }
        }
        return readable;
    }

    /**
     * Builds one user's counts from that user's rows: one row per readable
     * channel (none when the membership is gone) and the thread rows. Both totals add up the
     * capped counts, so they can exceed 100.
     */
    private ChatUnreadResponse toResponse(List<ChatUnreadCountProjection> rows) {
        List<ChatConversationUnreadResponse> channels = new ArrayList<>();
        List<ChatConversationUnreadResponse> threads = new ArrayList<>();
        int total = 0;
        int mentionTotal = 0;
        for (ChatUnreadCountProjection row : rows) {
            if (row.getThreadId() == null) {
                channels.add(chatReadStateMapper.toChannelUnreadResponse(row));
            } else {
                threads.add(chatReadStateMapper.toThreadUnreadResponse(row));
            }
            total += row.getUnread() == null ? 0 : row.getUnread();
            mentionTotal += row.getMentionCount() == null ? 0 : row.getMentionCount();
        }
        return chatReadStateMapper.toUnreadResponse(channels, threads, total, mentionTotal);
    }
}
