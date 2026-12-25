package com.korur.oba.apps.mail.enums;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("The mailboxes of the Mail app")
class MailboxKeyUnitTest {

    @Nested
    @DisplayName("The address of a shared mailbox")
    class BuildSharedAddress {

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"INFO,info@example.test", "SALES,sales@example.test"})
        @DisplayName("It is the name of the mailbox at the domain of the organization")
        void sharedMailbox_hasItsNameAsAddress(MailboxKey key, String address) {
            // Act and Assert: the address of the group on the mail server.
            assertThat(key.buildSharedAddress("example.test")).isEqualTo(address);
        }
    }
}
