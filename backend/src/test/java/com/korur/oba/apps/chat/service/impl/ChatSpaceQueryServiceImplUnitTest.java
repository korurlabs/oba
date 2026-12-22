package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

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
            // Arrange
            when(chatSpaceMemberRepository.existsReader(spaceId, userId)).thenReturn(true);

            // Act
            boolean member = service.isMember(spaceId, userId);

            // Assert
            assertThat(member).isTrue();
        }

        @Test
        @DisplayName("A user the space query does not resolve is no member")
        void unresolvedUser_isFalse() {
            // Arrange
            when(chatSpaceMemberRepository.existsReader(spaceId, userId)).thenReturn(false);

            // Act
            boolean member = service.isMember(spaceId, userId);

            // Assert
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
            UUID second = UUID.randomUUID();
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, userId))
                    .thenReturn(List.of(spaceId, second));

            // Act
            Set<UUID> spaceIds = service.findSpaceIdsByUser(organizationId, userId);

            // Assert
            assertThat(spaceIds).containsExactly(spaceId, second);
        }
    }

    @Nested
    @DisplayName("findMemberIds: listing the readers of a space")
    class FindMemberIds {

        @Test
        @DisplayName("The readers are the ones the space query resolves")
        void resolvedReaders_areReturned() {
            // Arrange
            List<UUID> readers = List.of(userId, UUID.randomUUID());
            when(chatSpaceMemberRepository.findReaderIds(spaceId)).thenReturn(readers);

            // Act
            List<UUID> memberIds = service.findMemberIds(spaceId);

            // Assert
            assertThat(memberIds).isEqualTo(readers);
        }
    }

    @Nested
    @DisplayName("findSpaceIdsByOrganizationGroup: listing the spaces an organization group is assigned to")
    class FindSpaceIdsByOrganizationGroup {

        @Test
        @DisplayName("The spaces are the ones the link query finds for the group")
        void assignedSpaces_areReturned() {
            // Arrange
            UUID groupId = UUID.randomUUID();
            when(chatSpaceOrganizationGroupRepository.findSpaceIdsByOrganizationIdAndGroupId(organizationId, groupId))
                    .thenReturn(List.of(spaceId));

            // Act
            List<UUID> spaceIds = service.findSpaceIdsByOrganizationGroup(organizationId, groupId);

            // Assert
            assertThat(spaceIds).containsExactly(spaceId);
        }
    }
}
