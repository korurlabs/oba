package com.korur.oba.apps.mail.listener;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 4. Internal
import com.korur.oba.apps.mail.service.MailAccountService;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * What happens to the mail accounts when Oba starts.
 */
@DisplayName("MailAccountStartListener")
class MailAccountStartListenerUnitTest {

    @Test
    @DisplayName("Everybody is queued, and a failure does not keep Oba from starting")
    void start_neverFails() {
        // Arrange: a database that is not there.
        MailAccountService service = mock(MailAccountService.class);
        doThrow(new IllegalStateException("down")).when(service).queueAllAccounts();
        MailAccountStartListener listener = new MailAccountStartListener(service, new LoggingService());

        // Act and Assert: tried, and logged.
        assertThatCode(listener::queueAccountsOnStart).doesNotThrowAnyException();
        verify(service).queueAllAccounts();
    }
}
