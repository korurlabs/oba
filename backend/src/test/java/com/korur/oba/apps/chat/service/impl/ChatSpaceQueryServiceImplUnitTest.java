package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class ChatSpaceQueryServiceImplUnitTest {

    @Mock
    private ChatSpaceMemberRepository chatSpaceMemberRepository;
    @Mock
    private ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ChatSpaceQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID spaceId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @Nested
    @DisplayName("isMember: checking whether a user reads a space")
    class IsMember {

        @Test
        @DisplayName("A user the space query resolves as a reader is a member")
        void resolvedReader_isTrue() {
            // Arrange: the space query finds the user among the readers of the space.
            when(chatSpaceMemberRepository.existsReader(spaceId, userId)).thenReturn(true);

            // Act: chat asks whether the user reads the space.
            boolean member = service.isMember(spaceId, userId);

            // Assert: the user counts as a member.
            assertThat(member).isTrue();
        }

        @Test
        @DisplayName("A user the space query does not resolve is no member")
        void unresolvedUser_isFalse() {
            // Arrange: the space query does not find the user among the readers of the space.
            when(chatSpaceMemberRepository.existsReader(spaceId, userId)).thenReturn(false);

            // Act: chat asks whether the user reads the space.
            boolean member = service.isMember(spaceId, userId);

            // Assert: the user does not count as a member.
            assertThat(member).isFalse();
        }
    }

    @Nested
    @DisplayName("findSpaceIdsByUser: listing the spaces a user reads")
    class FindSpaceIdsByUser {

        @Test
        @DisplayName("The spaces keep the organization's order")
        void readSpaces_keepTheirOrder() {
            // Arrange
            // The user reads two spaces, which the organization orders first and second.
            UUID second = UUID.randomUUID();
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, userId))
                    .thenReturn(List.of(spaceId, second));

            // Act: chat lists the spaces the user reads.
            Set<UUID> spacesTheUserReads = service.findSpaceIdsByUser(organizationId, userId);

            // Assert: both spaces come back, still first and second.
            assertThat(spacesTheUserReads).containsExactly(spaceId, second);
        }
    }

    @Nested
    @DisplayName("findMemberIds: listing the readers of a space")
    class FindMemberIds {

        @Test
        @DisplayName("The readers are the ones the space query resolves")
        void resolvedReaders_areReturned() {
            // Arrange: the space query finds two readers of the space.
            List<UUID> readers = List.of(userId, UUID.randomUUID());
            when(chatSpaceMemberRepository.findReaderIds(spaceId)).thenReturn(readers);

            // Act: chat lists the readers of the space.
            List<UUID> readersOfTheSpace = service.findMemberIds(spaceId);

            // Assert: exactly those two readers come back.
            assertThat(readersOfTheSpace).isEqualTo(readers);
        }
    }

    @Nested
    @DisplayName("findSpaceIdsByOrganizationGroup: listing the spaces an organization group is assigned to")
    class FindSpaceIdsByOrganizationGroup {

        @Test
        @DisplayName("The spaces are the ones the link query finds for the group")
        void assignedSpaces_areReturned() {
            // Arrange: the link query finds one space the organization group is assigned to.
            UUID groupId = UUID.randomUUID();
            when(chatSpaceOrganizationGroupRepository.findSpaceIdsByOrganizationIdAndGroupId(organizationId, groupId))
                    .thenReturn(List.of(spaceId));

            // Act: chat lists the spaces of the group.
            List<UUID> spacesOfTheGroup = service.findSpaceIdsByOrganizationGroup(organizationId, groupId);

            // Assert: that one space comes back.
            assertThat(spacesOfTheGroup).containsExactly(spaceId);
        }
    }
}
