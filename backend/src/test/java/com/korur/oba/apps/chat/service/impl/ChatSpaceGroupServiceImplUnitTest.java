package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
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
    private ChatChannelRepository chatChannelRepository;
    @Mock
    private ChatSpaceQueryService chatSpaceQueryService;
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
            // Arrange
            ChatSpace space = space();
            ChatSpaceGroupRequest request = new ChatSpaceGroupRequest("Projects");
            ChatSpaceGroup newGroup = ChatSpaceGroup.builder().name("Projects").spaceId(space.getId()).build();
            ChatSpaceResponse response = ChatSpaceResponse.builder().id(space.getId()).build();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceGroupRepository.findBySpaceIdOrderByPositionAscIdAsc(space.getId()))
                    .thenReturn(List.of(group(space.getId(), 0), group(space.getId(), 3)));
            when(chatSpaceMapper.toGroupEntity(organizationId, space.getId(), request)).thenReturn(newGroup);
            when(chatSpaceGroupRepository.save(newGroup)).thenReturn(newGroup);
            when(chatSpaceQueryService.readsEverySpace(organizationId, admin.getId())).thenReturn(true);
            when(chatSpaceMapper.toResponse(admin.getId(), true, space)).thenReturn(response);

            // Act
            ChatSpaceResponse result = service.createGroup(admin, organizationId, space.getId(), request);

            // Assert
            assertThat(result).isSameAs(response);
            assertThat(newGroup.getPosition()).isEqualTo(4);
            assertThat(newGroup.getCreatedBy()).isEqualTo(admin.getId());
            verify(chatValidator).ensureSpaceGroupLimitNotReached(space.getId(), 2);
            assertThat(publishedEvent().type()).isEqualTo(ChatSpaceChangedEvent.Type.GROUP_CREATED);
        }

        @Test
        @DisplayName("The first group of a space goes to position 0")
        void spaceWithoutGroups_startsAtTheTop() {
            // Arrange
            ChatSpace space = space();
            ChatSpaceGroupRequest request = new ChatSpaceGroupRequest("Projects");
            ChatSpaceGroup newGroup = ChatSpaceGroup.builder().name("Projects").spaceId(space.getId()).position(9)
                    .build();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceGroupRepository.findBySpaceIdOrderByPositionAscIdAsc(space.getId())).thenReturn(List.of());
            when(chatSpaceMapper.toGroupEntity(organizationId, space.getId(), request)).thenReturn(newGroup);
            when(chatSpaceGroupRepository.save(newGroup)).thenReturn(newGroup);

            // Act
            service.createGroup(admin, organizationId, space.getId(), request);

            // Assert
            assertThat(newGroup.getPosition()).isZero();
        }

        @Test
        @DisplayName("A space at the group limit gets no new group and nobody is told")
        void limitReached_throwsAndSavesNothing() {
            // Arrange
            ChatSpace space = space();
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceGroupRepository.findBySpaceIdOrderByPositionAscIdAsc(space.getId())).thenReturn(List.of());
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_GROUP_LIMIT_REACHED))
                    .when(chatValidator).ensureSpaceGroupLimitNotReached(eq(space.getId()), anyInt());

            // Act and Assert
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
            // Arrange
            ChatSpace space = space();
            ChatSpaceGroup group = group(space.getId(), 1);
            ChatSpaceGroupRequest request = new ChatSpaceGroupRequest("Roadmap");
            ChatSpaceResponse response = ChatSpaceResponse.builder().id(space.getId()).build();
            when(chatSpaceQueryService.getGroupEntityById(organizationId, group.getId())).thenReturn(group);
            when(chatSpaceQueryService.getEntityById(organizationId, space.getId())).thenReturn(space);
            when(chatSpaceMapper.toResponse(admin.getId(), false, space)).thenReturn(response);

            // Act
            ChatSpaceResponse result = service.updateGroup(admin, organizationId, group.getId(), request);

            // Assert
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
            // Arrange
            UUID groupId = UUID.randomUUID();
            when(chatSpaceQueryService.getGroupEntityById(organizationId, groupId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_GROUP_FOUND));

            // Act and Assert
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
        @DisplayName("The group's channels go to the top of the space after the ungrouped ones, in their order")
        void groupWithChannels_movesThemAfterTheUngroupedChannels() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            ChatSpaceGroup group = group(spaceId, 0);
            ChatChannel first = channel(spaceId, group.getId(), 0);
            ChatChannel second = channel(spaceId, group.getId(), 1);
            when(chatSpaceQueryService.getGroupEntityById(organizationId, group.getId())).thenReturn(group);
            when(chatChannelRepository.findFirstBySpaceIdAndSpaceGroupIdIsNullOrderByPositionDesc(spaceId))
                    .thenReturn(Optional.of(channel(spaceId, null, 4)));
            when(chatChannelRepository.findBySpaceGroupIdOrderByPositionAscIdAsc(group.getId()))
                    .thenReturn(List.of(first, second));

            // Act
            service.deleteGroup(organizationId, group.getId());

            // Assert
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
        @DisplayName("In a space without ungrouped channels the group's channels start at the top")
        void noUngroupedChannels_startsAtPositionZero() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            ChatSpaceGroup group = group(spaceId, 0);
            ChatChannel only = channel(spaceId, group.getId(), 3);
            when(chatSpaceQueryService.getGroupEntityById(organizationId, group.getId())).thenReturn(group);
            when(chatChannelRepository.findFirstBySpaceIdAndSpaceGroupIdIsNullOrderByPositionDesc(spaceId))
                    .thenReturn(Optional.empty());
            when(chatChannelRepository.findBySpaceGroupIdOrderByPositionAscIdAsc(group.getId()))
                    .thenReturn(List.of(only));

            // Act
            service.deleteGroup(organizationId, group.getId());

            // Assert
            assertThat(only.getSpaceGroupId()).isNull();
            assertThat(only.getPosition()).isZero();
        }

        @Test
        @DisplayName("A group that is missing or of another organization is not found and nothing is deleted")
        void unknownGroup_throwsNotFound() {
            // Arrange
            UUID groupId = UUID.randomUUID();
            when(chatSpaceQueryService.getGroupEntityById(organizationId, groupId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_GROUP_FOUND));

            // Act and Assert
            assertThatThrownBy(() -> service.deleteGroup(organizationId, groupId))
                    .isInstanceOf(NotFoundException.class);
            verify(chatSpaceGroupRepository, never()).delete(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }
    }
}
