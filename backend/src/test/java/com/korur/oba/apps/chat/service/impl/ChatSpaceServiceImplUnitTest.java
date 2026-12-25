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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceLayoutRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceMembersRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrderRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrganizationGroupsRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceLayoutResponse;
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
import com.korur.oba.apps.chat.validator.ChatSpaceValidator;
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
    private ChatSpaceValidator chatSpaceValidator;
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

    // A live space of the organization at the given place in its order.
    private ChatSpace aSpaceAt(int position) {
        ChatSpace space = ChatSpace.builder().name("Space " + position).position(position)
                .organizationId(organizationId).build();
        space.setId(UUID.randomUUID());
        return space;
    }

    // The space change the create published for its readers.
    private ChatSpaceChangedEvent publishedEvent() {
        ArgumentCaptor<ChatSpaceChangedEvent> event = ArgumentCaptor.forClass(ChatSpaceChangedEvent.class);
        verify(applicationEventPublisher).publishEvent(event.capture());
        return event.getValue();
    }

    @Nested
    @DisplayName("createSpace: creating a space at the end of the organization's order")
    class CreateSpace {

        private final UUID memberId = UUID.randomUUID();
        private final ChatSpaceCreateRequest request = new ChatSpaceCreateRequest("Engineering", List.of(memberId), List.of());

        // The organization has these live spaces, and the mapper builds the new space from the request.
        private void anOrganizationWithSpaces(ChatSpaceCreateRequest createRequest, ChatSpace... liveSpaces) {
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId))
                    .thenReturn(List.of(liveSpaces));
            when(chatSpaceMapper.toEntity(organizationId, createRequest)).thenReturn(
                    ChatSpace.builder().name("Engineering").organizationId(organizationId).build());
        }

        // The member rows the create stored for the new space.
        @SuppressWarnings("unchecked")
        private List<ChatSpaceMember> savedMembers() {
            ArgumentCaptor<List<ChatSpaceMember>> members = ArgumentCaptor.forClass(List.class);
            verify(chatSpaceMemberRepository).saveAllAndFlush(members.capture());
            return members.getValue();
        }

        @Test
        @DisplayName("The new space goes after the organization's last space")
        void organizationWithSpaces_putsTheSpaceLast() {
            // Arrange: the organization has spaces at positions 0 and 4.
            anOrganizationWithSpaces(request, aSpaceAt(0), aSpaceAt(4));

            // Act: the admin creates the space.
            service.createSpace(admin, organizationId, request);

            // Assert: the space is stored at position 5, right after the last one, with the admin as its creator.
            assertThat(savedSpace().getPosition()).isEqualTo(5);
            assertThat(savedSpace().getCreatedBy()).isEqualTo(admin.getId());
        }

        @Test
        @DisplayName("The first space of an organization goes to the top of the order")
        void organizationWithoutSpace_putsTheSpaceFirst() {
            // Arrange: the organization has no live space yet.
            anOrganizationWithSpaces(request);

            // Act: the admin creates the space.
            service.createSpace(admin, organizationId, request);

            // Assert: the space is stored at position 0.
            assertThat(savedSpace().getPosition()).isZero();
        }

        @Test
        @DisplayName("The organization is locked before its spaces are counted against the limit")
        void validRequest_locksTheOrganizationBeforeCounting() {
            // Arrange: the organization has no live space yet.
            anOrganizationWithSpaces(request);

            // Act: the admin creates the space.
            service.createSpace(admin, organizationId, request);

            // Assert: the lock comes first, so a create running at the same time counts after this one.
            InOrder order = inOrder(organizationQueryService, chatSpaceRepository, chatSpaceValidator);
            order.verify(organizationQueryService).lockOrganization(organizationId);
            order.verify(chatSpaceRepository).findByOrganizationIdOrderByPositionAscIdAsc(organizationId);
            order.verify(chatSpaceValidator).ensureSpaceLimitNotReached(0);
        }

        @Test
        @DisplayName("The creator and then the requested members are named on the new space")
        void validRequest_namesTheCreatorAndTheMembers() {
            // Arrange: the organization has no live space yet.
            anOrganizationWithSpaces(request);

            // Act: the admin creates the space with one member.
            service.createSpace(admin, organizationId, request);

            // Assert: the admin and the member read the new space, the admin first.
            List<ChatSpaceMember> members = savedMembers();
            assertThat(members).extracting(ChatSpaceMember::getUserId).containsExactly(admin.getId(), memberId);
            assertThat(members).extracting(ChatSpaceMember::getSpaceId).containsOnly(savedSpace().getId());
        }

        @Test
        @DisplayName("The new space is announced to the people named on it")
        void validRequest_announcesTheSpaceToThePeopleNamed() {
            // Arrange: the organization has no live space yet.
            anOrganizationWithSpaces(request);

            // Act: the admin creates the space with one member.
            service.createSpace(admin, organizationId, request);

            // Assert: a created change of the new space names the admin and the member.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.CREATED);
            assertThat(event.spaceId()).isEqualTo(savedSpace().getId());
            assertThat(event.affectedUserIds()).containsExactly(admin.getId(), memberId);
        }

        @Test
        @DisplayName("An owner or admin gets the new space marked as one they read in full")
        void ownerOrAdmin_getsTheSpaceAsAnOwnerOrAdmin() {
            // Arrange: the creator is an admin of the organization, and the mapper answers the space for an admin.
            anOrganizationWithSpaces(request);
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name("Engineering").build();
            when(chatSpaceMapper.toResponse(eq(admin.getId()), eq(true), any(ChatSpace.class))).thenReturn(answer);

            // Act: the admin creates the space.
            ChatSpaceResponse createdSpace = service.createSpace(admin, organizationId, request);

            // Assert: the admin gets the space as the mapper answers it for an owner or admin.
            assertThat(createdSpace).isSameAs(answer);
        }

        @Test
        @DisplayName("Requested organization groups are checked, assigned to the new space and then counted against its limit")
        void requestedGroups_areAssignedToTheNewSpaceAndCounted() {
            // Arrange: the request names one live group of the organization.
            UUID groupId = UUID.randomUUID();
            ChatSpaceCreateRequest withGroup = new ChatSpaceCreateRequest("Engineering", List.of(), List.of(groupId));
            anOrganizationWithSpaces(withGroup);
            when(organizationGroupQueryService.findLiveGroupIds(organizationId, List.of(groupId)))
                    .thenReturn(List.of(groupId));
            when(chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(any(UUID.class))).thenReturn(1);

            // Act: the admin creates the space.
            service.createSpace(admin, organizationId, withGroup);

            // Assert: the group is checked, inserted for the new space and the count follows the insert.
            ArgumentCaptor<ChatSpace> saved = ArgumentCaptor.forClass(ChatSpace.class);
            verify(chatSpaceRepository).save(saved.capture());
            UUID spaceId = saved.getValue().getId();
            InOrder order = inOrder(chatSpaceValidator, chatSpaceOrganizationGroupRepository);
            order.verify(chatSpaceValidator).ensureSpaceOrganizationGroupsLive(List.of(groupId),
                    List.of(groupId));
            order.verify(chatSpaceOrganizationGroupRepository).insertGroupsIfAbsent(spaceId, List.of(groupId),
                    admin.getId());
            order.verify(chatSpaceValidator).ensureSpaceOrganizationGroupLimitNotExceeded(spaceId, 1);
        }

        @Test
        @DisplayName("A create that names no groups assigns none")
        void noGroups_assignsNone() {
            // Arrange: the request names no groups.
            anOrganizationWithSpaces(request);

            // Act: the admin creates the space.
            service.createSpace(admin, organizationId, request);

            // Assert: no group is looked up or assigned.
            verifyNoInteractions(chatSpaceOrganizationGroupRepository);
        }

        @Test
        @DisplayName("An organization at its space limit gets no new space")
        void limitReached_createsNothing() {
            // Arrange: the organization has one space, which the validator refuses as the limit.
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId))
                    .thenReturn(List.of(aSpaceAt(0)));
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_LIMIT_REACHED))
                    .when(chatSpaceValidator).ensureSpaceLimitNotReached(1);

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
                    .when(chatSpaceValidator).ensureSpaceMembersActive(request.memberIds(), Map.of());

            // Act and Assert: the create is refused and nobody is named.
            assertThatThrownBy(() -> service.createSpace(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class);
            verify(chatSpaceRepository, never()).save(any());
            verify(chatSpaceMemberRepository, never()).saveAllAndFlush(any());
        }

        @Test
        @DisplayName("A member who may not open Chat stops the create")
        void memberWithoutChat_createsNothing() {
            // Arrange: the requested member is active, but the app check refuses them.
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            doThrow(new ValidationException(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS))
                    .when(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.CHAT, request.memberIds());

            // Act and Assert: the create is refused, nothing is stored and nobody is told.
            assertThatThrownBy(() -> service.createSpace(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class);
            verify(chatSpaceRepository, never()).save(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A creator who also names themselves is named once")
        void creatorRequestedAsMember_isNamedOnce() {
            // Arrange: the admin asks to name themselves in an organization without a space.
            ChatSpaceCreateRequest twice = new ChatSpaceCreateRequest("Engineering", List.of(admin.getId()), List.of());
            anOrganizationWithSpaces(twice);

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

        private final ChatSpace space = aSpaceAt(2);
        private final ChatSpaceUpdateRequest request = new ChatSpaceUpdateRequest("Design", 0L);

        @Test
        @DisplayName("The new name is applied to the space and stored")
        void existingSpace_isRenamedAndStored() {
            // Arrange: a live space of the organization.
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);

            // Act: the admin renames the space.
            service.updateSpace(admin, organizationId, space.getId(), request);

            // Assert: the space is locked and its version checked before the new name is applied and stored.
            InOrder order = inOrder(chatSpaceRepository, chatSpaceValidator, chatSpaceMapper);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(space.getId(), organizationId);
            order.verify(chatSpaceValidator).ensureSpaceVersionCurrent(space, 0L);
            order.verify(chatSpaceMapper).updateEntity(space, request);
            order.verify(chatSpaceRepository).saveAndFlush(space);
        }

        @Test
        @DisplayName("A rename based on an outdated version is refused and nothing is stored")
        void outdatedVersion_isRefusedAndNothingStored() {
            // Arrange: a live space of the organization, changed since the client read it.
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            ConflictException outdated = new ConflictException(
                    ExceptionDomainKazanError.STA_CHAT_SPACE_VERSION_OUTDATED);
            doThrow(outdated).when(chatSpaceValidator).ensureSpaceVersionCurrent(space, 0L);

            // Act and Assert: the rename is refused with the validator's conflict.
            assertThatThrownBy(() -> service.updateSpace(admin, organizationId, space.getId(), request))
                    .isSameAs(outdated);
            // Assert: the space keeps its name and nothing is announced.
            verify(chatSpaceMapper, never()).updateEntity(space, request);
            verify(chatSpaceRepository, never()).saveAndFlush(space);
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("The rename is announced to the space's readers, naming nobody new")
        void existingSpace_announcesTheRename() {
            // Arrange: a live space of the organization, whose id is kept as the change must name it.
            UUID spaceId = space.getId();
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId)).thenReturn(space);

            // Act: the admin renames the space.
            service.updateSpace(admin, organizationId, spaceId, request);

            // Assert: an updated change of the space is published without affected users.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.UPDATED);
            assertThat(event.spaceId()).isEqualTo(spaceId);
            assertThat(event.affectedUserIds()).isEmpty();
        }

        @Test
        @DisplayName("An owner or admin gets the renamed space marked as one they read in full")
        void ownerOrAdmin_getsTheRenamedSpaceAsAnOwnerOrAdmin() {
            // Arrange: the caller is an admin, the stored space is the renamed one, and the mapper answers it for an
            // admin.
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceRepository.saveAndFlush(space)).thenReturn(space);
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name("Design").build();
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(answer);

            // Act: the admin renames the space.
            ChatSpaceResponse updatedSpace = service.updateSpace(admin, organizationId, space.getId(), request);

            // Assert: the admin gets the space as the mapper answers it for an owner or admin.
            assertThat(updatedSpace).isSameAs(answer);
        }
    }

    @Nested
    @DisplayName("deleteSpace: deleting an empty space")
    class DeleteSpace {

        private final ChatSpace space = aSpaceAt(1);

        // The space is a live space of the organization, and whether it still holds a live channel.
        private void aSpaceOfTheOrganizationThatHoldsChannels(boolean holdsChannels) {
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatChannelRepository.existsBySpaceId(space.getId())).thenReturn(holdsChannels);
        }

        @Test
        @DisplayName("An empty space is deleted")
        void emptySpace_isDeleted() {
            // Arrange: an empty space of the organization.
            aSpaceOfTheOrganizationThatHoldsChannels(false);

            // Act: the admin deletes the space.
            service.deleteSpace(organizationId, space.getId());

            // Assert: the space is deleted.
            verify(chatSpaceRepository).delete(space);
        }

        @Test
        @DisplayName("The readers a deleted space had are told it is gone")
        void emptySpace_tellsTheReadersItHad() {
            // Arrange: an empty space of the organization with one named reader.
            aSpaceOfTheOrganizationThatHoldsChannels(false);
            UUID readerId = UUID.randomUUID();
            when(chatSpaceQueryService.findMemberIds(space.getId())).thenReturn(List.of(readerId));

            // Act: the admin deletes the space.
            service.deleteSpace(organizationId, space.getId());

            // Assert: a deleted change of the space names the reader it had.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.DELETED);
            assertThat(event.affectedUserIds()).containsExactly(readerId);
        }

        @Test
        @DisplayName("The space row is locked before the channel check, so a channel create into it waits")
        void emptySpace_locksTheSpaceBeforeItChecksForChannels() {
            // Arrange: an empty space of the organization.
            aSpaceOfTheOrganizationThatHoldsChannels(false);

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
            aSpaceOfTheOrganizationThatHoldsChannels(true);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_NOT_EMPTY))
                    .when(chatSpaceValidator).ensureSpaceEmpty(space.getId(), true);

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

        private final ChatSpace space = aSpaceAt(0);
        private final UUID newcomerId = UUID.randomUUID();
        private final UUID alreadyNamedId = UUID.randomUUID();
        private final ChatSpaceMembersRequest request =
                new ChatSpaceMembersRequest(List.of(newcomerId, alreadyNamedId));

        // The space is a live space of the organization, and both requested users are active members of it.
        private void aSpaceAndTwoActiveMembers() {
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(organizationMemberQueryService.findStatusesByUserIds(organizationId, request.userIds()))
                    .thenReturn(Map.of(newcomerId, OrganizationMemberStatus.ACTIVE,
                            alreadyNamedId, OrganizationMemberStatus.ACTIVE));
        }

        @Test
        @DisplayName("The requested users are named in one statement")
        void activeMembers_areNamedInOneStatement() {
            // Arrange: two active members who may open Chat.
            aSpaceAndTwoActiveMembers();

            // Act: the admin names both on the space.
            service.addMembers(admin, organizationId, space.getId(), request);

            // Assert: both go in with the one statement that leaves a user named already as they are.
            verify(chatSpaceMemberRepository).insertMembersIfAbsent(space.getId(), request.userIds());
        }

        @Test
        @DisplayName("The space row is locked before anything is read, so a concurrent removal waits for the add")
        void add_locksTheSpaceFirst() {
            // Arrange: two active members who may open Chat.
            aSpaceAndTwoActiveMembers();

            // Act: the admin names both on the space.
            service.addMembers(admin, organizationId, space.getId(), request);

            // Assert: the space lock comes first, then the space lookup, then the insert.
            InOrder order = inOrder(chatSpaceRepository, chatSpaceQueryService, chatSpaceMemberRepository);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(space.getId(), organizationId);
            order.verify(chatSpaceQueryService).getEntityById(organizationId, space.getId());
            order.verify(chatSpaceMemberRepository).insertMembersIfAbsent(space.getId(), request.userIds());
        }

        @Test
        @DisplayName("The change is announced with every requested user, the one named already included")
        void activeMembers_areAnnounced() {
            // Arrange: two active members, one of them named on the space already.
            aSpaceAndTwoActiveMembers();
            when(chatSpaceMemberRepository.insertMembersIfAbsent(space.getId(), request.userIds())).thenReturn(1);

            // Act: the admin names both on the space.
            service.addMembers(admin, organizationId, space.getId(), request);

            // Assert: a members-added change of the space names both users.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.MEMBERS_ADDED);
            assertThat(event.spaceId()).isEqualTo(space.getId());
            assertThat(event.affectedUserIds()).containsExactly(newcomerId, alreadyNamedId);
        }

        @Test
        @DisplayName("An owner or admin gets the space marked as one they read in full")
        void ownerOrAdmin_getsTheSpaceAsAnOwnerOrAdmin() {
            // Arrange: the caller is an admin, and the mapper answers the space for an admin.
            aSpaceAndTwoActiveMembers();
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name(space.getName()).build();
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(answer);

            // Act: the admin names both on the space.
            ChatSpaceResponse spaceWithItsMembers = service.addMembers(admin, organizationId, space.getId(), request);

            // Assert: the admin gets the space as the mapper answers it for an owner or admin.
            assertThat(spaceWithItsMembers).isSameAs(answer);
        }

        @Test
        @DisplayName("A user who is no active member names nobody and tells nobody")
        void inactiveMember_namesNobody() {
            // Arrange: the requested users have no membership, which the validator refuses.
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(organizationMemberQueryService.findStatusesByUserIds(organizationId, request.userIds()))
                    .thenReturn(Map.of());
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_MEMBER_INVALID))
                    .when(chatSpaceValidator).ensureSpaceMembersActive(request.userIds(), Map.of());

            // Act and Assert: the request is refused before anyone is named or told.
            assertThatThrownBy(() -> service.addMembers(admin, organizationId, space.getId(), request))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(chatSpaceMemberRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("A member who may not open Chat names nobody and tells nobody")
        void memberWithoutChat_namesNobody() {
            // Arrange: both users are active members, but the app access check refuses them.
            aSpaceAndTwoActiveMembers();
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
            // Arrange: the organization has no such space.
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId()))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert: the request answers as a missing space and names nobody.
            assertThatThrownBy(() -> service.addMembers(admin, organizationId, space.getId(), request))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatSpaceMemberRepository, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("removeMember: taking a user off a space's list")
    class RemoveMember {

        private final ChatSpace space = aSpaceAt(0);
        private final UUID userId = UUID.randomUUID();

        @Test
        @DisplayName("An allowed removal takes the user off the list")
        void allowedRemoval_takesTheUserOff() {
            // Arrange: the admin sees the space, and the user is named on it.
            when(chatSpaceMemberRepository.deleteBySpaceIdAndUserId(space.getId(), userId)).thenReturn(1);

            // Act: the admin takes the user off.
            service.removeMember(admin, organizationId, space.getId(), userId);

            // Assert: the user's row of the space is deleted.
            verify(chatSpaceMemberRepository).deleteBySpaceIdAndUserId(space.getId(), userId);
        }

        @Test
        @DisplayName("The space row is locked before the access check, so a concurrent group removal sees this one")
        void removal_locksTheSpaceFirst() {
            // Arrange: the admin sees the space.

            // Act: the admin takes the user off.
            service.removeMember(admin, organizationId, space.getId(), userId);

            // Assert: the space lock comes first, then the access check, then the delete.
            InOrder order = inOrder(chatSpaceRepository, chatSpaceQueryService, chatSpaceMemberRepository);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(space.getId(), organizationId);
            order.verify(chatSpaceQueryService).verifySpaceAccess(organizationId, admin.getId(), space.getId());
            order.verify(chatSpaceMemberRepository).deleteBySpaceIdAndUserId(space.getId(), userId);
        }

        @Test
        @DisplayName("An allowed removal is announced with the removed user")
        void allowedRemoval_namesTheRemovedUser() {
            // Arrange: the admin sees the space.

            // Act: the admin takes the user off.
            service.removeMember(admin, organizationId, space.getId(), userId);

            // Assert: a members-removed change of the space names the removed user.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.MEMBERS_REMOVED);
            assertThat(event.affectedUserIds()).containsExactly(userId);
        }

        @Test
        @DisplayName("The removal check learns that the caller owns or administers the organization")
        void ownerOrAdmin_isCheckedAsOwnerOrAdmin() {
            // Arrange: the caller is an admin of the organization.
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));

            // Act: the admin takes the user off.
            service.removeMember(admin, organizationId, space.getId(), userId);

            // Assert: the check is told the caller may take anyone off.
            verify(chatSpaceValidator).ensureCanRemoveSpaceMember(space.getId(), admin.getId(), true, userId);
        }

        @Test
        @DisplayName("A member who removes someone else removes nobody")
        void refusedRemoval_removesNobody() {
            // Arrange: the caller is no owner or admin, and the check refuses removing someone else.
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of());
            doThrow(new ForbiddenException(ExceptionDomainKazanError.SEC_CHAT_SPACE_MEMBER_REMOVE_REFUSED))
                    .when(chatSpaceValidator).ensureCanRemoveSpaceMember(space.getId(), admin.getId(), false, userId);

            // Act and Assert: the removal is refused, nothing is deleted and nobody is told.
            assertThatThrownBy(() -> service.removeMember(admin, organizationId, space.getId(), userId))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(chatSpaceMemberRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("A space the caller does not see is reported missing before any permission check")
        void unseenSpace_isNotFound() {
            // Arrange: the caller does not see the space.
            when(chatSpaceQueryService.verifySpaceAccess(organizationId, admin.getId(), space.getId()))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert: the removal answers as a missing space, with no check or delete after it.
            assertThatThrownBy(() -> service.removeMember(admin, organizationId, space.getId(), userId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatSpaceValidator, chatSpaceMemberRepository, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("addOrganizationGroups: assigning organization groups to a space")
    class AddOrganizationGroups {

        private final ChatSpace space = aSpaceAt(0);
        private final UUID groupId = UUID.randomUUID();
        private final UUID namedId = UUID.randomUUID();
        private final UUID newcomerId = UUID.randomUUID();
        private final ChatSpaceOrganizationGroupsRequest request =
                new ChatSpaceOrganizationGroupsRequest(List.of(groupId));

        // One live group of the organization that brings in a newcomer next to a reader named on the space,
        // and leaves the space with one live group.
        private void aSpaceAndALiveGroupThatBringsInANewcomer() {
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(organizationGroupQueryService.findLiveGroupIds(organizationId, request.groupIds()))
                    .thenReturn(List.of(groupId));
            when(chatSpaceQueryService.findMemberIds(space.getId()))
                    .thenReturn(List.of(namedId), List.of(namedId, newcomerId));
            when(chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(space.getId())).thenReturn(1);
        }

        @Test
        @DisplayName("Live groups are assigned in one statement")
        void liveGroups_areAssignedInOneStatement() {
            // Arrange: one live group of the organization.
            aSpaceAndALiveGroupThatBringsInANewcomer();

            // Act: the admin assigns the group.
            service.addOrganizationGroups(admin, organizationId, space.getId(), request);

            // Assert: the group goes in with the one statement that leaves an assigned group as it is.
            verify(chatSpaceOrganizationGroupRepository).insertGroupsIfAbsent(space.getId(), request.groupIds(),
                    admin.getId());
        }

        @Test
        @DisplayName("Only the users the groups bring in are announced as gaining the space")
        void liveGroups_announceOnlyTheUsersTheyBringIn() {
            // Arrange: the group brings in a newcomer; another reader is named on the space already.
            aSpaceAndALiveGroupThatBringsInANewcomer();

            // Act: the admin assigns the group.
            service.addOrganizationGroups(admin, organizationId, space.getId(), request);

            // Assert: a groups-added change of the space names the newcomer only.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.ORGANIZATION_GROUPS_ADDED);
            assertThat(event.spaceId()).isEqualTo(space.getId());
            assertThat(event.affectedUserIds()).containsExactly(newcomerId);
        }

        @Test
        @DisplayName("An owner or admin gets the space marked as one they read in full")
        void ownerOrAdmin_getsTheSpaceAsAnOwnerOrAdmin() {
            // Arrange: the caller is an admin, and the mapper answers the space for an admin.
            aSpaceAndALiveGroupThatBringsInANewcomer();
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name(space.getName()).build();
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(answer);

            // Act: the admin assigns the group.
            ChatSpaceResponse spaceWithItsGroups = service.addOrganizationGroups(admin, organizationId,
                    space.getId(), request);

            // Assert: the admin gets the space as the mapper answers it for an owner or admin.
            assertThat(spaceWithItsGroups).isSameAs(answer);
        }

        @Test
        @DisplayName("The space row is locked before the groups are counted, so a concurrent assign waits")
        void assign_locksTheSpaceBeforeItCountsTheGroups() {
            // Arrange: one live group of the organization.
            aSpaceAndALiveGroupThatBringsInANewcomer();

            // Act: the admin assigns the group.
            service.addOrganizationGroups(admin, organizationId, space.getId(), request);

            // Assert: the space lock comes first, then the assign, then the count the limit is checked on.
            InOrder order = inOrder(chatSpaceRepository, chatSpaceOrganizationGroupRepository, chatSpaceValidator);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(space.getId(), organizationId);
            order.verify(chatSpaceOrganizationGroupRepository).insertGroupsIfAbsent(space.getId(), request.groupIds(),
                    admin.getId());
            order.verify(chatSpaceOrganizationGroupRepository).countLiveGroupsBySpaceId(space.getId());
            order.verify(chatSpaceValidator).ensureSpaceOrganizationGroupLimitNotExceeded(space.getId(), 1);
        }

        @Test
        @DisplayName("Going above the space's group limit tells nobody")
        void limitExceeded_tellsNobody() {
            // Arrange: once the group is assigned the space would carry one group more than allowed.
            int groupsAboveTheLimit = ChatConstant.MAX_ORGANIZATION_GROUPS_PER_SPACE + 1;
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(space.getId()))
                    .thenReturn(groupsAboveTheLimit);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED))
                    .when(chatSpaceValidator).ensureSpaceOrganizationGroupLimitNotExceeded(space.getId(),
                            groupsAboveTheLimit);

            // Act and Assert: the assignment is refused, which rolls it back, and nobody is told.
            assertThatThrownBy(() -> service.addOrganizationGroups(admin, organizationId, space.getId(), request))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A group that is no live group of the organization assigns nothing and tells nobody")
        void groupNotLive_assignsNothing() {
            // Arrange: the requested group is not among the organization's live groups, which the validator refuses.
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(organizationGroupQueryService.findLiveGroupIds(organizationId, request.groupIds()))
                    .thenReturn(List.of());
            doThrow(new NotFoundException(ExceptionDomainAccessError.NOT_GROUP_FOUND))
                    .when(chatSpaceValidator).ensureSpaceOrganizationGroupsLive(request.groupIds(), List.of());

            // Act and Assert: the assignment is refused before anything is written or told.
            assertThatThrownBy(() -> service.addOrganizationGroups(admin, organizationId, space.getId(), request))
                    .isInstanceOf(NotFoundException.class);
            verify(chatSpaceOrganizationGroupRepository, never()).insertGroupsIfAbsent(any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A space of another organization assigns nothing")
        void unknownSpace_assignsNothing() {
            // Arrange: the organization has no such space.
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId()))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert: the space is reported missing and no group is looked up or assigned.
            assertThatThrownBy(() -> service.addOrganizationGroups(admin, organizationId, space.getId(), request))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatSpaceOrganizationGroupRepository, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("removeOrganizationGroup: taking an organization group off a space")
    class RemoveOrganizationGroup {

        private final ChatSpace space = aSpaceAt(0);
        private final UUID groupId = UUID.randomUUID();
        private final UUID namedId = UUID.randomUUID();
        private final UUID groupOnlyId = UUID.randomUUID();

        // The group is assigned to the space; one reader is named on it, another reads it only through the group.
        private void aSpaceWithAnAssignedGroupAndAGroupOnlyReader() {
            when(chatSpaceQueryService.findMemberIds(space.getId()))
                    .thenReturn(List.of(namedId, groupOnlyId), List.of(namedId));
            when(chatSpaceOrganizationGroupRepository.deleteBySpaceIdAndGroupId(space.getId(), groupId)).thenReturn(1);
        }

        @Test
        @DisplayName("An assigned group passes the assignment check with the one assignment taken off")
        void assignedGroup_isCheckedAsAssigned() {
            // Arrange: the group is assigned to the space.
            aSpaceWithAnAssignedGroupAndAGroupOnlyReader();

            // Act: the admin takes the group off.
            service.removeOrganizationGroup(organizationId, space.getId(), groupId);

            // Assert: the check learns that one assignment was taken off.
            verify(chatSpaceValidator).ensureSpaceOrganizationGroupAssigned(space.getId(), groupId, 1);
        }

        @Test
        @DisplayName("The space row is locked before the readers are read, so a concurrent removal is seen")
        void removal_locksTheSpaceBeforeItReadsTheReaders() {
            // Arrange: the group is assigned to the space.
            aSpaceWithAnAssignedGroupAndAGroupOnlyReader();

            // Act: the admin takes the group off.
            service.removeOrganizationGroup(organizationId, space.getId(), groupId);

            // Assert: the space lock comes first, then the space lookup, the readers before, and the delete.
            InOrder order = inOrder(chatSpaceRepository, chatSpaceQueryService, chatSpaceOrganizationGroupRepository);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(space.getId(), organizationId);
            order.verify(chatSpaceQueryService).getEntityById(organizationId, space.getId());
            order.verify(chatSpaceQueryService).findMemberIds(space.getId());
            order.verify(chatSpaceOrganizationGroupRepository).deleteBySpaceIdAndGroupId(space.getId(), groupId);
        }

        @Test
        @DisplayName("Only the members who read through the group alone are announced as losing the space")
        void assignedGroup_announcesOnlyTheUsersWhoLostTheSpace() {
            // Arrange: a named reader and a reader who reads only through the group.
            aSpaceWithAnAssignedGroupAndAGroupOnlyReader();

            // Act: the admin takes the group off.
            service.removeOrganizationGroup(organizationId, space.getId(), groupId);

            // Assert: a group-removed change of the space names the group-only reader.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_REMOVED);
            assertThat(event.affectedUserIds()).containsExactly(groupOnlyId);
        }

        @Test
        @DisplayName("A group not assigned to the space is reported missing and tells nobody")
        void unassignedGroup_isNotFound() {
            // Arrange: taking the group off removes no assignment, which the validator refuses.
            when(chatSpaceOrganizationGroupRepository.deleteBySpaceIdAndGroupId(space.getId(), groupId)).thenReturn(0);
            doThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_ORGANIZATION_GROUP_FOUND))
                    .when(chatSpaceValidator).ensureSpaceOrganizationGroupAssigned(space.getId(), groupId, 0);

            // Act and Assert: the group is reported missing and nobody is told.
            assertThatThrownBy(() -> service.removeOrganizationGroup(organizationId, space.getId(), groupId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A space of another organization removes nothing")
        void unknownSpace_removesNothing() {
            // Arrange: the organization has no such space.
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId()))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert: the space is reported missing and no group is taken off.
            assertThatThrownBy(() -> service.removeOrganizationGroup(organizationId, space.getId(), groupId))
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
        @DisplayName("A group assigned to no space locks no space, reads no readers and tells nobody")
        void groupInNoSpace_locksAndReadsNothing() {
            // Arrange: the group is assigned to no space, the common case for an organization group.
            when(chatSpaceQueryService.findSpaceIdsByOrganizationGroup(organizationId, groupId))
                    .thenReturn(List.of());

            // Act: the committed member change is applied.
            service.applyOrganizationGroupMembersChange(new OrganizationGroupMembersChangedEvent(organizationId,
                    groupId, Set.of(UUID.randomUUID()), Set.of(UUID.randomUUID())));

            // Assert: no space row is locked, no readers are read and no event is published.
            verify(chatSpaceRepository, never()).findByIdInAndOrganizationIdForUpdate(any(), any());
            verify(chatSpaceQueryService, never()).findMemberIds(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("The group's spaces are locked before their readers are read, so a member write waits")
        void memberChange_locksTheSpacesBeforeReadingReaders() {
            // Arrange: the group reaches one space.
            when(chatSpaceQueryService.findSpaceIdsByOrganizationGroup(organizationId, groupId))
                    .thenReturn(List.of(spaceId));

            // Act: the committed member change is applied.
            service.applyOrganizationGroupMembersChange(new OrganizationGroupMembersChangedEvent(organizationId,
                    groupId, Set.of(), Set.of(UUID.randomUUID())));

            // Assert: the space rows are locked after the lookup that names them and before the readers are read.
            InOrder order = inOrder(chatSpaceQueryService, chatSpaceRepository);
            order.verify(chatSpaceQueryService).findSpaceIdsByOrganizationGroup(organizationId, groupId);
            order.verify(chatSpaceRepository).findByIdInAndOrganizationIdForUpdate(List.of(spaceId), organizationId);
            order.verify(chatSpaceQueryService).findMemberIds(spaceId);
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

        private final ChatSpace first = aSpaceAt(0);
        private final ChatSpace second = aSpaceAt(1);
        private final ChatSpaceOrderRequest request = new ChatSpaceOrderRequest(List.of(
                new ChatSpaceOrderRequest.Space(second.getId(), 0L),
                new ChatSpaceOrderRequest.Space(first.getId(), 0L)));

        // The organization's two live spaces, returned locked.
        private void anOrganizationWithTwoSpaces() {
            when(chatSpaceRepository.findByOrganizationIdForUpdate(organizationId)).thenReturn(List.of(first, second));
        }

        @Test
        @DisplayName("The order is checked against the locked live spaces")
        void currentOrder_isCheckedAgainstTheLiveSpaces() {
            // Arrange: two spaces.
            anOrganizationWithTwoSpaces();

            // Act: the admin saves the order.
            service.orderSpaces(admin, organizationId, request);

            // Assert: the space validator compares the order with the live spaces.
            verify(chatSpaceValidator).ensureLayoutCurrent(List.of(first.getId(), second.getId()),
                    List.of(second.getId(), first.getId()));
        }

        @Test
        @DisplayName("Each space is checked against the version the order names for it")
        void currentOrder_checksEverySpaceVersion() {
            // Arrange: two spaces, the second one renamed twice before.
            second.setVersion(2L);
            anOrganizationWithTwoSpaces();
            ChatSpaceOrderRequest versionedRequest = new ChatSpaceOrderRequest(List.of(
                    new ChatSpaceOrderRequest.Space(second.getId(), 2L),
                    new ChatSpaceOrderRequest.Space(first.getId(), 0L)));

            // Act: the admin saves the order.
            service.orderSpaces(admin, organizationId, versionedRequest);

            // Assert: each stored version is compared with the one the order names.
            verify(chatSpaceValidator).ensureArrangedVersionCurrent(first.getId(), 0L, 0L);
            verify(chatSpaceValidator).ensureArrangedVersionCurrent(second.getId(), 2L, 2L);
        }

        @Test
        @DisplayName("An order naming an outdated space version moves no space and tells nobody")
        void outdatedVersion_movesNothing() {
            // Arrange: the second space was changed since the order was loaded, so its check refuses.
            second.setVersion(1L);
            anOrganizationWithTwoSpaces();
            // The first space's check runs before with other arguments and passes, so the refusal is stubbed leniently.
            lenient().doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_VERSION_OUTDATED))
                    .when(chatSpaceValidator).ensureArrangedVersionCurrent(second.getId(), 1L, 0L);

            // Act and Assert: the order is refused, no space is saved and nobody is told.
            assertThatThrownBy(() -> service.orderSpaces(admin, organizationId, request))
                    .isInstanceOf(ConflictException.class);
            verify(chatSpaceRepository, never()).saveAllAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("Each space takes its place in the order and is saved")
        void currentOrder_placesEverySpace() {
            // Arrange: two spaces, and an order that puts the second one on top.
            anOrganizationWithTwoSpaces();

            // Act: the admin saves the order.
            service.orderSpaces(admin, organizationId, request);

            // Assert: the second space is on top and both spaces are saved.
            assertThat(List.of(second.getPosition(), first.getPosition())).containsExactly(0, 1);
            verify(chatSpaceRepository).saveAllAndFlush(List.of(first, second));
        }

        @Test
        @DisplayName("The caller gets the space list in the new order")
        void currentOrder_answersTheSpaceList() {
            // Arrange: two spaces, and the space list the query service answers.
            anOrganizationWithTwoSpaces();
            List<ChatSpaceResponse> spaceList = List.of(ChatSpaceResponse.builder().name("Space 1").build());
            when(chatSpaceQueryService.listSpaces(admin, organizationId)).thenReturn(spaceList);

            // Act: the admin saves the order.
            List<ChatSpaceResponse> response = service.orderSpaces(admin, organizationId, request);

            // Assert: the answer is that space list.
            assertThat(response).isSameAs(spaceList);
        }

        @Test
        @DisplayName("The readers of every space hear that the order changed")
        void currentOrder_tellsTheReadersOfEverySpace() {
            // Arrange: two spaces, each with its own readers.
            anOrganizationWithTwoSpaces();

            // Act: the admin saves the order.
            service.orderSpaces(admin, organizationId, request);

            // Assert: one order change is published per space.
            ArgumentCaptor<ChatSpaceChangedEvent> events = ArgumentCaptor.forClass(ChatSpaceChangedEvent.class);
            verify(applicationEventPublisher, times(2)).publishEvent(events.capture());
            assertThat(events.getAllValues()).extracting(ChatSpaceChangedEvent::type, ChatSpaceChangedEvent::spaceId)
                    .containsExactly(tuple(ChatSpaceChangedEvent.Type.ORDER_CHANGED, first.getId()),
                            tuple(ChatSpaceChangedEvent.Type.ORDER_CHANGED, second.getId()));
        }

        @Test
        @DisplayName("An order built from an old list moves no space and tells nobody")
        void staleOrder_movesNothing() {
            // Arrange: the order names a space that is not live, so the check refuses it.
            when(chatSpaceRepository.findByOrganizationIdForUpdate(organizationId)).thenReturn(List.of(first));
            UUID goneSpaceId = UUID.randomUUID();
            ChatSpaceOrderRequest staleRequest = new ChatSpaceOrderRequest(
                    List.of(new ChatSpaceOrderRequest.Space(goneSpaceId, 0L)));
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE))
                    .when(chatSpaceValidator).ensureLayoutCurrent(List.of(first.getId()), List.of(goneSpaceId));

            // Act and Assert: the order is refused, no space is saved and nobody is told.
            assertThatThrownBy(() -> service.orderSpaces(admin, organizationId, staleRequest))
                    .isInstanceOf(ConflictException.class);
            verify(chatSpaceRepository, never()).saveAllAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("updateLayout: setting a space's shared channel layout")
    class UpdateLayout {

        private final ChatSpace space = aSpaceAt(0);
        private final UUID spaceId = space.getId();
        private final ChatSpaceGroup design = aGroupAt(0);
        private final ChatSpaceGroup sales = aGroupAt(1);
        private final ChatChannel general = aChannelAt(null, 0);
        private final ChatChannel mockups = aChannelAt(design.getId(), 0);
        private final ChatChannel leads = aChannelAt(sales.getId(), 0);
        // Mockups leaves its group, general joins sales behind leads, and sales goes above design.
        private final ChatSpaceLayoutRequest request = new ChatSpaceLayoutRequest(List.of(layoutEntry(mockups)),
                List.of(new ChatSpaceLayoutRequest.Group(sales.getId(), 0L,
                                List.of(layoutEntry(leads), layoutEntry(general))),
                        new ChatSpaceLayoutRequest.Group(design.getId(), 0L, List.of())));

        // A channel entry of the layout naming the channel's stored version.
        private static ChatSpaceLayoutRequest.Channel layoutEntry(ChatChannel channel) {
            return new ChatSpaceLayoutRequest.Channel(channel.getId(), channel.getVersion());
        }

        // A live group of the space at the given place in its order.
        private ChatSpaceGroup aGroupAt(int position) {
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Group " + position).position(position)
                    .spaceId(spaceId).organizationId(organizationId).build();
            group.setId(UUID.randomUUID());
            return group;
        }

        // A live channel of the space in the given group, or none, at the given place there.
        private ChatChannel aChannelAt(UUID spaceGroupId, int position) {
            ChatChannel channel = ChatChannel.builder().name("channel-" + position).organizationId(organizationId)
                    .spaceId(spaceId).spaceGroupId(spaceGroupId).position(position).build();
            channel.setId(UUID.randomUUID());
            return channel;
        }

        // The space with its two groups and three channels as they stand now.
        private void aSpaceWithTwoGroupsAndThreeChannels() {
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId)).thenReturn(space);
            when(chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(List.of(spaceId)))
                    .thenReturn(List.of(design, sales));
            when(chatChannelRepository.findBySpaceId(spaceId)).thenReturn(List.of(general, mockups, leads));
        }

        @Test
        @DisplayName("The layout's groups are checked against the space's live groups")
        void currentLayout_checksTheGroups() {
            // Arrange: two groups and three channels.
            aSpaceWithTwoGroupsAndThreeChannels();

            // Act: the admin saves the layout.
            service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: the group order is compared with the live groups.
            verify(chatSpaceValidator).ensureLayoutCurrent(List.of(design.getId(), sales.getId()),
                    List.of(sales.getId(), design.getId()));
        }

        @Test
        @DisplayName("The layout's channels, ungrouped first, are checked against the space's live channels")
        void currentLayout_checksTheChannels() {
            // Arrange: two groups and three channels.
            aSpaceWithTwoGroupsAndThreeChannels();

            // Act: the admin saves the layout.
            service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: the channels of the layout are compared with the live channels.
            verify(chatSpaceValidator).ensureLayoutCurrent(List.of(general.getId(), mockups.getId(), leads.getId()),
                    List.of(mockups.getId(), leads.getId(), general.getId()));
        }

        @Test
        @DisplayName("Each group takes its place in the layout and is saved")
        void currentLayout_ordersTheGroups() {
            // Arrange: two groups, and a layout that puts sales above design.
            aSpaceWithTwoGroupsAndThreeChannels();

            // Act: the admin saves the layout.
            service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: sales is first, design second, and both are saved.
            assertThat(List.of(sales.getPosition(), design.getPosition())).containsExactly(0, 1);
            verify(chatSpaceGroupRepository).saveAllAndFlush(List.of(design, sales));
        }

        @Test
        @DisplayName("Each channel joins the group the layout lists it under, or none, at its place there")
        void currentLayout_placesTheChannels() {
            // Arrange: three channels, of which mockups leaves its group and general joins sales.
            aSpaceWithTwoGroupsAndThreeChannels();

            // Act: the admin saves the layout.
            service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: mockups is ungrouped on top, leads and general are in sales in that order, all saved.
            assertThat(List.of(mockups, leads, general))
                    .extracting(ChatChannel::getSpaceGroupId, ChatChannel::getPosition)
                    .containsExactly(tuple(null, 0), tuple(sales.getId(), 0), tuple(sales.getId(), 1));
            verify(chatChannelRepository).saveAllAndFlush(List.of(general, mockups, leads));
        }

        @Test
        @DisplayName("Each group is checked against the version the layout names for it")
        void currentLayout_checksEveryGroupVersion() {
            // Arrange: two groups and three channels, all at version 0.
            aSpaceWithTwoGroupsAndThreeChannels();

            // Act: the admin saves the layout.
            service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: both stored group versions are compared with the ones the layout names.
            verify(chatSpaceValidator).ensureArrangedVersionCurrent(design.getId(), 0L, 0L);
            verify(chatSpaceValidator).ensureArrangedVersionCurrent(sales.getId(), 0L, 0L);
        }

        @Test
        @DisplayName("Each channel, ungrouped or in a group, is checked against the version the layout names")
        void currentLayout_checksEveryChannelVersion() {
            // Arrange: two groups and three channels, all at version 0.
            aSpaceWithTwoGroupsAndThreeChannels();

            // Act: the admin saves the layout.
            service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: the ungrouped channel and both grouped ones are compared with their stored versions.
            verify(chatSpaceValidator).ensureArrangedVersionCurrent(mockups.getId(), 0L, 0L);
            verify(chatSpaceValidator).ensureArrangedVersionCurrent(leads.getId(), 0L, 0L);
            verify(chatSpaceValidator).ensureArrangedVersionCurrent(general.getId(), 0L, 0L);
        }

        @Test
        @DisplayName("A layout naming an outdated channel version moves nothing and tells nobody")
        void outdatedChannelVersion_movesNothing() {
            // Arrange: general was moved since the layout was loaded, so its check refuses.
            aSpaceWithTwoGroupsAndThreeChannels();
            general.setVersion(1L);
            lenient().doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_VERSION_OUTDATED))
                    .when(chatSpaceValidator).ensureArrangedVersionCurrent(general.getId(), 1L, 0L);

            // Act and Assert: the layout is refused, nothing is saved and nobody is told.
            assertThatThrownBy(() -> service.updateLayout(admin, organizationId, spaceId, request))
                    .isInstanceOf(ConflictException.class);
            verify(chatChannelRepository, never()).saveAllAndFlush(any());
            verify(chatSpaceGroupRepository, never()).saveAllAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A layout naming an outdated group version moves nothing and tells nobody")
        void outdatedGroupVersion_movesNothing() {
            // Arrange: design was renamed since the layout was loaded, so its check refuses.
            aSpaceWithTwoGroupsAndThreeChannels();
            design.setVersion(1L);
            lenient().doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_VERSION_OUTDATED))
                    .when(chatSpaceValidator).ensureArrangedVersionCurrent(design.getId(), 1L, 0L);

            // Act and Assert: the layout is refused, nothing is saved and nobody is told.
            assertThatThrownBy(() -> service.updateLayout(admin, organizationId, spaceId, request))
                    .isInstanceOf(ConflictException.class);
            verify(chatChannelRepository, never()).saveAllAndFlush(any());
            verify(chatSpaceGroupRepository, never()).saveAllAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A layout save stores nothing on the space row itself")
        void currentLayout_leavesTheSpaceRowAlone() {
            // Arrange: two groups and three channels.
            aSpaceWithTwoGroupsAndThreeChannels();

            // Act: the admin saves the layout.
            service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: the space is only locked and read, never saved, so its version stays.
            verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
            verifyNoMoreInteractions(chatSpaceRepository);
        }

        @Test
        @DisplayName("The caller gets the arranged space")
        void currentLayout_answersTheSpace() {
            // Arrange: two groups and three channels, and the caller is an admin.
            aSpaceWithTwoGroupsAndThreeChannels();
            ChatSpaceResponse spaceAnswer = ChatSpaceResponse.builder().name("Space 0").build();
            ChatSpaceLayoutResponse layoutAnswer = ChatSpaceLayoutResponse.builder().space(spaceAnswer).build();
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(spaceAnswer);
            when(chatSpaceMapper.toLayoutResponse(spaceAnswer, List.of(general, mockups, leads)))
                    .thenReturn(layoutAnswer);

            // Act: the admin saves the layout.
            ChatSpaceLayoutResponse response = service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: the answer is the mapped space with the versions of its flushed channels.
            assertThat(response).isSameAs(layoutAnswer);
        }

        @Test
        @DisplayName("The space's readers hear that its layout changed")
        void currentLayout_tellsTheSpaceReaders() {
            // Arrange: two groups and three channels.
            aSpaceWithTwoGroupsAndThreeChannels();

            // Act: the admin saves the layout.
            service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: one layout change is published for the space, naming nobody in particular.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event).extracting(ChatSpaceChangedEvent::type, ChatSpaceChangedEvent::spaceId,
                    ChatSpaceChangedEvent::affectedUserIds)
                    .containsExactly(ChatSpaceChangedEvent.Type.LAYOUT_CHANGED, spaceId, List.of());
        }

        @Test
        @DisplayName("Saves in one space wait on the space row lock before reading the space")
        void concurrentLayouts_lockTheSpaceBeforeReading() {
            // Arrange: two groups and three channels.
            aSpaceWithTwoGroupsAndThreeChannels();

            // Act: the admin saves the layout.
            service.updateLayout(admin, organizationId, spaceId, request);

            // Assert: the space row lock comes first, then the reads the check is held against.
            InOrder order = inOrder(chatSpaceRepository, chatSpaceQueryService, chatSpaceGroupRepository,
                    chatChannelRepository);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
            order.verify(chatSpaceQueryService).getEntityById(organizationId, spaceId);
            order.verify(chatSpaceGroupRepository).findBySpaceIdInOrderByPositionAscIdAsc(List.of(spaceId));
            order.verify(chatChannelRepository).findBySpaceId(spaceId);
        }

        @Test
        @DisplayName("A layout that misses a channel added meanwhile moves nothing and tells nobody")
        void staleLayout_movesNothing() {
            // Arrange: the channel check refuses, as a channel was added after the layout was loaded.
            aSpaceWithTwoGroupsAndThreeChannels();
            // The group check runs first with other arguments and passes, so the refusal is stubbed leniently.
            lenient().doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE))
                    .when(chatSpaceValidator)
                    .ensureLayoutCurrent(List.of(general.getId(), mockups.getId(), leads.getId()),
                            List.of(mockups.getId(), leads.getId(), general.getId()));

            // Act and Assert: the layout is refused, nothing is saved and nobody is told.
            assertThatThrownBy(() -> service.updateLayout(admin, organizationId, spaceId, request))
                    .isInstanceOf(ConflictException.class);
            verify(chatChannelRepository, never()).saveAllAndFlush(any());
            verify(chatSpaceGroupRepository, never()).saveAllAndFlush(any());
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
