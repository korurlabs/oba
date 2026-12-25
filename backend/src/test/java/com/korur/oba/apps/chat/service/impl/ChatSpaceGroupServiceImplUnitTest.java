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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.helper.ChatSpaceAccessHelper;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.validator.ChatSpaceValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class ChatSpaceGroupServiceImplUnitTest {

    @Mock
    private ChatSpaceGroupRepository chatSpaceGroupRepository;
    @Mock
    private ChatSpaceRepository chatSpaceRepository;
    @Mock
    private ChatChannelRepository chatChannelRepository;
    @Mock
    private ChatSpaceQueryService chatSpaceQueryService;
    @Mock
    private ChatSpaceAccessHelper chatSpaceAccessHelper;
    @Mock
    private ChatSpaceMapper chatSpaceMapper;
    @Mock
    private ChatSpaceValidator chatSpaceValidator;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ChatSpaceGroupServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final User admin = ChatMocks.user("Ada", "Lovelace");
    private final ChatSpace space = aSpace();

    // Saving a group gives it an id, as the database does.
    @BeforeEach
    void setUp() {
        lenient().when(chatSpaceGroupRepository.save(any(ChatSpaceGroup.class))).thenAnswer(invocation -> {
            ChatSpaceGroup saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });
    }

    // A live space of the organization.
    private ChatSpace aSpace() {
        ChatSpace aSpace = ChatSpace.builder().name("Engineering").organizationId(organizationId).build();
        aSpace.setId(UUID.randomUUID());
        return aSpace;
    }

    // A live group of the space, at the given place in its order.
    private ChatSpaceGroup aGroupAt(int position) {
        ChatSpaceGroup group = ChatSpaceGroup.builder()
                .name("Projects")
                .spaceId(space.getId())
                .organizationId(organizationId)
                .position(position)
                .build();
        group.setId(UUID.randomUUID());
        return group;
    }

    // The one space change the write published.
    private ChatSpaceChangedEvent publishedEvent() {
        ArgumentCaptor<ChatSpaceChangedEvent> event = ArgumentCaptor.forClass(ChatSpaceChangedEvent.class);
        verify(applicationEventPublisher).publishEvent(event.capture());
        return event.getValue();
    }

    @Nested
    @DisplayName("createGroup: adding a section to a space")
    class CreateGroup {

        private final ChatSpaceGroupCreateRequest request = new ChatSpaceGroupCreateRequest("Projects");

        // The space is a live space of the organization with two groups, the last one at position 3.
        private void aSpaceWithTwoGroupsUpToPosition3() {
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceGroupRepository.countBySpaceId(space.getId())).thenReturn(2L);
            when(chatSpaceGroupRepository.findLastPosition(space.getId())).thenReturn(3);
            when(chatSpaceMapper.toGroupEntity(organizationId, request))
                    .thenReturn(ChatSpaceGroup.builder().name("Projects").organizationId(organizationId).build());
        }

        @Test
        @DisplayName("The space row is locked before its groups are counted, so concurrent creates stay within the limit")
        void concurrentCreates_lockTheSpaceBeforeCounting() {
            // Arrange: a space with two groups.
            aSpaceWithTwoGroupsUpToPosition3();

            // Act: the admin adds a group.
            service.createGroup(admin, organizationId, space.getId(), request);

            // Assert: the space row lock comes first, then the count the limit is held against.
            InOrder order = inOrder(chatSpaceRepository, chatSpaceGroupRepository, chatSpaceValidator);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(space.getId(), organizationId);
            order.verify(chatSpaceGroupRepository).countBySpaceId(space.getId());
            order.verify(chatSpaceValidator).ensureSpaceGroupLimitNotReached(space.getId(), 2L);
        }

        @Test
        @DisplayName("A new group goes after the space's last group")
        void spaceWithGroups_appendsTheGroupLast() {
            // Arrange: a space whose last group is at position 3.
            aSpaceWithTwoGroupsUpToPosition3();

            // Act: the admin adds a group.
            service.createGroup(admin, organizationId, space.getId(), request);

            // Assert: the stored group sits at position 4.
            assertThat(savedGroup().getPosition()).isEqualTo(4);
        }

        @Test
        @DisplayName("A new group belongs to the space it was created in")
        void newGroup_belongsToTheSpace() {
            // Arrange: a space with two groups.
            aSpaceWithTwoGroupsUpToPosition3();

            // Act: the admin adds a group.
            service.createGroup(admin, organizationId, space.getId(), request);

            // Assert: the stored group names the space.
            assertThat(savedGroup().getSpaceId()).isEqualTo(space.getId());
        }

        @Test
        @DisplayName("The caller is recorded as the creator of the new group")
        void newGroup_namesTheCallerAsCreator() {
            // Arrange: a space with two groups.
            aSpaceWithTwoGroupsUpToPosition3();

            // Act: the admin adds a group.
            service.createGroup(admin, organizationId, space.getId(), request);

            // Assert: the stored group names the admin as its creator.
            assertThat(savedGroup().getCreatedBy()).isEqualTo(admin.getId());
        }

        @Test
        @DisplayName("The new group is announced to the space's readers, naming nobody new")
        void newGroup_isAnnounced() {
            // Arrange: a space with two groups.
            aSpaceWithTwoGroupsUpToPosition3();

            // Act: the admin adds a group.
            service.createGroup(admin, organizationId, space.getId(), request);

            // Assert: a group created change of the space is published without affected users.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.GROUP_CREATED);
            assertThat(event.spaceId()).isEqualTo(space.getId());
            assertThat(event.affectedUserIds()).isEmpty();
        }

        @Test
        @DisplayName("An owner or admin gets the space marked as one they read in full")
        void ownerOrAdmin_getsTheSpaceAsAnOwnerOrAdmin() {
            // Arrange: a space with two groups, the caller is an admin and the mapper answers the space for an admin.
            aSpaceWithTwoGroupsUpToPosition3();
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            ChatSpaceResponse answer = ChatSpaceResponse.builder().id(space.getId()).build();
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(answer);

            // Act: the admin adds a group.
            ChatSpaceResponse spaceWithTheGroup = service.createGroup(admin, organizationId, space.getId(), request);

            // Assert: the admin gets the space as the mapper answers it for an owner or admin.
            assertThat(spaceWithTheGroup).isSameAs(answer);
        }

        @Test
        @DisplayName("A space at the group limit gets no new group and nobody is told")
        void limitReached_createsNothing() {
            // Arrange: the space is at the limit, which the validator refuses.
            long liveGroups = ChatConstant.MAX_GROUPS_PER_SPACE;
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceGroupRepository.countBySpaceId(space.getId())).thenReturn(liveGroups);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_GROUP_LIMIT_REACHED))
                    .when(chatSpaceValidator).ensureSpaceGroupLimitNotReached(space.getId(), liveGroups);

            // Act and Assert: the group is refused, nothing is stored and nobody is told.
            assertThatThrownBy(() -> service.createGroup(admin, organizationId, space.getId(), request))
                    .isInstanceOf(ValidationException.class);
            verify(chatSpaceGroupRepository, never()).save(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        // The group the create stored.
        private ChatSpaceGroup savedGroup() {
            ArgumentCaptor<ChatSpaceGroup> saved = ArgumentCaptor.forClass(ChatSpaceGroup.class);
            verify(chatSpaceGroupRepository).save(saved.capture());
            return saved.getValue();
        }
    }

    @Nested
    @DisplayName("updateGroup: renaming a section")
    class UpdateGroup {

        private final ChatSpaceGroup group = aGroupAt(1);
        private final ChatSpaceGroupUpdateRequest request = new ChatSpaceGroupUpdateRequest("Roadmap", 0L);

        // The group is a live group of one of the organization's spaces.
        private void aGroupOfTheOrganization() {
            when(chatSpaceQueryService.getGroupEntityById(organizationId, group.getId())).thenReturn(group);
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
        }

        @Test
        @DisplayName("The new name is applied to the group and stored")
        void liveGroup_isRenamedAndStored() {
            // Arrange: a live group of the organization.
            aGroupOfTheOrganization();

            // Act: the admin renames the group.
            service.updateGroup(admin, organizationId, group.getId(), request);

            // Assert: the new name is applied before the group is stored.
            InOrder order = inOrder(chatSpaceMapper, chatSpaceGroupRepository);
            order.verify(chatSpaceMapper).updateGroupEntity(group, request);
            order.verify(chatSpaceGroupRepository).saveAndFlush(group);
        }

        @Test
        @DisplayName("The rename is announced to the readers of the group's space, naming nobody new")
        void liveGroup_announcesTheRename() {
            // Arrange: a live group of the organization.
            aGroupOfTheOrganization();

            // Act: the admin renames the group.
            service.updateGroup(admin, organizationId, group.getId(), request);

            // Assert: a group updated change of the group's space is published without affected users.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.GROUP_UPDATED);
            assertThat(event.spaceId()).isEqualTo(space.getId());
            assertThat(event.affectedUserIds()).isEmpty();
        }

        @Test
        @DisplayName("A caller who is no owner or admin gets the group's space marked as such")
        void memberCaller_getsTheGroupsSpace() {
            // Arrange: a live group, a caller who is no owner or admin, and the mapper's answer for them.
            aGroupOfTheOrganization();
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of());
            ChatSpaceResponse answer = ChatSpaceResponse.builder().id(space.getId()).build();
            when(chatSpaceMapper.toResponse(admin.getId(), false, space)).thenReturn(answer);

            // Act: the caller renames the group.
            ChatSpaceResponse spaceWithTheGroup = service.updateGroup(admin, organizationId, group.getId(), request);

            // Assert: the caller gets the group's space as the mapper answers it for them.
            assertThat(spaceWithTheGroup).isSameAs(answer);
        }

        @Test
        @DisplayName("The version is checked before the new name is applied")
        void liveGroup_isCheckedBeforeTheRename() {
            // Arrange: a live group of the organization.
            aGroupOfTheOrganization();

            // Act: the admin renames the group.
            service.updateGroup(admin, organizationId, group.getId(), request);

            // Assert: the version check comes before the rename and the store.
            InOrder order = inOrder(chatSpaceValidator, chatSpaceMapper, chatSpaceGroupRepository);
            order.verify(chatSpaceValidator).ensureSpaceGroupVersionCurrent(group, 0L);
            order.verify(chatSpaceMapper).updateGroupEntity(group, request);
            order.verify(chatSpaceGroupRepository).saveAndFlush(group);
        }

        @Test
        @DisplayName("A rename based on an outdated version stores nothing and nobody is told")
        void outdatedVersion_changesNothing() {
            // Arrange: a live group whose version the validator finds outdated.
            when(chatSpaceQueryService.getGroupEntityById(organizationId, group.getId())).thenReturn(group);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_GROUP_VERSION_OUTDATED))
                    .when(chatSpaceValidator).ensureSpaceGroupVersionCurrent(group, 0L);

            // Act and Assert: the rename is refused, nothing is applied or stored and nobody is told.
            assertThatThrownBy(() -> service.updateGroup(admin, organizationId, group.getId(), request))
                    .isInstanceOf(ConflictException.class);
            verify(chatSpaceMapper, never()).updateGroupEntity(any(), any());
            verify(chatSpaceGroupRepository, never()).saveAndFlush(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        @DisplayName("A group that is missing or of another organization is not found and nothing changes")
        void unknownGroup_changesNothing() {
            // Arrange: a group id that names no live group of the organization.
            UUID groupId = UUID.randomUUID();
            when(chatSpaceQueryService.getGroupEntityById(organizationId, groupId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_GROUP_FOUND));

            // Act and Assert: the group is reported missing, nothing is stored and nobody is told.
            assertThatThrownBy(() -> service.updateGroup(admin, organizationId, groupId, request))
                    .isInstanceOf(NotFoundException.class);
            verify(chatSpaceGroupRepository, never()).saveAndFlush(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }
    }

    @Nested
    @DisplayName("deleteGroup: removing a section")
    class DeleteGroup {

        private final ChatSpaceGroup group = aGroupAt(0);
        private final ChatChannel first = aChannelOfTheGroupAt(0);
        private final ChatChannel second = aChannelOfTheGroupAt(1);

        // A channel of the group, at the given place in the group's order.
        private ChatChannel aChannelOfTheGroupAt(int position) {
            ChatChannel channel = ChatChannel.builder().name("release").spaceId(space.getId())
                    .spaceGroupId(group.getId()).position(position).build();
            channel.setId(UUID.randomUUID());
            return channel;
        }

        // The group is a live group with two channels, in a space whose last ungrouped channel is at position 4.
        private void aGroupWithTwoChannelsAfterPosition4() {
            when(chatSpaceQueryService.getGroupEntityById(organizationId, group.getId())).thenReturn(group);
            when(chatChannelRepository.findBySpaceGroupIdOrderByPositionAscIdAsc(group.getId()))
                    .thenReturn(List.of(first, second));
            when(chatChannelRepository.findLastUngroupedPosition(space.getId())).thenReturn(4);
        }

        @Test
        @DisplayName("The space row is locked before the group's channels are read and moved")
        void concurrentLayoutWrites_lockTheSpaceBeforeMovingChannels() {
            // Arrange: a group with two channels.
            aGroupWithTwoChannelsAfterPosition4();

            // Act: the admin deletes the group.
            service.deleteGroup(organizationId, group.getId());

            // Assert: the space row lock comes before every channel read and the move.
            InOrder order = inOrder(chatSpaceRepository, chatChannelRepository);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(space.getId(), organizationId);
            order.verify(chatChannelRepository).findBySpaceGroupIdOrderByPositionAscIdAsc(group.getId());
            order.verify(chatChannelRepository).findLastUngroupedPosition(space.getId());
            order.verify(chatChannelRepository).saveAll(any());
        }

        @Test
        @DisplayName("The group's channels join the end of the space's ungrouped channels, in their order")
        void groupWithChannels_placesThemAfterTheUngroupedChannels() {
            // Arrange: a group with two channels, the last ungrouped channel at position 4.
            aGroupWithTwoChannelsAfterPosition4();

            // Act: the admin deletes the group.
            service.deleteGroup(organizationId, group.getId());

            // Assert: the two channels take positions 5 and 6, in the order they had in the group.
            assertThat(first.getPosition()).isEqualTo(5);
            assertThat(second.getPosition()).isEqualTo(6);
        }

        @Test
        @DisplayName("The group's channels stay in the space without a group")
        void groupWithChannels_takesThemOutOfTheGroup() {
            // Arrange: a group with two channels.
            aGroupWithTwoChannelsAfterPosition4();

            // Act: the admin deletes the group.
            service.deleteGroup(organizationId, group.getId());

            // Assert: neither channel names a group any more.
            assertThat(first.getSpaceGroupId()).isNull();
            assertThat(second.getSpaceGroupId()).isNull();
        }

        @Test
        @DisplayName("The moved channels are stored before the group is deleted")
        void groupWithChannels_storesTheChannelsThenDeletesTheGroup() {
            // Arrange: a group with two channels.
            aGroupWithTwoChannelsAfterPosition4();

            // Act: the admin deletes the group.
            service.deleteGroup(organizationId, group.getId());

            // Assert: the channels are stored, then the group is deleted.
            InOrder order = inOrder(chatChannelRepository, chatSpaceGroupRepository);
            order.verify(chatChannelRepository).saveAll(List.of(first, second));
            order.verify(chatSpaceGroupRepository).delete(group);
        }

        @Test
        @DisplayName("The delete is announced to the readers of the group's space, naming nobody new")
        void groupDeleted_isAnnounced() {
            // Arrange: a group with two channels.
            aGroupWithTwoChannelsAfterPosition4();

            // Act: the admin deletes the group.
            service.deleteGroup(organizationId, group.getId());

            // Assert: a group deleted change of the group's space is published without affected users.
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.GROUP_DELETED);
            assertThat(event.spaceId()).isEqualTo(space.getId());
            assertThat(event.affectedUserIds()).isEmpty();
        }

        @Test
        @DisplayName("A group that is missing or of another organization is not found and nothing is deleted")
        void unknownGroup_deletesNothing() {
            // Arrange: a group id that names no live group of the organization.
            UUID groupId = UUID.randomUUID();
            when(chatSpaceQueryService.getGroupEntityById(organizationId, groupId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_GROUP_FOUND));

            // Act and Assert: the group is reported missing, nothing is deleted and nobody is told.
            assertThatThrownBy(() -> service.deleteGroup(organizationId, groupId))
                    .isInstanceOf(NotFoundException.class);
            verify(chatSpaceGroupRepository, never()).delete(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }
    }
}
