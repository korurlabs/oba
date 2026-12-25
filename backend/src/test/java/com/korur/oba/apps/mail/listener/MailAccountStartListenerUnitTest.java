package com.korur.oba.apps.mail.listener;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.service.MailAccountQueueService;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("The mail accounts when Oba starts")
class MailAccountStartListenerUnitTest {

    private final MailAccountQueueService service = mock(MailAccountQueueService.class);
    private final MailAccountStartListener listener = new MailAccountStartListener(service, new LoggingService());

    @Nested
    @DisplayName("Starting")
    class QueueAccountsOnStart {

        @Test
        @DisplayName("Everybody is queued")
        void start_queuesEverybody() {
            // Act: Oba is ready.
            listener.queueAccountsOnStart();

            // Assert: asked once.
            verify(service).queueAllAccounts();
        }

        @Test
        @DisplayName("Its log lines share an id, which is gone afterwards")
        void start_hasAnIdOfItsOwn() {
            // Arrange: remember the id while the accounts are queued.
            List<String> ids = new ArrayList<>();
            doAnswer(call -> ids.add(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID))).when(service)
                    .queueAllAccounts();

            // Act: Oba is ready.
            listener.queueAccountsOnStart();

            // Assert: there was one, and other work on the thread does not get it.
            assertThat(ids).hasSize(1).doesNotContainNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
        }

        @Test
        @DisplayName("A failure does not keep Oba from starting")
        void failure_doesNotStopTheStart() {
            // Arrange: a database that is not there.
            doThrow(new IllegalStateException("down")).when(service).queueAllAccounts();

            // Act and Assert: logged, and no more.
            assertThatCode(listener::queueAccountsOnStart).doesNotThrowAnyException();
        }
    }
}
