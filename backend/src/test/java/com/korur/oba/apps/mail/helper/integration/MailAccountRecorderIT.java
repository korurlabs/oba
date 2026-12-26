package com.korur.oba.apps.mail.helper.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.helper.MailAccountRecorder;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The record of a mail account and the transaction of its caller do not end each other.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
class MailAccountRecorderIT extends ObaIntegrationTest {

    private static final String COUNT_ACCOUNTS = "SELECT count(*) FROM connect.mail_accounts WHERE account_id = ?";

    @Autowired
    private MailAccountRecorder recorder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private long countAccounts(String accountId) {
        return jdbcTemplate.queryForObject(COUNT_ACCOUNTS, Long.class, accountId);
    }

    @Nested
    @DisplayName("Storing an account")
    class Record {

        @Test
        @DisplayName("The record stays when the caller fails afterwards")
        void callerRollsBack_keepsTheRecord() {
            // Arrange: a user and an account that exists on the mail server.
            UUID userId = createUser().getId();
            String accountId = uniqueSuffix();

            // Act: something after it fails.
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                recorder.record(userId, "example.test", accountId);
                status.setRollbackOnly();
            });

            // Assert: Oba still knows whose it is.
            assertThat(countAccounts(accountId)).isEqualTo(1L);
        }

        @Test
        @DisplayName("An account that is written down already stays its first owner's, and the caller goes on")
        void knownAccount_staysWithItsOwner() {
            // Arrange: two requests want to write down the same account.
            UUID first = createUser().getId();
            UUID second = createUser().getId();
            String accountId = uniqueSuffix();
            String laterId = uniqueSuffix();
            recorder.record(first, "example.test", accountId);

            // Act: the later one, which goes on afterwards as the outbox does to count its attempt.
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                assertThat(recorder.record(second, "example.test", accountId).orElseThrow().getUserId())
                        .isEqualTo(first);
                jdbcTemplate.update("INSERT INTO connect.mail_accounts (mail_domain, account_id, user_id) "
                        + "VALUES ('example.test', ?, ?)", laterId, second);
            });

            // Assert: one record of the account, and what the caller wrote is there.
            assertThat(countAccounts(accountId)).isEqualTo(1L);
            assertThat(countAccounts(laterId)).isEqualTo(1L);
        }
    }
}
