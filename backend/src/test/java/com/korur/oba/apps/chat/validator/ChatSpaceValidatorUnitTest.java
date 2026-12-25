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
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Purpose:
 * Pins the check that hides a chat space from users who do not see it, and
 * the checks on a new space's members, on the organization's space limit, on
 * deleting a space that still holds a channel, on who may take a user off
 * a space, on the organization groups assigned to a space and on the
 * space's group limit, the version checks that keep a space or group
 * rename from overwriting a newer one, the refusal of a stale order, and
 * the rule that a channel goes only into a group of its own space.
 *
 * Bigger picture:
 * A space the user neither reads nor sees as an owner or admin must answer
 * exactly like a missing one, so its existence is not revealed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Chat space checks")
class ChatSpaceValidatorUnitTest {

    private final UUID spaceId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final UUID callerId = UUID.randomUUID();
    private final UUID groupId = UUID.randomUUID();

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
    @DisplayName("ensureSpaceMembersActive: only active members are named on a space")
    class EnsureSpaceMembersActive {

        @Test
        @DisplayName("Users who are all ACTIVE members pass")
        void activeMembers_pass() {
            // Act and Assert: a user who is an ACTIVE member passes.
            assertThatCode(() -> validator.ensureSpaceMembersActive(List.of(userId),
                    Map.of(userId, OrganizationMemberStatus.ACTIVE))).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A user without a membership is refused")
        void userWithoutMembership_isRefused() {
            // Act and Assert: a user with no membership is refused with the space member code.
            assertThatThrownBy(() -> validator.ensureSpaceMembersActive(List.of(userId), Map.of()))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_SPACE_MEMBER_INVALID.getCode());
        }

