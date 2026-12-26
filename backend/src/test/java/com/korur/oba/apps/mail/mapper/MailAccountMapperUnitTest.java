package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailAccountSyncResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Mapping mail accounts")
class MailAccountMapperUnitTest {

    @Nested
    @DisplayName("Mapping the queued accounts")
    class ToSyncResponse {

        @Test
        @DisplayName("The administrator is told how many there are")
        void number_isTold() {
            // Act and Assert: the number.
            assertThat(new MailAccountMapper().toSyncResponse(24)).isEqualTo(new MailAccountSyncResponse(24));
        }
    }
}
