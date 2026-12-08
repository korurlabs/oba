package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.ticket.constant.listener.AgentTicketNoticeListenerLogConstant.*;

import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.dto.request.ChatDirectOpenRequest;
import com.korur.oba.apps.kazan.chat.dto.request.ChatMessageCreateRequest;
import com.korur.oba.apps.kazan.chat.dto.response.ChatDirectConversationResponse;
import com.korur.oba.apps.kazan.chat.dto.response.ChatUserResponse;
import com.korur.oba.apps.kazan.chat.helper.ChatTokenParser;
import com.korur.oba.apps.kazan.chat.mapper.ChatMessageMapperHelper;
import com.korur.oba.apps.kazan.chat.service.ChatDirectService;
import com.korur.oba.apps.kazan.chat.service.ChatMessageService;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.agent.event.AgentTicketNoticeRequestedEvent;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;

/**
 * Sends the direct messages an agent owes the people who must act on its ticket, in the agent's own name. A
 * ticket comment reaches nobody by itself, so agent work and the comment service publish an
 * {@link AgentTicketNoticeRequestedEvent} when a person must act, and each recipient gets one message: the
 * ticket's key, the notice, and a closing line that says nobody watches the conversation.
 *
 * The messages go through {@link ChatDirectService#openDirect} and {@link ChatMessageService#postServerMessage},
 * with every check those make of a person's message except the per-sender send rate: the server, not the agent's
 * client, chooses the recipients, and one notice may go to more people than the send rate allows in its window.
 * The server sends them, so no request passes
 * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}: the agent is checked first, as
 * that interceptor checks a person, and an agent that is gone or may no longer write in Kazan sends nothing.
 *
 * It runs after the publishing change commits and on the routine executor, as the other listeners of agent
 * work do, so a rolled-back change sends nothing and a message that cannot be sent never undoes the change. A
 * ticket deleted since sends nothing; a recipient who may not get a direct message, or whose conversation with
 * the agent is gone, is skipped and the others still get theirs. Each skip is logged at warn.
 *
 * Any other error leaves the listener. Spring's handler for an async method that returns nothing,
 * {@link org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler}, logs it at error with its
 * stack trace; the committed change is not undone and the ticket comment stays.
 */
