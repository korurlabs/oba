package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatChannelMembersRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceLayoutRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrderRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrganizationGroupsRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.entity.ChatSpaceMember;
import com.korur.oba.apps.chat.entity.ChatSpaceOrganizationGroup;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.helper.ChatSpaceAccessHelper;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.event.OrganizationGroupMembersChangedEvent;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.access.service.OrganizationGroupQueryService;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

@ExtendWith(MockitoExtension.class)
class ChatSpaceServiceImplUnitTest {

    @Mock
    private ChatSpaceRepository chatSpaceRepository;
    @Mock
    private ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;
    @Mock
    private OrganizationQueryService organizationQueryService;
    @Mock
    private OrganizationGroupQueryService organizationGroupQueryService;
    @Mock
    private ChatSpaceMemberRepository chatSpaceMemberRepository;
    @Mock
    private ChatChannelRepository chatChannelRepository;
    @Mock
    private ChatSpaceGroupRepository chatSpaceGroupRepository;
    @Mock
    private ChatSpaceQueryService chatSpaceQueryService;
    @Mock
    private ChatSpaceAccessHelper chatSpaceAccessHelper;
    @Mock
    private ChatSpaceMapper chatSpaceMapper;
    @Mock
    private ChatValidator chatValidator;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private AppAccessValidator appAccessValidator;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ChatSpaceServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final User admin = ChatMocks.user("Ada", "Lovelace");

    // Saving a space gives it an id, as the database does.
    @BeforeEach
    void setUp() {
        lenient().when(chatSpaceRepository.save(any(ChatSpace.class))).thenAnswer(invocation -> {
            ChatSpace saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });
    }

    private void givenOrganizationNamed(String name) {
        Organization organization = Organization.builder().name(name).build();
        organization.setId(organizationId);
        when(organizationQueryService.getOrganizationEntityById(organizationId)).thenReturn(organization);
    }

    private ChatSpace savedSpace() {
        ArgumentCaptor<ChatSpace> saved = ArgumentCaptor.forClass(ChatSpace.class);
        verify(chatSpaceRepository).save(saved.capture());
        return saved.getValue();
    }

    @Nested
    @DisplayName("findOrCreateDefaultSpace: finding the space a general channel goes into")
    class FindOrCreateDefaultSpace {

        @Test
        @DisplayName("An organization with a live space keeps using its first one and nothing is created")
        void organizationWithSpace_returnsItsFirstSpace() {
            // Arrange
            ChatSpace first = ChatSpace.builder().name("Team").organizationId(organizationId).build();
            first.setId(UUID.randomUUID());
            when(chatSpaceRepository.findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(organizationId))
                    .thenReturn(Optional.of(first));

            // Act
            UUID spaceId = service.findOrCreateDefaultSpace(organizationId);

            // Assert
            assertThat(spaceId).isEqualTo(first.getId());
            verify(chatSpaceRepository, never()).save(any());
            verifyNoInteractions(chatSpaceOrganizationGroupRepository, organizationGroupQueryService);
        }

        @Test
        @DisplayName("An organization without a space gets one named after it with its Everyone group assigned")
        void organizationWithoutSpace_createsItWithEveryone() {
            // Arrange
            UUID everyoneGroupId = UUID.randomUUID();
            givenOrganizationNamed("Korur");
            when(chatSpaceRepository.findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(organizationId))
                    .thenReturn(Optional.empty());
            when(organizationGroupQueryService.findEveryoneGroupId(organizationId))
                    .thenReturn(Optional.of(everyoneGroupId));

            // Act
            UUID spaceId = service.findOrCreateDefaultSpace(organizationId);

            // Assert
            ChatSpace space = savedSpace();
            assertThat(spaceId).isEqualTo(space.getId());
            assertThat(space.getName()).isEqualTo("Korur");
            assertThat(space.getPosition()).isZero();
            assertThat(space.getOrganizationId()).isEqualTo(organizationId);
            assertThat(space.getCreatedBy()).isNull();
            ArgumentCaptor<ChatSpaceOrganizationGroup> link = ArgumentCaptor.forClass(ChatSpaceOrganizationGroup.class);
            verify(chatSpaceOrganizationGroupRepository).save(link.capture());
            assertThat(link.getValue().getSpaceId()).isEqualTo(spaceId);
            assertThat(link.getValue().getGroupId()).isEqualTo(everyoneGroupId);
        }

        @Test
        @DisplayName("A name longer than a space name is cut to 80 characters, as the backfill cuts it")
        void longOrganizationName_isCutToEightyCharacters() {
            // Arrange
            givenOrganizationNamed("🚀".repeat(100));
            when(chatSpaceRepository.findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(organizationId))
                    .thenReturn(Optional.empty());
            when(organizationGroupQueryService.findEveryoneGroupId(organizationId)).thenReturn(Optional.empty());

            // Act
            service.findOrCreateDefaultSpace(organizationId);

            // Assert
            assertThat(savedSpace().getName()).isEqualTo("🚀".repeat(80));
        }

        @Test
        @DisplayName("An organization without a live Everyone group gets the space without a group")
        void organizationWithoutEveryone_createsTheSpaceWithoutGroup() {
            // Arrange
            givenOrganizationNamed("Korur");
            when(chatSpaceRepository.findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(organizationId))
                    .thenReturn(Optional.empty());
            when(organizationGroupQueryService.findEveryoneGroupId(organizationId)).thenReturn(Optional.empty());

            // Act
            UUID spaceId = service.findOrCreateDefaultSpace(organizationId);

            // Assert
            assertThat(spaceId).isEqualTo(savedSpace().getId());
            verifyNoInteractions(chatSpaceOrganizationGroupRepository);
        }
    }

