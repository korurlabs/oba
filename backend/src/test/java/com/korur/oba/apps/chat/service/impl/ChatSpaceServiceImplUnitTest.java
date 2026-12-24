package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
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
import com.korur.oba.apps.chat.entity.ChatSpaceOrganizationGroup;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatVoiceService;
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
    private ChatSpaceMapper chatSpaceMapper;
    @Mock
    private ChatValidator chatValidator;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private AppAccessValidator appAccessValidator;
    @Mock
    private ChatVoiceService chatVoiceService;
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

        private void givenMapperBuildsTheSpace() {
            when(chatSpaceMapper.toEntity(organizationId, request)).thenReturn(
                    ChatSpace.builder().name("Engineering").organizationId(organizationId).build());
            when(chatSpaceRepository.saveAndFlush(any(ChatSpace.class))).thenAnswer(invocation -> {
                ChatSpace saved = invocation.getArgument(0);
                saved.setId(UUID.randomUUID());
                return saved;
            });
        }

        @Test
        @DisplayName("The space goes after the last one, created by the caller, with the caller and the members named")
        void validRequest_createsTheSpaceLastWithCreatorAndMembers() {
            // Arrange
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name("Engineering").build();
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId))
                    .thenReturn(List.of(space(0), space(4)));
            Map<UUID, OrganizationMemberStatus> statuses = Map.of(memberId, OrganizationMemberStatus.ACTIVE);
            when(organizationMemberQueryService.findStatusesByUserIds(organizationId, request.memberIds()))
                    .thenReturn(statuses);
            givenMapperBuildsTheSpace();
            when(chatSpaceMemberRepository.insertIfAbsent(any(UUID.class), any(UUID.class))).thenReturn(1);
            when(chatSpaceQueryService.readsEverySpace(organizationId, admin.getId())).thenReturn(true);
            when(chatSpaceMapper.toResponse(eq(admin.getId()), eq(true), any(ChatSpace.class))).thenReturn(answer);

            // Act
            ChatSpaceResponse response = service.createSpace(admin, organizationId, request);

            // Assert
            assertThat(response).isSameAs(answer);
            ArgumentCaptor<ChatSpace> saved = ArgumentCaptor.forClass(ChatSpace.class);
            verify(chatSpaceRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getPosition()).isEqualTo(5);
            assertThat(saved.getValue().getCreatedBy()).isEqualTo(admin.getId());
            verify(chatValidator).ensureSpaceLimitNotReached(organizationId, 2);
            verify(chatValidator).ensureSpaceMembersActive(organizationId, request.memberIds(), statuses);
            verify(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.CHAT, request.memberIds());
            verify(chatSpaceMemberRepository).insertIfAbsent(saved.getValue().getId(), admin.getId());
            verify(chatSpaceMemberRepository).insertIfAbsent(saved.getValue().getId(), memberId);
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.CREATED);
            assertThat(event.spaceId()).isEqualTo(saved.getValue().getId());
            assertThat(event.affectedUserIds()).containsExactly(admin.getId(), memberId);
        }

        @Test
        @DisplayName("The first space of an organization goes to the top of the order")
        void organizationWithoutSpace_putsTheSpaceFirst() {
            // Arrange
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            givenMapperBuildsTheSpace();

            // Act
            service.createSpace(admin, organizationId, request);

            // Assert
            ArgumentCaptor<ChatSpace> saved = ArgumentCaptor.forClass(ChatSpace.class);
            verify(chatSpaceRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getPosition()).isZero();
        }

        @Test
        @DisplayName("Requested organization groups are loaded, assigned to the new space and counted against its limit")
        void requestedGroups_areAssignedToTheNewSpace() {
            // Arrange
            UUID groupId = UUID.randomUUID();
            ChatSpaceCreateRequest withGroup = new ChatSpaceCreateRequest("Engineering", List.of(), List.of(groupId));
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            when(chatSpaceMapper.toEntity(organizationId, withGroup)).thenReturn(
                    ChatSpace.builder().name("Engineering").organizationId(organizationId).build());
            when(chatSpaceRepository.saveAndFlush(any(ChatSpace.class))).thenAnswer(invocation -> {
                ChatSpace saved = invocation.getArgument(0);
                saved.setId(UUID.randomUUID());
                return saved;
            });
            when(chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(any(UUID.class))).thenReturn(1);

            // Act
            service.createSpace(admin, organizationId, withGroup);

            // Assert
            ArgumentCaptor<ChatSpace> saved = ArgumentCaptor.forClass(ChatSpace.class);
            verify(chatSpaceRepository).saveAndFlush(saved.capture());
            UUID spaceId = saved.getValue().getId();
            verify(organizationGroupQueryService).getGroupEntity(organizationId, groupId);
            verify(chatSpaceOrganizationGroupRepository).insertIfAbsent(spaceId, groupId, admin.getId());
            verify(chatValidator).ensureSpaceOrganizationGroupLimitNotExceeded(spaceId, 1);
        }

        @Test
        @DisplayName("A create that names no groups assigns none")
        void noGroups_assignsNone() {
            // Arrange
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            givenMapperBuildsTheSpace();

            // Act
            service.createSpace(admin, organizationId, request);

            // Assert
            verify(chatSpaceOrganizationGroupRepository, never()).insertIfAbsent(any(), any(), any());
            verifyNoInteractions(organizationGroupQueryService);
        }

        @Test
        @DisplayName("An organization at its space limit gets no new space")
        void limitReached_createsNothing() {
            // Arrange
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId))
                    .thenReturn(List.of(space(0)));
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_LIMIT_REACHED))
                    .when(chatValidator).ensureSpaceLimitNotReached(organizationId, 1);

            // Act and Assert
            assertThatThrownBy(() -> service.createSpace(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class);
            verify(chatSpaceRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A member who is not active in the organization stops the create")
        void inactiveMember_createsNothing() {
            // Arrange
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            when(organizationMemberQueryService.findStatusesByUserIds(organizationId, request.memberIds()))
                    .thenReturn(Map.of());
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_MEMBER_INVALID))
                    .when(chatValidator).ensureSpaceMembersActive(organizationId, request.memberIds(), Map.of());

            // Act and Assert
            assertThatThrownBy(() -> service.createSpace(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class);
            verify(chatSpaceRepository, never()).saveAndFlush(any());
            verify(chatSpaceMemberRepository, never()).insertIfAbsent(any(), any());
        }

        @Test
        @DisplayName("A user named already is not reported as newly named")
        void memberNamedTwice_isReportedOnce() {
            // Arrange
            ChatSpaceCreateRequest twice = new ChatSpaceCreateRequest("Engineering", List.of(admin.getId()), null);
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId)).thenReturn(List.of());
            when(chatSpaceMapper.toEntity(organizationId, twice)).thenReturn(
                    ChatSpace.builder().name("Engineering").organizationId(organizationId).build());
            when(chatSpaceRepository.saveAndFlush(any(ChatSpace.class))).thenAnswer(invocation -> {
                ChatSpace saved = invocation.getArgument(0);
                saved.setId(UUID.randomUUID());
                return saved;
            });
            when(chatSpaceMemberRepository.insertIfAbsent(any(UUID.class), eq(admin.getId()))).thenReturn(1);

            // Act
            service.createSpace(admin, organizationId, twice);

            // Assert
            verify(chatSpaceMemberRepository).insertIfAbsent(any(UUID.class), eq(admin.getId()));
            assertThat(publishedEvent().affectedUserIds()).containsExactly(admin.getId());
        }
    }

    @Nested
    @DisplayName("updateSpace: renaming a space")
    class UpdateSpace {

        @Test
        @DisplayName("The space is renamed, saved and its readers are told")
        void existingSpace_isRenamedAndAnnounced() {
            // Arrange
            ChatSpace space = space(2);
            UUID spaceId = space.getId();
            ChatSpaceUpdateRequest request = new ChatSpaceUpdateRequest("Design");
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name("Design").build();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceQueryService.readsEverySpace(organizationId, admin.getId())).thenReturn(true);
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(answer);

            // Act
            ChatSpaceResponse response = service.updateSpace(admin, organizationId, spaceId, request);

            // Assert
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
            // Arrange
            ChatSpace space = space(1);
            UUID readerId = UUID.randomUUID();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatChannelRepository.existsBySpaceId(space.getId())).thenReturn(false);
            when(chatSpaceQueryService.findMemberIds(space.getId())).thenReturn(List.of(readerId));

            // Act
            service.deleteSpace(organizationId, space.getId());

            // Assert
            verify(chatValidator).ensureSpaceEmpty(space.getId(), false);
            verify(chatSpaceRepository).delete(space);
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.DELETED);
            assertThat(event.affectedUserIds()).containsExactly(readerId);
        }

        @Test
        @DisplayName("A space that holds a channel is not deleted")
        void spaceWithChannels_isNotDeleted() {
            // Arrange
            ChatSpace space = space(1);
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatChannelRepository.existsBySpaceId(space.getId())).thenReturn(true);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_NOT_EMPTY))
                    .when(chatValidator).ensureSpaceEmpty(space.getId(), true);

            // Act and Assert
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
        @DisplayName("Active members with Chat are named and the newly named ones are told")
        void activeMembers_areNamedAndAnnounced() {
            // Arrange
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
            when(chatSpaceMemberRepository.insertIfAbsent(space.getId(), newcomerId)).thenReturn(1);
            when(chatSpaceMemberRepository.insertIfAbsent(space.getId(), alreadyNamedId)).thenReturn(0);
            when(chatSpaceQueryService.readsEverySpace(organizationId, admin.getId())).thenReturn(true);
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(answer);

            // Act
            ChatSpaceResponse response = service.addMembers(admin, organizationId, space.getId(), request);

            // Assert
            assertThat(response).isSameAs(answer);
            verify(chatValidator).ensureSpaceMembersActive(organizationId, request.userIds(), statuses);
            verify(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.CHAT, request.userIds());
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.MEMBERS_ADDED);
            assertThat(event.spaceId()).isEqualTo(space.getId());
            assertThat(event.affectedUserIds()).containsExactly(newcomerId);
        }

        @Test
        @DisplayName("A user who is no active member names nobody and tells nobody")
        void inactiveMember_namesNobody() {
            // Arrange
            ChatSpace space = space(0);
            ChatChannelMembersRequest request = new ChatChannelMembersRequest(List.of(UUID.randomUUID()));
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(organizationMemberQueryService.findStatusesByUserIds(organizationId, request.userIds()))
                    .thenReturn(Map.of());
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_MEMBER_INVALID))
                    .when(chatValidator).ensureSpaceMembersActive(organizationId, request.userIds(), Map.of());

            // Act and Assert
            assertThatThrownBy(() -> service.addMembers(admin, organizationId, space.getId(), request))
                    .isInstanceOf(ValidationException.class);
            verify(chatSpaceMemberRepository, never()).insertIfAbsent(any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A space of another organization names nobody")
        void unknownSpace_namesNobody() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            ChatChannelMembersRequest request = new ChatChannelMembersRequest(List.of(UUID.randomUUID()));
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert
            assertThatThrownBy(() -> service.addMembers(admin, organizationId, spaceId, request))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatSpaceMemberRepository, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("removeMember: taking a user off a space's list")
    class RemoveMember {

        @Test
        @DisplayName("The user is taken off, leaves the space's voice calls and is told with the readers")
        void allowedRemoval_removesAndAnnounces() {
            // Arrange
            ChatSpace space = space(0);
            UUID userId = UUID.randomUUID();
            ChatChannel voice = ChatChannel.builder().name("Huddle").type(ChatChannelType.VOICE).build();
            voice.setId(UUID.randomUUID());
            when(chatSpaceQueryService.readsEverySpace(organizationId, admin.getId())).thenReturn(true);
            when(chatSpaceMemberRepository.deleteBySpaceIdAndUserId(space.getId(), userId)).thenReturn(1);
            when(chatChannelRepository.findBySpaceIdAndType(space.getId(), ChatChannelType.VOICE))
                    .thenReturn(List.of(voice));

            // Act
            service.removeMember(admin, organizationId, space.getId(), userId);

            // Assert
            verify(chatSpaceQueryService).verifySpaceAccess(organizationId, admin.getId(), space.getId());
            verify(chatValidator).ensureCanRemoveSpaceMember(space.getId(), admin.getId(), true, userId);
            verify(chatVoiceService).removeLostReaders(organizationId, voice.getId());
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.MEMBERS_REMOVED);
            assertThat(event.affectedUserIds()).containsExactly(userId);
        }

        @Test
        @DisplayName("A member who removes someone else removes nobody")
        void refusedRemoval_removesNobody() {
            // Arrange
            ChatSpace space = space(0);
            UUID otherId = UUID.randomUUID();
            when(chatSpaceQueryService.readsEverySpace(organizationId, admin.getId())).thenReturn(false);
            doThrow(new ForbiddenException(ExceptionDomainKazanError.SEC_CHAT_SPACE_MEMBER_REMOVE_REFUSED))
                    .when(chatValidator).ensureCanRemoveSpaceMember(space.getId(), admin.getId(), false, otherId);

            // Act and Assert
            assertThatThrownBy(() -> service.removeMember(admin, organizationId, space.getId(), otherId))
                    .isInstanceOf(ForbiddenException.class);
            verify(chatSpaceMemberRepository, never()).deleteBySpaceIdAndUserId(any(), any());
            verifyNoInteractions(chatVoiceService, applicationEventPublisher);
        }

        @Test
        @DisplayName("A space the caller does not see is reported missing before any permission check")
        void unseenSpace_isNotFound() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceQueryService.verifySpaceAccess(organizationId, admin.getId(), spaceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert
            assertThatThrownBy(() -> service.removeMember(admin, organizationId, spaceId, admin.getId()))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatValidator, chatSpaceMemberRepository, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("addOrganizationGroups: assigning organization groups to a space")
    class AddOrganizationGroups {

        @Test
        @DisplayName("Groups are assigned once each and the users they bring in are told")
        void liveGroups_areAssignedAndNewReadersAnnounced() {
            // Arrange
            ChatSpace space = space(0);
            UUID groupId = UUID.randomUUID();
            UUID namedId = UUID.randomUUID();
            UUID newcomerId = UUID.randomUUID();
            ChatSpaceOrganizationGroupsRequest request =
                    new ChatSpaceOrganizationGroupsRequest(List.of(groupId, groupId));
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name(space.getName()).build();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceQueryService.findMemberIds(space.getId()))
                    .thenReturn(List.of(namedId), List.of(namedId, newcomerId));
            when(chatSpaceOrganizationGroupRepository.insertIfAbsent(space.getId(), groupId, admin.getId()))
                    .thenReturn(1);
            when(chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(space.getId())).thenReturn(1);
            when(chatSpaceQueryService.readsEverySpace(organizationId, admin.getId())).thenReturn(true);
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(answer);

            // Act
            ChatSpaceResponse response = service.addOrganizationGroups(admin, organizationId, space.getId(), request);

            // Assert
            assertThat(response).isSameAs(answer);
            verify(chatSpaceOrganizationGroupRepository).insertIfAbsent(space.getId(), groupId, admin.getId());
            verify(chatValidator).ensureSpaceOrganizationGroupLimitNotExceeded(space.getId(), 1);
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.ORGANIZATION_GROUPS_ADDED);
            assertThat(event.spaceId()).isEqualTo(space.getId());
            assertThat(event.affectedUserIds()).containsExactly(newcomerId);
        }

        @Test
        @DisplayName("A group of another organization assigns nothing and tells nobody")
        void foreignGroup_assignsNothing() {
            // Arrange
            ChatSpace space = space(0);
            UUID groupId = UUID.randomUUID();
            ChatSpaceOrganizationGroupsRequest request = new ChatSpaceOrganizationGroupsRequest(List.of(groupId));
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(organizationGroupQueryService.getGroupEntity(organizationId, groupId))
                    .thenThrow(new NotFoundException(ExceptionDomainAccessError.NOT_GROUP_FOUND));

            // Act and Assert
            assertThatThrownBy(() -> service.addOrganizationGroups(admin, organizationId, space.getId(), request))
                    .isInstanceOf(NotFoundException.class);
            verify(chatSpaceOrganizationGroupRepository, never()).insertIfAbsent(any(), any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("Going above the space's group limit tells nobody")
        void limitExceeded_tellsNobody() {
            // Arrange
            ChatSpace space = space(0);
            UUID groupId = UUID.randomUUID();
            ChatSpaceOrganizationGroupsRequest request = new ChatSpaceOrganizationGroupsRequest(List.of(groupId));
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(space.getId())).thenReturn(51);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED))
                    .when(chatValidator).ensureSpaceOrganizationGroupLimitNotExceeded(space.getId(), 51);

            // Act and Assert
            assertThatThrownBy(() -> service.addOrganizationGroups(admin, organizationId, space.getId(), request))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A space of another organization assigns nothing")
        void unknownSpace_assignsNothing() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            ChatSpaceOrganizationGroupsRequest request =
                    new ChatSpaceOrganizationGroupsRequest(List.of(UUID.randomUUID()));
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert
            assertThatThrownBy(() -> service.addOrganizationGroups(admin, organizationId, spaceId, request))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatSpaceOrganizationGroupRepository, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("removeOrganizationGroup: taking an organization group off a space")
    class RemoveOrganizationGroup {

        @Test
        @DisplayName("Members who read only through the group lose the space, leave its voice calls and are told")
        void assignedGroup_isRemovedAndLostReadersAnnounced() {
            // Arrange
            ChatSpace space = space(0);
            UUID groupId = UUID.randomUUID();
            UUID namedId = UUID.randomUUID();
            UUID groupOnlyId = UUID.randomUUID();
            ChatChannel voice = ChatChannel.builder().name("Huddle").type(ChatChannelType.VOICE).build();
            voice.setId(UUID.randomUUID());
            when(chatSpaceQueryService.findMemberIds(space.getId()))
                    .thenReturn(List.of(namedId, groupOnlyId), List.of(namedId));
            when(chatSpaceOrganizationGroupRepository.deleteBySpaceIdAndGroupId(space.getId(), groupId)).thenReturn(1);
            when(chatChannelRepository.findBySpaceIdAndType(space.getId(), ChatChannelType.VOICE))
                    .thenReturn(List.of(voice));

            // Act
            service.removeOrganizationGroup(organizationId, space.getId(), groupId);

            // Assert
            verify(chatSpaceQueryService).getEntityById(organizationId, space.getId());
            verify(chatValidator).ensureSpaceOrganizationGroupAssigned(space.getId(), groupId, true);
            verify(chatVoiceService).removeLostReaders(organizationId, voice.getId());
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_REMOVED);
            assertThat(event.affectedUserIds()).containsExactly(groupOnlyId);
        }

        @Test
        @DisplayName("A group not assigned to the space is reported missing and tells nobody")
        void unassignedGroup_isNotFound() {
            // Arrange
            ChatSpace space = space(0);
            UUID groupId = UUID.randomUUID();
            when(chatSpaceOrganizationGroupRepository.deleteBySpaceIdAndGroupId(space.getId(), groupId)).thenReturn(0);
            doThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_ORGANIZATION_GROUP_FOUND))
                    .when(chatValidator).ensureSpaceOrganizationGroupAssigned(space.getId(), groupId, false);

            // Act and Assert
            assertThatThrownBy(() -> service.removeOrganizationGroup(organizationId, space.getId(), groupId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatVoiceService, applicationEventPublisher);
        }

        @Test
        @DisplayName("A space of another organization removes nothing")
        void unknownSpace_removesNothing() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));

            // Act and Assert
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
        @DisplayName("A user who left the group and reads the space by no other path leaves its voice calls and is told")
        void memberLeftAndLostSpace_leavesVoiceAndIsTold() {
            // Arrange
            UUID leaverId = UUID.randomUUID();
            ChatChannel voice = ChatChannel.builder().name("Huddle").type(ChatChannelType.VOICE).build();
            voice.setId(UUID.randomUUID());
            when(chatSpaceQueryService.findSpaceIdsByOrganizationGroup(organizationId, groupId))
                    .thenReturn(List.of(spaceId));
            when(chatSpaceQueryService.findMemberIds(spaceId)).thenReturn(List.of(UUID.randomUUID()));
            when(chatChannelRepository.findBySpaceIdAndType(spaceId, ChatChannelType.VOICE)).thenReturn(List.of(voice));

            // Act
            service.applyOrganizationGroupMembersChange(new OrganizationGroupMembersChangedEvent(organizationId,
                    groupId, Set.of(), Set.of(leaverId)));

            // Assert
            verify(chatVoiceService).removeLostReaders(organizationId, voice.getId());
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_MEMBERS_CHANGED);
            assertThat(event.spaceId()).isEqualTo(spaceId);
            assertThat(event.affectedUserIds()).containsExactly(leaverId);
        }

        @Test
        @DisplayName("A user who joined the group gains the space and is told; nobody leaves a voice call")
        void memberJoined_isToldWithoutVoiceCheck() {
            // Arrange
            UUID joinerId = UUID.randomUUID();
            when(chatSpaceQueryService.findSpaceIdsByOrganizationGroup(organizationId, groupId))
                    .thenReturn(List.of(spaceId));
            when(chatSpaceQueryService.findMemberIds(spaceId)).thenReturn(List.of(joinerId));

            // Act
            service.applyOrganizationGroupMembersChange(new OrganizationGroupMembersChangedEvent(organizationId,
                    groupId, Set.of(joinerId), Set.of()));

            // Assert
            verifyNoInteractions(chatVoiceService, chatChannelRepository);
            assertThat(publishedEvent().affectedUserIds()).containsExactly(joinerId);
        }

        @Test
        @DisplayName("A user who left the group but still reads the space by name keeps it and nobody is told")
        void memberLeftButStillReads_changesNothing() {
            // Arrange
            UUID namedId = UUID.randomUUID();
            when(chatSpaceQueryService.findSpaceIdsByOrganizationGroup(organizationId, groupId))
                    .thenReturn(List.of(spaceId));
            when(chatSpaceQueryService.findMemberIds(spaceId)).thenReturn(List.of(namedId));

            // Act
            service.applyOrganizationGroupMembersChange(new OrganizationGroupMembersChangedEvent(organizationId,
                    groupId, Set.of(), Set.of(namedId)));

            // Assert
            verifyNoInteractions(chatVoiceService, applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("orderSpaces: setting the organization's shared space order")
    class OrderSpaces {

        @Test
        @DisplayName("Each space takes its place in the order and the readers of every space are told")
        void currentOrder_placesEverySpaceAndAnnouncesIt() {
            // Arrange
            ChatSpace first = space(0);
            ChatSpace second = space(1);
            List<ChatSpaceResponse> answer = List.of(ChatSpaceResponse.builder().name("Space 1").build());
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId))
                    .thenReturn(List.of(first, second));
            when(chatSpaceQueryService.listSpaces(admin, organizationId)).thenReturn(answer);
            ChatSpaceOrderRequest request = new ChatSpaceOrderRequest(List.of(second.getId(), first.getId()));

            // Act
            List<ChatSpaceResponse> response = service.orderSpaces(admin, organizationId, request);

            // Assert
            assertThat(response).isSameAs(answer);
            assertThat(second.getPosition()).isZero();
            assertThat(first.getPosition()).isEqualTo(1);
            verify(chatValidator).ensureLayoutCurrent(organizationId, List.of(first.getId(), second.getId()),
                    request.spaceIds());
            verify(chatSpaceRepository).saveAllAndFlush(List.of(first, second));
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
            // Arrange
            ChatSpace first = space(0);
            when(chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId))
                    .thenReturn(List.of(first));
            ChatSpaceOrderRequest request = new ChatSpaceOrderRequest(List.of(UUID.randomUUID()));
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE)).when(chatValidator)
                    .ensureLayoutCurrent(organizationId, List.of(first.getId()), request.spaceIds());

            // Act and Assert
            assertThatThrownBy(() -> service.orderSpaces(admin, organizationId, request))
                    .isInstanceOf(ConflictException.class);
            assertThat(first.getPosition()).isZero();
            verify(chatSpaceRepository, never()).saveAllAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("updateLayout: setting a space's shared channel layout")
    class UpdateLayout {

        private ChatSpaceGroup group(UUID spaceId, int position) {
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Group " + position).position(position)
                    .spaceId(spaceId).organizationId(organizationId).build();
            group.setId(UUID.randomUUID());
            return group;
        }

        private ChatChannel channel(UUID spaceId, UUID spaceGroupId, int position) {
            ChatChannel channel = ChatChannel.builder().name("channel-" + position).organizationId(organizationId)
                    .spaceId(spaceId).spaceGroupId(spaceGroupId).position(position).build();
            channel.setId(UUID.randomUUID());
            return channel;
        }

        @Test
        @DisplayName("Groups and channels take the places the layout gives them, a channel may change group, "
                + "and the space's readers are told")
        void currentLayout_placesGroupsAndChannelsAndAnnouncesIt() {
            // Arrange
            ChatSpace space = space(0);
            UUID spaceId = space.getId();
            ChatSpaceGroup design = group(spaceId, 0);
            ChatSpaceGroup sales = group(spaceId, 1);
            ChatChannel general = channel(spaceId, null, 0);
            ChatChannel mockups = channel(spaceId, design.getId(), 0);
            ChatChannel leads = channel(spaceId, sales.getId(), 0);
            ChatSpaceResponse answer = ChatSpaceResponse.builder().name("Space 0").build();
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId)).thenReturn(space);
            when(chatSpaceGroupRepository.findBySpaceIdOrderByPositionAscIdAsc(spaceId))
                    .thenReturn(List.of(design, sales));
            when(chatChannelRepository.findBySpaceId(spaceId)).thenReturn(List.of(general, mockups, leads));
            when(chatSpaceQueryService.readsEverySpace(organizationId, admin.getId())).thenReturn(true);
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(answer);
            ChatSpaceLayoutRequest request = new ChatSpaceLayoutRequest(List.of(mockups.getId()), List.of(
                    new ChatSpaceLayoutRequest.Group(sales.getId(), List.of(leads.getId(), general.getId())),
                    new ChatSpaceLayoutRequest.Group(design.getId(), List.of())));

            // Act
            ChatSpaceResponse response = service.updateLayout(admin, organizationId, spaceId, request);

            // Assert
            assertThat(response).isSameAs(answer);
            assertThat(sales.getPosition()).isZero();
            assertThat(design.getPosition()).isEqualTo(1);
            assertThat(mockups.getSpaceGroupId()).isNull();
            assertThat(mockups.getPosition()).isZero();
            assertThat(leads.getSpaceGroupId()).isEqualTo(sales.getId());
            assertThat(leads.getPosition()).isZero();
            assertThat(general.getSpaceGroupId()).isEqualTo(sales.getId());
            assertThat(general.getPosition()).isEqualTo(1);
            verify(chatValidator).ensureLayoutCurrent(spaceId, List.of(design.getId(), sales.getId()),
                    List.of(sales.getId(), design.getId()));
            verify(chatValidator).ensureLayoutCurrent(spaceId,
                    List.of(general.getId(), mockups.getId(), leads.getId()),
                    List.of(mockups.getId(), leads.getId(), general.getId()));
            verify(chatSpaceGroupRepository).saveAll(List.of(design, sales));
            verify(chatChannelRepository).saveAll(List.of(general, mockups, leads));
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.LAYOUT_CHANGED);
            assertThat(event.spaceId()).isEqualTo(spaceId);
            assertThat(event.affectedUserIds()).isEmpty();
        }

        @Test
        @DisplayName("A layout that misses a channel added meanwhile moves nothing and tells nobody")
        void staleLayout_movesNothing() {
            // Arrange
            ChatSpace space = space(0);
            UUID spaceId = space.getId();
            ChatChannel general = channel(spaceId, null, 0);
            ChatChannel added = channel(spaceId, null, 1);
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId)).thenReturn(space);
            when(chatSpaceGroupRepository.findBySpaceIdOrderByPositionAscIdAsc(spaceId)).thenReturn(List.of());
            when(chatChannelRepository.findBySpaceId(spaceId)).thenReturn(List.of(general, added));
            ChatSpaceLayoutRequest request = new ChatSpaceLayoutRequest(List.of(general.getId()), List.of());
            // The group check passes first, so only the channel check is stubbed to refuse.
            lenient().doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE)).when(chatValidator)
                    .ensureLayoutCurrent(spaceId, List.of(general.getId(), added.getId()), List.of(general.getId()));

            // Act and Assert
            assertThatThrownBy(() -> service.updateLayout(admin, organizationId, spaceId, request))
                    .isInstanceOf(ConflictException.class);
            assertThat(added.getPosition()).isEqualTo(1);
            verify(chatChannelRepository, never()).saveAll(any());
            verify(chatSpaceGroupRepository, never()).saveAll(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A space of another organization is not found and nothing moves")
        void unknownSpace_movesNothing() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceQueryService.getEntityById(organizationId, spaceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND));
            ChatSpaceLayoutRequest request = new ChatSpaceLayoutRequest(List.of(), List.of());

            // Act and Assert
            assertThatThrownBy(() -> service.updateLayout(admin, organizationId, spaceId, request))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatSpaceGroupRepository, applicationEventPublisher);
        }
    }
}
