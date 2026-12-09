package com.korur.oba.apps.kazan.dailyupdate.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.kazan.chat.helper.ChatTokenParser;
import com.korur.oba.apps.kazan.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.kazan.chat.service.ChatMessageService;
import com.korur.oba.apps.kazan.chat.service.ChatThreadService;
import com.korur.oba.apps.kazan.dailyupdate.constant.DailyUpdateConstant;
import com.korur.oba.apps.kazan.dailyupdate.constant.service.DailyUpdateServiceLogConstant;
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateCreateRequest;
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateTicketRequest;
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateUpdateRequest;
import com.korur.oba.apps.kazan.dailyupdate.dto.response.DailyUpdateResponse;
import com.korur.oba.apps.kazan.dailyupdate.entity.DailyUpdate;
import com.korur.oba.apps.kazan.dailyupdate.entity.DailyUpdateTicket;
import com.korur.oba.apps.kazan.dailyupdate.mapper.DailyUpdateMapper;
import com.korur.oba.apps.kazan.dailyupdate.mapper.DailyUpdateMapperHelper;
import com.korur.oba.apps.kazan.dailyupdate.repository.DailyUpdateRepository;
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateQueryService;
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateService;
import com.korur.oba.apps.kazan.dailyupdate.validator.DailyUpdateValidator;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Implementation of daily update write operations.
 *
 * Each write runs in one transaction with its progress write-backs, so a
 * rejected write-back rolls the whole update back. Edit and delete first load
 * the update as the caller may read it (404 otherwise) and then check
 * authorship (403), so an update the caller cannot see is never confirmed to
 * exist.
 *
 * The update's chat channel entry is posted, marked edited and removed in the
 * same transaction as the update, so the channel never shows an update that
 * was rolled back and never loses one that was saved. The entry is posted
 * through the chat's ordinary send, with its checks: a refused send, such as
 * one over the send rate, rolls the new update back.
 */
