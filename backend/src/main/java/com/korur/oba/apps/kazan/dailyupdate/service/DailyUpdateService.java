package com.korur.oba.apps.kazan.dailyupdate.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateCreateRequest;
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateUpdateRequest;
import com.korur.oba.apps.kazan.dailyupdate.dto.response.DailyUpdateResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.shrine.agent.dto.AgentWaitingItem;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write operations for daily updates.
 */
public interface DailyUpdateService {

    /**
     * Creates an update from the user's ticket lines. Every ticket must be live
     * and on a board the user is a member of. A line's percentage is written to
     * its ticket, in the same transaction, when it differs from the ticket's
     * and the user is OWNER, ADMIN or MEMBER on the ticket's board, whether or
     * not the user is an assignee.
     *
     * The update is also posted to the chat channel of one organization, in
     * the same transaction: the request's organization when given, else the
     * user's default organization when that membership is ACTIVE, else the
     * user's first ACTIVE membership by join date. A user without one gets
     * the update saved without a channel entry.
     *
     * Posting in an organization needs the
     * {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#MEMBER}
     * role there, or a higher one, as any chat write does: a GUEST, or a
     * member of a disabled organization, is refused and the update is not
     * saved.
     *
     * @param user           the author
     * @param organizationId the request's organization, already checked for
     *                       membership by the organization header filter; null when the request named none
     * @param request        the ticket lines, focus and questions
     * @return the saved update
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException
     *         when the user lacks the MEMBER role in the organization the update is posted in
     */
    DailyUpdateResponse createDailyUpdate(User user, UUID organizationId, DailyUpdateCreateRequest request);

    /**
     * Replaces the content of the user's own update. Kept lines keep their
     * snapshot without an access check, added tickets must be reachable, and
     * only added lines and lines whose percentage changes write progress back.
     * The update's channel entry is marked edited.
     */
    DailyUpdateResponse editDailyUpdate(User user, UUID updateId, DailyUpdateUpdateRequest request);

    /**
     * Soft-deletes the user's own update and its channel entry. Ticket
     * progress is not reverted.
     */
    void deleteDailyUpdate(User user, UUID updateId);

    /**
     * Records that an agent's work on a ticket moved to a phase, on the agent's daily update card of today. The
     * agent's first phase of a business day posts its card, as {@link #createDailyUpdate} posts a person's update;
     * a later phase edits the card, so the ticket's line shows the phase's percentage and note and every other line
     * stays. The card writes the percentage to the ticket as a person's update does, so the ticket shows how far
     * the agent's work is.
     *
     * A ticket the agent may not name on an update, because it is gone or on a board the agent is not a member of,
     * gets no line, and a line that already shows the phase is not written again; both are logged. The write holds
     * the agent's card lock until the transaction ends, so two phases of one agent at once post one card.
     *
     * The caller checks the agent first, as the request interceptor checks a person.
     *
     * @param agent          the agent, the author of the card
     * @param organizationId the organization of the agent and the ticket
     * @param ticketId       the ticket the agent works on
     * @param phase          where the agent's work on the ticket stands now
     */
    void recordAgentTicketPhase(User agent, UUID organizationId, UUID ticketId, AgentWorkPhase phase);

    /**
     * Posts an agent's notice about a ticket in the organization's Updates channel, in the agent's name, because
     * a ticket comment reaches nobody by itself. The notice first records the ticket's phase on the agent's card of
     * today ({@link #recordAgentTicketPhase}) and then replies in the thread under the card's channel entry, so
     * the channel shows one entry per agent and day. When the agent has no card today, because it may not name the
     * ticket, the notice replies under the agent's plain message of the day instead, so a notice is never lost
     * because of the card.
     *
     * The reply holds on its first line the label followed by a mention of each recipient, so each gets the chat's
     * mention notification, and below it the ticket's key and the text. Every user and ticket token in the key and
     * the text is written as plain text, so they mention and refer to nothing, and only the text is cut when the
     * reply would not fit in one chat message.
     *
     * Only recipients who can read the channel, have an active user account and may open Kazan are mentioned,
     * because the chat refuses a message that mentions anyone else, and one such recipient would cost the others
     * their notice. An organization without an Updates channel, or a notice none of whose recipients can read it,
     * posts no reply; each skip is logged.
     *
     * The card line, the message of the day and the reply are one transaction under the agent's card lock, so two
     * notices of one agent at once post one card or one message of the day, and a reply the chat refuses leaves no
     * card line without its notice.
     *
     * The caller checks the agent first, as the request interceptor checks a person.
     *
     * @param agent            the agent, the author of the card, the message of the day and the reply
     * @param organizationId   the organization of the agent and the ticket
     * @param ticket           the ticket the notice is about
     * @param phase            where the agent's work on the ticket stands now
     * @param text             what the recipients must know or do, with the link to act on
     * @param recipientLabel   why the recipients are named, such as "Owner"
     * @param recipientUserIds the people who must act
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when the agent cannot read the
     *         Updates channel, or the entry it replies under is deleted
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_CHAT_THREAD_CLOSED when the
     *         thread under that entry is closed
     */
    void postAgentNotice(User agent, UUID organizationId, Ticket ticket, AgentWorkPhase phase, String text,
                         String recipientLabel, Collection<UUID> recipientUserIds);