@Component
@RequiredArgsConstructor
public class AgentTicketNoticeListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentTicketNoticeListener.class);

    private final UserQueryService userQueryService;
    private final OrganizationAccessService organizationAccessService;
    private final TicketQueryService ticketQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final ChatTokenParser chatTokenParser;
    private final ChatMessageMapperHelper chatMessageMapperHelper;
    private final ChatDirectService chatDirectService;
    private final ChatMessageService chatMessageService;
    private final LoggingService loggingService;

    /**
     * Sends each recipient the notice in a direct message from the agent. An agent that is gone or may no
     * longer write in Kazan, and a ticket deleted since, are skipped: logged at warn, with nothing sent. Any
     * other error leaves the listener, Spring's async handler logs it at error, and the committed change is not
     * undone.
     *
     * @param event the committed notice of an agent's ticket
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAgentTicketNoticeRequested(AgentTicketNoticeRequestedEvent event) {
        try {
            // Record which agent tells whom about which ticket, so a message that never arrived can be traced.
            loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_NOTICE_SENDING, event.ticketId(),
                    event.agentUserId(), event.recipientUserIds());
            // The message is sent in the agent's name, so the agent must still exist.
            User agent = userQueryService.getUserEntityById(event.agentUserId());
            // The agent writes in Kazan as a person would, so it must still be an active member of an active
            // organization, at least MEMBER, who may open Kazan.
            organizationAccessService.verifyOrganizationAccess(event.organizationId(), agent.getId(),
                    OrganizationMemberRole.MEMBER, App.KAZAN);
            // The message leads with the ticket's key; a ticket deleted since gets no message.
            Ticket ticket = ticketQueryService.getEntityById(event.ticketId());
            // Only a person who may open Kazan can read a direct message there, so the others are left out.
            Set<UUID> recipientsWithKazan = appAccessQueryService.findUserIdsWithAppAccess(event.organizationId(),
                    App.KAZAN, event.recipientUserIds());
            // Every recipient gets the same message: the key, the notice and the closing line.
            String message = buildMessage(event.organizationId(), ticket.getKey(), event.text());
            // Send each recipient the message in the direct conversation between the agent and that person.
            int sent = sendToEachRecipient(agent, event.organizationId(), event.ticketId(), recipientsWithKazan,
                    message);
            // Record how many of the requested recipients got the message.
            loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_NOTICE_SENT, event.ticketId(),
                    event.agentUserId(), sent, event.recipientUserIds().size());
        } catch (ForbiddenException agentMayNotWrite) {
            // rule-10-no-op -- reason: an agent whose membership or organization is disabled, whose role is
            // below MEMBER or who lost Kazan sends nothing, as a refused person could not; an expected outcome,
            // and the ticket comment stays.
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_NOTICE_SKIPPED_AGENT_MAY_NOT_WRITE,
                    event.ticketId(), event.agentUserId());
        } catch (NotFoundException agentOrTicketGone) {
            // rule-10-no-op -- reason: an agent, membership, organization or ticket deleted since the notice is an
            // expected outcome; there is nobody to send in the name of, or nothing to send about.
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_NOTICE_SKIPPED_GONE, event.ticketId(),
                    event.agentUserId());
        }
    }

    /**
     * The direct message: the ticket's key, the notice with every user mention written as a plain name, and
     * the closing line. A direct message may mention only its two members, so a mention of anyone else would be
     * refused; written as a name, it shows who was meant and notifies nobody. Only the notice is cut, so the key
     * and the closing line always fit in one chat message.
     */
    private String buildMessage(UUID organizationId, String ticketKey, String text) {
        Map<UUID, ChatUserResponse> mentionedUsers = chatMessageMapperHelper.resolveUsers(organizationId,
                chatTokenParser.parse(text).userIds());
        String notice = chatTokenParser.renderUsersPlain(text, mentionedUsers);
        String keyPrefix = ticketKey + TicketConstant.AGENT_NOTICE_KEY_SEPARATOR;
        int roomForTheNotice = ChatConstant.MAX_CONTENT_LENGTH - keyPrefix.length()
                - TicketConstant.AGENT_NOTICE_CLOSING.length() - TicketConstant.AGENT_NOTICE_ELLIPSIS.length();
        return keyPrefix + chatTokenParser.truncate(notice, roomForTheNotice, TicketConstant.AGENT_NOTICE_ELLIPSIS)
                + TicketConstant.AGENT_NOTICE_CLOSING;
    }

    /**
     * Sends each recipient the message in the direct conversation between the agent and that person, opened
     * the first time. A recipient who is no longer an active person and member, is a guest, or has no Kazan
     * any more is refused by the chat with a {@link ValidationException}, and a conversation that is gone or no
     * longer readable by the time of the send is reported with a {@link NotFoundException}. Either way that
     * recipient is skipped and the others still get theirs, so the catch of a gone agent or ticket in
     * {@link #onAgentTicketNoticeRequested} never ends the loop.
     *
     * @return how many recipients got the message
     */
    private int sendToEachRecipient(User agent, UUID organizationId, UUID ticketId, Set<UUID> recipients,
                                    String message) {
        int sent = 0;
        // Send to each recipient on their own, so one refused recipient does not stop the others.
        for (UUID recipientUserId : recipients) {
            try {
                ChatDirectConversationResponse conversation = chatDirectService.openDirect(agent, organizationId,
                        new ChatDirectOpenRequest(recipientUserId));
                chatMessageService.postServerMessage(agent, organizationId, new ChatMessageCreateRequest(message,
                        conversation.id(), null, null, null, null, UUID.randomUUID().toString()));
                sent++;
            } catch (ValidationException recipientRefused) {
                // rule-10-no-op -- reason: a recipient who may not get a direct message since the notice was
                // requested is an expected outcome; the ticket comment stays and the others still get theirs.
                loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_NOTICE_RECIPIENT_SKIPPED, ticketId,
                        agent.getId(), recipientUserId);
            } catch (NotFoundException conversationGone) {
                // rule-10-no-op -- reason: a direct conversation with this recipient that is deleted or no longer
                // readable by the time of the send concerns this recipient only; the ticket comment stays and the
                // others still get theirs.
                loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_NOTICE_RECIPIENT_CONVERSATION_GONE,
                        ticketId, agent.getId(), recipientUserId);
            }
        }
        return sent;
    }
}
