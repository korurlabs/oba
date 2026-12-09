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
import java.util.HashSet;
import java.util.LinkedHashSet;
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
import com.korur.oba.apps.kazan.chat.service.ChatMessageQueryService;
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
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.agent.dto.AgentWaitingItem;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberSummaryProjection;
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
 *
 * An agent posts no update itself: its runs write its daily update card, one per agent and business day, through
 * the same create and edit, and its notices and morning reminder reply under that card's channel entry.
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
    private final TicketQueryService ticketQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final ChatMessageService chatMessageService;
    private final ChatMessageQueryService chatMessageQueryService;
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

    @Override
    @Transactional
    public void recordAgentTicketPhase(User agent, UUID organizationId, UUID ticketId, AgentWorkPhase phase) {
        // Record which agent's work on which ticket reached which phase, so a card line that never shows can be
        // traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_CARD_PHASE_RECORDING,
                agent.getId(), ticketId, phase);
        // One agent's card writes wait for each other until the transaction ends, so two at once post one card.
        dailyUpdateRepository.lockAgentCard(String.format(DailyUpdateConstant.AGENT_CARD_LOCK_KEY, agent.getId()));
        // The agent's card of today is its first update since the business day began.
        DailyUpdate todaysCard = dailyUpdateRepository
                .findFirstByAuthor_IdAndOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(agent.getId(),
                        organizationId, businessCalendar.startOfDay(businessCalendar.today()))
                .orElse(null);
        // An update names only tickets on boards its author is a member of, which an assignment alone does not give.
        List<Ticket> ticketsTheAgentMayName = ticketQueryService.getAccessibleTickets(agent.getId(), organizationId,
                List.of(ticketId));
        // A line is written only for a ticket the agent may name, on a card with room, when the line shows another
        // phase; the validator logs a skip.
        boolean lineToWrite = dailyUpdateValidator.shouldWriteAgentCardLine(organizationId, agent.getId(), ticketId,
                phase, ticketsTheAgentMayName, todaysCard);
        // The day's first line posts the card; a later one edits it, as a person's own update is posted and edited.
        UUID writtenCardId = writeTheCardLine(lineToWrite, agent, organizationId, ticketId, phase, todaysCard);
        // Record the card the line went to, none when it was skipped.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_CARD_PHASE_RECORDED,
                agent.getId(), ticketId, phase, writtenCardId);
    }

    @Override
    @Transactional
    public void postAgentNotice(User agent, UUID organizationId, Ticket ticket, AgentWorkPhase phase, String text,
                                String recipientLabel, Collection<UUID> recipientUserIds) {
        // Record which agent posts a notice about which ticket for whom, so a notice that never shows can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_NOTICE_POSTING,
                agent.getId(), ticket.getKey(), recipientUserIds);
        // The card line, the message of the day and the reply wait for the agent's other card writes, so two
        // notices at once post one card or one message of the day.
        dailyUpdateRepository.lockAgentCard(String.format(DailyUpdateConstant.AGENT_CARD_LOCK_KEY, agent.getId()));
        // The card shows where the agent's work on the ticket stands before the notice says who must act on it.
        recordAgentTicketPhase(agent, organizationId, ticket.getId(), phase);
        // An agent's notices go to the Updates channel, where the team reads what happened during the day.
        UUID updatesChannelId = chatChannelQueryService.findDailyUpdateChannelId(organizationId).orElse(null);
        // Only people who can read that channel, have an active account and may open Kazan are named, so one
        // recipient who cannot never costs the others their notice.
        List<UUID> recipientsWhoCanRead = findRecipientsWhoCanRead(organizationId, updatesChannelId,
                recipientUserIds);
        // A notice is posted only in an Updates channel and only for someone who can read it; the validator logs a
        // skip.
        boolean noticeToPost = dailyUpdateValidator.shouldPostAgentNotice(organizationId, agent.getId(),
                ticket.getKey(), updatesChannelId, recipientsWhoCanRead);
        // Every notice of a business day goes under the agent's card of that day, else under its plain message of
        // the day, so the channel shows one entry per agent and day.
        UUID todaysAgentMessageId = findOrPostTodaysAgentMessage(noticeToPost, agent, organizationId, updatesChannelId,
                businessCalendar.today());
        // The reply mentions each person who must act after the label, then names the ticket and says what happened.
        String noticeReply = buildNoticeReply(ticket.getKey(), text, recipientLabel, recipientsWhoCanRead);
        // The notice is a reply in the thread under the agent's message of the day, with a nonce of its own, so
        // each notice shows.
        UUID postedNoticeId = replyUnderTodaysAgentMessage(todaysAgentMessageId, agent, organizationId, noticeReply,
                UUID.randomUUID().toString());
        // Record the reply that carries the notice, none when it was skipped, and who was mentioned.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_NOTICE_POSTED,
                agent.getId(), ticket.getKey(), postedNoticeId, recipientsWhoCanRead);
    }

    @Override
    @Transactional
    public void postAgentReminder(User agent, UUID organizationId, List<AgentWaitingItem> waitingItems) {
        // The waiting tickets' keys name the reminder in the logs and in a skip.
        List<String> waitingTicketKeys = selectWaitingTicketKeys(waitingItems);
        // Record which agent reminds people of which tickets, so a reminder that never shows can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_REMINDER_POSTING,
                agent.getId(), waitingTicketKeys);
        // The card lines, the message of the day and the reply wait for the agent's other card writes, so a second
        // run of the reminder job finds the first run's reply.
        dailyUpdateRepository.lockAgentCard(String.format(DailyUpdateConstant.AGENT_CARD_LOCK_KEY, agent.getId()));
        // The day's card lists each waiting ticket from the morning on, with where the agent's work on it stands.
        recordEachWaitingPhase(agent, organizationId, waitingItems);
        // The reminder goes to the Updates channel, where the agent's notices of the day are.
        UUID updatesChannelId = chatChannelQueryService.findDailyUpdateChannelId(organizationId).orElse(null);
        // Each person a waiting ticket names is named once, however many tickets wait for them.
        Set<UUID> everyRecipient = selectEveryRecipient(waitingItems);
        // Only people who can read that channel, have an active account and may open Kazan are named, as in a
        // notice.
        List<UUID> recipientsWhoCanRead = findRecipientsWhoCanRead(organizationId, updatesChannelId, everyRecipient);
        // A reminder is posted only in an Updates channel and only for someone who can read it; the validator logs a
        // skip.
        boolean reminderToPost = dailyUpdateValidator.shouldPostAgentNotice(organizationId, agent.getId(),
                waitingTicketKeys.toString(), updatesChannelId, recipientsWhoCanRead);
        // The business day names the message of the day and the reply's nonce alike.
        LocalDate today = businessCalendar.today();
        // The reminder goes under the agent's card of today, else under its plain message of the day, as the day's
        // notices do.
        UUID todaysAgentMessageId = findOrPostTodaysAgentMessage(reminderToPost, agent, organizationId,
                updatesChannelId, today);
        // One block per waiting ticket, each written as a notice is, as many as one chat message holds.
        String reminderReply = buildReminderReply(waitingItems, recipientsWhoCanRead);
        // The nonce is the same all day, so a second run of the job gets the first run's reply back from the chat.
        UUID postedReminderId = replyUnderTodaysAgentMessage(todaysAgentMessageId, agent, organizationId, reminderReply,
                String.format(DailyUpdateConstant.AGENT_REMINDER_NONCE, agent.getId(), today));
        // Record the reply that carries the reminder, none when it was skipped, and who was mentioned.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_REMINDER_POSTED,
                agent.getId(), waitingTicketKeys, postedReminderId, recipientsWhoCanRead);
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
     * The recipients who can read the Updates channel, have an active user account and may open Kazan, in the
     * order given; nobody without that channel. The chat refuses a message that mentions anyone else, and a
     * reminder puts every waiting ticket in one message, so one such recipient would cost the others the whole
     * notice or reminder.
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
        // Without a reader left, nobody's account or Kazan access is read.
        if (recipientsWhoCanRead.isEmpty()) {
            return recipientsWhoCanRead;
        }
        Set<UUID> peopleWithAnActiveAccount = new HashSet<>();
        // The channel's reader check leaves out the account status, which the chat also asks of a mentioned person,
        // so note the members whose account is active, from the same list the chat reads.
        for (OrganizationMemberSummaryProjection activeMember
                : organizationMemberQueryService.listActiveMemberSummaries(organizationId, Instant.now())) {
            peopleWithAnActiveAccount.add(activeMember.getUserId());
        }
        // Keep only the readers whose account is active, so a disabled or not yet onboarded account is not named.
        recipientsWhoCanRead.retainAll(peopleWithAnActiveAccount);
        // The channel's reader check leaves out the Kazan grant, which the chat also asks of a mentioned person,
        // so keep only the readers who may open Kazan.
        recipientsWhoCanRead.retainAll(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                recipientsWhoCanRead));
        return recipientsWhoCanRead;
    }

    /**
     * Posts the agent's card with the ticket's line, or edits today's card so the line shows the phase; null when
     * no line is written. Both go through the create and edit of a person's update, with their limits, progress
     * write-back and channel entry.
     */
    private UUID writeTheCardLine(boolean lineToWrite, User agent, UUID organizationId, UUID ticketId,
                                  AgentWorkPhase phase, DailyUpdate todaysCard) {
        // A skipped line writes nothing.
        if (!lineToWrite) {
            return null;
        }
        // The day's first line posts the card, with its entry in the Updates channel.
        if (todaysCard == null) {
            return createDailyUpdate(agent, organizationId, dailyUpdateMapper.toAgentCardCreateRequest(
                    dailyUpdateMapperHelper.buildAgentCardLines(List.of(), ticketId, phase))).id();
        }
        // A later line edits the card, and every other line stays as it is.
        return editDailyUpdate(agent, todaysCard.getId(), dailyUpdateMapper.toAgentCardUpdateRequest(
                dailyUpdateMapperHelper.buildAgentCardLines(todaysCard.getItems(), ticketId, phase))).id();
    }

    /**
     * Records each waiting ticket's phase on the agent's card of today.
     */
    private void recordEachWaitingPhase(User agent, UUID organizationId, List<AgentWaitingItem> waitingItems) {
        // Each waiting ticket gets its line, or keeps it when it already shows the phase.
        for (AgentWaitingItem waitingItem : waitingItems) {
            recordAgentTicketPhase(agent, organizationId, waitingItem.ticketId(), waitingItem.phase());
        }
    }

    /**
     * Finds or posts the agent's message of the day, the message its notices and reminder of a business day reply
     * under; null when nothing is posted. It is the channel entry of the agent's card of the day. While the agent
     * has no card, or its entry is gone, it posts the agent's plain message of the day: the client nonce is
     * {@link DailyUpdateConstant#AGENT_DAY_MESSAGE_NONCE} of the agent and the day, the same all day, so every later
     * post gets the stored message back from the chat.
     */
    private UUID findOrPostTodaysAgentMessage(boolean replyToPost, User agent, UUID organizationId,
                                              UUID updatesChannelId, LocalDate today) {
        // A skipped reply needs no message of the day.
        if (!replyToPost) {
            return null;
        }
        DailyUpdate todaysCard = dailyUpdateRepository
                .findFirstByAuthor_IdAndOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(agent.getId(),
                        organizationId, businessCalendar.startOfDay(today))
                .orElse(null);
        UUID cardEntryId = null;
        // The card of the day carries the day's replies under its channel entry.
        if (todaysCard != null) {
            cardEntryId = chatMessageQueryService.findDailyUpdateEntryId(todaysCard.getId()).orElse(null);
        }
        // The card's live entry is the agent's message of the day, so the replies read as one entry with the card.
        if (cardEntryId != null) {
            return cardEntryId;
        }
        // Without a card entry the plain message of the day gathers the replies, so a notice is never lost because
        // of the card. The agent and the day name the plain message, so every reply of the agent today sends the
        // same one.
        String todaysAgentMessageNonce = String.format(DailyUpdateConstant.AGENT_DAY_MESSAGE_NONCE, agent.getId(),
                today);
        return chatMessageService.postMessage(agent, organizationId,
                dailyUpdateMapper.toAgentDayMessageRequest(today, todaysAgentMessageNonce, updatesChannelId),
                List.of()).id();
    }

    /**
     * The text of the notice's reply: on the first line the label with a mention of each recipient, written as a
     * person writes a mention in the chat, and below it the ticket's key and the text. The mentions lead, so
     * nothing in the text, such as a code block left open, can hide them.
     *
     * The text can carry what the agent's session reported, such as its link, and the key starts with a board's
     * prefix, which may hold any characters. So every {@link ChatConstant#TOKEN_START} in the key and the text
     * becomes {@link DailyUpdateConstant#AGENT_NOTICE_SAFE_LESS_THAN_SIGN}: with no token start left, neither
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
                DailyUpdateConstant.AGENT_NOTICE_SAFE_LESS_THAN_SIGN);
        String replyBeforeTheText = String.format(DailyUpdateConstant.AGENT_NOTICE_PEOPLE_AND_TICKET_LINES,
                recipientLabel, String.join(DailyUpdateConstant.AGENT_NOTICE_MENTION_SEPARATOR, mentions),
                keyWithoutTokens);
        // The text gets what the chat's limit leaves after the mentions and the key, and never less than nothing:
        // mentions that fill the limit alone are more than the chat accepts, and it refuses the reply for them.
        int roomForTheText = Math.max(0, ChatConstant.MAX_CONTENT_LENGTH - replyBeforeTheText.length()
                - DailyUpdateConstant.AGENT_NOTICE_ELLIPSIS.length());
        String textThatFits = chatTokenParser.truncate(text, roomForTheText, DailyUpdateConstant.AGENT_NOTICE_ELLIPSIS);
        // No token start is left in the text the reply carries, so nothing in it mentions anybody or refers to a
        // ticket; the look-alike is one character like the one it replaces, so the cut text still fits.
        return replyBeforeTheText + textThatFits.replace(ChatConstant.TOKEN_START,
                DailyUpdateConstant.AGENT_NOTICE_SAFE_LESS_THAN_SIGN);
    }

    /**
     * The text of the reminder's reply: the header, then one block per waiting ticket, each written as a notice's
     * reply is: the label with a mention of each of the ticket's people who can read the channel, then the
     * ticket's key and the text, with every {@link ChatConstant#TOKEN_START} in the key and the text replaced by
     * {@link DailyUpdateConstant#AGENT_NOTICE_SAFE_LESS_THAN_SIGN} and only the text cut. A ticket none of whose
     * people can read the channel gets no block.
     *
     * The first block is always written, as a notice is. A later block is written only while its part before the
     * text fits in what the chat accepts and the people the reply mentions stay within
     * {@link ChatConstant#MAX_USER_MENTIONS}, because the chat refuses the whole reply over either limit; the last
     * line counts the blocks left out. Room for that line is kept for every block, so it always fits.
     */
    private String buildReminderReply(List<AgentWaitingItem> waitingItems, List<UUID> recipientsWhoCanRead) {
        StringBuilder reminderReply = new StringBuilder(DailyUpdateConstant.AGENT_REMINDER_HEADER);
        Set<UUID> mentionedUserIds = new HashSet<>();
        int blocksLeftOut = 0;
        int roomForTheLastLine = DailyUpdateConstant.AGENT_REMINDER_BLOCK_SEPARATOR.length()
                + String.format(DailyUpdateConstant.AGENT_REMINDER_TICKETS_LEFT_OUT, waitingItems.size()).length();
        // Write a block for each ticket that waits for people.
        for (AgentWaitingItem waitingItem : waitingItems) {
            List<UUID> blockRecipients = new ArrayList<>();
            List<String> mentions = new ArrayList<>();
            // Mention each of the ticket's people who can read the channel, in the order of all the reminder's
            // readers.
            for (UUID recipientUserId : recipientsWhoCanRead) {
                if (waitingItem.recipientUserIds().contains(recipientUserId)) {
                    blockRecipients.add(recipientUserId);
                    mentions.add(ChatConstant.TOKEN_USER_PREFIX + recipientUserId + ChatConstant.TOKEN_SUFFIX);
                }
            }
            // A block that names nobody who can read it tells nobody.
            if (mentions.isEmpty()) {
                continue;
            }
            // The key's board prefix may hold a token start, so the key starts no token either.
            String keyWithoutTokens = waitingItem.ticketKey().replace(ChatConstant.TOKEN_START,
                    DailyUpdateConstant.AGENT_NOTICE_SAFE_LESS_THAN_SIGN);
            String blockBeforeTheText = String.format(DailyUpdateConstant.AGENT_NOTICE_PEOPLE_AND_TICKET_LINES,
                    waitingItem.recipientLabel(), String.join(DailyUpdateConstant.AGENT_NOTICE_MENTION_SEPARATOR,
                            mentions), keyWithoutTokens);
            Set<UUID> mentionedWithTheBlock = new HashSet<>(mentionedUserIds);
            mentionedWithTheBlock.addAll(blockRecipients);
            int roomForTheText = ChatConstant.MAX_CONTENT_LENGTH - reminderReply.length()
                    - DailyUpdateConstant.AGENT_REMINDER_BLOCK_SEPARATOR.length() - blockBeforeTheText.length()
                    - DailyUpdateConstant.AGENT_NOTICE_ELLIPSIS.length() - roomForTheLastLine;
            // After the first block, a block that does not fit, or mentions more people than the chat accepts, is
            // counted in the last line instead.
            if (!mentionedUserIds.isEmpty()
                    && (roomForTheText < 0 || mentionedWithTheBlock.size() > ChatConstant.MAX_USER_MENTIONS)) {
                blocksLeftOut++;
                continue;
            }
            String textThatFits = chatTokenParser.truncate(waitingItem.text(), Math.max(0, roomForTheText),
                    DailyUpdateConstant.AGENT_NOTICE_ELLIPSIS);
            reminderReply.append(DailyUpdateConstant.AGENT_REMINDER_BLOCK_SEPARATOR).append(blockBeforeTheText)
                    .append(textThatFits.replace(ChatConstant.TOKEN_START,
                            DailyUpdateConstant.AGENT_NOTICE_SAFE_LESS_THAN_SIGN));
            mentionedUserIds.addAll(blockRecipients);
        }
        // The last line says how many waiting tickets the reply could not hold.
        if (blocksLeftOut > 0) {
            reminderReply.append(DailyUpdateConstant.AGENT_REMINDER_BLOCK_SEPARATOR)
                    .append(String.format(DailyUpdateConstant.AGENT_REMINDER_TICKETS_LEFT_OUT, blocksLeftOut));
        }
        return reminderReply.toString();
    }

    /**
     * Posts a notice or reminder as a reply under the agent's message of the day, with the given client nonce;
     * null when nothing is posted.
     */
    private UUID replyUnderTodaysAgentMessage(UUID todaysAgentMessageId, User agent, UUID organizationId,
                                              String reply, String clientNonce) {
        // Without a message of the day the reply was skipped, so nothing is replied.
        if (todaysAgentMessageId == null) {
            return null;
        }
        return chatThreadService.replyInThread(agent, organizationId, todaysAgentMessageId, reply, clientNonce).id();
    }

    /**
     * The keys of the waiting tickets, for the logs.
     */
    private static List<String> selectWaitingTicketKeys(List<AgentWaitingItem> waitingItems) {
        List<String> waitingTicketKeys = new ArrayList<>();
        // Take each waiting ticket's key in the reminder's order.
        for (AgentWaitingItem waitingItem : waitingItems) {
            waitingTicketKeys.add(waitingItem.ticketKey());
        }
        return waitingTicketKeys;
    }

    /**
     * Every person a waiting ticket names, each once, in the order of the tickets.
     */
    private static Set<UUID> selectEveryRecipient(List<AgentWaitingItem> waitingItems) {
        Set<UUID> everyRecipient = new LinkedHashSet<>();
        // Gather the people of each waiting ticket.
        for (AgentWaitingItem waitingItem : waitingItems) {
            everyRecipient.addAll(waitingItem.recipientUserIds());
        }
        return everyRecipient;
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
