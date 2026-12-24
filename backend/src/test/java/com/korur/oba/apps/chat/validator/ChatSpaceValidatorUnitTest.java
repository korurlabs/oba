package com.korur.oba.apps.chat.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the check that hides a chat space from users who do not see it.
 *
 * Bigger picture:
 * A space the user neither reads nor sees as an owner or admin must answer
 * exactly like a missing one, so its existence is not revealed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Chat space checks")
class ChatSpaceValidatorUnitTest {

    private final UUID spaceId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ChatSpaceValidator validator;

    @Nested
    @DisplayName("ensureSpaceSeen: hiding a space from users who do not see it")
    class EnsureSpaceSeen {

        @Test
        @DisplayName("A user who sees the space passes")
        void seen_passes() {
            // Arrange: the user reads the space or owns or administers the organization.
            boolean sees = true;

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureSpaceSeen(spaceId, userId, sees))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A user who does not see the space gets the same not found as for a missing space")
        void unseen_isNotFound() {
            // Arrange: the user neither reads the space nor owns or administers the organization.
            boolean sees = false;

            // Act and Assert: the check fails as not found.
            assertThatThrownBy(() -> validator.ensureSpaceSeen(spaceId, userId, sees))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND.getCode());
        }
    }
}