    /**
     * Purpose:
     * Posts an agent's notice about one of its duties in the organization's Updates channel, in the agent's name,
     * as a reply under the agent's card of today, or under its plain message of the day when it has no card. A duty
     * has no ticket, so the notice records no phase and writes no card line.
     *
     * Bigger picture:
     * The reply is written by the rules of {@link #postAgentNotice}, with
     * {@link com.korur.oba.apps.kazan.dailyupdate.constant.DailyUpdateConstant#AGENT_DUTY_NOTICE_SUBJECT} in the
     * place of the ticket's key: tokens in the text mention nobody. The label is written as given, so it must never
     * hold user text.
     *
     * Unlike a notice about a ticket, a notice that cannot be posted is refused and not skipped, because only the
     * caller knows what the notice is about and must learn that nobody was told. The refusal comes before anything is
     * posted. The named person must be able to read the channel, have an active user account and be allowed to open
     * Kazan.
     *
     * The reply carries
     * {@link com.korur.oba.apps.kazan.dailyupdate.constant.DailyUpdateConstant#AGENT_DUTY_NOTICE_NONCE} of the
     * notice's id, so a repeated call with the same id gets the first reply back from the chat instead of a
     * second mention.
     *
     * The caller checks the agent first, as the request interceptor checks a person.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-30
     * @param agent           the agent, the author of the message of the day and the reply
     * @param organizationId  the organization of the agent and its duty
     * @param noticeId        the one occurrence the notice is about; it gets one notice
     * @param text            what the named person must know or do, readable by the whole channel
     * @param recipientLabel  why the person is named, a constant of the caller
     * @param recipientUserId the person who must act
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DLY_STA_002 when the organization has
     *         no Updates channel or the named person cannot be mentioned there; STA_CHAT_THREAD_CLOSED when the thread
     *         under the entry it replies under is closed
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when the agent cannot read the
     *         Updates channel, or the entry it replies under is deleted
     */
    void postAgentDutyNotice(User agent, UUID organizationId, UUID noticeId, String text, String recipientLabel,
                             UUID recipientUserId);

    /**
     * Posts an agent's morning reminder of the tickets that still wait for people, as one reply under the agent's
     * card of today, or under its plain message of the day when it has no card. The reminder first records each
     * ticket's phase on the card, so the day's card lists the waiting tickets from the morning on.
     *
     * The reply holds a header and one block per ticket, each written by the rules of a notice: its label and
     * mentions on the first line, then the ticket's key and the text, every token written as plain text, only the
     * text cut. Only recipients who can read the channel, have an active user account and may open Kazan are
     * mentioned, because one such recipient would cost everyone the whole reminder, and a ticket none of whose
     * people can read the channel gets no block. The first block is always written; a later one only while it fits
     * in one chat message with the people it mentions, and a last line counts the blocks left out.
     *
     * The reply carries
     * {@link com.korur.oba.apps.kazan.dailyupdate.constant.DailyUpdateConstant#AGENT_REMINDER_NONCE} of the agent
     * and the day, so a second run of the reminder job on the same day, on this or another instance, gets the
     * first run's reply back from the chat instead of a second reminder.
     *
     * The caller checks the agent first, as the request interceptor checks a person.
     *
     * @param agent          the agent, the author of the card, the message of the day and the reply
     * @param organizationId the organization of the agent and the tickets
     * @param waitingItems   the agent's tickets that wait for people, with what each person must do; not empty
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when the agent cannot read the
     *         Updates channel, or the entry it replies under is deleted
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_CHAT_THREAD_CLOSED when the
     *         thread under that entry is closed
     */
    void postAgentReminder(User agent, UUID organizationId, List<AgentWaitingItem> waitingItems);

    /**
     * Keeps a person's reply in an agent's thread as input for the agent's next plan of one ticket, and posts the
     * agent's answer in the thread. A reply counts when it sits in a thread whose first message an agent wrote in
     * the Updates channel, a person wrote it, and it mentions that agent; any other message is skipped with a log
     * line and nothing is posted.
     *
     * The ticket is the one the reply names by key or chip, or, when the reply names none, the one the quoted
     * message of the same agent names. It counts only when the agent finds it among its assigned tickets with its
     * own rights and the person can open it as well, so a reply never steers a ticket the person cannot read.
     * Exactly one such ticket is kept through
     * {@link com.korur.oba.shrine.agent.service.AgentChatInputWriter#keep}; for none or several the agent asks for
     * one key, and a ticket the person cannot open gets the same answer as none, so the answer reveals nothing.
     *
     * The answer mentions the person and names only the ticket's key, never the reply's text. It carries
     * {@link com.korur.oba.apps.kazan.dailyupdate.constant.DailyUpdateConstant#AGENT_INPUT_ANSWER_NONCE} of the
     * reply, so a second delivery gets the first answer back. The input and the answer are one transaction.
     *
     * @param organizationId the organization of the chat
     * @param messageId      the person's reply
     * @param text           the reply as plain text, mentions as names and tickets as keys, as the push carries it
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when the reply or the thread's first
     *         message is deleted since, or the agent, its membership or its organization is gone
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException when the agent may no longer write in
     *         Kazan
     */
    void takeInputForAgent(UUID organizationId, UUID messageId, String text);

    /**
     * Removes the input an agent kept from a person's reply, because the reply was edited or deleted and the thread
     * no longer shows the words a plan would read. It calls
     * {@link com.korur.oba.shrine.agent.service.AgentChatInputWriter#forget}, which does nothing for a message that
     * gave no input, so the caller does not need to know whether it gave one.
     *
     * @param messageId the chat message that was edited or deleted
     */
    void forgetInputForAgent(UUID messageId);
}
