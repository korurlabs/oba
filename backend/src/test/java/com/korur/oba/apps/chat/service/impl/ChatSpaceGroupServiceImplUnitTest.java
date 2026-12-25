package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupRequest;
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
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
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
    private ChatValidator chatValidator;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ChatSpaceGroupServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final User admin = ChatMocks.user("Ada", "Lovelace");

    private ChatSpace space() {
        ChatSpace space = ChatSpace.builder().name("Engineering").organizationId(organizationId).build();
        space.setId(UUID.randomUUID());
        return space;
    }

    private ChatSpaceGroup group(UUID spaceId, int position) {
        ChatSpaceGroup group = ChatSpaceGroup.builder()
                .name("Projects")
                .spaceId(spaceId)
                .organizationId(organizationId)
                .position(position)
                .build();
        group.setId(UUID.randomUUID());
        return group;
    }

    private static ChatChannel channel(UUID spaceId, UUID spaceGroupId, int position) {
        ChatChannel channel = ChatChannel.builder().name("release").spaceId(spaceId).spaceGroupId(spaceGroupId)
                .position(position).build();
        channel.setId(UUID.randomUUID());
        return channel;
    }

    private ChatSpaceChangedEvent publishedEvent() {
        ArgumentCaptor<ChatSpaceChangedEvent> event = ArgumentCaptor.forClass(ChatSpaceChangedEvent.class);
        verify(applicationEventPublisher).publishEvent(event.capture());
        return event.getValue();
    }

    @Nested
    @DisplayName("createGroup: adding a section to a space")
    class CreateGroup {

        @Test
        @DisplayName("A new group goes after the space's last group, created by the caller, and the readers hear of it")
        void spaceWithGroups_appendsTheGroupLast() {
            // Arrange: a space with two groups, the last one at position 3.
            ChatSpace space = space();
            ChatSpaceGroupRequest request = new ChatSpaceGroupRequest("Projects");
            ChatSpaceGroup newGroup = group(space.getId(), 4);
            ChatSpaceResponse response = ChatSpaceResponse.builder().id(space.getId()).build();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceGroupRepository.countBySpaceId(space.getId())).thenReturn(2L);
            when(chatSpaceGroupRepository.findLastPosition(space.getId())).thenReturn(3);
            when(chatSpaceMapper.toGroupEntity(organizationId, space.getId(), admin.getId(), 4, request))
                    .thenReturn(newGroup);
            when(chatSpaceGroupRepository.save(newGroup)).thenReturn(newGroup);
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)).thenReturn(Set.of(admin.getId()));
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(response);

            // Act: the admin adds a group.
            ChatSpaceResponse result = service.createGroup(admin, organizationId, space.getId(), request);

            // Assert: the limit counts two groups, the group is stored at position 4 and the readers hear of it.
            assertThat(result).isSameAs(response);
            verify(chatValidator).ensureSpaceGroupLimitNotReached(space.getId(), 2L);
            verify(chatSpaceGroupRepository).save(newGroup);
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.GROUP_CREATED);
            assertThat(event.spaceId()).isEqualTo(space.getId());
        }

        @Test
        @DisplayName("The space row is locked before its groups are counted, so concurrent creates stay within the limit")
        void concurrentCreates_lockTheSpaceBeforeCounting() {
            // Arrange: a space with 49 groups, one below the limit.
            ChatSpace space = space();
            ChatSpaceGroupRequest request = new ChatSpaceGroupRequest("Projects");
            ChatSpaceGroup newGroup = group(space.getId(), 50);
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceGroupRepository.countBySpaceId(space.getId())).thenReturn(49L);
            when(chatSpaceGroupRepository.findLastPosition(space.getId())).thenReturn(49);
            when(chatSpaceMapper.toGroupEntity(organizationId, space.getId(), admin.getId(), 50, request))
                    .thenReturn(newGroup);
            when(chatSpaceGroupRepository.save(newGroup)).thenReturn(newGroup);

            // Act: the admin adds a group.
            service.createGroup(admin, organizationId, space.getId(), request);

            // Assert: the space row lock comes first, then the count the limit is held against.
            InOrder order = inOrder(chatSpaceRepository, chatSpaceGroupRepository, chatValidator);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(space.getId(), organizationId);
            order.verify(chatSpaceGroupRepository).countBySpaceId(space.getId());
            order.verify(chatValidator).ensureSpaceGroupLimitNotReached(space.getId(), 49L);
        }

        @Test
        @DisplayName("A space at the group limit gets no new group and nobody is told")
        void limitReached_throwsAndSavesNothing() {
            // Arrange: the space has 50 groups already.
            ChatSpace space = space();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceGroupRepository.countBySpaceId(space.getId())).thenReturn(50L);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_GROUP_LIMIT_REACHED))
                    .when(chatValidator).ensureSpaceGroupLimitNotReached(space.getId(), 50L);

            // Act and Assert: the group is refused, nothing is stored and nobody is told.
            assertThatThrownBy(() -> service.createGroup(admin, organizationId, space.getId(),
                    new ChatSpaceGroupRequest("Projects")))
                    .isInstanceOf(ValidationException.class);
            verify(chatSpaceGroupRepository, never()).save(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }
    }

    @Nested
    @DisplayName("updateGroup: renaming a section")
    class UpdateGroup {

        @Test
        @DisplayName("A rename applies the new name, tells the space's readers and answers the space")
        void liveGroup_isRenamed() {
            // Arrange: a live group of one of the organization's spaces.
            ChatSpace space = space();
            ChatSpaceGroup group = group(space.getId(), 1);
            ChatSpaceGroupRequest request = new ChatSpaceGroupRequest("Roadmap");
            ChatSpaceResponse response = ChatSpaceResponse.builder().id(space.getId()).build();
            when(chatSpaceQueryService.getGroupEntityById(organizationId, group.getId())).thenReturn(group);
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceMapper.toResponse(admin.getId(), false, space)).thenReturn(response);

            // Act: the admin renames the group.
            ChatSpaceResponse result = service.updateGroup(admin, organizationId, group.getId(), request);

            // Assert: the new name is stored, the space's readers hear of it and the space comes back.
            assertThat(result).isSameAs(response);
            verify(chatSpaceMapper).updateGroupEntity(group, request);
            verify(chatSpaceGroupRepository).saveAndFlush(group);
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.GROUP_UPDATED);
            assertThat(event.spaceId()).isEqualTo(space.getId());
        }

        @Test
        @DisplayName("A group that is missing or of another organization is not found and nothing changes")
        void unknownGroup_throwsNotFound() {
            // Arrange: a group ID that names no live group of the organization.
            UUID groupId = UUID.randomUUID();
            when(chatSpaceQueryService.getGroupEntityById(organizationId, groupId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_GROUP_FOUND));

            // Act and Assert: the group is reported missing, nothing is stored and nobody is told.
            assertThatThrownBy(() -> service.updateGroup(admin, organizationId, groupId,
                    new ChatSpaceGroupRequest("Roadmap")))
                    .isInstanceOf(NotFoundException.class);
            verify(chatSpaceGroupRepository, never()).saveAndFlush(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }
    }

    @Nested
    @DisplayName("deleteGroup: removing a section")
    class DeleteGroup {

        @Test
        @DisplayName("The group's channels join the end of the space's ungrouped channels, in their order")
        void groupWithChannels_movesThemAfterTheUngroupedChannels() {
            // Arrange: a group with two channels in a space whose last ungrouped channel is at position 4.
            UUID spaceId = UUID.randomUUID();
            ChatSpaceGroup group = group(spaceId, 0);
            ChatChannel first = channel(spaceId, group.getId(), 0);
            ChatChannel second = channel(spaceId, group.getId(), 1);
            when(chatSpaceQueryService.getGroupEntityById(organizationId, group.getId())).thenReturn(group);
            when(chatChannelRepository.findBySpaceGroupIdOrderByPositionAscIdAsc(group.getId()))
                    .thenReturn(List.of(first, second));
            when(chatChannelRepository.findLastUngroupedPosition(spaceId)).thenReturn(4);

            // Act: the admin deletes the group.
            service.deleteGroup(organizationId, group.getId());

            // Assert: both channels left the group at positions 5 and 6, the group is gone and the readers hear of it.
            assertThat(first.getSpaceGroupId()).isNull();
            assertThat(first.getPosition()).isEqualTo(5);
            assertThat(second.getSpaceGroupId()).isNull();
            assertThat(second.getPosition()).isEqualTo(6);
            verify(chatChannelRepository).saveAll(List.of(first, second));
            verify(chatSpaceGroupRepository).delete(group);
            ChatSpaceChangedEvent event = publishedEvent();
            assertThat(event.type()).isEqualTo(ChatSpaceChangedEvent.Type.GROUP_DELETED);
            assertThat(event.spaceId()).isEqualTo(spaceId);
        }

        @Test
        @DisplayName("A group that is missing or of another organization is not found and nothing is deleted")
        void unknownGroup_throwsNotFound() {
            // Arrange: a group ID that names no live group of the organization.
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
