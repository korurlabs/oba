package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class ChatSpaceQueryServiceImplUnitTest {

    @Mock
    private ChatSpaceGroupRepository chatSpaceGroupRepository;
    @Mock
    private ChatSpaceMemberRepository chatSpaceMemberRepository;
    @Mock
    private ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;
    @Mock
    private ChatSpaceRepository chatSpaceRepository;
    @Mock
    private ChatSpaceMapper chatSpaceMapper;
    @Mock
    private ChatValidator chatValidator;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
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

    @Nested
    @DisplayName("listSpaces: listing the spaces a user sees in the rail")
    class ListSpaces {

        private final User user = ChatMocks.user("Ada", "Lovelace");
        private final ChatSpace readSpace = space();
        private final ChatSpace otherSpace = space();
        private final ChatSpaceResponse response = ChatSpaceResponse.builder().name("Board").build();

        @Test
        @DisplayName("A member sees only the spaces they read, in the organization's order")
        void member_seesTheSpacesTheyRead() {
            // Arrange
            givenRole(user.getId(), OrganizationMemberRole.MEMBER);
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, user.getId()))
                    .thenReturn(List.of(readSpace.getId()));
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId))
                    .thenReturn(List.of(otherSpace, readSpace));
            when(chatSpaceMapper.toListResponses(user.getId(), false, List.of(readSpace)))
                    .thenReturn(List.of(response));

            // Act
            List<ChatSpaceResponse> spaces = service.listSpaces(user, organizationId);

            // Assert
            assertThat(spaces).containsExactly(response);
        }

        @Test
        @DisplayName("An owner or admin sees every space of the organization")
        void admin_seesEverySpace() {
            // Arrange
            givenRole(user.getId(), OrganizationMemberRole.ADMIN);
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, user.getId())).thenReturn(List.of());
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId))
                    .thenReturn(List.of(otherSpace, readSpace));
            when(chatSpaceMapper.toListResponses(user.getId(), true, List.of(otherSpace, readSpace)))
                    .thenReturn(List.of(response, response));

            // Act
            List<ChatSpaceResponse> spaces = service.listSpaces(user, organizationId);

            // Assert
            assertThat(spaces).hasSize(2);
        }
    }

    @Nested
    @DisplayName("getEntityById: loading a live space of the organization")
    class GetEntityById {

        @Test
        @DisplayName("A live space of the organization is returned")
        void liveSpace_isReturned() {
            // Arrange
            ChatSpace space = space();
            when(chatSpaceRepository.findByIdAndOrganizationId(space.getId(), organizationId))
                    .thenReturn(Optional.of(space));

            // Act
            ChatSpace found = service.getEntityById(organizationId, space.getId());

            // Assert
            assertThat(found).isSameAs(space);
        }

        @Test
        @DisplayName("A missing, deleted or foreign space is not found")
        void missingSpace_isNotFound() {
            // Arrange
            when(chatSpaceRepository.findByIdAndOrganizationId(spaceId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.getEntityById(organizationId, spaceId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("getGroupEntityById: loading a section of the organization's spaces")
    class GetGroupEntityById {

        @Test
        @DisplayName("A live group of the organization is returned")
        void liveGroup_isReturned() {
            // Arrange
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Projects").spaceId(spaceId)
                    .organizationId(organizationId).build();
            group.setId(UUID.randomUUID());
            when(chatSpaceGroupRepository.findByIdAndOrganizationId(group.getId(), organizationId))
                    .thenReturn(Optional.of(group));

            // Act
            ChatSpaceGroup found = service.getGroupEntityById(organizationId, group.getId());

            // Assert
            assertThat(found).isSameAs(group);
        }

        @Test
        @DisplayName("A missing, deleted or foreign group is not found")
        void missingGroup_isNotFound() {
            // Arrange
            UUID groupId = UUID.randomUUID();
            when(chatSpaceGroupRepository.findByIdAndOrganizationId(groupId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.getGroupEntityById(organizationId, groupId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_CHAT_SPACE_GROUP_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("verifySpaceAccess: loading a space the user sees")
    class VerifySpaceAccess {

        @Test
        @DisplayName("A reader of the space gets it")
        void reader_getsTheSpace() {
            // Arrange
            ChatSpace space = space();
            when(chatSpaceRepository.findByIdAndOrganizationId(space.getId(), organizationId))
                    .thenReturn(Optional.of(space));
            givenRole(userId, OrganizationMemberRole.MEMBER);
            when(chatSpaceMemberRepository.existsReader(space.getId(), userId)).thenReturn(true);

            // Act
            ChatSpace found = service.verifySpaceAccess(organizationId, userId, space.getId());

            // Assert
            assertThat(found).isSameAs(space);
            verify(chatValidator).ensureSpaceSeen(space.getId(), userId, true);
        }

        @Test
        @DisplayName("A member who does not read the space is refused as if it did not exist")
        void nonReader_isNotFound() {
            // Arrange
            ChatSpace space = space();
            when(chatSpaceRepository.findByIdAndOrganizationId(space.getId(), organizationId))
                    .thenReturn(Optional.of(space));
            givenRole(userId, OrganizationMemberRole.MEMBER);
            when(chatSpaceMemberRepository.existsReader(space.getId(), userId)).thenReturn(false);
            doThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND))
                    .when(chatValidator).ensureSpaceSeen(space.getId(), userId, false);

            // Act and Assert
            assertThatThrownBy(() -> service.verifySpaceAccess(organizationId, userId, space.getId()))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("readsEverySpace: checking whether a user owns or administers the organization")
    class ReadsEverySpace {

        @Test
        @DisplayName("An owner reads every space")
        void owner_isTrue() {
            // Arrange
            givenRole(userId, OrganizationMemberRole.OWNER);

            // Act
            boolean everySpace = service.readsEverySpace(organizationId, userId);

            // Assert
            assertThat(everySpace).isTrue();
        }

        @Test
        @DisplayName("A guest does not")
        void guest_isFalse() {
            // Arrange
            givenRole(userId, OrganizationMemberRole.GUEST);

            // Act
            boolean everySpace = service.readsEverySpace(organizationId, userId);

            // Assert
            assertThat(everySpace).isFalse();
        }

        @Test
        @DisplayName("A user without a membership does not")
        void noMembership_isFalse() {
            // Arrange
            when(organizationMemberQueryService.findMember(organizationId, userId)).thenReturn(Optional.empty());

            // Act
            boolean everySpace = service.readsEverySpace(organizationId, userId);

            // Assert
            assertThat(everySpace).isFalse();
        }
    }

    private void givenRole(UUID memberId, OrganizationMemberRole role) {
        when(organizationMemberQueryService.findMember(organizationId, memberId))
                .thenReturn(Optional.of(OrganizationMember.builder().role(role).build()));
    }

    private ChatSpace space() {
        ChatSpace space = ChatSpace.builder().name("Board").organizationId(organizationId).build();
        space.setId(UUID.randomUUID());
        return space;
    }
}
