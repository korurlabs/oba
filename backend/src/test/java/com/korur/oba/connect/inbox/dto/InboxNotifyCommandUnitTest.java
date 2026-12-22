package com.korur.oba.connect.inbox.dto;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.shrine.access.enums.App;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Unit tests of {@link InboxNotifyCommand}: a printed command never shows the subject or the path,
 * which only its recipients may read.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@DisplayName("An inbox notify command")
class InboxNotifyCommandUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String SUBJECT = "subject-only-the-recipients-may-read";
    private static final String PATH = "/kazan/tickets/path-only-the-recipients-may-read";

    /**
     * Purpose:
     * The text a log line or an exception message prints for the record.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("toString")
    class ToString {

        /**
         * Purpose:
         * A command formats to its ids, recipient count, app and kind, without the subject or the path.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-21
         * @updated 2026-12-21
         */
        @Test
        @DisplayName("A command prints its ids, recipient count, app and kind but not the subject or the path")
        void command_printsNoSubjectOrPath() {
            // Arrange: a command for two recipients that carries a subject and a path
            InboxNotifyCommand command = new InboxNotifyCommand(ORGANIZATION_ID, ACTOR_ID,
                    List.of(UUID.randomUUID(), UUID.randomUUID()), App.KAZAN, InboxNotificationKind.TICKET_ASSIGNED,
                    SUBJECT, PATH);

            // Act: format the command as a log line would
            String text = command.toString();

            // Assert: only the ids, the count, the app and the kind are printed
            assertThat(text).isEqualTo("InboxNotifyCommand[organizationId=" + ORGANIZATION_ID + ", actorId="
                    + ACTOR_ID + ", recipients=2, app=KAZAN, kind=TICKET_ASSIGNED]");
            assertThat(text).doesNotContain(SUBJECT, PATH);
        }

        /**
         * Purpose:
         * A command whose producer gave no recipient collection prints zero recipients instead of failing.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-21
         * @updated 2026-12-21
         */
        @Test
        @DisplayName("A command without a recipient collection prints zero recipients")
        void commandWithoutRecipients_printsZeroRecipients() {
            // Arrange: a command whose producer gave no recipient collection
            InboxNotifyCommand command = new InboxNotifyCommand(ORGANIZATION_ID, ACTOR_ID, null, App.KAZAN,
                    InboxNotificationKind.TICKET_ASSIGNED, SUBJECT, PATH);

            // Act: format the command as a log line would
            String text = command.toString();

            // Assert: the command names zero recipients and still leaves out the subject and the path
            assertThat(text).contains("recipients=0");
            assertThat(text).doesNotContain(SUBJECT, PATH);
        }
    }
}
