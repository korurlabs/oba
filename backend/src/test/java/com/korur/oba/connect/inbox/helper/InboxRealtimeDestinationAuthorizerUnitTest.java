package com.korur.oba.connect.inbox.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 2. Third-party

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.realtime.dto.RealtimePrincipal;

/**
 * Purpose:
 * Proves that the inbox claims only the member's own inbox queue, opens it to every session, and
 * takes nothing that a client sends.
 *
 * Bigger picture:
 * Clients subscribe to these names, so the tests spell them out instead of using the constants.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
class InboxRealtimeDestinationAuthorizerUnitTest {

    private static final String OWN_INBOX_QUEUE = "/user/queue/inbox";
    private static final String INBOX_SEND_DESTINATION = "/app/inbox";

    private final InboxRealtimeDestinationAuthorizer authorizer = new InboxRealtimeDestinationAuthorizer();

    private RealtimePrincipal aMemberWithAnOpenSession() {
        return new RealtimePrincipal(UUID.randomUUID(), UUID.randomUUID(), Instant.now().plusSeconds(300));
    }

    @Nested
    @DisplayName("Naming the consumer")
    class Consumer {

        @Test
        @DisplayName("The inbox is known to the realtime connection as inbox")
        void inbox_hasItsOwnName() {
            // Arrange: the authorizer needs no preparation.

            // Act: ask for the name.
            String consumer = authorizer.consumer();

            // Assert: it is the name of the inbox.
            assertThat(consumer).isEqualTo("inbox");
        }
    }

    @Nested
    @DisplayName("Claiming a destination that a client subscribes to")
    class SupportsSubscribe {

        @Test
        @DisplayName("The member's own inbox queue belongs to the inbox")
        void ownInboxQueue_isClaimed() {
            // Arrange: the destination is the member's own inbox queue.

            // Act: ask whether the inbox answers for it.
            boolean claimed = authorizer.supportsSubscribe(OWN_INBOX_QUEUE);

            // Assert: it does.
            assertThat(claimed).isTrue();
        }

        @ParameterizedTest
        @ValueSource(strings = {"/queue/inbox", "/user/queue/inbox/x", "/user/queue/inbox-extra",
                "/user/queue/chat", "/topic/inbox"})
        @DisplayName("Any other destination, however similar, does not belong to the inbox")
        void otherDestination_isNotClaimed(String destination) {
            // Arrange: the destination only resembles the inbox queue or belongs to another consumer.

            // Act: ask whether the inbox answers for it.
            boolean claimed = authorizer.supportsSubscribe(destination);

            // Assert: it does not.
            assertThat(claimed).isFalse();
        }
    }

    @Nested
    @DisplayName("Letting a session subscribe")
    class AuthorizeSubscribe {

        @Test
        @DisplayName("Every member with an open session may follow their own inbox")
        void ownInboxQueue_isAllowed() {
            // Arrange: a member has a session open.
            RealtimePrincipal member = aMemberWithAnOpenSession();

            // Act: the member subscribes to their own inbox queue.
            boolean allowed = authorizer.authorizeSubscribe(member, OWN_INBOX_QUEUE);

            // Assert: they may.
            assertThat(allowed).isTrue();
        }
    }

    @Nested
    @DisplayName("Claiming a destination that a client sends to")
    class SupportsSend {

        @Test
        @DisplayName("The inbox takes no messages from clients")
        void inboxDestination_isNotClaimed() {
            // Arrange: the destination is where a client would send to the inbox.

            // Act: ask whether the inbox answers for it.
            boolean claimed = authorizer.supportsSend(INBOX_SEND_DESTINATION);

            // Assert: it does not.
            assertThat(claimed).isFalse();
        }
    }

    @Nested
    @DisplayName("Letting a session send")
    class AuthorizeSend {

        @Test
        @DisplayName("No member may send to the inbox")
        void inboxDestination_isRefused() {
            // Arrange: a member has a session open.
            RealtimePrincipal member = aMemberWithAnOpenSession();

            // Act: the member sends to the inbox.
            boolean allowed = authorizer.authorizeSend(member, INBOX_SEND_DESTINATION);

            // Assert: they may not.
            assertThat(allowed).isFalse();
        }
    }
}