@Service
@RequiredArgsConstructor
public class DailyUpdateServiceImpl implements DailyUpdateService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DailyUpdateServiceImpl.class);

    private final DailyUpdateRepository dailyUpdateRepository;
    private final DailyUpdateQueryService dailyUpdateQueryService;
    private final DailyUpdateValidator dailyUpdateValidator;
    private final DailyUpdateMapper dailyUpdateMapper;
    private final DailyUpdateMapperHelper dailyUpdateMapperHelper;
    private final TicketService ticketService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final ChatMessageService chatMessageService;
    private final ChatChannelQueryService chatChannelQueryService;
    private final ChatThreadService chatThreadService;
    private final ChatTokenParser chatTokenParser;
    private final AppAccessQueryService appAccessQueryService;
    private final BusinessCalendar businessCalendar;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DailyUpdateResponse createDailyUpdate(User user, UUID organizationId, DailyUpdateCreateRequest request) {
        List<DailyUpdateTicketRequest> lines = request.tickets();
        dailyUpdateValidator.ensureWithinLimits(lines, request.focus(), request.questions());
        dailyUpdateValidator.ensureNoDuplicateTickets(lines);

        // Resolved first: the update's tickets must be on boards of the organization it is posted in.
        UUID postingOrganizationId = dailyUpdateQueryService.resolvePostingOrganizationId(user, organizationId);
        Map<UUID, Ticket> ticketsById = dailyUpdateMapperHelper.resolveAccessibleTickets(user.getId(),
                postingOrganizationId, lines.stream().map(DailyUpdateTicketRequest::ticketId).toList());
        Set<UUID> syncTicketIds = dailyUpdateQueryService.findProgressSyncTicketIds(user, postingOrganizationId,
                lines, ticketsById);

        DailyUpdate dailyUpdate = dailyUpdateMapper.toEntity(request);
        dailyUpdateMapperHelper.setCreateRelations(request, dailyUpdate, user, ticketsById);
        dailyUpdate.setOrganizationId(postingOrganizationId);
        dailyUpdate = dailyUpdateRepository.save(dailyUpdate);

        int syncedCount = syncProgress(user, postingOrganizationId, dailyUpdate, syncTicketIds);
        if (dailyUpdate.getOrganizationId() != null) {
            postChatEntry(user, dailyUpdate);
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.DAILY_UPDATE_CREATED,
                dailyUpdate.getId(), dailyUpdate.getItems().size(), syncedCount);

        return dailyUpdateMapperHelper.toResponse(dailyUpdate, user.getId());
    }

    @Override
    @Transactional
    public DailyUpdateResponse editDailyUpdate(User user, UUID updateId, DailyUpdateUpdateRequest request) {
        DailyUpdate dailyUpdate = dailyUpdateValidator.ensureDailyUpdateVisible(
                organizationMemberQueryService.getColleagueUserIds(user.getId()), updateId);
        dailyUpdateValidator.ensureAuthor(dailyUpdate, user);
        List<DailyUpdateTicketRequest> lines = request.tickets();
        dailyUpdateValidator.ensureWithinLimits(lines, request.focus(), request.questions());
        dailyUpdateValidator.ensureNoDuplicateTickets(lines);

        UUID ticketOrganizationId = dailyUpdateMapperHelper.resolveTicketOrganizationId(
                dailyUpdate.getOrganizationId(), user.getId());
        Map<UUID, Ticket> addedTicketsById = dailyUpdateMapperHelper.resolveAccessibleTickets(user.getId(),
                ticketOrganizationId, dailyUpdateMapperHelper.findAddedTicketIds(dailyUpdate, lines));
        // Computed before the lines are applied: it compares against the stored percentages.
        Set<UUID> syncTicketIds = dailyUpdateQueryService.findEditProgressSyncTicketIds(
                user, ticketOrganizationId, dailyUpdate, lines, addedTicketsById);

        dailyUpdateMapper.updateEntity(dailyUpdate, request);
        dailyUpdateMapperHelper.setUpdateRelations(request, dailyUpdate, addedTicketsById);
        dailyUpdate.setEditedAt(Instant.now());
        dailyUpdate = dailyUpdateRepository.save(dailyUpdate);

        int syncedCount = syncProgress(user, ticketOrganizationId, dailyUpdate, syncTicketIds);
        chatMessageService.touchDailyUpdateMessage(dailyUpdate);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.DAILY_UPDATE_EDITED,
                updateId, dailyUpdate.getItems().size(), syncedCount);

        return dailyUpdateMapperHelper.toResponse(dailyUpdate, user.getId());
    }

    @Override
    @Transactional
    public void deleteDailyUpdate(User user, UUID updateId) {
        DailyUpdate dailyUpdate = dailyUpdateValidator.ensureDailyUpdateVisible(
                organizationMemberQueryService.getColleagueUserIds(user.getId()), updateId);
        dailyUpdateValidator.ensureAuthor(dailyUpdate, user);

        // Marks only the update as deleted. A JPA delete would cascade to the
        // lines, which are not soft-deletable, and remove what the author
        // reported along with the update.
        dailyUpdateRepository.deleteByIdWithoutRelations(dailyUpdate.getId());
        chatMessageService.removeDailyUpdateMessage(dailyUpdate);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.DAILY_UPDATE_DELETED,
                updateId);
    }

    /**
     * Not one transaction: the root and the reply each commit on their own, so a concurrent notice of the same
     * agent that posts the day's root first answers this one with the stored root, which a joined transaction
     * could not read after the failed insert.
     */
    @Override
    public void postAgentNotice(User agent, UUID organizationId, String ticketKey, String text, String recipientLabel,
                                Collection<UUID> recipientUserIds) {
        // Record which agent posts a notice about which ticket for whom, so a notice that never shows can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_NOTICE_POSTING,
                agent.getId(), ticketKey, recipientUserIds);
        // An agent's notices go to the Updates channel, where the team reads what happened during the day.
        UUID updatesChannelId = chatChannelQueryService.findDailyUpdateChannelId(organizationId).orElse(null);
        // Only people who can read that channel and may open Kazan are named, so one recipient who cannot never
        // costs the others their notice.
        List<UUID> recipientsWhoCanRead = findRecipientsWhoCanRead(organizationId, updatesChannelId,
                recipientUserIds);
        // A notice is posted only in an Updates channel and only for someone who can read it; the validator logs a
        // skip.
        boolean noticeToPost = dailyUpdateValidator.isAgentNoticePostable(organizationId, agent.getId(), ticketKey,
                updatesChannelId, recipientsWhoCanRead);
        // Every notice of a business day goes under one root of the agent, so the channel shows one entry per
        // agent and day.
        UUID todaysRootId = postTodaysRoot(noticeToPost, agent, organizationId, updatesChannelId);
        // The reply mentions each person who must act after the label, then names the ticket and says what happened.
        String noticeReply = buildNoticeReply(ticketKey, text, recipientLabel, recipientsWhoCanRead);
        // The notice is a reply in the thread under today's root, so the day's notices stay together.
        UUID postedNoticeId = postTheNoticeUnderTodaysRoot(todaysRootId, agent, organizationId, noticeReply);
        // Record the reply that carries the notice, none when it was skipped, and who was mentioned.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_NOTICE_POSTED,
                agent.getId(), ticketKey, postedNoticeId, recipientsWhoCanRead);
    }

    /**
     * Posts the entry of a new update to its organization's daily updates
     * channel, as the author. An organization without that channel shows no
     * card, and the update is saved all the same.
     */
    private void postChatEntry(User user, DailyUpdate dailyUpdate) {
        UUID organizationId = dailyUpdate.getOrganizationId();
        Optional<UUID> channelId = chatChannelQueryService.findDailyUpdateChannelId(organizationId);
        if (channelId.isEmpty()) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_DAILY_UPDATE_CHANNEL_ABSENT,
                    organizationId, dailyUpdate.getId());
            return;
        }
        chatMessageService.postMessage(user, organizationId,
                dailyUpdateMapper.toChatMessageCreateRequest(dailyUpdate, channelId.get()), List.of());
    }

    /**
     * The recipients who can read the Updates channel and may open Kazan, in the order given; nobody without that
     * channel. The chat refuses a mention of anyone else, so one such recipient would cost the others the notice.
     */
    private List<UUID> findRecipientsWhoCanRead(UUID organizationId, UUID updatesChannelId,
                                                Collection<UUID> recipientUserIds) {
        List<UUID> recipientsWhoCanRead = new ArrayList<>();
        // Without an Updates channel nobody can read the notice.
        if (updatesChannelId == null) {
            return recipientsWhoCanRead;
        }
        // Keep each recipient who can read the channel; the chat refuses a mention of anyone else.
        for (UUID recipientUserId : recipientUserIds) {
            if (chatChannelQueryService.canRead(organizationId, recipientUserId, updatesChannelId)) {
                recipientsWhoCanRead.add(recipientUserId);
            }
        }
        // Without a reader left, nobody's Kazan access is read.
        if (recipientsWhoCanRead.isEmpty()) {
            return recipientsWhoCanRead;
        }
        // The channel's reader check leaves out the Kazan grant, which the chat also asks of a mentioned person,
        // so keep only the readers who may open Kazan.
        recipientsWhoCanRead.retainAll(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                recipientsWhoCanRead));
        return recipientsWhoCanRead;
    }

    /**
     * The agent's root message of today, the business day, in the Updates channel; null when no notice is posted.
     * The first notice of the day posts it. The client nonce is {@link DailyUpdateConstant#AGENT_NOTICE_ROOT_NONCE}
     * of the agent and the day, the same all day, so each later notice gets the stored root back from the chat.
     */
    private UUID postTodaysRoot(boolean noticeToPost, User agent, UUID organizationId, UUID updatesChannelId) {
        // A skipped notice needs no root.
        if (!noticeToPost) {
            return null;
        }
        LocalDate today = businessCalendar.today();
        // The agent and the day name the root, so every notice of the agent today sends the same root.
        String todaysRootNonce = String.format(DailyUpdateConstant.AGENT_NOTICE_ROOT_NONCE, agent.getId(), today);
        return chatMessageService.postMessage(agent, organizationId,
                dailyUpdateMapper.toAgentNoticeRootRequest(today, todaysRootNonce, updatesChannelId), List.of()).id();
    }

    /**
     * The text of the notice's reply: on the first line the label with a mention of each recipient, written as a
     * person writes a mention in the chat, and below it the ticket's key and the text. The mentions lead, so
     * nothing in the text, such as a code block left open, can hide them.
     *
     * The text can carry what the agent's session reported, such as its link, and the key starts with a board's
     * prefix, which may hold any characters. So every {@link ChatConstant#TOKEN_START} in the key and the text
     * becomes {@link DailyUpdateConstant#AGENT_NOTICE_TOKEN_START_LOOK_ALIKE}: with no token start left, neither
     * can mention anybody beyond the recipients or refer to a ticket, which the chat would refuse the whole reply
     * for when the agent cannot open it. That holds inside code or not, and wherever the text is cut. Only the
     * text is cut, so the mentions and the key always fit in one chat message.
     */
    private String buildNoticeReply(String ticketKey, String text, String recipientLabel,
                                    List<UUID> recipientsWhoCanRead) {
        List<String> mentions = new ArrayList<>();
        // Mention each person who must act.
        for (UUID recipientUserId : recipientsWhoCanRead) {
            mentions.add(ChatConstant.TOKEN_USER_PREFIX + recipientUserId + ChatConstant.TOKEN_SUFFIX);
        }
        // The key's board prefix may hold a token start, so the key starts no token either.
        String keyWithoutTokens = ticketKey.replace(ChatConstant.TOKEN_START,
                DailyUpdateConstant.AGENT_NOTICE_TOKEN_START_LOOK_ALIKE);
        String replyBeforeTheText = String.format(DailyUpdateConstant.AGENT_NOTICE_REPLY_BEFORE_TEXT, recipientLabel,
                String.join(DailyUpdateConstant.AGENT_NOTICE_MENTION_SEPARATOR, mentions), keyWithoutTokens);
        // The text gets what the chat's limit leaves after the mentions and the key, and never less than nothing:
        // mentions that fill the limit alone are more than the chat accepts, and it refuses the reply for them.
        int roomForTheText = Math.max(0, ChatConstant.MAX_CONTENT_LENGTH - replyBeforeTheText.length()
                - DailyUpdateConstant.AGENT_NOTICE_ELLIPSIS.length());
        String textThatFits = chatTokenParser.truncate(text, roomForTheText, DailyUpdateConstant.AGENT_NOTICE_ELLIPSIS);
        // No token start is left in the text the reply carries, so nothing in it mentions anybody or refers to a
        // ticket; the look-alike is one character like the one it replaces, so the cut text still fits.
        return replyBeforeTheText + textThatFits.replace(ChatConstant.TOKEN_START,
                DailyUpdateConstant.AGENT_NOTICE_TOKEN_START_LOOK_ALIKE);
    }

    /**
     * Posts the notice as a reply under today's root, with a new client nonce per notice; null when no notice is
     * posted.
     */
    private UUID postTheNoticeUnderTodaysRoot(UUID todaysRootId, User agent, UUID organizationId,
                                              String noticeReply) {
        // Without today's root the notice was skipped, so nothing is replied.
        if (todaysRootId == null) {
            return null;
        }
        return chatThreadService.replyInThread(agent, organizationId, todaysRootId, noticeReply,
                UUID.randomUUID().toString()).id();
    }

    /**
     * Writes each eligible line's percentage to its ticket and marks the line
     * synced. A line stays marked after later edits that do not sync it. The
     * tickets were resolved in organizationId, so the write is checked there.
     *
     * @return the number of tickets synced
     */
    private int syncProgress(User user, UUID organizationId, DailyUpdate dailyUpdate, Set<UUID> syncTicketIds) {
        int syncedCount = 0;
        for (DailyUpdateTicket item : dailyUpdate.getItems()) {
            if (item.getTicketId() != null && syncTicketIds.contains(item.getTicketId())) {
                ticketService.syncTicketPercentage(user, organizationId, item.getTicketId(), item.getPercentage());
                item.setProgressSynced(true);
                syncedCount++;
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                        DailyUpdateServiceLogConstant.DAILY_UPDATE_TICKET_PROGRESS_SYNCED,
                        dailyUpdate.getId(), item.getTicketId(), item.getPercentage());
            }
        }
        return syncedCount;
    }
}
