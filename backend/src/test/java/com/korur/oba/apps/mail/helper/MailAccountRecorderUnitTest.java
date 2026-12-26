package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 2. Third-party
import org.mockito.ArgumentCaptor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.apps.mail.repository.MailAccountRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Remembering which mailbox belongs to whom")
class MailAccountRecorderUnitTest {

    @Nested
    @DisplayName("Storing an account")
    class Record {

        @Test
        @DisplayName("It is stored with its user, its domain and the id of the mail server")
        void account_isStored() {
            // Arrange: a mailbox that was just made.
            MailAccountRepository repository = mock(MailAccountRepository.class);
            UUID userId = UUID.randomUUID();

            // Act: store it.
            new MailAccountRecorder(repository, new LoggingService()).record(userId, "example.test", "a1");

            // Assert: later events find the mailbox by these.
            ArgumentCaptor<MailAccount> stored = ArgumentCaptor.forClass(MailAccount.class);
            verify(repository).save(stored.capture());
            assertThat(stored.getValue().getUserId()).isEqualTo(userId);
            assertThat(stored.getValue().getMailDomain()).isEqualTo("example.test");
            assertThat(stored.getValue().getAccountId()).isEqualTo("a1");
        }
    }
}
