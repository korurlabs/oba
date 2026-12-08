package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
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
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.agent.event.AgentTicketNoticeRequestedEvent;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;

@ExtendWith(MockitoExtension.class)
class AgentTicketNoticeListenerUnitTest {

    private static final String TICKET_KEY = "KZN-7";

    @Mock
    private UserQueryService userQueryService;
    @Mock
    private OrganizationAccessService organizationAccessService;
    @Mock
    private TicketQueryService ticketQueryService;
    @Mock
    private AppAccessQueryService appAccessQueryService;
    @Spy
    private ChatTokenParser chatTokenParser = new ChatTokenParser();
    @Mock
    private ChatMessageMapperHelper chatMessageMapperHelper;
    @Mock
    private ChatDirectService chatDirectService;
    @Mock
    private ChatMessageService chatMessageService;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private AgentTicketNoticeListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();
    private final UUID deciderId = UUID.randomUUID();

    private User agent;

    @BeforeEach
    void setUp() {
        agent = User.builder().build();
        agent.setId(agentId);
    }

    /** A committed notice of the agent about the ticket, for these recipients. */
    private AgentTicketNoticeRequestedEvent aNotice(String text, UUID... recipients) {
        return new AgentTicketNoticeRequestedEvent(organizationId, ticketId, agentId, text, Set.of(recipients));
    }

    /** A direct conversation of the agent and one recipient, with its own id. */
    private ChatDirectConversationResponse aConversation() {
        return new ChatDirectConversationResponse(UUID.randomUUID(), null, null, null, List.of(), Map.of(), null,
                null, null);
    }

    /** The agent and the ticket still exist when the notice is delivered. */
    private void theAgentAndTheTicketStillExist() {
        Ticket ticket = Ticket.builder().key(TICKET_KEY).title("Fix").build();
        ticket.setId(ticketId);
        when(userQueryService.getUserEntityById(agentId)).thenReturn(agent);
        when(ticketQueryService.getEntityById(ticketId)).thenReturn(ticket);
    }

    @Nested
    @DisplayName("Sending an agent's notice about its ticket to the people who must act")
    class OnAgentTicketNoticeRequested {

