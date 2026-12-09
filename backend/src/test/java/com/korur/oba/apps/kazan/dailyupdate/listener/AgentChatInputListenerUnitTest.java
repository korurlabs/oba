package com.korur.oba.apps.kazan.dailyupdate.listener;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.event.ChatMessageChangedEvent;
import com.korur.oba.apps.kazan.chat.event.ChatPushRequestedEvent;
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateService;
import com.korur.oba.connect.push.enums.PushKind;

@ExtendWith(MockitoExtension.class)
class AgentChatInputListenerUnitTest {

    private static final String TEXT = "@Agent KZN-7 use the existing helper";

    @Mock
    private DailyUpdateService dailyUpdateService;

    @InjectMocks
    private AgentChatInputListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID messageId = UUID.randomUUID();
    private final UUID recipientId = UUID.randomUUID();

    /** A sent message with the given thread and the kind the one recipient gets. */
    private ChatPushRequestedEvent aSend(UUID threadId, PushKind kind) {
        return new ChatPushRequestedEvent(organizationId, UUID.randomUUID(), threadId, messageId, UUID.randomUUID(),
                Map.of(recipientId, kind), "Updates", "Ada Lovelace", TEXT, false);
    }

    @Nested
    @DisplayName("Handing a mention in a thread to the daily update service")
    class OnChatPushRequested {

        /** A mention in a thread reaches the service with the message and its plain text. */
        @Test
        @DisplayName("A mention in a thread is handed to the service with the message and its text")
        void mentionInAThread_isHandedToTheService() {
            // Act: a reply in a thread mentions a user.
            listener.onChatPushRequested(aSend(UUID.randomUUID(), PushKind.MENTION));

            // Assert: the service decides whether it is input for an agent.
            verify(dailyUpdateService).takeInputForAgent(organizationId, messageId, TEXT);
        }

        /** A channel message is no reply in an agent's thread, so the service is never asked. */
        @Test
        @DisplayName("A mention outside a thread is left alone")
        void mentionOutsideAThread_isLeftAlone() {
            // Act: a channel message mentions a user.
            listener.onChatPushRequested(aSend(null, PushKind.MENTION));

            // Assert: nothing is taken.
            verifyNoInteractions(dailyUpdateService);
        }

        /** A thread reply that only notifies the thread's starter mentions nobody, so the service is never asked. */
        @Test
        @DisplayName("A thread reply without a mention is left alone")
        void threadReplyWithoutAMention_isLeftAlone() {
            // Act: a reply in a thread reaches its starter as a reply, not a mention.
            listener.onChatPushRequested(aSend(UUID.randomUUID(), PushKind.REPLY));

            // Assert: nothing is taken.
            verifyNoInteractions(dailyUpdateService);
        }
    }

    /** A committed change of the given type to a message, in a thread when a thread is given. */
    private ChatMessageChangedEvent aChange(ChatMessageChangedEvent.Type type, UUID threadId) {
        return new ChatMessageChangedEvent(type, organizationId, UUID.randomUUID(), messageId, threadId,
                UUID.randomUUID(), Instant.now(), null);
    }

    @Nested
    @DisplayName("Forgetting the input of an edited or deleted thread message")
    class OnChatMessageChanged {

        /** An edit changes the words a plan would read, so the input of the message is forgotten. */
        @Test
        @DisplayName("An edit in a thread is handed to the service to forget")
        void editInAThread_isForgotten() {
            // Act: an edit in a thread is committed.
            listener.onChatMessageChanged(aChange(ChatMessageChangedEvent.Type.UPDATED, UUID.randomUUID()));

            // Assert: the service is asked to forget the input of the message.
            verify(dailyUpdateService).forgetInputForAgent(messageId);
        }

        /** A deleted reply is gone from the thread, so the input of the message is forgotten. */
        @Test
        @DisplayName("A delete in a thread is handed to the service to forget")
        void deleteInAThread_isForgotten() {
            // Act: a delete in a thread is committed.
            listener.onChatMessageChanged(aChange(ChatMessageChangedEvent.Type.DELETED, UUID.randomUUID()));

            // Assert: the service is asked to forget the input of the message.
            verify(dailyUpdateService).forgetInputForAgent(messageId);
        }

        /** A pin leaves the words as they are, so the input stays. */
        @Test
        @DisplayName("A pin in a thread is left alone")
        void pinInAThread_isLeftAlone() {
            // Act: a pin in a thread is committed.
            listener.onChatMessageChanged(aChange(ChatMessageChangedEvent.Type.PINNED, UUID.randomUUID()));

            // Assert: nothing is forgotten.
            verifyNoInteractions(dailyUpdateService);
        }

        /** A channel message never gave input, so its edit asks nothing of the service. */
        @Test
        @DisplayName("An edit outside a thread is left alone")
        void editOutsideAThread_isLeftAlone() {
            // Act: an edit of a channel message is committed.
            listener.onChatMessageChanged(aChange(ChatMessageChangedEvent.Type.UPDATED, null));

            // Assert: nothing is forgotten.
            verifyNoInteractions(dailyUpdateService);
        }
    }
}