    private ChatSpace space(int position) {
        ChatSpace space = ChatSpace.builder().name("Space " + position).position(position)
                .organizationId(organizationId).build();
        space.setId(UUID.randomUUID());
        return space;
    }

    private ChatSpaceChangedEvent publishedEvent() {
        ArgumentCaptor<ChatSpaceChangedEvent> event = ArgumentCaptor.forClass(ChatSpaceChangedEvent.class);
        verify(applicationEventPublisher).publishEvent(event.capture());
        return event.getValue();
    }

    @Nested
    @DisplayName("createSpace: creating a space at the end of the organization's order")
    class CreateSpace {

        private final UUID memberId = UUID.randomUUID();
        private final ChatSpaceCreateRequest request = new ChatSpaceCreateRequest("Engineering", List.of(memberId), null);

        private void givenMapperBuildsTheSpaceAt(int position, ChatSpaceCreateRequest createRequest) {
            when(chatSpaceMapper.toEntity(organizationId, admin.getId(), position, createRequest)).thenReturn(
                    ChatSpace.builder().name("Engineering").position(position).createdBy(admin.getId())
                            .organizationId(organizationId).build());
        }

        @SuppressWarnings("unchecked")
        private List<ChatSpaceMember> savedMembers() {
            ArgumentCaptor<List<ChatSpaceMember>> members = ArgumentCaptor.forClass(List.class);
            verify(chatSpaceMemberRepository).saveAllAndFlush(members.capture());
            return members.getValue();
        }

        @Test
        @DisplayName("The space goes after the last one, created by the caller, with the caller and the members named")
        void validRequest_createsTheSpaceLastWithCreatorAndMembers() {
            // Arrange: the organization has spaces at positions 0 and 4, and the requested member is active.
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name("Engineering").build();
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId))
                    .thenReturn(List.of(space(0), space(4)));
            Map<UUID, OrganizationMemberStatus> statuses = Map.of(memberId, OrganizationMemberStatus.ACTIVE);
            when(organizationMemberQueryService.findStatusesByUserIds(organizationId, request.memberIds()))
                    .thenReturn(statuses);
            givenMapperBuildsTheSpaceAt(5, request);
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            when(chatSpaceMapper.toResponse(eq(admin.getId()), eq(true), any(ChatSpace.class))).thenReturn(answer);

            // Act: the admin creates the space.
            ChatSpaceResponse response = service.createSpace(admin, organizationId, request);

