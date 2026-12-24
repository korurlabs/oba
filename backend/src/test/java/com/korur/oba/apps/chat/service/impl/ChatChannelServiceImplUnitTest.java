package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.dto.projection.ChatChannelMemberCountProjection;
import com.korur.oba.apps.chat.dto.request.ChatChannelCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatChannelMembersRequest;
import com.korur.oba.apps.chat.dto.request.ChatChannelUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.event.ChatChannelChangedEvent;
import com.korur.oba.apps.chat.mapper.ChatChannelMapperImpl;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceService;
import com.korur.oba.apps.chat.service.ChatVoiceService;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.event.OrganizationCreatedEvent;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class ChatChannelServiceImplUnitTest {

    @Mock
    private ChatChannelRepository chatChannelRepository;
    @Mock
    private ChatSpaceQueryService chatSpaceQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private ChatVoiceService chatVoiceService;
    @Mock
    private ChatSpaceRepository chatSpaceRepository;
    @Mock
    private ChatSpaceService chatSpaceService;

    private ChatChannelServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID channelId = UUID.randomUUID();
    private final UUID defaultSpaceId = UUID.randomUUID();
    private final User admin = ChatMocks.user("Ada", "Lovelace");
    private final User colleague = ChatMocks.user("Alan", "Turing");
    private final User outsider = ChatMocks.user("Grace", "Hopper");

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        ChatValidator validator = new ChatValidator(null, null, null, null, loggingService);
        service = new ChatChannelServiceImpl(chatChannelRepository, chatSpaceRepository, chatSpaceService,
                chatSpaceQueryService, chatVoiceService, new ChatChannelMapperImpl(), validator,
                organizationMemberQueryService, applicationEventPublisher, loggingService);

        lenient().when(chatChannelRepository.saveAndFlush(any(ChatChannel.class))).thenAnswer(invocation -> {
            ChatChannel saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(UUID.randomUUID());
            }
            return saved;
        });
        lenient().when(organizationMemberQueryService.countActiveMembers(organizationId)).thenReturn(5L);
        lenient().when(chatSpaceService.findOrCreateDefaultSpace(organizationId)).thenReturn(defaultSpaceId);
    }

    private ChatChannel stored(ChatChannelVisibility visibility, ChatChannelPurpose purpose) {
        return stored(channelId, visibility, purpose);
    }

    private ChatChannel stored(UUID id, ChatChannelVisibility visibility, ChatChannelPurpose purpose) {
        ChatChannel channel = ChatChannel.builder()
                .name("release")
                .organizationId(organizationId)
                .visibility(visibility)
                .purpose(purpose)
                .build();
        channel.setId(id);
        when(chatChannelRepository.findByIdAndOrganizationId(id, organizationId)).thenReturn(Optional.of(channel));
        return channel;
    }

    private void givenRole(User user, OrganizationMemberRole role) {
        OrganizationMember member = OrganizationMember.builder().role(role).build();
        when(organizationMemberQueryService.findMember(organizationId, user.getId())).thenReturn(Optional.of(member));
    }

    private List<ChatChannelChangedEvent> publishedEvents() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(applicationEventPublisher, atLeast(0)).publishEvent(captor.capture());
        return captor.getAllValues().stream()
                .filter(ChatChannelChangedEvent.class::isInstance)
                .map(ChatChannelChangedEvent.class::cast)
                .toList();
    }

    private static DataIntegrityViolationException integrityViolation(String constraintName) {
        return new DataIntegrityViolationException("could not execute statement",
                new ConstraintViolationException("duplicate key", new SQLException("duplicate key"),
                        constraintName));
    }

    private ChatSpaceGroup spaceGroup(UUID spaceId) {
        ChatSpaceGroup group = ChatSpaceGroup.builder().name("Projects").spaceId(spaceId)
                .organizationId(organizationId).build();
        group.setId(UUID.randomUUID());
        when(chatSpaceQueryService.getGroupEntityById(organizationId, group.getId())).thenReturn(group);
        return group;
    }

    private static ChatChannel channelAt(int position) {
        ChatChannel channel = ChatChannel.builder().name("earlier").position(position).build();
        channel.setId(UUID.randomUUID());
        return channel;
    }

    private static ChatChannelUpdateRequest moveRequest(UUID spaceId, UUID spaceGroupId) {
        return new ChatChannelUpdateRequest("release", null, ChatChannelPurpose.GENERAL, spaceId, spaceGroupId, null,
                null);
    }

    private static ChatChannelCreateRequest createRequest(ChatChannelVisibility visibility,
                                                          ChatChannelPurpose purpose) {
        return new ChatChannelCreateRequest("  release  ", visibility, purpose, null, null, null, null);
    }

    private static ChatChannelUpdateRequest updateRequest(ChatChannelVisibility visibility,
                                                          ChatChannelPurpose purpose) {
        return new ChatChannelUpdateRequest("renamed", visibility, purpose, null, null, null, null);
    }

    @Nested
    class CreateChannel {

        private ChatChannel savedChannel() {
            ArgumentCaptor<ChatChannel> saved = ArgumentCaptor.forClass(ChatChannel.class);
            verify(chatChannelRepository).saveAndFlush(saved.capture());
            return saved.getValue();
        }

        private ChatChannelCreateRequest requestInSpace(ChatChannelPurpose purpose, UUID spaceId) {
            return new ChatChannelCreateRequest("release", null, purpose, null, spaceId, null, null);
        }

        @Test
        @DisplayName("A new channel without a group goes after the last ungrouped channel of its space")
        void newUngroupedChannel_goesLastAtTheTopOfItsSpace() {
            // Arrange: the space's last ungrouped channel sits at position 4.
            when(chatChannelRepository.findFirstBySpaceIdAndSpaceGroupIdIsNullOrderByPositionDesc(defaultSpaceId))
                    .thenReturn(Optional.of(channelAt(4)));

            // Act
            service.createChannel(admin, organizationId, requestInSpace(ChatChannelPurpose.GENERAL, null));

            // Assert
            ChatChannel saved = savedChannel();
            assertThat(saved.getPosition()).isEqualTo(5);
            assertThat(saved.getSpaceGroupId()).isNull();
        }

        @Test
        @DisplayName("A new channel in a group of its space goes after the group's last channel")
        void newChannelInGroupOfItsSpace_goesLastInTheGroup() {
            // Arrange
            ChatSpaceGroup group = spaceGroup(defaultSpaceId);
            when(chatChannelRepository.findFirstBySpaceGroupIdOrderByPositionDesc(group.getId()))
                    .thenReturn(Optional.of(channelAt(2)));
            ChatChannelCreateRequest request = new ChatChannelCreateRequest("release", null,
                    ChatChannelPurpose.GENERAL, null, null, group.getId(), null);

            // Act
            service.createChannel(admin, organizationId, request);

            // Assert
            ChatChannel saved = savedChannel();
            assertThat(saved.getSpaceGroupId()).isEqualTo(group.getId());
            assertThat(saved.getPosition()).isEqualTo(3);
        }

        @Test
        @DisplayName("A group of another space is refused and nothing is saved")
        void groupOfAnotherSpace_isRefusedWithSpaceMismatch() {
            // Arrange
            ChatSpaceGroup group = spaceGroup(UUID.randomUUID());
            ChatChannelCreateRequest request = new ChatChannelCreateRequest("release", null,
                    ChatChannelPurpose.GENERAL, null, null, group.getId(), null);

            // Act and Assert
            assertThatThrownBy(() -> service.createChannel(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A General channel without a named space goes into the organization's first space")
        void generalWithoutSpace_goesIntoTheDefaultSpace() {
            // Act
            service.createChannel(admin, organizationId, requestInSpace(ChatChannelPurpose.GENERAL, null));

            // Assert
            assertThat(savedChannel().getSpaceId()).isEqualTo(defaultSpaceId);
        }

        @Test
        @DisplayName("A General channel goes into the live space of the organization it names")
        void generalWithSpaceOfOrganization_goesIntoThatSpace() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceRepository.existsByIdAndOrganizationId(spaceId, organizationId)).thenReturn(true);

            // Act
            service.createChannel(admin, organizationId, requestInSpace(ChatChannelPurpose.GENERAL, spaceId));

            // Assert
            assertThat(savedChannel().getSpaceId()).isEqualTo(spaceId);
            verify(chatSpaceService, never()).findOrCreateDefaultSpace(any());
        }

        @Test
        @DisplayName("A space that is deleted, unknown or of another organization is refused and nothing is saved")
        void spaceNotOfOrganization_isRefusedWithVal120() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceRepository.existsByIdAndOrganizationId(spaceId, organizationId)).thenReturn(false);

            // Act and Assert
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    requestInSpace(ChatChannelPurpose.GENERAL, spaceId)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A purpose channel that names a space is refused and nothing is saved")
        void purposeChannelWithSpace_isRefusedWithVal120() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceRepository.existsByIdAndOrganizationId(spaceId, organizationId)).thenReturn(true);

            // Act and Assert
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    requestInSpace(ChatChannelPurpose.DAILY_UPDATES, spaceId)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A space channel counts its space's readers and marks the admin a member who reads the space")
        void spaceChannel_countsTheSpaceReadersAndMarksAReadingAdminAMember() {
            // Arrange: the default space has three readers, the admin among them.
            when(chatSpaceQueryService.findMemberIds(defaultSpaceId))
                    .thenReturn(List.of(admin.getId(), colleague.getId(), outsider.getId()));
            when(chatSpaceQueryService.isMember(defaultSpaceId, admin.getId())).thenReturn(true);

            // Act
            ChatChannelResponse response = service.createChannel(admin, organizationId,
                    requestInSpace(ChatChannelPurpose.GENERAL, null));

            // Assert
            assertThat(response.member()).isTrue();
            assertThat(response.memberCount()).isEqualTo(3);
            verify(organizationMemberQueryService, never()).countActiveMembers(organizationId);
        }

        @Test
        @DisplayName("An admin who does not read the channel's space is not a member of it")
        void spaceChannelOfAnotherSpace_isNotAMemberForTheAdmin() {
            // Arrange
            when(chatSpaceQueryService.findMemberIds(defaultSpaceId)).thenReturn(List.of(colleague.getId()));
            when(chatSpaceQueryService.isMember(defaultSpaceId, admin.getId())).thenReturn(false);

            // Act
            ChatChannelResponse response = service.createChannel(admin, organizationId,
                    requestInSpace(ChatChannelPurpose.GENERAL, null));

            // Assert
            assertThat(response.member()).isFalse();
            assertThat(response.memberCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("A channel without a space counts the organization's active members and has the admin as member")
        void channelWithoutSpace_countsTheOrganization() {
            // Act
            ChatChannelResponse response = service.createChannel(admin, organizationId,
                    requestInSpace(ChatChannelPurpose.DAILY_UPDATES, null));

            // Assert
            assertThat(response.member()).isTrue();
            assertThat(response.memberCount()).isEqualTo(5);
            verifyNoInteractions(chatSpaceQueryService);
        }

        @Test
        @DisplayName("A purpose channel without a named space takes no space")
        void purposeChannelWithoutSpace_takesNoSpace() {
            // Act
            service.createChannel(admin, organizationId, requestInSpace(ChatChannelPurpose.DAILY_UPDATES, null));

            // Assert
            assertThat(savedChannel().getSpaceId()).isNull();
            verifyNoInteractions(chatSpaceService);
        }

        @Test
        void publicChannel_savesTrimmedNameAndPublishesCreatedWithoutMemberRows() {
            // Arrange
            ChatChannelCreateRequest request = createRequest(ChatChannelVisibility.PUBLIC,
                    ChatChannelPurpose.GENERAL);

            // Act
            ChatChannelResponse response = service.createChannel(admin, organizationId, request);

            // Assert
            ArgumentCaptor<ChatChannel> saved = ArgumentCaptor.forClass(ChatChannel.class);
            verify(chatChannelRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getName()).isEqualTo("release");
            assertThat(saved.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(saved.getValue().getCreatedBy()).isEqualTo(admin.getId());
            assertThat(saved.getValue().getSpaceId()).isEqualTo(defaultSpaceId);
            List<ChatChannelChangedEvent> events = publishedEvents();
            assertThat(events).hasSize(1);
            assertThat(events.get(0).type()).isEqualTo(ChatChannelChangedEvent.Type.CREATED);
            assertThat(events.get(0).affectedUserIds()).isEmpty();
        }

        @Test
        @DisplayName("A request without a visibility creates a public channel")
        void withoutVisibility_savesPublicChannel() {
            // Arrange
            ChatChannelCreateRequest request = createRequest(null, ChatChannelPurpose.GENERAL);

            // Act
            ChatChannelResponse response = service.createChannel(admin, organizationId, request);

            // Assert
            ArgumentCaptor<ChatChannel> saved = ArgumentCaptor.forClass(ChatChannel.class);
            verify(chatChannelRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getVisibility()).isEqualTo(ChatChannelVisibility.PUBLIC);
            assertThat(response.visibility()).isEqualTo(ChatChannelVisibility.PUBLIC);
        }

        @Test
        @DisplayName("A request asking for a direct conversation is refused and nothing is saved")
        void directVisibility_isRefusedWithVal065() {
            // Arrange
            ChatChannelCreateRequest request = createRequest(ChatChannelVisibility.DIRECT, ChatChannelPurpose.GENERAL);

            // Act and Assert
            assertThatThrownBy(() -> service.createChannel(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_DIRECT_NOT_ALLOWED.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A request without a type creates a text channel")
        void withoutType_savesTextChannel() {
            // Arrange
            ChatChannelCreateRequest request = createRequest(ChatChannelVisibility.PUBLIC,
                    ChatChannelPurpose.GENERAL);

            // Act
            ChatChannelResponse response = service.createChannel(admin, organizationId, request);

            // Assert
            ArgumentCaptor<ChatChannel> saved = ArgumentCaptor.forClass(ChatChannel.class);
            verify(chatChannelRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getType()).isEqualTo(ChatChannelType.TEXT);
            assertThat(response.type()).isEqualTo(ChatChannelType.TEXT);
        }

        @Test
        @DisplayName("A voice request with the General purpose creates a voice channel")
        void voiceGeneral_savesVoiceChannel() {
            // Arrange
            ChatChannelCreateRequest request = new ChatChannelCreateRequest("lounge", ChatChannelVisibility.PUBLIC,
                    ChatChannelPurpose.GENERAL, ChatChannelType.VOICE, null, null, null);

            // Act
            ChatChannelResponse response = service.createChannel(admin, organizationId, request);

            // Assert
            ArgumentCaptor<ChatChannel> saved = ArgumentCaptor.forClass(ChatChannel.class);
            verify(chatChannelRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getType()).isEqualTo(ChatChannelType.VOICE);
            assertThat(response.type()).isEqualTo(ChatChannelType.VOICE);
        }

        @Test
        @DisplayName("A voice channel with the daily updates purpose is refused and nothing is saved")
        void voiceDailyUpdates_isRefusedWithVal112() {
            // Arrange
            ChatChannelCreateRequest request = new ChatChannelCreateRequest("lounge", ChatChannelVisibility.PUBLIC,
                    ChatChannelPurpose.DAILY_UPDATES, ChatChannelType.VOICE, null, null, null);

            // Act and Assert
            assertThatThrownBy(() -> service.createChannel(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_VOICE_PURPOSE.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        void pullRequestsPurposeHeldByAnotherChannel_isRefusedWithSta016AndSavesNothing() {
            // Arrange
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.PULL_REQUESTS.name()))
                    .thenReturn(Optional.of(UUID.randomUUID()));

            // Act and Assert
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    createRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void pullRequestsPurposeWithNoLiveHolder_createsTheChannel() {
            // Arrange
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.PULL_REQUESTS.name()))
                    .thenReturn(Optional.empty());

            // Act
            ChatChannelResponse response = service.createChannel(admin, organizationId,
                    createRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS));

            // Assert
            assertThat(response.purpose()).isEqualTo(ChatChannelPurpose.PULL_REQUESTS);
            verify(chatChannelRepository, times(1)).saveAndFlush(any());
        }

        @Test
        void pullRequestsPurposeIndexRefusesTheWriteAfterAConcurrentCreate_isRefusedWithSta016() {
            // Arrange
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.PULL_REQUESTS.name()))
                    .thenReturn(Optional.empty());
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class)))
                    .thenThrow(integrityViolation(ChatConstant.CHANNEL_PURPOSE_UNIQUE_INDEX));

            // Act and Assert
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    createRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void dailyUpdatesPurposeHeldByAnotherChannel_isRefusedWithSta016AndSavesNothing() {
            // Arrange
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.DAILY_UPDATES.name()))
                    .thenReturn(Optional.of(UUID.randomUUID()));

            // Act and Assert
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    createRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void dailyUpdatesPurposeWithNoLiveHolder_createsTheChannelAndPublishesOnlyCreated() {
            // Arrange: a deleted holder is not returned by the live-channel lookup
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.DAILY_UPDATES.name())).thenReturn(Optional.empty());

            // Act
            ChatChannelResponse response = service.createChannel(admin, organizationId,
                    createRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES));

            // Assert
            assertThat(response.purpose()).isEqualTo(ChatChannelPurpose.DAILY_UPDATES);
            verify(chatChannelRepository, times(1)).saveAndFlush(any());
            assertThat(publishedEvents()).extracting(ChatChannelChangedEvent::type)
                    .containsExactly(ChatChannelChangedEvent.Type.CREATED);
        }

        @Test
        void generalPurpose_looksUpNoDailyUpdatesHolder() {
            // Act
            service.createChannel(admin, organizationId,
                    createRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert
            verify(chatChannelRepository, never()).findChannelIdByPurpose(any(), any());
        }

        @Test
        void purposeIndexRefusesTheWriteAfterAConcurrentCreate_isRefusedWithSta016() {
            // Arrange
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.DAILY_UPDATES.name())).thenReturn(Optional.empty());
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class)))
                    .thenThrow(integrityViolation(ChatConstant.CHANNEL_PURPOSE_UNIQUE_INDEX));

            // Act and Assert
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    createRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void otherIntegrityFailure_isRethrownUnchanged() {
            // Arrange
            DataIntegrityViolationException failure = integrityViolation("chat_channels_organization_fk");
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class))).thenThrow(failure);

            // Act and Assert
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    createRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL)))
                    .isSameAs(failure);
        }
    }

    @Nested
    class UpdateChannel {

        private ChatChannel savedChannel() {
            ArgumentCaptor<ChatChannel> saved = ArgumentCaptor.forClass(ChatChannel.class);
            verify(chatChannelRepository).saveAndFlush(saved.capture());
            return saved.getValue();
        }

        @Test
        @DisplayName("A channel moved to another space goes last at its top and is announced to both spaces' readers")
        void moveToAnotherSpace_goesLastAndPublishesMovedWithTheEarlierReaders() {
            // Arrange: the channel sits in a group of its old space; the new space's last ungrouped channel is at 1.
            UUID oldSpaceId = UUID.randomUUID();
            UUID newSpaceId = UUID.randomUUID();
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setSpaceId(oldSpaceId);
            channel.setSpaceGroupId(UUID.randomUUID());
            when(chatSpaceRepository.existsByIdAndOrganizationId(newSpaceId, organizationId)).thenReturn(true);
            when(chatChannelRepository.findFirstBySpaceIdAndSpaceGroupIdIsNullOrderByPositionDesc(newSpaceId))
                    .thenReturn(Optional.of(channelAt(1)));
            when(chatSpaceQueryService.findMemberIds(oldSpaceId)).thenReturn(List.of(colleague.getId()));

            // Act
            service.updateChannel(admin, organizationId, channelId, moveRequest(newSpaceId, null));

            // Assert
            ChatChannel saved = savedChannel();
            assertThat(saved.getSpaceId()).isEqualTo(newSpaceId);
            assertThat(saved.getSpaceGroupId()).isNull();
            assertThat(saved.getPosition()).isEqualTo(2);
            List<ChatChannelChangedEvent> events = publishedEvents();
            assertThat(events).hasSize(1);
            assertThat(events.getFirst().type()).isEqualTo(ChatChannelChangedEvent.Type.MOVED);
            assertThat(events.getFirst().affectedUserIds()).containsExactly(colleague.getId());
            verifyNoInteractions(chatVoiceService);
        }

        @Test
        @DisplayName("A voice channel moved to another space drops the call participants who lost it")
        void moveVoiceChannel_removesTheLostReadersFromItsCall() {
            // Arrange
            UUID newSpaceId = UUID.randomUUID();
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setType(ChatChannelType.VOICE);
            channel.setSpaceId(UUID.randomUUID());
            when(chatSpaceRepository.existsByIdAndOrganizationId(newSpaceId, organizationId)).thenReturn(true);

            // Act
            service.updateChannel(admin, organizationId, channelId, moveRequest(newSpaceId, null));

            // Assert
            verify(chatVoiceService).removeLostReaders(organizationId, channelId);
        }

        @Test
        @DisplayName("An update without a space or group keeps the channel's place and position")
        void noSpaceOrGroup_keepsPlaceAndPublishesUpdated() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            UUID groupId = UUID.randomUUID();
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setSpaceId(spaceId);
            channel.setSpaceGroupId(groupId);
            channel.setPosition(7);

            // Act
            service.updateChannel(admin, organizationId, channelId, moveRequest(null, null));

            // Assert
            ChatChannel saved = savedChannel();
            assertThat(saved.getSpaceId()).isEqualTo(spaceId);
            assertThat(saved.getSpaceGroupId()).isEqualTo(groupId);
            assertThat(saved.getPosition()).isEqualTo(7);
            assertThat(publishedEvents().getFirst().type()).isEqualTo(ChatChannelChangedEvent.Type.UPDATED);
            verify(chatChannelRepository, never()).findFirstBySpaceGroupIdOrderByPositionDesc(any());
        }

        @Test
        @DisplayName("A channel moved into a group of its own space goes last in that group and stays in its space")
        void moveIntoGroupOfItsSpace_goesLastInTheGroup() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setSpaceId(spaceId);
            ChatSpaceGroup group = spaceGroup(spaceId);
            when(chatChannelRepository.findFirstBySpaceGroupIdOrderByPositionDesc(group.getId()))
                    .thenReturn(Optional.empty());

            // Act
            service.updateChannel(admin, organizationId, channelId, moveRequest(null, group.getId()));

            // Assert
            ChatChannel saved = savedChannel();
            assertThat(saved.getSpaceGroupId()).isEqualTo(group.getId());
            assertThat(saved.getPosition()).isZero();
            assertThat(publishedEvents().getFirst().type()).isEqualTo(ChatChannelChangedEvent.Type.UPDATED);
        }

        @Test
        @DisplayName("clearSpaceGroup takes a grouped channel to the end of its space's ungrouped channels")
        void clearSpaceGroup_ungroupsWithinItsSpace() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setSpaceId(spaceId);
            channel.setSpaceGroupId(UUID.randomUUID());
            when(chatChannelRepository.findFirstBySpaceIdAndSpaceGroupIdIsNullOrderByPositionDesc(spaceId))
                    .thenReturn(Optional.of(channelAt(3)));
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("release", null,
                    ChatChannelPurpose.GENERAL, null, null, true, null);

            // Act
            service.updateChannel(admin, organizationId, channelId, request);

            // Assert
            ChatChannel saved = savedChannel();
            assertThat(saved.getSpaceId()).isEqualTo(spaceId);
            assertThat(saved.getSpaceGroupId()).isNull();
            assertThat(saved.getPosition()).isEqualTo(4);
            assertThat(publishedEvents().getFirst().type()).isEqualTo(ChatChannelChangedEvent.Type.UPDATED);
        }

        @Test
        @DisplayName("clearSpaceGroup wins over a named group, which is then not even looked up")
        void clearSpaceGroupWithGroup_clearWins() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setSpaceId(spaceId);
            channel.setSpaceGroupId(UUID.randomUUID());
            when(chatChannelRepository.findFirstBySpaceIdAndSpaceGroupIdIsNullOrderByPositionDesc(spaceId))
                    .thenReturn(Optional.empty());
            UUID otherGroupId = UUID.randomUUID();
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("release", null,
                    ChatChannelPurpose.GENERAL, null, otherGroupId, true, null);

            // Act
            service.updateChannel(admin, organizationId, channelId, request);

            // Assert
            ChatChannel saved = savedChannel();
            assertThat(saved.getSpaceGroupId()).isNull();
            assertThat(saved.getPosition()).isZero();
            verify(chatSpaceQueryService, never()).getGroupEntityById(any(), any());
        }

        @Test
        @DisplayName("A group of a space other than the channel's is refused and nothing is saved")
        void groupOfAnotherSpace_isRefusedWithSpaceMismatch() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setSpaceId(UUID.randomUUID());
            ChatSpaceGroup group = spaceGroup(UUID.randomUUID());

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    moveRequest(null, group.getId())))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A purpose channel cannot be moved into a space: every member reads it")
        void purposeChannelMovedToSpace_isRefusedWithSpaceMismatch() {
            // Arrange
            stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceRepository.existsByIdAndOrganizationId(spaceId, organizationId)).thenReturn(true);
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("updates", null,
                    ChatChannelPurpose.DAILY_UPDATES, spaceId, null, null, null);

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId, request))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A purpose channel cannot become General: it would gain a space and fewer readers")
        void purposeToGeneral_isRefusedWithSpaceMismatch() {
            // Arrange
            stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A General channel cannot take another purpose: it would leave its space")
        void generalToPurpose_isRefusedWithSpaceMismatch() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setSpaceId(UUID.randomUUID());

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A General channel that stays General keeps its space and space group")
        void generalStaysGeneral_keepsItsPlace() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            UUID spaceGroupId = UUID.randomUUID();
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setSpaceId(spaceId);
            channel.setSpaceGroupId(spaceGroupId);

            // Act
            service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert
            assertThat(savedChannel().getSpaceId()).isEqualTo(spaceId);
            assertThat(savedChannel().getSpaceGroupId()).isEqualTo(spaceGroupId);
            verifyNoInteractions(chatSpaceService);
        }

        @Test
        void unknownChannel_isNotFound() {
            // Arrange
            when(chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL)))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND.getCode());
        }

        @Test
        @DisplayName("A voice channel cannot take the pull requests purpose")
        void voiceChannelToPullRequests_isRefusedWithVal112() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setType(ChatChannelType.VOICE);

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_VOICE_PURPOSE.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("An update without a visibility keeps the channel public")
        void withoutVisibility_keepsTheChannelPublic() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act
            service.updateChannel(admin, organizationId, channelId,
                    updateRequest(null, ChatChannelPurpose.GENERAL));

            // Assert
            assertThat(channel.getVisibility()).isEqualTo(ChatChannelVisibility.PUBLIC);
            assertThat(publishedEvents()).extracting(ChatChannelChangedEvent::type)
                    .containsExactly(ChatChannelChangedEvent.Type.UPDATED);
        }

        @Test
        @DisplayName("An update asking for a direct conversation is refused and nothing is saved")
        void directVisibility_isRefusedWithVal065() {
            // Arrange
            stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.DIRECT, ChatChannelPurpose.GENERAL)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_DIRECT_NOT_ALLOWED.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        void nameOnly_publishesUpdatedAndTouchesNoMemberRow() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act
            ChatChannelResponse response = service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert
            assertThat(channel.getName()).isEqualTo("renamed");
            assertThat(response.name()).isEqualTo("renamed");
            assertThat(publishedEvents()).extracting(ChatChannelChangedEvent::type)
                    .containsExactly(ChatChannelChangedEvent.Type.UPDATED);
        }

        @Test
        void pullRequestsPurposeHeldByAnotherChannel_isRefusedWithSta016AndChangesNothing() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.PULL_REQUESTS.name()))
                    .thenReturn(Optional.of(UUID.randomUUID()));

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            assertThat(channel.getPurpose()).isEqualTo(ChatChannelPurpose.DAILY_UPDATES);
            verify(chatChannelRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void pullRequestsHolderRenamedKeepingThePurpose_succeedsWithoutALookup() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS);

            // Act
            service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS));

            // Assert
            assertThat(channel.getPurpose()).isEqualTo(ChatChannelPurpose.PULL_REQUESTS);
            verify(chatChannelRepository, never()).findChannelIdByPurpose(any(), any());
        }

        @Test
        void pullRequestsPurposeWithNoLiveHolder_changesThePurpose() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.PULL_REQUESTS.name()))
                    .thenReturn(Optional.empty());

            // Act
            service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS));

            // Assert
            assertThat(channel.getPurpose()).isEqualTo(ChatChannelPurpose.PULL_REQUESTS);
            verify(chatChannelRepository).saveAndFlush(channel);
        }

        @Test
        void pullRequestsPurposeIndexRefusesTheWriteAfterAConcurrentChange_isRefusedWithSta016() {
            // Arrange
            stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.PULL_REQUESTS.name()))
                    .thenReturn(Optional.empty());
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class)))
                    .thenThrow(integrityViolation(ChatConstant.CHANNEL_PURPOSE_UNIQUE_INDEX));

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void dailyUpdatesPurposeHeldByAnotherChannel_isRefusedWithSta016AndChangesNothing() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS);
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.DAILY_UPDATES.name()))
                    .thenReturn(Optional.of(UUID.randomUUID()));

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            assertThat(channel.getPurpose()).isEqualTo(ChatChannelPurpose.PULL_REQUESTS);
            verify(chatChannelRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void holderRenamedKeepingThePurpose_succeedsWithoutALookup() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);

            // Act
            service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES));

            // Assert
            assertThat(channel.getName()).isEqualTo("renamed");
            assertThat(channel.getPurpose()).isEqualTo(ChatChannelPurpose.DAILY_UPDATES);
            verify(chatChannelRepository, never()).findChannelIdByPurpose(any(), any());
            assertThat(publishedEvents()).extracting(ChatChannelChangedEvent::type)
                    .containsExactly(ChatChannelChangedEvent.Type.UPDATED);
        }

        @Test
        void dailyUpdatesPurposeWithOnlyADeletedHolder_succeeds() {
            // Arrange: the live-channel lookup leaves a deleted holder out
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS);
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.DAILY_UPDATES.name())).thenReturn(Optional.empty());

            // Act
            service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES));

            // Assert
            assertThat(channel.getPurpose()).isEqualTo(ChatChannelPurpose.DAILY_UPDATES);
            verify(chatChannelRepository).saveAndFlush(channel);
        }

        @Test
        void purposeIndexRefusesTheWriteAfterAConcurrentChange_isRefusedWithSta016() {
            // Arrange
            stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS);
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, ChatChannelPurpose.DAILY_UPDATES.name())).thenReturn(Optional.empty());
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class)))
                    .thenThrow(integrityViolation(ChatConstant.CHANNEL_PURPOSE_UNIQUE_INDEX));

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    class DeleteChannel {

        @Test
        void admin_deletesTheChannelAndPublishesDeleted() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act
            service.deleteChannel(admin, organizationId, channelId);

            // Assert
            verify(chatChannelRepository).delete(channel);
            List<ChatChannelChangedEvent> events = publishedEvents();
            assertThat(events).hasSize(1);
            assertThat(events.get(0).type()).isEqualTo(ChatChannelChangedEvent.Type.DELETED);
            assertThat(events.get(0).channelId()).isEqualTo(channelId);
            assertThat(events.get(0).affectedUserIds()).isEmpty();
        }

        @Test
        void channelOfAnotherOrganization_isNotFoundAndDeletesNothing() {
            // Arrange
            when(chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.deleteChannel(admin, organizationId, channelId))
                    .isInstanceOf(NotFoundException.class);
            verify(chatChannelRepository, never()).delete(any(ChatChannel.class));
        }
    }

    @Nested
    class OnOrganizationCreated {

        @Test
        @DisplayName("A new organization gets its default space first and General goes into it")
        void newOrganization_createsTheSpaceThenTheInitialChannelsInIt() {
            // Arrange
            when(chatChannelRepository.insertInitialChannelsIfAbsent(organizationId, defaultSpaceId)).thenReturn(3);

            // Act
            service.onOrganizationCreated(new OrganizationCreatedEvent(organizationId));

            // Assert
            verify(chatSpaceService).findOrCreateDefaultSpace(organizationId);
            verify(chatChannelRepository).insertInitialChannelsIfAbsent(organizationId, defaultSpaceId);
        }

        @Test
        void eventHandledTwice_isIdempotentAndCreatesNothingTheSecondTime() {
            // Arrange
            when(chatChannelRepository.insertInitialChannelsIfAbsent(organizationId, defaultSpaceId)).thenReturn(3, 0);
            OrganizationCreatedEvent event = new OrganizationCreatedEvent(organizationId);

            // Act and Assert
            assertThatCode(() -> {
                service.onOrganizationCreated(event);
                service.onOrganizationCreated(event);
            }).doesNotThrowAnyException();
            verify(chatChannelRepository, times(2)).insertInitialChannelsIfAbsent(organizationId, defaultSpaceId);
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    class ChannelSlugs {

        private ChatChannel savedChannel() {
            ArgumentCaptor<ChatChannel> saved = ArgumentCaptor.forClass(ChatChannel.class);
            verify(chatChannelRepository).saveAndFlush(saved.capture());
            return saved.getValue();
        }

        @Test
        void create_freeBase_savesBaseSlugOfTheName() {
            // Act
            service.createChannel(admin, organizationId,
                    createRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert
            assertThat(savedChannel().getSlug()).isEqualTo("release");
        }

        @Test
        void create_baseTaken_savesFirstFreeSuffix() {
            // Arrange
            when(chatChannelRepository.existsByOrganizationIdAndSlug(organizationId, "release")).thenReturn(true);
            when(chatChannelRepository.existsByOrganizationIdAndSlug(organizationId, "release-1")).thenReturn(true);

            // Act
            service.createChannel(admin, organizationId,
                    createRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert
            assertThat(savedChannel().getSlug()).isEqualTo("release-2");
        }

        @Test
        void create_turkishName_isTransliterated() {
            // Act
            service.createChannel(admin, organizationId, new ChatChannelCreateRequest("Çalışma Odası",
                    ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL, null, null, null, null));

            // Assert
            assertThat(savedChannel().getSlug()).isEqualTo("calisma-odasi");
        }

        @Test
        void create_nameWithoutLettersOrDigits_usesFallbackSlug() {
            // Act
            service.createChannel(admin, organizationId, new ChatChannelCreateRequest("🚀",
                    ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL, null, null, null, null));

            // Assert
            assertThat(savedChannel().getSlug()).isEqualTo(ChatConstant.CHANNEL_SLUG_FALLBACK);
        }

        @Test
        void create_slugIndexRefusesTheWrite_isRefusedWithSta017NamingTheChannel() {
            // Arrange
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class)))
                    .thenThrow(integrityViolation(ChatConstant.CHANNEL_SLUG_UNIQUE_INDEX));

            // Act and Assert
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    createRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL)))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_SLUG_TAKEN.getCode());
                        assertThat(exception.getErrorValues()).containsEntry(ChatConstant.FIELD_NAME, "release");
                    });
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        void update_renameToNewBase_movesTheSlugIgnoringTheChannelsOwnRow() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setSlug("release");
            when(chatChannelRepository.existsByOrganizationIdAndSlugAndIdNot(organizationId, "renamed", channelId))
                    .thenReturn(true);

            // Act
            service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert
            assertThat(channel.getSlug()).isEqualTo("renamed-1");
            verify(chatChannelRepository, never()).existsByOrganizationIdAndSlug(any(), any());
        }

        @Test
        void update_renameKeepingTheBase_keepsTheSlugWithoutALookup() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setSlug("renamed-3");

            // Act
            service.updateChannel(admin, organizationId, channelId,
                    new ChatChannelUpdateRequest("RENAMED!", ChatChannelVisibility.PUBLIC,
                            ChatChannelPurpose.GENERAL, null, null, null, null));

            // Assert
            assertThat(channel.getSlug()).isEqualTo("renamed-3");
            verify(chatChannelRepository, never()).existsByOrganizationIdAndSlugAndIdNot(any(), any(), any());
        }

        @Test
        void update_slugIndexRefusesTheWrite_isRefusedWithSta017() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setSlug("release");
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class)))
                    .thenThrow(integrityViolation(ChatConstant.CHANNEL_SLUG_UNIQUE_INDEX));

            // Act and Assert
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    updateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL)))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_SLUG_TAKEN.getCode());
                        assertThat(exception.getErrorValues()).containsEntry(ChatConstant.FIELD_NAME, "renamed");
                    });
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    class VoiceChannels {

        @Test
        void deletingAVoiceChannel_endsItsCall() {
            // Arrange
            ChatChannel channel = stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setType(ChatChannelType.VOICE);

            // Act
            service.deleteChannel(admin, organizationId, channelId);

            // Assert: its participants go and its room closes.
            verify(chatVoiceService).endChannel(channelId);
        }

        @Test
        void deletingATextChannel_touchesNoCall() {
            // Arrange
            stored(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act
            service.deleteChannel(admin, organizationId, channelId);

            // Assert
            verifyNoInteractions(chatVoiceService);
        }
    }
}
