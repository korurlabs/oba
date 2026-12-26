package com.korur.oba.apps.mail.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("What a mail says")
class MailContentUnitTest {

    @Nested
    @DisplayName("Without what could do harm")
    class ToTextOnly {

        @Test
        @DisplayName("Only the text stays, with whether it was cut")
        void html_isLeftOut() {
            // Act and Assert: no HTML, and no pictures that could be loaded.
            assertThat(new MailContent("Pay now", "<a href=\"https://bad.test\">Pay</a>", true, true).toTextOnly())
                    .isEqualTo(new MailContent("Pay now", null, false, true));
        }
    }
}