            // Assert: the space is stored at position 5, the admin and the member are named and everyone is told.
            assertThat(response).isSameAs(answer);
            ArgumentCaptor<ChatSpace> saved = ArgumentCaptor.forClass(ChatSpace.class);
            verify(chatSpaceRepository).save(saved.capture());
            assertThat(saved.getValue().getPosition()).isEqualTo(5);
            verify(chatValidator).ensureSpaceLimitNotReached(organizationId, 2);
            verify(chatValidator).ensureSpaceMembersActive(organizationId, request.memberIds(), statuses);
            verify(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.CHAT, request.memberIds());
            List<ChatSpaceMember> members = savedMembers();
            assertThat(members).extracting(ChatSpaceMember::getUserId).containsExactly(admin.getId(), memberId);
            assertThat(members).extracting(ChatSpaceMember::getSpaceId).containsOnly(saved.getValue().getId());
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.CREATED);
            assertThat(event.spaceId()).isEqualTo(saved.getValue().getId());
            assertThat(event.affectedUserIds()).containsExactly(admin.getId(), memberId);
        }

        @Test
        @DisplayName("The first space of an organization goes to the top of the order")
        void organizationWithoutSpace_putsTheSpaceFirst() {
            // Arrange: the organization has no live space yet.
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            givenMapperBuildsTheSpaceAt(0, request);

            // Act: the admin creates the space.
            service.createSpace(admin, organizationId, request);

            // Assert: the space is built at position 0.
            verify(chatSpaceMapper).toEntity(organizationId, admin.getId(), 0, request);
        }

        @Test
        @DisplayName("The organization is locked before its spaces are counted against the limit")
        void validRequest_locksTheOrganizationBeforeCounting() {
            // Arrange: the organization has no live space yet.
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            givenMapperBuildsTheSpaceAt(0, request);

            // Act: the admin creates the space.
            service.createSpace(admin, organizationId, request);

            // Assert: the lock comes first, so a create running at the same time counts after this one.
            InOrder order = inOrder(organizationQueryService, chatSpaceRepository, chatValidator);
            order.verify(organizationQueryService).lockOrganization(organizationId);
            order.verify(chatSpaceRepository).findByOrganizationIdOrderByPositionAscIdAsc(organizationId);
            order.verify(chatValidator).ensureSpaceLimitNotReached(organizationId, 0);
        }

        @Test
        @DisplayName("Requested organization groups are checked, assigned to the new space and then counted against its limit")
        void requestedGroups_areAssignedToTheNewSpaceAndCounted() {
            // Arrange: the request names one live group of the organization.
            UUID groupId = UUID.randomUUID();
            ChatSpaceCreateRequest withGroup = new ChatSpaceCreateRequest("Engineering", List.of(), List.of(groupId));
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            givenMapperBuildsTheSpaceAt(0, withGroup);
            when(chatSpaceOrganizationGroupRepository.findLiveGroupIdsByOrganizationIdAndIds(organizationId,
                    List.of(groupId))).thenReturn(List.of(groupId));
            when(chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(any(UUID.class))).thenReturn(1);

            // Act: the admin creates the space.
            service.createSpace(admin, organizationId, withGroup);

            // Assert: the group is checked, inserted for the new space and the count follows the insert.
            ArgumentCaptor<ChatSpace> saved = ArgumentCaptor.forClass(ChatSpace.class);
            verify(chatSpaceRepository).save(saved.capture());
            UUID spaceId = saved.getValue().getId();
            InOrder order = inOrder(chatValidator, chatSpaceOrganizationGroupRepository);
            order.verify(chatValidator).ensureSpaceOrganizationGroupsLive(organizationId, List.of(groupId),
                    List.of(groupId));
            order.verify(chatSpaceOrganizationGroupRepository).insertGroupsIfAbsent(spaceId, List.of(groupId),
                    admin.getId());
            order.verify(chatValidator).ensureSpaceOrganizationGroupLimitNotExceeded(spaceId, 1);
        }

        @Test
        @DisplayName("A create that names no groups assigns none")
        void noGroups_assignsNone() {
            // Arrange: the request names no groups.
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            givenMapperBuildsTheSpaceAt(0, request);

            // Act: the admin creates the space.
            service.createSpace(admin, organizationId, request);

            // Assert: no group is looked up or assigned.
            verifyNoInteractions(chatSpaceOrganizationGroupRepository);
        }

        @Test
        @DisplayName("An organization at its space limit gets no new space")
        void limitReached_createsNothing() {
            // Arrange: the validator refuses the organization's one space as the limit.
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId))
                    .thenReturn(List.of(space(0)));
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_LIMIT_REACHED))
                    .when(chatValidator).ensureSpaceLimitNotReached(organizationId, 1);

            // Act and Assert: the create is refused, nothing is stored and nobody is told.
            assertThatThrownBy(() -> service.createSpace(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class);
            verify(chatSpaceRepository, never()).save(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A member who is not active in the organization stops the create")
        void inactiveMember_createsNothing() {
            // Arrange: the requested member has no membership, which the validator refuses.
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            when(organizationMemberQueryService.findStatusesByUserIds(organizationId, request.memberIds()))
                    .thenReturn(Map.of());
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_MEMBER_INVALID))
                    .when(chatValidator).ensureSpaceMembersActive(organizationId, request.memberIds(), Map.of());

            // Act and Assert: the create is refused and nobody is named.
            assertThatThrownBy(() -> service.createSpace(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class);
            verify(chatSpaceRepository, never()).save(any());
            verify(chatSpaceMemberRepository, never()).saveAllAndFlush(any());
        }

        @Test
        @DisplayName("A member who may not open Chat stops the create")
        void memberWithoutChat_createsNothing() {
            // Arrange: the requested member is active but the app check refuses them.
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            doThrow(new ValidationException(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS))
                    .when(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.CHAT, request.memberIds());

            // Act and Assert: the create is refused and nothing is stored.
            assertThatThrownBy(() -> service.createSpace(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class);
            verify(chatSpaceRepository, never()).save(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A creator who also names themselves is named once")
        void creatorRequestedAsMember_isNamedOnce() {
            // Arrange: the admin asks to name themselves.
            ChatSpaceCreateRequest twice = new ChatSpaceCreateRequest("Engineering", List.of(admin.getId()), null);
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            givenMapperBuildsTheSpaceAt(0, twice);

            // Act: the admin creates the space.
            service.createSpace(admin, organizationId, twice);

            // Assert: one member row and one affected user, the admin.
            assertThat(savedMembers()).extracting(ChatSpaceMember::getUserId).containsExactly(admin.getId());
            assertThat(publishedEvent().affectedUserIds()).containsExactly(admin.getId());
        }
    }

    @Nested
    @DisplayName("updateSpace: renaming a space")
    class UpdateSpace {

        @Test
        @DisplayName("The space is renamed, saved and its readers are told")
        void existingSpace_isRenamedAndAnnounced() {
            // Arrange: a live space of the organization and the new name.
            ChatSpace space = space(2);
            UUID spaceId = space.getId();
            ChatSpaceUpdateRequest request = new ChatSpaceUpdateRequest("Design");
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name("Design").build();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(answer);

            // Act: the admin renames the space.
            ChatSpaceResponse response = service.updateSpace(admin, organizationId, spaceId, request);

            // Assert: the name is applied and saved, and the readers are told.
            assertThat(response).isSameAs(answer);
            verify(chatSpaceMapper).updateEntity(space, request);
            verify(chatSpaceRepository).save(space);
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.UPDATED);
            assertThat(event.spaceId()).isEqualTo(spaceId);
            assertThat(event.affectedUserIds()).isEmpty();
        }
    }

    @Nested
    @DisplayName("deleteSpace: deleting an empty space")
    class DeleteSpace {

        @Test
        @DisplayName("An empty space is deleted and the readers it had are told")
        void emptySpace_isDeletedAndItsReadersAreTold() {
            // Arrange: an empty space with one named reader.
            ChatSpace space = space(1);
            UUID readerId = UUID.randomUUID();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatChannelRepository.existsBySpaceId(space.getId())).thenReturn(false);
            when(chatSpaceQueryService.findMemberIds(space.getId())).thenReturn(List.of(readerId));

            // Act: the admin deletes the space.
            service.deleteSpace(organizationId, space.getId());

            // Assert: the space is deleted and the reader it had is told.
            verify(chatValidator).ensureSpaceEmpty(space.getId(), false);
            verify(chatSpaceRepository).delete(space);
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.DELETED);
            assertThat(event.affectedUserIds()).containsExactly(readerId);
        }

        @Test
        @DisplayName("The space row is locked before the channel check, so a channel create into it waits")
        void emptySpace_locksTheSpaceBeforeItChecksForChannels() {
            // Arrange: an empty space of the organization without named readers.
            ChatSpace space = space(1);
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatChannelRepository.existsBySpaceId(space.getId())).thenReturn(false);
            when(chatSpaceQueryService.findMemberIds(space.getId())).thenReturn(List.of());

            // Act: the admin deletes the space.
            service.deleteSpace(organizationId, space.getId());

            // Assert: the space lock comes first, then the channel check, then the delete.
            InOrder order = inOrder(chatSpaceRepository, chatChannelRepository);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(space.getId(), organizationId);
            order.verify(chatChannelRepository).existsBySpaceId(space.getId());
            order.verify(chatSpaceRepository).delete(space);
        }

        @Test
        @DisplayName("A space that holds a channel is not deleted")
        void spaceWithChannels_isNotDeleted() {
            // Arrange: the space still holds a live channel, which the validator refuses.
            ChatSpace space = space(1);
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatChannelRepository.existsBySpaceId(space.getId())).thenReturn(true);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_NOT_EMPTY))
                    .when(chatValidator).ensureSpaceEmpty(space.getId(), true);

            // Act and Assert: the delete is refused, the space stays and nobody is told.
            assertThatThrownBy(() -> service.deleteSpace(organizationId, space.getId()))
                    .isInstanceOf(ConflictException.class);
            verify(chatSpaceRepository, never()).delete(any(ChatSpace.class));
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("addMembers: naming users on a space")
    class AddMembers {

        @Test
        @DisplayName("Active members with Chat are named in one statement and told with the readers")
        void activeMembers_areNamedAndAnnounced() {
            // Arrange: two active members who may open Chat, one of them named on the space already.
            ChatSpace space = space(0);
            UUID newcomerId = UUID.randomUUID();
            UUID alreadyNamedId = UUID.randomUUID();
            ChatChannelMembersRequest request = new ChatChannelMembersRequest(List.of(newcomerId, alreadyNamedId));
            Map<UUID, OrganizationMemberStatus> statuses = Map.of(newcomerId, OrganizationMemberStatus.ACTIVE,
                    alreadyNamedId, OrganizationMemberStatus.ACTIVE);
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name(space.getName()).build();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(organizationMemberQueryService.findStatusesByUserIds(organizationId, request.userIds()))
                    .thenReturn(statuses);
            when(chatSpaceMemberRepository.insertMembersIfAbsent(space.getId(), request.userIds())).thenReturn(1);
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(answer);

            // Act: the admin names both on the space.
            ChatSpaceResponse response = service.addMembers(admin, organizationId, space.getId(), request);

            // Assert: both are checked and named, the space comes back and the change names both users.
            assertThat(response).isSameAs(answer);
            verify(chatValidator).ensureSpaceMembersActive(organizationId, request.userIds(), statuses);
            verify(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.CHAT, request.userIds());
            verify(chatSpaceMemberRepository).insertMembersIfAbsent(space.getId(), request.userIds());
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.MEMBERS_ADDED);
            assertThat(event.spaceId()).isEqualTo(space.getId());
            assertThat(event.affectedUserIds()).containsExactly(newcomerId, alreadyNamedId);
        }

        @Test
        @DisplayName("A user who is no active member names nobody and tells nobody")
        void inactiveMember_namesNobody() {
            // Arrange: a user without a membership in the organization.
            ChatSpace space = space(0);
            ChatChannelMembersRequest request = new ChatChannelMembersRequest(List.of(UUID.randomUUID()));
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(organizationMemberQueryService.findStatusesByUserIds(organizationId, request.userIds()))
                    .thenReturn(Map.of());
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_MEMBER_INVALID))
                    .when(chatValidator).ensureSpaceMembersActive(organizationId, request.userIds(), Map.of());

            // Act and Assert: the request is refused before anyone is named or told.
            assertThatThrownBy(() -> service.addMembers(admin, organizationId, space.getId(), request))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(chatSpaceMemberRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("A member who may not open Chat names nobody and tells nobody")
        void memberWithoutChat_namesNobody() {
            // Arrange: an active member without access to Chat.
            ChatSpace space = space(0);
            UUID memberId = UUID.randomUUID();
            ChatChannelMembersRequest request = new ChatChannelMembersRequest(List.of(memberId));
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(organizationMemberQueryService.findStatusesByUserIds(organizationId, request.userIds()))
                    .thenReturn(Map.of(memberId, OrganizationMemberStatus.ACTIVE));
            doThrow(new ValidationException(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS))
                    .when(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.CHAT, request.userIds());

            // Act and Assert: the request is refused before anyone is named or told.
            assertThatThrownBy(() -> service.addMembers(admin, organizationId, space.getId(), request))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(chatSpaceMemberRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("A space of another organization names nobody")
        void unknownSpace_namesNobody() {
            // Arrange: a space ID the organization does not have.
            UUID spaceId = UUID.randomUUID();
            ChatChannelMembersRequest request = new ChatChannelMembersRequest(List.of(UUID.randomUUID()));
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert: the request answers as a missing space and names nobody.
            assertThatThrownBy(() -> service.addMembers(admin, organizationId, spaceId, request))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatSpaceMemberRepository, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("removeMember: taking a user off a space's list")
    class RemoveMember {

        @Test
        @DisplayName("An allowed removal takes the user off and tells the readers and the user")
        void allowedRemoval_removesAndAnnounces() {
            // Arrange: an admin takes a named user off a space the admin sees.
            ChatSpace space = space(0);
            UUID userId = UUID.randomUUID();
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            when(chatSpaceMemberRepository.deleteBySpaceIdAndUserId(space.getId(), userId)).thenReturn(1);

            // Act: the admin removes the user.
            service.removeMember(admin, organizationId, space.getId(), userId);

            // Assert: the checks ran, the row is gone and the change names the removed user.
            verify(chatSpaceQueryService).verifySpaceAccess(organizationId, admin.getId(), space.getId());
            verify(chatValidator).ensureCanRemoveSpaceMember(space.getId(), admin.getId(), true, userId);
            verify(chatSpaceMemberRepository).deleteBySpaceIdAndUserId(space.getId(), userId);
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.MEMBERS_REMOVED);
            assertThat(event.affectedUserIds()).containsExactly(userId);
        }

        @Test
        @DisplayName("A member who removes someone else removes nobody")
        void refusedRemoval_removesNobody() {
            // Arrange: a caller who is no owner or admin takes off someone else.
            ChatSpace space = space(0);
            UUID otherId = UUID.randomUUID();
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of());
            doThrow(new ForbiddenException(ExceptionDomainKazanError.SEC_CHAT_SPACE_MEMBER_REMOVE_REFUSED))
                    .when(chatValidator).ensureCanRemoveSpaceMember(space.getId(), admin.getId(), false, otherId);

            // Act and Assert: the removal is refused, nothing is deleted and nobody is told.
            assertThatThrownBy(() -> service.removeMember(admin, organizationId, space.getId(), otherId))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(chatSpaceMemberRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("A space the caller does not see is reported missing before any permission check")
        void unseenSpace_isNotFound() {
            // Arrange: the caller does not see the space.
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceQueryService.verifySpaceAccess(organizationId, admin.getId(), spaceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert: the removal answers as a missing space, with no check or delete after it.
            assertThatThrownBy(() -> service.removeMember(admin, organizationId, spaceId, admin.getId()))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatValidator, chatSpaceMemberRepository, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("addOrganizationGroups: assigning organization groups to a space")
    class AddOrganizationGroups {

        @Test
        @DisplayName("Live groups are assigned in one statement and only the users they bring in are told")
        void liveGroups_areAssignedAndNewReadersAnnounced() {
            // Arrange: one live group that brings in a newcomer, next to a reader named on the space already.
            ChatSpace space = space(0);
            UUID groupId = UUID.randomUUID();
            UUID namedId = UUID.randomUUID();
            UUID newcomerId = UUID.randomUUID();
            ChatSpaceOrganizationGroupsRequest request = new ChatSpaceOrganizationGroupsRequest(List.of(groupId));
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name(space.getName()).build();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceOrganizationGroupRepository.findLiveGroupIdsByOrganizationIdAndIds(organizationId,
                    request.groupIds())).thenReturn(List.of(groupId));
            when(chatSpaceQueryService.findMemberIds(space.getId()))
                    .thenReturn(List.of(namedId), List.of(namedId, newcomerId));
            when(chatSpaceOrganizationGroupRepository.insertGroupsIfAbsent(space.getId(), request.groupIds(),
                    admin.getId())).thenReturn(1);
            when(chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(space.getId())).thenReturn(1);
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(answer);

            // Act: the admin assigns the group.
            ChatSpaceResponse response = service.addOrganizationGroups(admin, organizationId, space.getId(), request);

            // Assert: the group is checked, assigned and counted, the space comes back and only the newcomer is named.
            assertThat(response).isSameAs(answer);
            verify(chatValidator).ensureSpaceOrganizationGroupsLive(organizationId, request.groupIds(),
                    List.of(groupId));
            verify(chatSpaceOrganizationGroupRepository).insertGroupsIfAbsent(space.getId(), request.groupIds(),
                    admin.getId());
            verify(chatValidator).ensureSpaceOrganizationGroupLimitNotExceeded(space.getId(), 1);
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.ORGANIZATION_GROUPS_ADDED);
            assertThat(event.spaceId()).isEqualTo(space.getId());
            assertThat(event.affectedUserIds()).containsExactly(newcomerId);
        }

        @Test
        @DisplayName("A group that is no live group of the organization assigns nothing and tells nobody")
        void groupNotLive_assignsNothing() {
            // Arrange: the requested group is not among the organization's live groups.
            ChatSpace space = space(0);
            UUID groupId = UUID.randomUUID();
            ChatSpaceOrganizationGroupsRequest request = new ChatSpaceOrganizationGroupsRequest(List.of(groupId));
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceOrganizationGroupRepository.findLiveGroupIdsByOrganizationIdAndIds(organizationId,
                    request.groupIds())).thenReturn(List.of());
            doThrow(new NotFoundException(ExceptionDomainAccessError.NOT_GROUP_FOUND))
                    .when(chatValidator).ensureSpaceOrganizationGroupsLive(organizationId, request.groupIds(),
                            List.of());

            // Act and Assert: the assignment is refused before anything is written or told.
            assertThatThrownBy(() -> service.addOrganizationGroups(admin, organizationId, space.getId(), request))
                    .isInstanceOf(NotFoundException.class);
            verify(chatSpaceOrganizationGroupRepository, never()).insertGroupsIfAbsent(any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("Going above the space's group limit tells nobody")
        void limitExceeded_tellsNobody() {
            // Arrange: once the group is assigned the space would carry 51 live groups.
            ChatSpace space = space(0);
            UUID groupId = UUID.randomUUID();
            ChatSpaceOrganizationGroupsRequest request = new ChatSpaceOrganizationGroupsRequest(List.of(groupId));
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(space.getId())).thenReturn(51);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED))
                    .when(chatValidator).ensureSpaceOrganizationGroupLimitNotExceeded(space.getId(), 51);

            // Act and Assert: the assignment is refused, which rolls it back, and nobody is told.
            assertThatThrownBy(() -> service.addOrganizationGroups(admin, organizationId, space.getId(), request))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("The space row is locked before the groups are counted, so a concurrent assign waits")
        void assign_locksTheSpaceBeforeItCountsTheGroups() {
            // Arrange: one live group assigned to a space without readers.
            ChatSpace space = space(0);
            UUID groupId = UUID.randomUUID();
            ChatSpaceOrganizationGroupsRequest request = new ChatSpaceOrganizationGroupsRequest(List.of(groupId));
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceOrganizationGroupRepository.findLiveGroupIdsByOrganizationIdAndIds(organizationId,
                    request.groupIds())).thenReturn(List.of(groupId));
            when(chatSpaceQueryService.findMemberIds(space.getId())).thenReturn(List.of());
            when(chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(space.getId())).thenReturn(1);

            // Act: the admin assigns the group.
            service.addOrganizationGroups(admin, organizationId, space.getId(), request);

            // Assert: the space lock comes first, then the assign, then the count.
            InOrder order = inOrder(chatSpaceRepository, chatSpaceOrganizationGroupRepository);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(space.getId(), organizationId);
            order.verify(chatSpaceOrganizationGroupRepository).insertGroupsIfAbsent(space.getId(), request.groupIds(),
                    admin.getId());
            order.verify(chatSpaceOrganizationGroupRepository).countLiveGroupsBySpaceId(space.getId());
        }

        @Test
        @DisplayName("A space of another organization assigns nothing")
        void unknownSpace_assignsNothing() {
            // Arrange: a space ID that names no live space of the organization.
            UUID spaceId = UUID.randomUUID();
            ChatSpaceOrganizationGroupsRequest request =
                    new ChatSpaceOrganizationGroupsRequest(List.of(UUID.randomUUID()));
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert: the space is reported missing and no group is looked up or assigned.
            assertThatThrownBy(() -> service.addOrganizationGroups(admin, organizationId, spaceId, request))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatSpaceOrganizationGroupRepository, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("removeOrganizationGroup: taking an organization group off a space")
    class RemoveOrganizationGroup {

        @Test
        @DisplayName("Members who read only through the group lose the space and are told")
        void assignedGroup_isRemovedAndLostReadersAnnounced() {
            // Arrange: a named reader and a reader who reads only through the group.
            ChatSpace space = space(0);
            UUID groupId = UUID.randomUUID();
            UUID namedId = UUID.randomUUID();
            UUID groupOnlyId = UUID.randomUUID();
            when(chatSpaceQueryService.findMemberIds(space.getId()))
                    .thenReturn(List.of(namedId, groupOnlyId), List.of(namedId));
            when(chatSpaceOrganizationGroupRepository.deleteBySpaceIdAndGroupId(space.getId(), groupId)).thenReturn(1);

            // Act: the admin takes the group off.
            service.removeOrganizationGroup(organizationId, space.getId(), groupId);

            // Assert: the group was assigned, and only the reader who read through it is named as losing the space.
            verify(chatSpaceQueryService).getEntityById(organizationId, space.getId());
            verify(chatValidator).ensureSpaceOrganizationGroupAssigned(space.getId(), groupId, 1);
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_REMOVED);
            assertThat(event.affectedUserIds()).containsExactly(groupOnlyId);
        }

        @Test
        @DisplayName("A group not assigned to the space is reported missing and tells nobody")
        void unassignedGroup_isNotFound() {
            // Arrange: taking the group off removes no assignment.
            ChatSpace space = space(0);
            UUID groupId = UUID.randomUUID();
            when(chatSpaceOrganizationGroupRepository.deleteBySpaceIdAndGroupId(space.getId(), groupId)).thenReturn(0);
            doThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_ORGANIZATION_GROUP_FOUND))
                    .when(chatValidator).ensureSpaceOrganizationGroupAssigned(space.getId(), groupId, 0);

            // Act and Assert: the group is reported missing and nobody is told.
            assertThatThrownBy(() -> service.removeOrganizationGroup(organizationId, space.getId(), groupId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A space of another organization removes nothing")
        void unknownSpace_removesNothing() {
            // Arrange: a space ID that names no live space of the organization.
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert: the space is reported missing and no group is taken off.
            assertThatThrownBy(() -> service.removeOrganizationGroup(organizationId, spaceId, UUID.randomUUID()))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatSpaceOrganizationGroupRepository, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("applyOrganizationGroupMembersChange: applying a group's committed member change to the spaces it reaches")
    class ApplyOrganizationGroupMembersChange {

        private final UUID groupId = UUID.randomUUID();
        private final UUID spaceId = UUID.randomUUID();

        @Test
        @DisplayName("A user who left the group and reads the space by no other path is told")
        void memberLeftAndLostSpace_isTold() {
            // Arrange: the space's readers now do not include the user who left.
            UUID leaverId = UUID.randomUUID();
            when(chatSpaceQueryService.findSpaceIdsByOrganizationGroup(organizationId, groupId))
                    .thenReturn(List.of(spaceId));
            when(chatSpaceQueryService.findMemberIds(spaceId)).thenReturn(List.of(UUID.randomUUID()));

            // Act: the committed member change is applied.
            service.applyOrganizationGroupMembersChange(new OrganizationGroupMembersChangedEvent(organizationId,
                    groupId, Set.of(), Set.of(leaverId)));

            // Assert: one change for the space names the user who lost it.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_MEMBERS_CHANGED);
            assertThat(event.spaceId()).isEqualTo(spaceId);
            assertThat(event.affectedUserIds()).containsExactly(leaverId);
        }

        @Test
        @DisplayName("A user who joined the group gains the space and is told")
        void memberJoined_isTold() {
            // Arrange: the space's readers now include the user who joined.
            UUID joinerId = UUID.randomUUID();
            when(chatSpaceQueryService.findSpaceIdsByOrganizationGroup(organizationId, groupId))
                    .thenReturn(List.of(spaceId));
            when(chatSpaceQueryService.findMemberIds(spaceId)).thenReturn(List.of(joinerId));

            // Act: the committed member change is applied.
            service.applyOrganizationGroupMembersChange(new OrganizationGroupMembersChangedEvent(organizationId,
                    groupId, Set.of(joinerId), Set.of()));

            // Assert: the change names the user who gained the space.
            assertThat(publishedEvent().affectedUserIds()).containsExactly(joinerId);
        }

        @Test
        @DisplayName("A user who left the group but still reads the space by name keeps it and nobody is told")
        void memberLeftButStillReads_changesNothing() {
            // Arrange: the user who left the group is still named on the space.
            UUID namedId = UUID.randomUUID();
            when(chatSpaceQueryService.findSpaceIdsByOrganizationGroup(organizationId, groupId))
                    .thenReturn(List.of(spaceId));
            when(chatSpaceQueryService.findMemberIds(spaceId)).thenReturn(List.of(namedId));

            // Act: the committed member change is applied.
            service.applyOrganizationGroupMembersChange(new OrganizationGroupMembersChangedEvent(organizationId,
                    groupId, Set.of(), Set.of(namedId)));

            // Assert: nobody is told.
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("orderSpaces: setting the organization's shared space order")
    class OrderSpaces {

        private final ChatSpace first = space(0);
        private final ChatSpace second = space(1);
        private final ChatSpaceOrderRequest request =
                new ChatSpaceOrderRequest(List.of(second.getId(), first.getId()));

        private void givenTheOrganizationHasTwoSpaces() {
            when(chatSpaceRepository.findByOrganizationIdForUpdate(organizationId)).thenReturn(List.of(first, second));
        }

        @Test
        @DisplayName("Each space takes its place in the order, checked against the locked live spaces")
        void currentOrder_placesEverySpace() {
            // Arrange: two spaces, and an order that puts the second one on top.
            givenTheOrganizationHasTwoSpaces();
            List<ChatSpaceResponse> spaceList = List.of(ChatSpaceResponse.builder().name("Space 1").build());
            when(chatSpaceQueryService.listSpaces(admin, organizationId)).thenReturn(spaceList);

            // Act: the admin saves the order.
            List<ChatSpaceResponse> response = service.orderSpaces(admin, organizationId, request);

            // Assert: the order was checked against the live spaces, the second space is on top, and the caller
            // gets the space list in the new order.
            verify(chatValidator).ensureLayoutCurrent(organizationId, List.of(first.getId(), second.getId()),
                    request.spaceIds());
            assertThat(second.getPosition()).isZero();
            assertThat(first.getPosition()).isEqualTo(1);
            verify(chatSpaceRepository).saveAllAndFlush(List.of(first, second));
            assertThat(response).isSameAs(spaceList);
        }

        @Test
        @DisplayName("The readers of every space hear that the order changed")
        void currentOrder_tellsTheReadersOfEverySpace() {
            // Arrange: two spaces, each with its own readers.
            givenTheOrganizationHasTwoSpaces();

            // Act: the admin saves the order.
            service.orderSpaces(admin, organizationId, request);

            // Assert: one order change is published per space.
            ArgumentCaptor<ChatSpaceChangedEvent> events = ArgumentCaptor.forClass(ChatSpaceChangedEvent.class);
            verify(applicationEventPublisher, times(2)).publishEvent(events.capture());
            assertThat(events.getAllValues()).extracting(ChatSpaceChangedEvent::type)
                    .containsOnly(ChatSpaceChangedEvent.Type.ORDER_CHANGED);
            assertThat(events.getAllValues()).extracting(ChatSpaceChangedEvent::spaceId)
                    .containsExactly(first.getId(), second.getId());
        }

        @Test
        @DisplayName("An order built from an old list moves no space and tells nobody")
        void staleOrder_movesNothing() {
            // Arrange: the order names a space that is not live, so the check refuses it.
            when(chatSpaceRepository.findByOrganizationIdForUpdate(organizationId)).thenReturn(List.of(first));
            ChatSpaceOrderRequest staleRequest = new ChatSpaceOrderRequest(List.of(UUID.randomUUID()));
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE)).when(chatValidator)
                    .ensureLayoutCurrent(organizationId, List.of(first.getId()), staleRequest.spaceIds());

            // Act and Assert: the order is refused, no space moves and nobody is told.
            assertThatThrownBy(() -> service.orderSpaces(admin, organizationId, staleRequest))
                    .isInstanceOf(ConflictException.class);
            assertThat(first.getPosition()).isZero();
            verify(chatSpaceRepository, never()).saveAllAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("updateLayout: setting a space's shared channel layout")
    class UpdateLayout {

        private final ChatSpace space = space(0);
        private final UUID spaceId = space.getId();
        private final ChatSpaceGroup design = group(0);
        private final ChatSpaceGroup sales = group(1);
        private final ChatChannel general = channel(null, 0);
        private final ChatChannel mockups = channel(design.getId(), 0);
        private final ChatChannel leads = channel(sales.getId(), 0);
        // Mockups leaves its group, general joins sales behind leads, and sales goes above design.
        private final ChatSpaceLayoutRequest request = new ChatSpaceLayoutRequest(List.of(mockups.getId()), List.of(
                new ChatSpaceLayoutRequest.Group(sales.getId(), List.of(leads.getId(), general.getId())),
                new ChatSpaceLayoutRequest.Group(design.getId(), List.of())));

        private ChatSpaceGroup group(int position) {
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Group " + position).position(position)
                    .spaceId(spaceId).organizationId(organizationId).build();
            group.setId(UUID.randomUUID());
            return group;
        }

        private ChatChannel channel(UUID spaceGroupId, int position) {
            ChatChannel channel = ChatChannel.builder().name("channel-" + position).organizationId(organizationId)
                    .spaceId(spaceId).spaceGroupId(spaceGroupId).position(position).build();
            channel.setId(UUID.randomUUID());
            return channel;
        }

        private void givenTheSpaceHasTwoGroupsAndThreeChannels() {
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId)).thenReturn(space);
            when(chatSpaceGroupRepository.findBySpaceIdOrderByPositionAscIdAsc(spaceId))
                    .thenReturn(List.of(design, sales));
            when(chatChannelRepository.findBySpaceId(spaceId)).thenReturn(List.of(general, mockups, leads));
        }

        @Test
        @DisplayName("Groups and channels take the places the layout gives them, and a channel may change group")
        void currentLayout_placesGroupsAndChannels() {
            // Arrange: two groups and three channels, and a layout that moves two channels and swaps the groups.
            givenTheSpaceHasTwoGroupsAndThreeChannels();
            ChatSpaceResponse spaceAnswer = ChatSpaceResponse.builder().name("Space 0").build();
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(spaceAnswer);

            // Act: the admin saves the layout.
            ChatSpaceResponse response = service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: both lists were checked, every group and channel sits where the layout puts it, and the
            // caller gets the space.
            verify(chatValidator).ensureLayoutCurrent(spaceId, List.of(design.getId(), sales.getId()),
                    List.of(sales.getId(), design.getId()));
            verify(chatValidator).ensureLayoutCurrent(spaceId,
                    List.of(general.getId(), mockups.getId(), leads.getId()),
                    List.of(mockups.getId(), leads.getId(), general.getId()));
            assertThat(sales.getPosition()).isZero();
            assertThat(design.getPosition()).isEqualTo(1);
            assertThat(mockups.getSpaceGroupId()).isNull();
            assertThat(mockups.getPosition()).isZero();
            assertThat(leads.getSpaceGroupId()).isEqualTo(sales.getId());
            assertThat(leads.getPosition()).isZero();
            assertThat(general.getSpaceGroupId()).isEqualTo(sales.getId());
            assertThat(general.getPosition()).isEqualTo(1);
            verify(chatSpaceGroupRepository).saveAll(List.of(design, sales));
            verify(chatChannelRepository).saveAll(List.of(general, mockups, leads));
            assertThat(response).isSameAs(spaceAnswer);
        }

        @Test
        @DisplayName("The space's readers hear that its layout changed")
        void currentLayout_tellsTheSpaceReaders() {
            // Arrange: two groups and three channels.
            givenTheSpaceHasTwoGroupsAndThreeChannels();

            // Act: the admin saves the layout.
            service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: one layout change is published for the space, naming nobody in particular.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.LAYOUT_CHANGED);
            assertThat(event.spaceId()).isEqualTo(spaceId);
            assertThat(event.affectedUserIds()).isEmpty();
        }

        @Test
        @DisplayName("Saves in one space wait on the space row lock before reading its groups and channels")
        void concurrentLayouts_lockTheSpaceBeforeReading() {
            // Arrange: two groups and three channels.
            givenTheSpaceHasTwoGroupsAndThreeChannels();

            // Act: the admin saves the layout.
            service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: the space row lock comes first, then the reads the check is held against.
            InOrder order = inOrder(chatSpaceRepository, chatSpaceGroupRepository, chatChannelRepository);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
            order.verify(chatSpaceGroupRepository).findBySpaceIdOrderByPositionAscIdAsc(spaceId);
            order.verify(chatChannelRepository).findBySpaceId(spaceId);
        }

        @Test
        @DisplayName("A layout that misses a channel added meanwhile moves nothing and tells nobody")
        void staleLayout_movesNothing() {
            // Arrange: the channel check refuses, as a channel was added after the layout was loaded.
            givenTheSpaceHasTwoGroupsAndThreeChannels();
            // The group check runs first with other arguments and passes, so the refusal is stubbed leniently.
            lenient().doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE))
                    .when(chatValidator)
                    .ensureLayoutCurrent(spaceId, List.of(general.getId(), mockups.getId(), leads.getId()),
                            List.of(mockups.getId(), leads.getId(), general.getId()));

            // Act and Assert: the layout is refused, nothing moves and nobody is told.
            assertThatThrownBy(() -> service.updateLayout(admin, organizationId, spaceId, request))
                    .isInstanceOf(ConflictException.class);
            assertThat(general.getSpaceGroupId()).isNull();
            verify(chatChannelRepository, never()).saveAll(any());
            verify(chatSpaceGroupRepository, never()).saveAll(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A space of another organization is not found and nothing moves")
        void unknownSpace_movesNothing() {
            // Arrange: a space ID that names no live space of the organization.
            UUID unknownSpaceId = UUID.randomUUID();
            when(chatSpaceQueryService.getEntityById(organizationId, unknownSpaceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert: the space is reported missing and no group or channel is read.
            assertThatThrownBy(() -> service.updateLayout(admin, organizationId, unknownSpaceId, request))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatSpaceGroupRepository, chatChannelRepository, applicationEventPublisher);
        }
    }
}
