package com.korur.oba.apps.mail.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Links that somebody else wrote")
class MailLinkUtilUnitTest {

    @Nested
    @DisplayName("Whether a link leads to a web address")
    class IsWebAddress {

        @ParameterizedTest
        @ValueSource(strings = {"https://meet.example/x", "HTTPS://meet.example:8443/x?pwd=1#a"})
        @DisplayName("An https address does")
        void httpsAddress_does(String link) {
            // Act and Assert: it can be offered.
            assertThat(MailLinkUtil.isWebAddress(link)).isTrue();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"http://meet.example/x", "javascript:alert(1)", "data:text/html,x", "file:///etc/hosts",
                "zoommtg://meet.example/join", "//meet.example/x", "meet.example/x", "https:meet", "https:///x",
                "https://bank.example@evil.example/", "https://meet.example/a b", "https://meet.example/x\r\nSet: y"})
        @DisplayName("Anything else does not")
        void anythingElse_doesNot(String link) {
            // Act and Assert: nothing to click on.
            assertThat(MailLinkUtil.isWebAddress(link)).isFalse();
        }

        @Test
        @DisplayName("A link without an end is refused")
        void endlessLink_doesNot() {
            // Act and Assert: longer than any real one.
            assertThat(MailLinkUtil.isWebAddress("https://meet.example/" + "x".repeat(2000))).isFalse();
        }
    }
}
