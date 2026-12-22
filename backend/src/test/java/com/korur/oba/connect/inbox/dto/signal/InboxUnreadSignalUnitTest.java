package com.korur.oba.connect.inbox.dto.signal;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK

// 4. Internal

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Unit tests of {@link InboxUnreadSignal}: the JSON that clients parse holds the signal type and the
 * unread count, and nothing about the notifications themselves.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("An inbox unread signal")
class InboxUnreadSignalUnitTest {

    // Jackson 3 defaults, as Spring Boot gives them to the converter that writes realtime messages.
    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    /**
     * Purpose:
     * The signal built for a member's unread count, as it goes over the wire.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Building the signal of an unread count")
    class Of {

        /**
         * Purpose:
         * The whole JSON is compared, so a renamed or an added field is noticed.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("The signal tells a client only its type and the number of unread notifications")
        void unreadCount_isSentWithOnlyTheSignalType() throws JacksonException {
            // Arrange: a member has three unread notifications
            int unreadCount = 3;

            // Act: build the signal and write it as clients receive it
            String json = objectMapper.writeValueAsString(InboxUnreadSignal.of(unreadCount));

            // Assert: the message holds the type and the count and nothing else
            assertThat(json).isEqualTo("{\"type\":\"INBOX_UNREAD_CHANGED\",\"unreadCount\":3}");
        }
    }
}
