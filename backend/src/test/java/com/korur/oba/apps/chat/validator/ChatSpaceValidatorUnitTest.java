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

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the checks on a chat space: the one that hides a space from users who
 * do not see it, the space's group limit, the refusal of a stale order, and
 * the rule that a channel goes only into a group of its own space.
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

    @Nested
    @DisplayName("ensureSpaceGroupLimitNotReached: a space holds a limited number of groups")
    class EnsureSpaceGroupLimitNotReached {

        @Test
        @DisplayName("A space one group below the limit takes another group")
        void belowLimit_passes() {
            // Arrange: a space one group below the limit.
            long liveGroups = ChatConstant.MAX_GROUPS_PER_SPACE - 1;

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureSpaceGroupLimitNotReached(spaceId, liveGroups))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A space at the limit takes no further group")
        void atLimit_isRefused() {
            // Arrange: a space at the limit.
            long liveGroups = ChatConstant.MAX_GROUPS_PER_SPACE;

            // Act and Assert: the check refuses another group with the group limit code.
            assertThatThrownBy(() -> validator.ensureSpaceGroupLimitNotReached(spaceId, liveGroups))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_SPACE_GROUP_LIMIT_REACHED.getCode());
        }
    }

    @Nested
    @DisplayName("ensureLayoutCurrent: an order names exactly the live items, each once")
    class EnsureLayoutCurrent {

        @Test
        @DisplayName("An order naming every live item once, in any order, passes")
        void everyLiveItemOnce_passes() {
            // Arrange: two live items.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();

            // Act and Assert: an order naming both once, the other way round, is accepted.
            assertThatCode(() -> validator.ensureLayoutCurrent(List.of(first, second), List.of(second, first)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An order missing an item added meanwhile is stale")
        void missingItem_isStale() {
            // Arrange: a second live item the order does not know of.
            UUID first = UUID.randomUUID();

            // Act and Assert: the order is refused as stale.
            assertThatThrownBy(() -> validator.ensureLayoutCurrent(List.of(first, UUID.randomUUID()), List.of(first)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE.getCode());
        }

        @Test
        @DisplayName("An order naming an item removed meanwhile is stale")
        void removedItem_isStale() {
            // Arrange: one live item, and an order that also names one that is gone.
            UUID first = UUID.randomUUID();

            // Act and Assert: the order is refused as stale.
            assertThatThrownBy(() -> validator.ensureLayoutCurrent(List.of(first), List.of(first, UUID.randomUUID())))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE.getCode());
        }

        @Test
        @DisplayName("An order naming an item twice is stale even when it names every live item")
        void repeatedItem_isStale() {
            // Arrange: two live items, and an order that names the first one twice.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();

            // Act and Assert: the order is refused as stale.
            assertThatThrownBy(() -> validator.ensureLayoutCurrent(List.of(first, second),
                    List.of(first, second, first)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE.getCode());
        }
    }

    @Nested
    @DisplayName("ensureChannelSpaceGroup: a channel goes only into a group of its own space")
    class EnsureChannelSpaceGroup {

        @Test
        @DisplayName("A group of the channel's space passes")
        void groupOfTheChannelSpace_passes() {
            // Arrange: a group of the channel's space.
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Projects").spaceId(spaceId).build();

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureChannelSpaceGroup(spaceId, group)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A group of another space is refused")
        void groupOfAnotherSpace_isRefused() {
            // Arrange: a group of a space other than the channel's.
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Projects").spaceId(UUID.randomUUID()).build();

            // Act and Assert: the check refuses the group with the space mismatch code.
            assertThatThrownBy(() -> validator.ensureChannelSpaceGroup(spaceId, group))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
        }

        @Test
        @DisplayName("A channel without a space, a purpose channel, goes into no group")
        void channelWithoutSpace_isRefused() {
            // Arrange: a group of some space, for a channel that has none.
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Projects").spaceId(spaceId).build();

            // Act and Assert: the check refuses the group with the space mismatch code.
            assertThatThrownBy(() -> validator.ensureChannelSpaceGroup(null, group))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
        }
    }
}
