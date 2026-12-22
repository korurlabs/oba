package com.korur.oba.connect.inbox.constant;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 4. Internal
import static com.korur.oba.connect.inbox.constant.InboxConstant.PATH_REGEX;

class InboxConstantUnitTest {

    @Nested
    @DisplayName("Notification path rule")
    class PathRegex {

        @ParameterizedTest
        @ValueSource(strings = {
                "/ticket/OBA-1",
                "/chats?channelId=1&jump=2",
                "/a",
                "/a/b/",
                "/%2F%2Fhost"
        })
        @DisplayName("A path inside the app that starts with a single slash is accepted")
        void inAppPath_matches(String path) {
            // Arrange: a path the database check also accepts.

            // Act: the path is tested against the rule.
            boolean accepted = path.matches(PATH_REGEX);

            // Assert: the notification may be saved.
            assertThat(accepted).isTrue();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "",
                "/",
                "x",
                "//x",
                "/\\x",
                "/a\\b",
                "/a\tb",
                "/\tx",
                "/a b",
                "/a\nb",
                "/a\n"
        })
        @DisplayName("A path that a browser could turn into another host is refused")
        void openRedirectPath_doesNotMatch(String path) {
            // Arrange: a path the database check also refuses.

            // Act: the path is tested against the rule.
            boolean accepted = path.matches(PATH_REGEX);

            // Assert: the notification is never saved.
            assertThat(accepted).isFalse();
        }
    }
}