        /**
         * Two recipients with Kazan each get one direct message, opened and sent in the agent's name after the
         * agent was checked as a member who may write in Kazan. The text is the ticket's key, the separator, the
         * notice and the closing line that says nobody watches the conversation.
         */
        @Test
        @DisplayName("Each recipient with Kazan gets one direct message from the agent: key, notice and closing line")
        void recipientsWithKazan_eachGetOneDirectMessageFromTheAgentWithKeyNoticeAndClosingLine() {
            // Arrange
            // The agent and the ticket still exist, and the owner and a decider both have Kazan.
            theAgentAndTheTicketStillExist();
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), any()))
                    .thenReturn(Set.of(ownerId, deciderId));
            // A direct conversation opens with each of them.
            when(chatDirectService.openDirect(eq(agent), eq(organizationId), any(ChatDirectOpenRequest.class)))
                    .thenReturn(aConversation());

            // Act: the notice is delivered.
            listener.onAgentTicketNoticeRequested(aNotice("Plan v2 is waiting", ownerId, deciderId));

            // Assert
            // The agent was checked as an active member who may write in Kazan.
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, agentId,
                    OrganizationMemberRole.MEMBER, App.KAZAN);
            // A conversation was opened in the agent's name with the owner and with the decider.
            ArgumentCaptor<ChatDirectOpenRequest> openedConversations =
                    ArgumentCaptor.forClass(ChatDirectOpenRequest.class);
            verify(chatDirectService, times(2)).openDirect(eq(agent), eq(organizationId),
                    openedConversations.capture());
            assertThat(openedConversations.getAllValues()).extracting(ChatDirectOpenRequest::userId)
                    .containsExactlyInAnyOrder(ownerId, deciderId);
            // Both got the same message from the agent: the key, the notice and the closing line.
            ArgumentCaptor<ChatMessageCreateRequest> sentMessages =
                    ArgumentCaptor.forClass(ChatMessageCreateRequest.class);
            verify(chatMessageService, times(2)).postServerMessage(eq(agent), eq(organizationId),
                    sentMessages.capture());
            assertThat(sentMessages.getAllValues()).extracting(ChatMessageCreateRequest::content)
                    .containsOnly("KZN-7: Plan v2 is waiting\n\n"
                            + "Nobody watches this conversation, so act on the ticket or the link instead.");
        }

        /**
         * Six recipients with Kazan, one more than the chat's per-sender send rate allows in one window, each get a
         * conversation and the message, and every message goes out as a server message: the rate-limited send of
         * a person is never used, so the sixth recipient is not cut off.
         */
        @Test
        @DisplayName("Every recipient gets the notice, also beyond the number a sender may send in one window")
        void sixRecipients_allGetTheMessage() {
            // Arrange
            // The agent and the ticket still exist, and six people with Kazan must act.
            theAgentAndTheTicketStillExist();
            UUID[] sixRecipients = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    UUID.randomUUID(), UUID.randomUUID()};
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), any()))
                    .thenReturn(Set.of(sixRecipients));
            // A direct conversation opens with each of them.
            when(chatDirectService.openDirect(eq(agent), eq(organizationId), any(ChatDirectOpenRequest.class)))
                    .thenReturn(aConversation());

            // Act: the notice is delivered.
            listener.onAgentTicketNoticeRequested(aNotice("Plan v2 is waiting", sixRecipients));

            // Assert
            // A conversation was opened with each of the six people.
            ArgumentCaptor<ChatDirectOpenRequest> openedConversations =
                    ArgumentCaptor.forClass(ChatDirectOpenRequest.class);
            verify(chatDirectService, times(6)).openDirect(eq(agent), eq(organizationId),
                    openedConversations.capture());
            assertThat(openedConversations.getAllValues()).extracting(ChatDirectOpenRequest::userId)
                    .containsExactlyInAnyOrder(sixRecipients);
            // Each of them got the message as a server message, and none went through a person's send.
            verify(chatMessageService, times(6)).postServerMessage(eq(agent), eq(organizationId),
                    any(ChatMessageCreateRequest.class));
            verify(chatMessageService, never()).postMessage(any(), any(), any(), any());
        }

        /**
         * A recipient without Kazan is left out: no conversation is opened for that person and nothing is sent
         * to them, while the recipient with Kazan still gets the message.
         */
        @Test
        @DisplayName("A recipient without Kazan gets no message, while the others still get theirs")
        void recipientWithoutKazan_isLeftOut() {
            // Arrange
            // The agent and the ticket still exist; of the owner and the decider, only the owner has Kazan.
            theAgentAndTheTicketStillExist();
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), any()))
                    .thenReturn(Set.of(ownerId));
            // A direct conversation opens with the owner.
            when(chatDirectService.openDirect(eq(agent), eq(organizationId), any(ChatDirectOpenRequest.class)))
                    .thenReturn(aConversation());

            // Act: the notice for the owner and the decider is delivered.
            listener.onAgentTicketNoticeRequested(aNotice("Notice", ownerId, deciderId));

            // Assert
            // A conversation was opened with the owner, and none with the decider.
            verify(chatDirectService).openDirect(agent, organizationId, new ChatDirectOpenRequest(ownerId));
            verify(chatDirectService, never()).openDirect(agent, organizationId,
                    new ChatDirectOpenRequest(deciderId));
            // One message was sent, the owner's.
            verify(chatMessageService).postServerMessage(eq(agent), eq(organizationId),
                    any(ChatMessageCreateRequest.class));
        }

        /**
         * An agent the access check refuses with a {@link ForbiddenException} opens no conversation and sends no
         * message, and the listener returns without an error, so the change that requested the notice stays.
         */
        @Test
        @DisplayName("An agent that may no longer write in Kazan sends nothing")
        void agentRefusedByTheAccessCheck_sendsNothing() {
            // Arrange
            // The agent exists, but the access check refuses it: it may no longer write in Kazan.
            when(userQueryService.getUserEntityById(agentId)).thenReturn(agent);
            doThrow(new ForbiddenException()).when(organizationAccessService).verifyOrganizationAccess(
                    organizationId, agentId, OrganizationMemberRole.MEMBER, App.KAZAN);

            // Act: the notice is delivered, and the listener returns without an error.
            listener.onAgentTicketNoticeRequested(aNotice("Notice", ownerId));

            // Assert: no conversation was opened and no message was sent.
            verifyNoInteractions(chatDirectService, chatMessageService);
        }

        /**
         * An agent that is gone ({@link NotFoundException}) opens no conversation and sends no message, and the
         * listener returns without an error.
         */
        @Test
        @DisplayName("An agent that is gone sends nothing")
        void agentGone_sendsNothing() {
            // Arrange
            // The agent was deleted after the notice was requested.
            when(userQueryService.getUserEntityById(agentId)).thenThrow(new NotFoundException());

            // Act: the notice is delivered, and the listener returns without an error.
            listener.onAgentTicketNoticeRequested(aNotice("Notice", ownerId));

            // Assert: no conversation was opened and no message was sent.
            verifyNoInteractions(chatDirectService, chatMessageService);
        }

        /**
         * A ticket deleted since the notice was requested ({@link NotFoundException}) opens no conversation and
         * sends no message, and the listener returns without an error.
         */
        @Test
        @DisplayName("A ticket deleted since the notice sends nothing")
        void ticketGone_sendsNothing() {
            // Arrange
            // The agent still exists, but the ticket was deleted after the notice was requested.
            when(userQueryService.getUserEntityById(agentId)).thenReturn(agent);
            when(ticketQueryService.getEntityById(ticketId)).thenThrow(new NotFoundException());

            // Act: the notice is delivered, and the listener returns without an error.
            listener.onAgentTicketNoticeRequested(aNotice("Notice", ownerId));

            // Assert: no conversation was opened and no message was sent.
            verifyNoInteractions(chatDirectService, chatMessageService);
        }

        /**
         * The decider, sent to first, is refused by the chat with a {@link ValidationException}. The decider gets
         * no message, and the owner, sent to after the refusal, still gets the one message sent.
         */
        @Test
        @DisplayName("A recipient the chat refuses is skipped, and the others still get theirs")
        void recipientRefusedByTheChat_isSkippedAndTheOthersStillGetTheirs() {
            // Arrange
            // The agent and the ticket still exist, and the decider and then the owner have Kazan.
            theAgentAndTheTicketStillExist();
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), any()))
                    .thenReturn(new LinkedHashSet<>(List.of(deciderId, ownerId)));
            // The chat refuses a conversation with the decider, who may no longer get a direct message.
            when(chatDirectService.openDirect(agent, organizationId, new ChatDirectOpenRequest(deciderId)))
                    .thenThrow(new ValidationException());
            // A conversation opens with the owner.
            ChatDirectConversationResponse ownerConversation = aConversation();
            when(chatDirectService.openDirect(agent, organizationId, new ChatDirectOpenRequest(ownerId)))
                    .thenReturn(ownerConversation);

            // Act: the notice is delivered.
            listener.onAgentTicketNoticeRequested(aNotice("Notice", ownerId, deciderId));

            // Assert: the one message sent went to the owner's conversation.
            ArgumentCaptor<ChatMessageCreateRequest> sentMessage =
                    ArgumentCaptor.forClass(ChatMessageCreateRequest.class);
            verify(chatMessageService).postServerMessage(eq(agent), eq(organizationId), sentMessage.capture());
            assertThat(sentMessage.getValue().channelId()).isEqualTo(ownerConversation.id());
        }

        /**
         * Of three recipients sent to in turn, the second's direct conversation is gone by the time of the send
         * ({@link NotFoundException}). The second gets no message, and the first and the third still get theirs,
         * so a gone conversation of one recipient never stops the sends to the people after it.
         */
        @Test
        @DisplayName("A recipient whose conversation is gone is skipped, and the recipients after them still get theirs")
        void goneConversationOfOneRecipient_isSkippedAndTheRecipientsAfterStillGetTheirs() {
            // Arrange
            // The agent and the ticket still exist, and three people with Kazan must act, in this order.
            theAgentAndTheTicketStillExist();
            UUID firstRecipient = UUID.randomUUID();
            UUID secondRecipient = UUID.randomUUID();
            UUID thirdRecipient = UUID.randomUUID();
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), any()))
                    .thenReturn(new LinkedHashSet<>(List.of(firstRecipient, secondRecipient, thirdRecipient)));
            // A conversation opens with the first and the third.
            ChatDirectConversationResponse firstConversation = aConversation();
            ChatDirectConversationResponse thirdConversation = aConversation();
            when(chatDirectService.openDirect(agent, organizationId, new ChatDirectOpenRequest(firstRecipient)))
                    .thenReturn(firstConversation);
            when(chatDirectService.openDirect(agent, organizationId, new ChatDirectOpenRequest(thirdRecipient)))
                    .thenReturn(thirdConversation);
            // The conversation with the second is gone by the time of the send.
            when(chatDirectService.openDirect(agent, organizationId, new ChatDirectOpenRequest(secondRecipient)))
                    .thenThrow(new NotFoundException());

            // Act: the notice is delivered.
            listener.onAgentTicketNoticeRequested(aNotice("Notice", firstRecipient, secondRecipient,
                    thirdRecipient));

            // Assert: the first and the third got the message, in that order, and the second got none.
            ArgumentCaptor<ChatMessageCreateRequest> sentMessages =
                    ArgumentCaptor.forClass(ChatMessageCreateRequest.class);
            verify(chatMessageService, times(2)).postServerMessage(eq(agent), eq(organizationId),
                    sentMessages.capture());
            assertThat(sentMessages.getAllValues()).extracting(ChatMessageCreateRequest::channelId)
                    .containsExactly(firstConversation.id(), thirdConversation.id());
        }

        /**
         * A user mention in the notice is written as a plain name, so the direct message mentions nobody, which
         * a direct message with only two members would refuse.
         */
        @Test
        @DisplayName("A user mention in the notice is written as a plain name")
        void mentionInTheNotice_isWrittenAsAPlainName() {
            // Arrange
            // The agent and the ticket still exist, and the owner has Kazan.
            theAgentAndTheTicketStillExist();
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), any()))
                    .thenReturn(Set.of(ownerId));
            // The notice mentions Ada Lovelace, who is not in the conversation.
            UUID mentionedUserId = UUID.randomUUID();
            when(chatMessageMapperHelper.resolveUsers(eq(organizationId), any())).thenReturn(Map.of(mentionedUserId,
                    new ChatUserResponse(mentionedUserId, "Ada", "Lovelace", "ada@example.com", true)));
            // A direct conversation opens with the owner.
            when(chatDirectService.openDirect(eq(agent), eq(organizationId), any(ChatDirectOpenRequest.class)))
                    .thenReturn(aConversation());

            // Act: the notice is delivered.
            listener.onAgentTicketNoticeRequested(aNotice("Please ask <@" + mentionedUserId + "> to approve",
                    ownerId));

            // Assert: the message names Ada Lovelace as plain text and holds no mention.
            ArgumentCaptor<ChatMessageCreateRequest> sentMessage =
                    ArgumentCaptor.forClass(ChatMessageCreateRequest.class);
            verify(chatMessageService).postServerMessage(eq(agent), eq(organizationId), sentMessage.capture());
            assertThat(sentMessage.getValue().content()).contains("Please ask @Ada Lovelace to approve")
                    .doesNotContain("<@");
        }

        /**
         * A notice longer than the room is cut and ends with the ellipsis, while the key at the start and the
         * closing line at the end stay whole and the message stays within the 2000 characters of a chat message.
         */
        @Test
        @DisplayName("A notice too long for one message is cut, and the key and closing line stay whole")
        void noticeLongerThanTheRoom_isCutAndKeyAndClosingLineStayWhole() {
            // Arrange
            // The agent and the ticket still exist, and the owner has Kazan.
            theAgentAndTheTicketStillExist();
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), any()))
                    .thenReturn(Set.of(ownerId));
            // A direct conversation opens with the owner.
            when(chatDirectService.openDirect(eq(agent), eq(organizationId), any(ChatDirectOpenRequest.class)))
                    .thenReturn(aConversation());
            // The notice is twice as long as a whole chat message.
            String notice = "x".repeat(ChatConstant.MAX_CONTENT_LENGTH * 2);

            // Act: the notice is delivered.
            listener.onAgentTicketNoticeRequested(aNotice(notice, ownerId));

            // Assert: the message fits in one chat message, starts with the key and ends with the ellipsis and
            // the closing line.
            ArgumentCaptor<ChatMessageCreateRequest> sentMessage =
                    ArgumentCaptor.forClass(ChatMessageCreateRequest.class);
            verify(chatMessageService).postServerMessage(eq(agent), eq(organizationId), sentMessage.capture());
            assertThat(sentMessage.getValue().content()).hasSizeLessThanOrEqualTo(ChatConstant.MAX_CONTENT_LENGTH)
                    .startsWith(TICKET_KEY + TicketConstant.AGENT_NOTICE_KEY_SEPARATOR)
                    .endsWith(TicketConstant.AGENT_NOTICE_ELLIPSIS + TicketConstant.AGENT_NOTICE_CLOSING);
        }
    }
}
