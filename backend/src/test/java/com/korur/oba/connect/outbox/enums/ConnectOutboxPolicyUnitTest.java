package com.korur.oba.connect.outbox.enums;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How long the outbox keeps trying.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
class ConnectOutboxPolicyUnitTest {

    @Nested
    @DisplayName("The attempts for the mail server")
    class GetMaxAttempts {

        @Test
        @DisplayName("Every delay is used, because the first try counts as an attempt")
        void mailServer_usesEveryDelay() {
            // Act and Assert: one attempt before the first delay, and one after each.
            assertThat(ConnectOutboxPolicy.STALWART.getMaxAttempts())
                    .isEqualTo(ConnectOutboxPolicy.STALWART.getDelaysMinutes().length + 1);
        }
    }
}
