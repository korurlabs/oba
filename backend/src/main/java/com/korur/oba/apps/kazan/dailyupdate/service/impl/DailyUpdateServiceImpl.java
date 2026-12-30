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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.entity.ChatMessage;
import com.korur.oba.apps.chat.helper.ChatTextHelper;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatMessageQueryService;
import com.korur.oba.apps.chat.service.ChatMessageService;
import com.korur.oba.apps.chat.service.ChatThreadService;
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
import com.korur.oba.shrine.agent.service.AgentChatInputWriter;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.helper.MentionParser;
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
 * the same create and edit, and its notices about tickets and duties and its morning reminder reply under that
 * card's channel entry, or under its plain message of the day while it has no card. A person's reply in that
 * thread that mentions the agent is kept as input for the agent's next plan of one ticket, through
 * {@link AgentChatInputWriter}, and the agent answers it in the thread.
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
    private final MentionParser mentionParser;
    private final ChatTextHelper chatTextHelper;
    private final AppAccessQueryService appAccessQueryService;
    private final BusinessCalendar businessCalendar;
    private final AgentTicketReader agentTicketReader;
    private final AgentChatInputWriter agentChatInputWriter;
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
        boolean lineToWrite = dailyUpdateValidator.isAgentCardLineNeeded(organizationId, agent.getId(), ticketId,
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
        boolean noticeToPost = dailyUpdateValidator.isAgentNoticeAllowed(organizationId, agent.getId(),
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
    public void postAgentDutyNotice(User agent, UUID organizationId, UUID noticeId, String text, String recipientLabel,
                                    UUID recipientUserId) {
        // Record which agent posts which duty notice for whom, so a notice that never shows can be traced.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_DUTY_NOTICE_POSTING,
                agent.getId(), noticeId, recipientUserId);
        // The lock comes before every read, so a repeat of the notice waits and then finds the first reply.
        dailyUpdateRepository.lockAgentCard(String.format(DailyUpdateConstant.AGENT_CARD_LOCK_KEY, agent.getId()));
        // The notice goes to the Updates channel, where the agent's other notices of the day are.
        UUID updatesChannelId = chatChannelQueryService.findDailyUpdateChannelId(organizationId).orElse(null);
        // The named person counts only when they can read that channel, have an active account and may open Kazan.
        List<UUID> recipientsWhoCanRead = findRecipientsWhoCanRead(organizationId, updatesChannelId,
                List.of(recipientUserId));
        // A notice nobody would read is refused before anything is posted, so the caller learns that nobody was told.
        dailyUpdateValidator.ensureDutyNoticeCanBeSent(organizationId, noticeId, updatesChannelId,
                recipientsWhoCanRead);
        // The notice goes under the agent's card of today, else under its plain message of the day, as every notice
        // does; the check above has decided that it is posted.
        UUID todaysAgentMessageId = findOrPostTodaysAgentMessage(true, agent, organizationId, updatesChannelId,
                businessCalendar.today());
        // The reply mentions the named person after the label, then names the duty notice's subject and says
        // what happened.
        String noticeReply = buildNoticeReply(DailyUpdateConstant.AGENT_DUTY_NOTICE_SUBJECT, text, recipientLabel,
                recipientsWhoCanRead);
        // The notice's id names the nonce, so a repeated notice gets the first reply back from the chat.
        UUID postedNoticeId = replyUnderTodaysAgentMessage(todaysAgentMessageId, agent, organizationId, noticeReply,
                String.format(DailyUpdateConstant.AGENT_DUTY_NOTICE_NONCE, noticeId));
        // Record the reply that carries the notice.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_DUTY_NOTICE_POSTED,
                agent.getId(), noticeId, postedNoticeId);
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
        boolean reminderToPost = dailyUpdateValidator.isAgentNoticeAllowed(organizationId, agent.getId(),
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

    @Override
    @Transactional
    public void takeInputForAgent(UUID organizationId, UUID messageId, String text) {
        // Record which reply is read for input, so a reply the agent never answered can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_INPUT_TAKING, messageId);
        // Read the reply as the chat stores it now, with its author, its thread and the message it quotes.
        ChatMessage reply = chatChannelQueryService.getMessageEntityById(messageId);
        // The person who wrote the reply gives the input and is mentioned in the agent's answer.
        User person = reply.getAuthor();
        // Agents post their notices only in the Updates channel, so only a thread there under an agent's message is
        // an agent's thread.
        UUID agentOfTheThread = findTheAgentOfTheThread(organizationId, reply);
        // A person who writes in the agent's thread without mentioning it talks to the others in the thread.
        List<UUID> mentionedPeople = mentionParser.parse(reply.getContent()).userIds();
        // Only a person's reply that still reads as sent and mentions the agent of its thread is input for that
        // agent; the validator logs a skip.
        boolean inputForTheAgent = dailyUpdateValidator.isInputForTheAgent(reply, agentOfTheThread, mentionedPeople);
        // The answer is posted in the agent's name, so the agent must pass every check a person's post passes.
        User agent = findTheAgentWhoMayAnswer(inputForTheAgent, organizationId, agentOfTheThread);
        // A reply that names a ticket by key or chip is read itself.
        boolean replyNamesATicket = isTicketNamedIn(reply.getContent());
        // A reply that names no ticket may quote the agent's notice, which names the ticket for it.
        String textThatNamesTheTicket = findTheTextThatNamesTheTicket(inputForTheAgent, reply, replyNamesATicket,
                agentOfTheThread);
        // The tickets the text names by chip.
        List<UUID> chippedTickets = mentionParser.parse(textThatNamesTheTicket).entityIdsOf(MentionEntityType.TICKET);
        // The tickets the text names by typed key, outside code.
        List<String> typedTicketKeys = selectTicketKeysTypedIn(textThatNamesTheTicket);
        // The person's own rights: a reply never steers a ticket its author cannot read.
        List<Ticket> ticketsThePersonCanOpen = findNamedTicketsOpenableBy(inputForTheAgent, person.getId(),
                organizationId, chippedTickets, typedTicketKeys);
        // The agent's own rights: input is only ever for a ticket the agent can open.
        List<Ticket> ticketsTheAgentCanOpen = findNamedTicketsOpenableBy(inputForTheAgent, agentOfTheThread,
                organizationId, chippedTickets, typedTicketKeys);
        // Input is only ever for the agent's own work on a ticket the person can open too; any other ticket counts
        // as no ticket, so the answer tells nothing about it.
        List<Ticket> agentTicketsThePersonCanOpen = selectAgentTicketsThePersonCanOpen(organizationId,
                agentOfTheThread, ticketsThePersonCanOpen, ticketsTheAgentCanOpen);
        // Exactly one ticket keeps the reply; none or several keep nothing, and the agent asks for one key.
        keepTheInputForItsTicket(person, organizationId, messageId, text, agentTicketsThePersonCanOpen);
        // The answer mentions the person and names only the key, never the reply's words.
        String answer = buildTheAnswer(person, agentTicketsThePersonCanOpen);
        // The answer goes in the agent's thread; its nonce makes a second delivery of the reply a no-op.
        UUID answerId = answerInTheAgentsThread(inputForTheAgent, agent, organizationId, reply, answer);
        // Record the answer, none when the reply was skipped, and how many of the agent's tickets the reply named.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_INPUT_ANSWERED,
                messageId, agentOfTheThread, agentTicketsThePersonCanOpen.size(), answerId);
    }

    @Override
    @Transactional
    public void forgetInputForAgent(UUID messageId) {
        // Record which changed message is checked for input, so an input that stayed can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_INPUT_FORGETTING,
                messageId);
        // The writer removes the message's input when it gave one, and logs whether it did.
        agentChatInputWriter.forget(messageId);
        // Record that no input of the message is left for a plan to read.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DailyUpdateServiceLogConstant.AGENT_INPUT_FORGOTTEN,
                messageId);
    }

    /**
     * The agent who wrote the message a reply's thread hangs under, when that thread is in the organization's
     * Updates channel; null for a reply by an agent, a channel message, a thread of another channel, or a thread
     * under a person's message. Agents post their notices only in the Updates channel, so no other thread is an
     * agent's.
     */
    private UUID findTheAgentOfTheThread(UUID organizationId, ChatMessage reply) {
        // An agent's own reply is never input and a channel message sits in no thread, so neither looks further.
        if (reply.getAuthor().getKind() == UserKind.AGENT || reply.getThread() == null) {
            return null;
        }
        UUID updatesChannelId = chatChannelQueryService.findDailyUpdateChannelId(organizationId).orElse(null);
        // A thread of any other channel is not where an agent posts.
        if (!reply.getChannelId().equals(updatesChannelId)) {
            return null;
        }
        User threadStarter = chatChannelQueryService.getMessageEntityById(reply.getThread().getRootMessageId())
                .getAuthor();
        // Only a thread under an agent's message is that agent's thread.
        if (threadStarter.getKind() == UserKind.AGENT) {
            return threadStarter.getId();
        }
        return null;
    }

    /**
     * The agent who answers the reply, once it passed every check a person's post passes; null when the reply is
     * no input, so a skipped reply never checks or names an agent.
     */
    private User findTheAgentWhoMayAnswer(boolean inputForTheAgent, UUID organizationId, UUID agentOfTheThread) {
        // A skipped reply gets no answer, so its thread's agent is not checked.
        if (!inputForTheAgent) {
            return null;
        }
        return dailyUpdateValidator.ensureAgentMayPost(organizationId, agentOfTheThread);
    }

    /**
     * Whether a text names a ticket by chip or by typed key, outside code.
     */
    private boolean isTicketNamedIn(String content) {
        return !mentionParser.parse(content).entityIdsOf(MentionEntityType.TICKET).isEmpty()
                || !chatTextHelper.extractTicketKeys(content).isEmpty();
    }

    /**
     * The text whose tickets the input is for: the reply when it names a ticket by key or chip, else the quoted
     * message when the same agent wrote it, such as the notice the person answers; the reply otherwise, and always
     * for a reply that is no input.
     */
    private String findTheTextThatNamesTheTicket(boolean inputForTheAgent, ChatMessage reply,
                                                 boolean replyNamesATicket, UUID agentOfTheThread) {
        // A skipped reply, a reply that names a ticket, or one that quotes nothing, is read itself.
        if (!inputForTheAgent || replyNamesATicket || reply.getReplyToMessageId() == null) {
            return reply.getContent();
        }
        ChatMessage quoted = chatChannelQueryService.getMessageEntityById(reply.getReplyToMessageId());
        // Only the agent's own message names its ticket for it; a person's quoted words are not read.
        if (agentOfTheThread.equals(quoted.getAuthor().getId())) {
            return quoted.getContent();
        }
        return reply.getContent();
    }

    /**
     * The ticket keys typed in a text, outside code, in upper case as keys are stored.
     */
    private List<String> selectTicketKeysTypedIn(String text) {
        List<String> typedTicketKeys = new ArrayList<>();
        // Keys are stored in upper case and matched exactly, as the chat reads them.
        for (String typedKey : chatTextHelper.extractTicketKeys(text)) {
            typedTicketKeys.add(chatTextHelper.normalizeTicketKey(typedKey));
        }
        return typedTicketKeys;
    }

    /**
     * The named tickets a user can open: the chips, then the typed keys; none for a reply that is no input, so a
     * skipped reply looks up no ticket.
     */
    private List<Ticket> findNamedTicketsOpenableBy(boolean inputForTheAgent, UUID userId, UUID organizationId,
                                                    List<UUID> chippedTickets, List<String> typedTicketKeys) {
        // A skipped reply names no ticket for the agent.
        if (!inputForTheAgent) {
            return List.of();
        }
        List<Ticket> tickets = new ArrayList<>(ticketQueryService.getAccessibleTickets(userId, organizationId,
                chippedTickets));
        tickets.addAll(ticketQueryService.getAccessibleTicketsByKeys(userId, organizationId, typedTicketKeys));
        return tickets;
    }

    /**
     * The tickets the agent can open that the person can open as well and that are assigned to the agent, each once
     * in the order found. A ticket the person cannot open is left out, so it counts as no ticket and the answer
     * tells nothing about it.
     */
    private List<Ticket> selectAgentTicketsThePersonCanOpen(UUID organizationId, UUID agentOfTheThread,
                                                            List<Ticket> ticketsThePersonCanOpen,
                                                            List<Ticket> ticketsTheAgentCanOpen) {
        Set<UUID> ticketIdsThePersonCanOpen = new HashSet<>();
        // Note every ticket the person can open.
        for (Ticket ticket : ticketsThePersonCanOpen) {
            ticketIdsThePersonCanOpen.add(ticket.getId());
        }
        Map<UUID, Ticket> agentTicketsById = new LinkedHashMap<>();
        // Keep a ticket of the agent only when the person can open it too and the agent works on it.
        for (Ticket ticket : ticketsTheAgentCanOpen) {
            if (ticketIdsThePersonCanOpen.contains(ticket.getId())
                    && agentTicketReader.isAgentAssigned(organizationId, ticket.getId(), agentOfTheThread)) {
                agentTicketsById.put(ticket.getId(), ticket);
            }
        }
        return List.copyOf(agentTicketsById.values());
    }

    /**
     * Keeps the reply as input for the agent's next plan of a ticket when the reply names exactly one of the agent's
     * tickets that the person can open; none or several keep nothing.
     */
    private void keepTheInputForItsTicket(User person, UUID organizationId, UUID messageId, String text,
                                          List<Ticket> agentTicketsThePersonCanOpen) {
        // Only one ticket tells which plan the reply is for.
        if (agentTicketsThePersonCanOpen.size() == 1) {
            // A chip renders as key and title, so the plain text can outgrow the message; an input holds at most
            // what one chat message holds.
            agentChatInputWriter.keep(person, organizationId, agentTicketsThePersonCanOpen.getFirst().getId(),
                    messageId, chatTextHelper.truncate(text,
                            ChatConstant.MAX_CONTENT_LENGTH - DailyUpdateConstant.AGENT_NOTICE_ELLIPSIS.length(),
                            DailyUpdateConstant.AGENT_NOTICE_ELLIPSIS));
        }
    }

    /**
     * The agent's answer to the person: it mentions the person and names the one ticket the reply is kept for, or
     * asks for one key when the reply names none or several of the agent's tickets. It never repeats the reply.
     */
    private String buildTheAnswer(User person, List<Ticket> agentTicketsThePersonCanOpen) {
        String personMention = ChatConstant.TOKEN_USER_PREFIX + person.getId() + ChatConstant.TOKEN_SUFFIX;
        // No ticket: the answer asks for a key the person can open, and tells nothing about a ticket they cannot.
        if (agentTicketsThePersonCanOpen.isEmpty()) {
            return String.format(DailyUpdateConstant.AGENT_INPUT_NO_TICKET, personMention);
        }
        // Several tickets: the answer asks for one key without listing them.
        if (agentTicketsThePersonCanOpen.size() > 1) {
            return String.format(DailyUpdateConstant.AGENT_INPUT_SEVERAL_TICKETS, personMention);
        }
        // The key's board prefix may hold a token start, so the key starts no token, as in a notice.
        String keyWithoutTokens = agentTicketsThePersonCanOpen.getFirst().getKey()
                .replace(ChatConstant.TOKEN_START, DailyUpdateConstant.AGENT_NOTICE_SAFE_LESS_THAN_SIGN);
        return String.format(DailyUpdateConstant.AGENT_INPUT_KEPT, personMention, keyWithoutTokens);
    }

    /**
     * Posts the agent's answer in the reply's thread, with a nonce of the reply, so a second delivery of the same
     * reply posts nothing new; null when the reply is no input.
     */
    private UUID answerInTheAgentsThread(boolean inputForTheAgent, User agent, UUID organizationId, ChatMessage reply,
                                         String answer) {
        // A skipped reply gets no answer.
        if (!inputForTheAgent) {
            return null;
        }
        return chatThreadService.replyInThread(agent, organizationId, reply.getThread().getRootMessageId(), answer,
                String.format(DailyUpdateConstant.AGENT_INPUT_ANSWER_NONCE, reply.getId())).id();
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
     * person writes a mention in the chat, and below it the notice's subject and the text. The subject is the
     * ticket's key, or {@link DailyUpdateConstant#AGENT_DUTY_NOTICE_SUBJECT} for a duty, which has no ticket. The
     * mentions lead, so nothing in the text, such as a code block left open, can hide them.
     *
     * The text can carry what the agent's session reported, such as its link, and a ticket's key starts with a board's
     * prefix, which may hold any characters. So every {@link ChatConstant#TOKEN_START} in the subject and the text
     * becomes {@link DailyUpdateConstant#AGENT_NOTICE_SAFE_LESS_THAN_SIGN}: with no token start left, neither
     * can mention anybody beyond the recipients or refer to a ticket, which the chat would refuse the whole reply
     * for when the agent cannot open it. That holds inside code or not, and wherever the text is cut. Only the
     * text is cut, so the mentions and the subject always fit in one chat message. The label is written as given.
     */
    private String buildNoticeReply(String noticeSubject, String text, String recipientLabel,
                                    List<UUID> recipientsWhoCanRead) {
        List<String> mentions = new ArrayList<>();
        // Mention each person who must act.
        for (UUID recipientUserId : recipientsWhoCanRead) {
            mentions.add(ChatConstant.TOKEN_USER_PREFIX + recipientUserId + ChatConstant.TOKEN_SUFFIX);
        }
        // A ticket key's board prefix may hold a token start, so the subject starts no token either.
        String subjectWithoutTokens = noticeSubject.replace(ChatConstant.TOKEN_START,
                DailyUpdateConstant.AGENT_NOTICE_SAFE_LESS_THAN_SIGN);
        String replyBeforeTheText = String.format(DailyUpdateConstant.AGENT_NOTICE_PEOPLE_AND_TICKET_LINES,
                recipientLabel, String.join(DailyUpdateConstant.AGENT_NOTICE_MENTION_SEPARATOR, mentions),
                subjectWithoutTokens);
        // The text gets what the chat's limit leaves after the mentions and the subject, and never less than nothing:
        // mentions that fill the limit alone are more than the chat accepts, and it refuses the reply for them.
        int roomForTheText = Math.max(0, ChatConstant.MAX_CONTENT_LENGTH - replyBeforeTheText.length()
                - DailyUpdateConstant.AGENT_NOTICE_ELLIPSIS.length());
        String textThatFits = chatTextHelper.truncate(text, roomForTheText, DailyUpdateConstant.AGENT_NOTICE_ELLIPSIS);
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
            String textThatFits = chatTextHelper.truncate(waitingItem.text(), Math.max(0, roomForTheText),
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