        @Test
        @DisplayName("A member who is not ACTIVE is refused")
        void disabledMember_isRefused() {
            // Act and Assert: a DISABLED member is refused with the space member code.
            assertThatThrownBy(() -> validator.ensureSpaceMembersActive(List.of(userId),
                    Map.of(userId, OrganizationMemberStatus.DISABLED)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_SPACE_MEMBER_INVALID.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceLimitNotReached: an organization has at most 50 spaces")
    class EnsureSpaceLimitNotReached {

        @Test
        @DisplayName("An organization below the limit may add a space")
        void belowLimit_passes() {
            // Act and Assert: one space below the limit passes.
            assertThatCode(() -> validator.ensureSpaceLimitNotReached(ChatConstant.MAX_SPACES_PER_ORGANIZATION - 1))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An organization at the limit is refused another space")
        void atLimit_isRefused() {
            // Act and Assert: an organization at the limit is refused with the limit code.
            assertThatThrownBy(() -> validator.ensureSpaceLimitNotReached(ChatConstant.MAX_SPACES_PER_ORGANIZATION))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_SPACE_LIMIT_REACHED.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceEmpty: a space with channels is not deleted")
    class EnsureSpaceEmpty {

        @Test
        @DisplayName("A space without channels passes")
        void emptySpace_passes() {
            // Act and Assert: a space without a live channel passes.
            assertThatCode(() -> validator.ensureSpaceEmpty(spaceId, false)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A space that holds a channel is a conflict")
        void spaceWithChannels_isConflict() {
            // Act and Assert: a space with a live channel is refused with the not-empty code.
            assertThatThrownBy(() -> validator.ensureSpaceEmpty(spaceId, true))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.STA_CHAT_SPACE_NOT_EMPTY.getCode());
        }
    }

    @Nested
    @DisplayName("ensureCanRemoveSpaceMember: who may take a user off a space's list")
    class EnsureCanRemoveSpaceMember {

        @Test
        @DisplayName("An owner or admin removes someone else")
        void ownerOrAdmin_removesAnyone() {
            // Arrange: an owner or admin takes off another user.
            boolean ownerOrAdmin = true;

            // Act and Assert: the removal is allowed.
            assertThatCode(() -> validator.ensureCanRemoveSpaceMember(spaceId, callerId, ownerOrAdmin, userId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A member leaves a space")
        void member_leaves() {
            // Arrange: a member takes themselves off.
            boolean ownerOrAdmin = false;

            // Act and Assert: leaving is allowed.
            assertThatCode(() -> validator.ensureCanRemoveSpaceMember(spaceId, callerId, ownerOrAdmin, callerId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A member who removes someone else is refused")
        void memberRemovesOther_isForbidden() {
            // Arrange: a member takes off another user.
            boolean ownerOrAdmin = false;

            // Act and Assert: the removal is refused with the removal code.
            assertThatThrownBy(() -> validator.ensureCanRemoveSpaceMember(spaceId, callerId, ownerOrAdmin, userId))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.SEC_CHAT_SPACE_MEMBER_REMOVE_REFUSED.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceOrganizationGroupsLive: only live groups of the organization are assigned to a space")
    class EnsureSpaceOrganizationGroupsLive {

        @Test
        @DisplayName("Groups that are all live groups of the organization pass")
        void liveGroups_pass() {
            // Arrange: both requested groups are live groups of the organization.
            UUID firstGroupId = UUID.randomUUID();
            UUID secondGroupId = UUID.randomUUID();

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureSpaceOrganizationGroupsLive(
                    List.of(firstGroupId, secondGroupId), List.of(secondGroupId, firstGroupId)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A group that is missing, deleted or of another organization is not found")
        void groupNotLive_isNotFound() {
            // Arrange: the second requested group is not among the live groups.
            UUID liveGroupId = UUID.randomUUID();
            UUID otherGroupId = UUID.randomUUID();

            // Act and Assert: the check answers as a missing group.
            assertThatThrownBy(() -> validator.ensureSpaceOrganizationGroupsLive(
                    List.of(liveGroupId, otherGroupId), List.of(liveGroupId)))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainAccessError.NOT_GROUP_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceOrganizationGroupLimitNotExceeded: how many organization groups a space carries")
    class EnsureSpaceOrganizationGroupLimitNotExceeded {

        @Test
        @DisplayName("A space with as many groups as the limit allows is within its limit")
        void groupsAtTheLimit_pass() {
            // Arrange: a space that carries exactly the most groups allowed, as passed below.

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureSpaceOrganizationGroupLimitNotExceeded(spaceId,
                    ChatConstant.MAX_ORGANIZATION_GROUPS_PER_SPACE))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A space with one group more than the limit allows is refused")
        void groupsAboveTheLimit_areRefused() {
            // Arrange: a space that carries one group more than allowed, as passed below.

            // Act and Assert: the check refuses it with the group limit code.
            assertThatThrownBy(() -> validator.ensureSpaceOrganizationGroupLimitNotExceeded(spaceId,
                    ChatConstant.MAX_ORGANIZATION_GROUPS_PER_SPACE + 1))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceOrganizationGroupAssigned: only an assigned group is taken off a space")
    class EnsureSpaceOrganizationGroupAssigned {

        @Test
        @DisplayName("A group whose assignment was taken off passes")
        void assignedGroup_passes() {
            // Arrange: one assignment was taken off, as passed below.

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureSpaceOrganizationGroupAssigned(spaceId, groupId, 1)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A group not assigned to the space is not found")
        void unassignedGroup_isNotFound() {
            // Arrange: no assignment was taken off, as passed below.

            // Act and Assert: the check answers as a group not assigned to the space.
            assertThatThrownBy(() -> validator.ensureSpaceOrganizationGroupAssigned(spaceId, groupId, 0))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_CHAT_SPACE_ORGANIZATION_GROUP_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceVersionCurrent: an update based on an outdated version is refused")
    class EnsureSpaceVersionCurrent {

        private final ChatSpace space = ChatSpace.builder().name("Board").version(3L).build();

        @Test
        @DisplayName("An update based on the stored version passes")
        void storedVersion_passes() {
            // Act and Assert: the version the space has now passes.
            assertThatCode(() -> validator.ensureSpaceVersionCurrent(space, 3L)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An update based on an older version is a conflict")
        void outdatedVersion_isConflict() {
            // Act and Assert: a version older than the stored one is refused with the outdated-version code.
            assertThatThrownBy(() -> validator.ensureSpaceVersionCurrent(space, 2L))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_SPACE_VERSION_OUTDATED.getCode());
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
    @DisplayName("ensureArrangedVersionCurrent: an arrangement based on an outdated item version is refused")
    class EnsureArrangedVersionCurrent {

        private final UUID itemId = UUID.randomUUID();

        @Test
        @DisplayName("An item named with its stored version passes")
        void storedVersion_passes() {
            // Act and Assert: the version the item has now passes.
            assertThatCode(() -> validator.ensureArrangedVersionCurrent(itemId, 3L, 3L)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An item named with an older version is a conflict")
        void outdatedVersion_isConflict() {
            // Act and Assert: a version older than the stored one is refused with the outdated-version code.
            assertThatThrownBy(() -> validator.ensureArrangedVersionCurrent(itemId, 3L, 2L))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_SPACE_VERSION_OUTDATED.getCode());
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

            // Act and Assert: the check refuses the group with the code for a group outside the channel's space.
            assertThatThrownBy(() -> validator.ensureChannelSpaceGroup(spaceId, group))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_GROUP_SPACE_MISMATCH.getCode());
        }

        @Test
        @DisplayName("A channel without a space, a purpose channel, goes into no group")
        void channelWithoutSpace_isRefused() {
            // Arrange: a group of some space, for a channel that has none.
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Projects").spaceId(spaceId).build();

            // Act and Assert: the check refuses the group with the code for a group outside the channel's space.
            assertThatThrownBy(() -> validator.ensureChannelSpaceGroup(null, group))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_GROUP_SPACE_MISMATCH.getCode());
        }
    }

    @Nested
    @DisplayName("ensureGeneralChannelSpaceNamed: a full update of a General channel names its space")
    class EnsureGeneralChannelSpaceNamed {

        @Test
        @DisplayName("A General channel with a space passes")
        void generalWithSpace_passes() {
            // Act and Assert: a General channel that names its space passes.
            assertThatCode(() -> validator.ensureGeneralChannelSpaceNamed(ChatChannelPurpose.GENERAL, spaceId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A purpose channel without a space passes")
        void purposeChannelWithoutSpace_passes() {
            // Act and Assert: a daily updates channel names no space and passes.
            assertThatCode(() -> validator.ensureGeneralChannelSpaceNamed(ChatChannelPurpose.DAILY_UPDATES, null))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A General channel without a space is refused")
        void generalWithoutSpace_isRefused() {
            // Act and Assert: a General channel that names no space is refused with the code for a missing space.
            assertThatThrownBy(() -> validator.ensureGeneralChannelSpaceNamed(ChatChannelPurpose.GENERAL, null))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_REQUIRED.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceGroupVersionCurrent: a group rename based on an outdated version is refused")
    class EnsureSpaceGroupVersionCurrent {

        private final ChatSpaceGroup group = ChatSpaceGroup.builder().name("Projects").version(2L).build();

        @Test
        @DisplayName("A rename based on the stored version passes")
        void storedVersion_passes() {
            // Act and Assert: the version the group has now passes.
            assertThatCode(() -> validator.ensureSpaceGroupVersionCurrent(group, 2L)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A rename based on an older version is a conflict")
        void outdatedVersion_isConflict() {
            // Act and Assert: a version older than the stored one is refused with the outdated-version code.
            assertThatThrownBy(() -> validator.ensureSpaceGroupVersionCurrent(group, 1L))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_SPACE_GROUP_VERSION_OUTDATED.getCode());
        }
    }
}
