package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.dto.request.ChatChannelCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatChannelUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.event.ChatChannelChangedEvent;
import com.korur.oba.apps.chat.mapper.ChatChannelMapper;
import com.korur.oba.apps.chat.mapper.ChatChannelMapperImpl;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceService;
import com.korur.oba.apps.chat.service.ChatVoiceService;
import com.korur.oba.apps.chat.validator.ChatSpaceValidator;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.event.OrganizationCreatedEvent;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Proves the channel writes: creating, changing, moving and deleting a channel, where a new or moved channel
 * sits in its space and group, which purpose a channel may hold, and which change is announced after commit.
 *
 * Bigger picture:
 * A channel's space decides who reads it, so every write must keep a channel in a group of its own space
 * and tell exactly the readers who gained or lost it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
class ChatChannelServiceImplUnitTest {

    @Mock
    private ChatChannelRepository chatChannelRepository;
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
    @Mock
    private ChatSpaceQueryService chatSpaceQueryService;

    private ChatChannelMapper chatChannelMapper;
    private ChatChannelServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID channelId = UUID.randomUUID();
    private final UUID defaultSpaceId = UUID.randomUUID();
    private final User admin = ChatMocks.user("Ada", "Lovelace");

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        ChatValidator validator = new ChatValidator(null, null, null, null, loggingService);
        chatChannelMapper = spy(new ChatChannelMapperImpl());
        service = new ChatChannelServiceImpl(chatChannelRepository, chatSpaceRepository, chatSpaceService,
                chatSpaceQueryService, chatVoiceService, chatChannelMapper, validator,
                new ChatSpaceValidator(loggingService), organizationMemberQueryService, applicationEventPublisher, loggingService);

        // A save gives a new channel its ID, as the database does.
        lenient().when(chatChannelRepository.saveAndFlush(any(ChatChannel.class))).thenAnswer(invocation -> {
            ChatChannel saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(UUID.randomUUID());
            }
            return saved;
        });
        // Five people are active in the organization.
        lenient().when(organizationMemberQueryService.countActiveMembers(organizationId)).thenReturn(5L);
        // The organization's first live space, which a GENERAL channel without a named space goes into.
        lenient().when(chatSpaceService.findOrCreateDefaultSpace(organizationId)).thenReturn(defaultSpaceId);
        // Locking the first space finds it live.
        lenient().when(chatSpaceRepository.findByIdAndOrganizationIdForUpdate(defaultSpaceId, organizationId))
                .thenReturn(Optional.of(ChatSpace.builder().build()));
    }

    // A live public channel named "release" of the organization, found by its ID.
    private ChatChannel aStoredPublicChannel(ChatChannelPurpose purpose) {
        return aStoredPublicChannel(channelId, purpose);
    }

    // A live public channel named "release" of the organization with the given ID, found by it.
    private ChatChannel aStoredPublicChannel(UUID id, ChatChannelPurpose purpose) {
        ChatChannel channel = ChatChannel.builder()
                .name("release")
                .organizationId(organizationId)
                .visibility(ChatChannelVisibility.PUBLIC)
                .purpose(purpose)
                .build();
        channel.setId(id);
        when(chatChannelRepository.findByIdAndOrganizationId(id, organizationId)).thenReturn(Optional.of(channel));
        return channel;
    }

    // A live space of the organization with the given ID, as a lock finds it.
    private static ChatSpace liveSpace(UUID id) {
        ChatSpace space = ChatSpace.builder().build();
        space.setId(id);
        return space;
    }

    // The channel events the service published, in order.
    private List<ChatChannelChangedEvent> publishedEvents() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(applicationEventPublisher, atLeast(0)).publishEvent(captor.capture());
        List<ChatChannelChangedEvent> events = new ArrayList<>();
        for (Object event : captor.getAllValues()) {
            if (event instanceof ChatChannelChangedEvent channelEvent) {
                events.add(channelEvent);
            }
        }
        return events;
    }

    // The channel the service handed to the repository to save.
    private ChatChannel savedChannel() {
        ArgumentCaptor<ChatChannel> saved = ArgumentCaptor.forClass(ChatChannel.class);
        verify(chatChannelRepository).saveAndFlush(saved.capture());
        return saved.getValue();
    }

    // The failure the database reports when the named unique index or constraint refuses a write.
    private static DataIntegrityViolationException anIntegrityViolation(String constraintName) {
        return new DataIntegrityViolationException("could not execute statement",
                new ConstraintViolationException("duplicate key", new SQLException("duplicate key"),
                        constraintName));
    }

    // A group of the given space named "Projects", found by its ID in the organization.
    private ChatSpaceGroup spaceGroup(UUID spaceId) {
        ChatSpaceGroup group = ChatSpaceGroup.builder().name("Projects").spaceId(spaceId)
                .organizationId(organizationId).build();
        group.setId(UUID.randomUUID());
        when(chatSpaceQueryService.getGroupEntityById(organizationId, group.getId())).thenReturn(group);
        return group;
    }

    // An update of a General channel named "release" that names the given space and group.
    private static ChatChannelUpdateRequest moveRequest(UUID spaceId, UUID spaceGroupId) {
        return new ChatChannelUpdateRequest("release", null, ChatChannelPurpose.GENERAL, spaceId, spaceGroupId, null, 0L);
    }

    // A create request for a text channel named "  release  " with the given visibility and purpose.
    private static ChatChannelCreateRequest aCreateRequest(ChatChannelVisibility visibility,
                                                           ChatChannelPurpose purpose) {
        return new ChatChannelCreateRequest("  release  ", visibility, purpose, null, null, null, null);
    }

    // A create request for a text channel named "release" with the given purpose, naming the given space or none.
    private static ChatChannelCreateRequest aCreateRequestInSpace(ChatChannelPurpose purpose, UUID spaceId) {
        return new ChatChannelCreateRequest("release", null, purpose, null, spaceId, null, null);
    }

    // The other purpose a channel can hold, so a purpose change never crosses between GENERAL and a purpose.
    private static ChatChannelPurpose theOtherPurpose(ChatChannelPurpose purpose) {
        if (purpose == ChatChannelPurpose.DAILY_UPDATES) {
            return ChatChannelPurpose.PULL_REQUESTS;
        }
        return ChatChannelPurpose.DAILY_UPDATES;
    }

    // An update without a version, as an installed mobile app sends it, that renames the channel to "renamed"
    // with the given visibility and purpose.
    private static ChatChannelUpdateRequest anUpdateRequest(ChatChannelVisibility visibility,
                                                            ChatChannelPurpose purpose) {
        return new ChatChannelUpdateRequest("renamed", visibility, purpose, null, null, null, null);
    }

    // A live General channel in the given space, whose row a lock finds live.
    private ChatChannel aChannelInItsLockedSpace(UUID spaceId) {
        ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
        channel.setSpaceId(spaceId);
        when(chatSpaceRepository.findByIdInAndOrganizationIdForUpdate(List.of(spaceId), organizationId))
                .thenReturn(List.of(liveSpace(spaceId)));
        return channel;
    }

    @Nested
    @DisplayName("Creating a channel")
    class CreateChannel {

        @Test
        @DisplayName("A new channel in a group of its space goes after the group's last channel")
        void newChannelInGroupOfItsSpace_goesLastInTheGroup() {
            // Arrange: a group of the default space whose last channel sits at 2.
            ChatSpaceGroup group = spaceGroup(defaultSpaceId);
            when(chatChannelRepository.findLastGroupPosition(group.getId())).thenReturn(2);
            ChatChannelCreateRequest request = new ChatChannelCreateRequest("release", null,
                    ChatChannelPurpose.GENERAL, null, null, group.getId(), null);

            // Act: the admin creates the channel in the group.
            service.createChannel(admin, organizationId, request);

            // Assert: the channel is stored in the group at position 3.
            ChatChannel saved = savedChannel();
            assertThat(List.of(saved.getSpaceGroupId(), saved.getPosition())).containsExactly(group.getId(), 3);
        }

        @Test
        @DisplayName("A group of another space is refused and nothing is saved")
        void groupOfAnotherSpace_isRefusedWithGroupSpaceMismatch() {
            // Arrange: a group of a space other than the default one the channel goes into.
            ChatSpaceGroup group = spaceGroup(UUID.randomUUID());
            ChatChannelCreateRequest request = new ChatChannelCreateRequest("release", null,
                    ChatChannelPurpose.GENERAL, null, null, group.getId(), null);

            // Act and Assert: the create is refused with KAZ_VAL_126 and nothing is stored.
            assertThatThrownBy(() -> service.createChannel(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_GROUP_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("The channel name is stored without its surrounding spaces")
        void nameWithSpaces_isStoredTrimmed() {
            // Arrange: the admin names the channel "  release  ".
            ChatChannelCreateRequest request = aCreateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, request);

            // Assert: the stored name is "release".
            assertThat(savedChannel().getName()).isEqualTo("release");
        }

        @Test
        @DisplayName("The channel belongs to the request's organization and records the admin as its creator")
        void newChannel_recordsTheOrganizationAndTheCreator() {
            // Arrange: the admin asks for a general channel.
            ChatChannelCreateRequest request = aCreateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, request);

            // Assert: the stored channel names the organization and the admin.
            ChatChannel saved = savedChannel();
            assertThat(saved.getOrganizationId()).isEqualTo(organizationId);
            assertThat(saved.getCreatedBy()).isEqualTo(admin.getId());
        }

        @Test
        @DisplayName("A channel without a space counts everyone active in the organization and has the admin as member")
        void channelWithoutSpace_isReturnedWithTheOrganizationHeadCount() {
            // Arrange: the admin asks for a daily updates channel, which has no space, in an organization of five.
            ChatChannelCreateRequest request = aCreateRequestInSpace(ChatChannelPurpose.DAILY_UPDATES, null);

            // Act: the admin creates the channel.
            ChatChannelResponse createdChannel = service.createChannel(admin, organizationId, request);

            // Assert: the admin counts as in it and sees five people in it; no space is read.
            assertThat(createdChannel.member()).isTrue();
            assertThat(createdChannel.memberCount()).isEqualTo(5);
            verifyNoInteractions(chatSpaceQueryService);
        }

        @Test
        @DisplayName("A space channel counts its space's readers and has the admin as member when the admin reads the space")
        void spaceChannel_isReturnedWithTheSpaceReaderCount() {
            // Arrange: the default space has three readers, the admin among them.
            when(chatSpaceQueryService.findMemberIds(defaultSpaceId))
                    .thenReturn(List.of(admin.getId(), UUID.randomUUID(), UUID.randomUUID()));
            when(chatSpaceQueryService.isMember(defaultSpaceId, admin.getId())).thenReturn(true);

            // Act: the admin creates a General channel, which goes into the default space.
            ChatChannelResponse createdChannel = service.createChannel(admin, organizationId,
                    aCreateRequestInSpace(ChatChannelPurpose.GENERAL, null));

            // Assert: the admin counts as in it and sees the three readers; the organization is not counted.
            assertThat(createdChannel.member()).isTrue();
            assertThat(createdChannel.memberCount()).isEqualTo(3);
            verify(organizationMemberQueryService, never()).countActiveMembers(organizationId);
        }

        @Test
        @DisplayName("An admin who does not read the channel's space is not a member of it")
        void spaceChannelOfASpaceTheAdminDoesNotRead_isNoMemberForTheAdmin() {
            // Arrange: the default space has one reader, not the admin.
            when(chatSpaceQueryService.findMemberIds(defaultSpaceId)).thenReturn(List.of(UUID.randomUUID()));
            when(chatSpaceQueryService.isMember(defaultSpaceId, admin.getId())).thenReturn(false);

            // Act: the admin creates a General channel in the default space.
            ChatChannelResponse createdChannel = service.createChannel(admin, organizationId,
                    aCreateRequestInSpace(ChatChannelPurpose.GENERAL, null));

            // Assert: the admin is no member and sees one reader.
            assertThat(createdChannel.member()).isFalse();
            assertThat(createdChannel.memberCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("Creating a channel tells the clients once, naming no user")
        void newChannel_publishesOneCreatedEventWithoutUsers() {
            // Arrange: the admin asks for a general channel.
            ChatChannelCreateRequest request = aCreateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, request);

            // Assert: one CREATED event is published, and it names no affected user.
            List<ChatChannelChangedEvent> events = publishedEvents();
            assertThat(events).extracting(ChatChannelChangedEvent::type)
                    .containsExactly(ChatChannelChangedEvent.Type.CREATED);
            assertThat(events.getFirst().affectedUserIds()).isEmpty();
        }

        @Test
        @DisplayName("A request without a visibility creates a public channel")
        void withoutVisibility_savesPublicChannel() {
            // Arrange: an older client sends no visibility.
            ChatChannelCreateRequest request = aCreateRequest(null, ChatChannelPurpose.GENERAL);

            // Act: the admin creates the channel.
            ChatChannelResponse createdChannel = service.createChannel(admin, organizationId, request);

            // Assert: the channel is stored and returned as public.
            assertThat(savedChannel().getVisibility()).isEqualTo(ChatChannelVisibility.PUBLIC);
            assertThat(createdChannel.visibility()).isEqualTo(ChatChannelVisibility.PUBLIC);
        }

        @Test
        @DisplayName("A request asking for a direct conversation is refused and nothing is saved")
        void directVisibility_isRefusedWithVal065() {
            // Arrange: the request asks for the visibility of a direct message.
            ChatChannelCreateRequest request = aCreateRequest(ChatChannelVisibility.DIRECT, ChatChannelPurpose.GENERAL);

            // Act and Assert: the create is refused with KAZ_VAL_065 and nothing is stored.
            assertThatThrownBy(() -> service.createChannel(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_DIRECT_NOT_ALLOWED.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A request without a type creates a text channel")
        void withoutType_savesTextChannel() {
            // Arrange: a client that predates voice channels sends no type.
            ChatChannelCreateRequest request = aCreateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act: the admin creates the channel.
            ChatChannelResponse createdChannel = service.createChannel(admin, organizationId, request);

            // Assert: the channel is stored and returned as a text channel.
            assertThat(savedChannel().getType()).isEqualTo(ChatChannelType.TEXT);
            assertThat(createdChannel.type()).isEqualTo(ChatChannelType.TEXT);
        }

        @Test
        @DisplayName("A voice request with the General purpose creates a voice channel")
        void voiceGeneral_savesVoiceChannel() {
            // Arrange: the admin asks for a general voice channel.
            ChatChannelCreateRequest request = new ChatChannelCreateRequest("lounge", ChatChannelVisibility.PUBLIC,
                    ChatChannelPurpose.GENERAL, ChatChannelType.VOICE, null, null, null);

            // Act: the admin creates the channel.
            ChatChannelResponse createdChannel = service.createChannel(admin, organizationId, request);

            // Assert: the channel is stored and returned as a voice channel.
            assertThat(savedChannel().getType()).isEqualTo(ChatChannelType.VOICE);
            assertThat(createdChannel.type()).isEqualTo(ChatChannelType.VOICE);
        }

        @Test
        @DisplayName("A voice channel with the daily updates purpose is refused and nothing is saved")
        void voiceDailyUpdates_isRefusedWithVal112() {
            // Arrange: the admin asks for a voice channel that receives the daily updates.
            ChatChannelCreateRequest request = new ChatChannelCreateRequest("lounge", ChatChannelVisibility.PUBLIC,
                    ChatChannelPurpose.DAILY_UPDATES, ChatChannelType.VOICE, null, null, null);

            // Act and Assert: the create is refused with KAZ_VAL_112 and nothing is stored.
            assertThatThrownBy(() -> service.createChannel(admin, organizationId, request))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_VOICE_PURPOSE.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = ChatChannelPurpose.class, names = {"DAILY_UPDATES", "PULL_REQUESTS"})
        @DisplayName("A purpose another live channel holds is refused, and nothing is saved or published")
        void purposeHeldByAnotherChannel_isRefusedWithSta016(ChatChannelPurpose purpose) {
            // Arrange: another live channel of the organization holds the purpose.
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, purpose.name()))
                    .thenReturn(Optional.of(UUID.randomUUID()));

            // Act and Assert: the create is refused with KAZ_STA_016; nothing is stored and nobody is told.
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    aCreateRequest(ChatChannelVisibility.PUBLIC, purpose)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = ChatChannelPurpose.class, names = {"DAILY_UPDATES", "PULL_REQUESTS"})
        @DisplayName("A purpose no live channel holds is given to the new channel; a deleted holder does not count")
        void purposeWithNoLiveHolder_createsTheChannelWithIt(ChatChannelPurpose purpose) {
            // Arrange: the live-channel lookup finds no holder, which leaves a deleted one out.
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, purpose.name()))
                    .thenReturn(Optional.empty());

            // Act: the admin creates a channel with the purpose.
            ChatChannelResponse createdChannel = service.createChannel(admin, organizationId,
                    aCreateRequest(ChatChannelVisibility.PUBLIC, purpose));

            // Assert: the channel is saved once and carries the purpose.
            assertThat(createdChannel.purpose()).isEqualTo(purpose);
            verify(chatChannelRepository, times(1)).saveAndFlush(any());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = ChatChannelPurpose.class, names = {"DAILY_UPDATES", "PULL_REQUESTS"})
        @DisplayName("A purpose a concurrent create took after the check is refused by the unique index, and nothing is published")
        void purposeTakenConcurrently_isRefusedWithSta016(ChatChannelPurpose purpose) {
            // Arrange: the check finds no holder, but the unique purpose index refuses the write.
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, purpose.name()))
                    .thenReturn(Optional.empty());
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class)))
                    .thenThrow(anIntegrityViolation(ChatConstant.CHANNEL_PURPOSE_UNIQUE_INDEX));

            // Act and Assert: the create is refused with KAZ_STA_016 and nobody is told.
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    aCreateRequest(ChatChannelVisibility.PUBLIC, purpose)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A general channel needs no lookup of a purpose holder")
        void generalPurpose_looksUpNoHolder() {
            // Arrange: the admin asks for a general channel.
            ChatChannelCreateRequest request = aCreateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, request);

            // Assert: no holder of a purpose is looked up.
            verify(chatChannelRepository, never()).findChannelIdByPurpose(any(), any());
        }

        @Test
        @DisplayName("Any other integrity failure goes up unchanged")
        void otherIntegrityFailure_isRethrownUnchanged() {
            // Arrange: the database refuses the write on the organization foreign key.
            DataIntegrityViolationException failure = anIntegrityViolation("chat_channels_organization_fk");
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class))).thenThrow(failure);

            // Act and Assert: the same failure reaches the caller.
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    aCreateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL)))
                    .isSameAs(failure);
        }

        @Test
        @DisplayName("A name whose slug is free gets that slug")
        void freeBase_savesTheBaseSlugOfTheName() {
            // Arrange: no channel of the organization has the slug "release".
            ChatChannelCreateRequest request = aCreateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, request);

            // Assert: the channel's slug is "release".
            assertThat(savedChannel().getSlug()).isEqualTo("release");
        }

        @Test
        @DisplayName("A name whose slug is taken gets the first free numeric suffix")
        void baseTaken_savesTheFirstFreeSuffix() {
            // Arrange: "release" and "release-1" are taken in the organization.
            when(chatChannelRepository.existsByOrganizationIdAndSlug(organizationId, "release")).thenReturn(true);
            when(chatChannelRepository.existsByOrganizationIdAndSlug(organizationId, "release-1")).thenReturn(true);

            // Act: the admin creates a channel named "release".
            service.createChannel(admin, organizationId,
                    aCreateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert: the channel's slug is "release-2".
            assertThat(savedChannel().getSlug()).isEqualTo("release-2");
        }

        @Test
        @DisplayName("A Turkish name is transliterated into its slug")
        void turkishName_isTransliterated() {
            // Arrange: the admin names the channel "Çalışma Odası".
            ChatChannelCreateRequest request = new ChatChannelCreateRequest("Çalışma Odası",
                    ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL, null, null, null, null);

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, request);

            // Assert: the channel's slug is "calisma-odasi".
            assertThat(savedChannel().getSlug()).isEqualTo("calisma-odasi");
        }

        @Test
        @DisplayName("A name without letters or digits gets the fallback slug")
        void nameWithoutLettersOrDigits_usesTheFallbackSlug() {
            // Arrange: the admin names the channel with an emoji alone.
            ChatChannelCreateRequest request = new ChatChannelCreateRequest("🚀",
                    ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL, null, null, null, null);

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, request);

            // Assert: the channel gets the fallback slug.
            assertThat(savedChannel().getSlug()).isEqualTo(ChatConstant.CHANNEL_SLUG_FALLBACK);
        }

        @Test
        @DisplayName("A slug a concurrent write took is refused with a conflict that names the channel, and nothing is published")
        void slugTakenConcurrently_isRefusedWithSta017NamingTheChannel() {
            // Arrange: the unique slug index refuses the write.
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class)))
                    .thenThrow(anIntegrityViolation(ChatConstant.CHANNEL_SLUG_UNIQUE_INDEX));

            // Act and Assert: the create is refused with KAZ_STA_017 naming "release", and nobody is told.
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    aCreateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL)))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_SLUG_TAKEN.getCode());
                        assertThat(exception.getErrorValues()).containsEntry(ChatConstant.FIELD_NAME, "release");
                    });
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A General channel without a named space goes into the organization's first space")
        void generalWithoutSpace_goesIntoTheDefaultSpace() {
            // Arrange: the request names no space.
            ChatChannelCreateRequest request = aCreateRequestInSpace(ChatChannelPurpose.GENERAL, null);

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, request);

            // Assert: the channel is stored in the organization's first space.
            assertThat(savedChannel().getSpaceId()).isEqualTo(defaultSpaceId);
        }

        @Test
        @DisplayName("A General channel goes into the live space of the organization it names")
        void generalWithSpaceOfOrganization_goesIntoThatSpace() {
            // Arrange: the request names a live space of the organization.
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId))
                    .thenReturn(Optional.of(ChatSpace.builder().build()));

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, aCreateRequestInSpace(ChatChannelPurpose.GENERAL, spaceId));

            // Assert: the channel is stored in that space and the first space is not looked up.
            assertThat(savedChannel().getSpaceId()).isEqualTo(spaceId);
            verify(chatSpaceService, never()).findOrCreateDefaultSpace(any());
        }

        @Test
        @DisplayName("The space row is locked before the channel is stored, so a space delete waits for it")
        void spaceChannel_locksTheSpaceBeforeTheChannelIsSaved() {
            // Arrange: the request names a live space of the organization.
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId))
                    .thenReturn(Optional.of(ChatSpace.builder().build()));

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, aCreateRequestInSpace(ChatChannelPurpose.GENERAL, spaceId));

            // Assert: the space lock comes first, then the channel is stored.
            InOrder order = inOrder(chatSpaceRepository, chatChannelRepository);
            order.verify(chatSpaceRepository).findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
            order.verify(chatChannelRepository).saveAndFlush(any(ChatChannel.class));
        }

        @Test
        @DisplayName("A General channel is refused when the organization's first space is deleted before it is locked")
        void defaultSpaceDeletedMeanwhile_isRefusedWithSpaceMismatch() {
            // Arrange: the first space is gone by the time its row is locked.
            when(chatSpaceRepository.findByIdAndOrganizationIdForUpdate(defaultSpaceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the create is refused with VAL_CHAT_CHANNEL_SPACE_MISMATCH and nothing is stored.
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    aCreateRequestInSpace(ChatChannelPurpose.GENERAL, null)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A space that is deleted, unknown or of another organization is refused and nothing is saved")
        void spaceNotOfOrganization_isRefusedWithSpaceMismatch() {
            // Arrange: the named space is not a live space of the organization.
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the create is refused with VAL_CHAT_CHANNEL_SPACE_MISMATCH and nothing is stored.
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    aCreateRequestInSpace(ChatChannelPurpose.GENERAL, spaceId)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A purpose channel that names a space is refused and nothing is saved")
        void purposeChannelWithSpace_isRefusedWithSpaceMismatch() {
            // Arrange: a daily updates channel names a live space of the organization.
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId))
                    .thenReturn(Optional.of(ChatSpace.builder().build()));

            // Act and Assert: the create is refused with VAL_CHAT_CHANNEL_SPACE_MISMATCH and nothing is stored.
            assertThatThrownBy(() -> service.createChannel(admin, organizationId,
                    aCreateRequestInSpace(ChatChannelPurpose.DAILY_UPDATES, spaceId)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A purpose channel without a named space takes no space")
        void purposeChannelWithoutSpace_takesNoSpace() {
            // Arrange: a daily updates channel names no space.
            ChatChannelCreateRequest request = aCreateRequestInSpace(ChatChannelPurpose.DAILY_UPDATES, null);

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, request);

            // Assert: the channel is stored without a space and no space is looked up.
            assertThat(savedChannel().getSpaceId()).isNull();
            verifyNoInteractions(chatSpaceService);
        }

        @Test
        @DisplayName("A General channel is placed after the last ungrouped channel of its space")
        void generalChannel_isPlacedAfterTheLastUngroupedChannel() {
            // Arrange: the last ungrouped channel of the organization's first space is at position 4.
            when(chatChannelRepository.findLastUngroupedPosition(defaultSpaceId)).thenReturn(4);

            // Act: the admin creates a General channel without naming a space.
            service.createChannel(admin, organizationId, aCreateRequestInSpace(ChatChannelPurpose.GENERAL, null));

            // Assert: the channel is stored at position 5.
            assertThat(savedChannel().getPosition()).isEqualTo(5);
        }

        @Test
        @DisplayName("A purpose channel keeps position 0 and no space order is looked up")
        void purposeChannel_keepsPositionZero() {
            // Arrange: a daily updates channel names no space.
            ChatChannelCreateRequest request = aCreateRequestInSpace(ChatChannelPurpose.DAILY_UPDATES, null);

            // Act: the admin creates the channel.
            service.createChannel(admin, organizationId, request);

            // Assert: the channel is stored at position 0 without a position lookup.
            assertThat(savedChannel().getPosition()).isZero();
            verify(chatChannelRepository, never()).findLastUngroupedPosition(any());
        }
    }

    @Nested
    @DisplayName("Changing a channel")
    class UpdateChannel {

        // A General channel in a group of the old space; the new space's last ungrouped channel sits at 1,
        // and the old space has one reader.
        private ChatChannel aChannelMovingToAnotherSpace(UUID oldSpaceId, UUID newSpaceId, UUID earlierReaderId) {
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setSpaceId(oldSpaceId);
            channel.setSpaceGroupId(UUID.randomUUID());
            when(chatSpaceRepository.findByIdInAndOrganizationIdForUpdate(any(), eq(organizationId)))
                    .thenReturn(List.of(liveSpace(oldSpaceId), liveSpace(newSpaceId)));
            when(chatChannelRepository.findLastUngroupedPosition(newSpaceId)).thenReturn(1);
            when(chatSpaceQueryService.findMemberIds(oldSpaceId)).thenReturn(List.of(earlierReaderId));
            return channel;
        }

        // A General channel in a group of its space at position 7.
        private ChatChannel aChannelInAGroupAtSeven(UUID spaceId, UUID groupId) {
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setSpaceId(spaceId);
            channel.setSpaceGroupId(groupId);
            channel.setPosition(7);
            return channel;
        }

        @Test
        @DisplayName("A channel moved to another space goes last among its ungrouped channels")
        void moveToAnotherSpace_goesLastAtItsTop() {
            // Arrange: a channel in a group of its old space, and a new space whose last ungrouped channel is at 1.
            UUID newSpaceId = UUID.randomUUID();
            aChannelMovingToAnotherSpace(UUID.randomUUID(), newSpaceId, UUID.randomUUID());

            // Act: the admin moves the channel to the new space.
            service.updateChannel(admin, organizationId, channelId, moveRequest(newSpaceId, null));

            // Assert: the channel is stored in the new space, in no group, at position 2.
            ChatChannel saved = savedChannel();
            assertThat(List.of(saved.getSpaceId(), saved.getPosition())).containsExactly(newSpaceId, 2);
            assertThat(saved.getSpaceGroupId()).isNull();
        }

        @Test
        @DisplayName("A move locks both spaces' rows before it places or stores the channel")
        void moveToAnotherSpace_locksBothSpacesFirst() {
            // Arrange: a channel in its old space, moving to a new space.
            UUID oldSpaceId = UUID.randomUUID();
            UUID newSpaceId = UUID.randomUUID();
            aChannelMovingToAnotherSpace(oldSpaceId, newSpaceId, UUID.randomUUID());

            // Act: the admin moves the channel to the new space.
            service.updateChannel(admin, organizationId, channelId, moveRequest(newSpaceId, null));

            // Assert: both space rows are locked in one statement before the new place is read and the channel stored.
            InOrder order = inOrder(chatSpaceRepository, chatChannelRepository);
            order.verify(chatSpaceRepository).findByIdInAndOrganizationIdForUpdate(List.of(oldSpaceId, newSpaceId),
                    organizationId);
            order.verify(chatChannelRepository).findLastUngroupedPosition(newSpaceId);
            order.verify(chatChannelRepository).saveAndFlush(any());
        }

        @Test
        @DisplayName("A rename with a move looks up the slug before the channel changes place, so it is written once")
        void renameWithAMove_looksUpTheSlugBeforePlacing() {
            // Arrange: a channel with the slug "old-name", moving to a new space under the name "release".
            UUID newSpaceId = UUID.randomUUID();
            ChatChannel channel = aChannelMovingToAnotherSpace(UUID.randomUUID(), newSpaceId, UUID.randomUUID());
            channel.setSlug("old-name");

            // Act: the admin renames and moves the channel.
            service.updateChannel(admin, organizationId, channelId, moveRequest(newSpaceId, null));

            // Assert: the slug lookup runs before the new place is read, and the channel is stored after both.
            InOrder order = inOrder(chatChannelRepository);
            order.verify(chatChannelRepository).existsByOrganizationIdAndSlugAndIdNot(organizationId, "release",
                    channelId);
            order.verify(chatChannelRepository).findLastUngroupedPosition(newSpaceId);
            order.verify(chatChannelRepository).saveAndFlush(channel);
            assertThat(channel.getSlug()).isEqualTo("release");
        }

        @Test
        @DisplayName("A channel moved to another space is announced as moved to the old space's readers too")
        void moveToAnotherSpace_publishesMovedWithTheEarlierReaders() {
            // Arrange: a channel in its old space, which one user reads.
            UUID oldSpaceId = UUID.randomUUID();
            UUID newSpaceId = UUID.randomUUID();
            UUID earlierReaderId = UUID.randomUUID();
            aChannelMovingToAnotherSpace(oldSpaceId, newSpaceId, earlierReaderId);

            // Act: the admin moves the channel to the new space.
            service.updateChannel(admin, organizationId, channelId, moveRequest(newSpaceId, null));

            // Assert: one MOVED change is published, naming the old space's reader.
            List<ChatChannelChangedEvent> events = publishedEvents();
            assertThat(events).extracting(ChatChannelChangedEvent::type, ChatChannelChangedEvent::affectedUserIds)
                    .containsExactly(tuple(ChatChannelChangedEvent.Type.MOVED, List.of(earlierReaderId)));
        }

        @Test
        @DisplayName("A move into a space deleted before its row is locked is refused and nothing is saved")
        void moveIntoSpaceDeletedMeanwhile_isRefusedWithSpaceMismatch() {
            // Arrange: the named space is gone by the time its row is locked.
            UUID newSpaceId = UUID.randomUUID();
            aStoredPublicChannel(ChatChannelPurpose.GENERAL).setSpaceId(UUID.randomUUID());

            // Act and Assert: the move is refused with KAZ_VAL_125 and nothing is stored.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    moveRequest(newSpaceId, null)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A rename without a version keeps the topic, space, group and position, whatever else it sends")
        void renameWithoutVersion_keepsTopicAndPlace() {
            // Arrange: a channel with a topic in a group of its space at position 7; an installed app's rename
            // without a version, which names another space and group and no topic.
            UUID spaceId = UUID.randomUUID();
            UUID groupId = UUID.randomUUID();
            aChannelInAGroupAtSeven(spaceId, groupId).setTopic("Release planning");
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("renamed", null,
                    ChatChannelPurpose.GENERAL, UUID.randomUUID(), UUID.randomUUID(), null, null);

            // Act: the admin renames the channel from the installed app.
            service.updateChannel(admin, organizationId, channelId, request);

            // Assert: the channel is renamed, keeps its topic and place, and only its own space is locked.
            ChatChannel saved = savedChannel();
            assertThat(List.of(saved.getName(), saved.getTopic())).containsExactly("renamed", "Release planning");
            assertThat(List.of(saved.getSpaceId(), saved.getSpaceGroupId(), saved.getPosition()))
                    .containsExactly(spaceId, groupId, 7);
            verify(chatSpaceRepository).findByIdInAndOrganizationIdForUpdate(List.of(spaceId), organizationId);
            verify(chatChannelRepository, never()).findLastGroupPosition(any());
        }

        @Test
        @DisplayName("A full update with a null topic and no group clears the topic and lists the channel at the top")
        void fullUpdateWithNullTopicAndGroup_clearsTopicAndGroup() {
            // Arrange: a channel with a topic in a group of its locked space at position 7; the space's last
            // ungrouped channel sits at 3.
            UUID spaceId = UUID.randomUUID();
            ChatChannel channel = aChannelInItsLockedSpace(spaceId);
            channel.setSpaceGroupId(UUID.randomUUID());
            channel.setPosition(7);
            channel.setTopic("Release planning");
            when(chatChannelRepository.findLastUngroupedPosition(spaceId)).thenReturn(3);

            // Act: the admin saves the channel with a version, its own space, no group and no topic.
            service.updateChannel(admin, organizationId, channelId, moveRequest(spaceId, null));

            // Assert: the channel has no topic and no group, and sits last at the top of its space.
            ChatChannel saved = savedChannel();
            assertThat(saved.getTopic()).isNull();
            assertThat(saved.getSpaceGroupId()).isNull();
            assertThat(List.of(saved.getSpaceId(), saved.getPosition())).containsExactly(spaceId, 4);
        }

        @Test
        @DisplayName("A full update of a General channel without a space is refused and nothing is saved")
        void fullUpdateOfGeneralWithoutSpace_isRefusedWithSpaceRequired() {
            // Arrange: a General channel in a group of its space.
            aChannelInAGroupAtSeven(UUID.randomUUID(), UUID.randomUUID());

            // Act and Assert: an update with a version and no space is refused with KAZ_VAL_127, nothing stored.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    moveRequest(null, null)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_REQUIRED.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("An update that keeps the channel in its space is announced as a plain change")
        void noSpaceOrGroup_publishesUpdated() {
            // Arrange: a channel in a group of its space.
            aChannelInAGroupAtSeven(UUID.randomUUID(), UUID.randomUUID());

            // Act: the admin renames the channel without a version, which keeps its place.
            service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert: one UPDATED change is published.
            assertThat(publishedEvents()).extracting(ChatChannelChangedEvent::type)
                    .containsExactly(ChatChannelChangedEvent.Type.UPDATED);
        }

        @Test
        @DisplayName("A channel moved into a group of its own space goes last in that group")
        void moveIntoGroupOfItsSpace_goesLastInTheGroup() {
            // Arrange: an ungrouped channel of a space, and a group of that space without channels.
            UUID spaceId = UUID.randomUUID();
            aChannelInItsLockedSpace(spaceId);
            ChatSpaceGroup group = spaceGroup(spaceId);
            when(chatChannelRepository.findLastGroupPosition(group.getId())).thenReturn(0);

            // Act: the admin moves the channel into the group.
            service.updateChannel(admin, organizationId, channelId, moveRequest(spaceId, group.getId()));

            // Assert: the channel is stored in the group at position 1, in its own space.
            ChatChannel saved = savedChannel();
            assertThat(List.of(saved.getSpaceId(), saved.getSpaceGroupId(), saved.getPosition()))
                    .containsExactly(spaceId, group.getId(), 1);
        }

        @Test
        @DisplayName("A group of a space other than the channel's is refused and nothing is saved")
        void groupOfAnotherSpace_isRefusedWithGroupSpaceMismatch() {
            // Arrange: a channel of one space, and a group of another space.
            UUID spaceId = UUID.randomUUID();
            aChannelInItsLockedSpace(spaceId);
            ChatSpaceGroup group = spaceGroup(UUID.randomUUID());

            // Act and Assert: the update is refused with KAZ_VAL_126 and nothing is stored.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    moveRequest(spaceId, group.getId())))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_GROUP_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A purpose channel cannot be moved into a space: every member reads it")
        void purposeChannelMovedToSpace_isRefusedWithSpaceMismatch() {
            // Arrange: a daily updates channel, and an update that names a live space.
            aStoredPublicChannel(ChatChannelPurpose.DAILY_UPDATES);
            UUID spaceId = UUID.randomUUID();
            when(chatSpaceRepository.findByIdInAndOrganizationIdForUpdate(List.of(spaceId), organizationId))
                    .thenReturn(List.of(liveSpace(spaceId)));
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("updates", null,
                    ChatChannelPurpose.DAILY_UPDATES, spaceId, null, null, 0L);

            // Act and Assert: the move is refused with KAZ_VAL_125 and nothing is stored.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId, request))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A purpose channel cannot become General: it would gain a space and fewer readers")
        void purposeToGeneral_isRefusedWithSpaceMismatch() {
            // Arrange: the channel holds the daily updates purpose.
            aStoredPublicChannel(ChatChannelPurpose.DAILY_UPDATES);

            // Act and Assert: the update is refused with VAL_CHAT_CHANNEL_SPACE_MISMATCH and nothing is stored.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A General channel cannot take another purpose: it would leave its space")
        void generalToPurpose_isRefusedWithSpaceMismatch() {
            // Arrange: a general channel in a space.
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setSpaceId(UUID.randomUUID());

            // Act and Assert: the update is refused with VAL_CHAT_CHANNEL_SPACE_MISMATCH and nothing is stored.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A General channel that stays General keeps its space and space group")
        void generalStaysGeneral_keepsItsPlace() {
            // Arrange: a general channel in a space and a space group.
            UUID spaceId = UUID.randomUUID();
            UUID spaceGroupId = UUID.randomUUID();
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setSpaceId(spaceId);
            channel.setSpaceGroupId(spaceGroupId);

            // Act: the admin renames it and keeps it General.
            service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert: the stored channel keeps its space and space group, and no space is looked up.
            ChatChannel saved = savedChannel();
            assertThat(saved.getSpaceId()).isEqualTo(spaceId);
            assertThat(saved.getSpaceGroupId()).isEqualTo(spaceGroupId);
            verifyNoInteractions(chatSpaceService);
        }

        @Test
        @DisplayName("An update based on an outdated version is a conflict, nothing is stored and nobody is told")
        void outdatedVersion_isConflictAndStoresNothing() {
            // Arrange: another admin changed the channel since this client read version 0.
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setVersion(1L);

            // Act and Assert: the update is refused with the outdated-version code, before any change.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    new ChatChannelUpdateRequest("renamed", null, ChatChannelPurpose.GENERAL, null, null, null, 0L)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_CHANNEL_VERSION_OUTDATED.getCode());
            assertThat(channel.getName()).isEqualTo("release");
            verify(chatChannelRepository, never()).saveAndFlush(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        @DisplayName("An update based on the stored version is stored with a flush, its topic trimmed")
        void currentVersion_isStoredAndFlushed() {
            // Arrange: a general channel in its space at the version the client read.
            UUID spaceId = UUID.randomUUID();
            aChannelInItsLockedSpace(spaceId);

            // Act: the admin renames it and sets the topic " Release talk ".
            service.updateChannel(admin, organizationId, channelId, new ChatChannelUpdateRequest("renamed", null,
                    ChatChannelPurpose.GENERAL, spaceId, null, " Release talk ", 0L));

            // Assert: the renamed channel is flushed, which raises its version for the response, with the topic
            // "Release talk".
            ChatChannel saved = savedChannel();
            assertThat(List.of(saved.getName(), saved.getTopic())).containsExactly("renamed", "Release talk");
        }

        @Test
        @DisplayName("An update without a version, from an installed mobile app, is stored as before")
        void missingVersion_isStoredUnchecked() {
            // Arrange: a general channel another admin changed since, and an update that sends no version.
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setVersion(5L);
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("renamed", ChatChannelVisibility.PUBLIC,
                    ChatChannelPurpose.GENERAL, null, null, null, null);

            // Act: the admin renames it.
            service.updateChannel(admin, organizationId, channelId, request);

            // Assert: the rename is stored without a version comparison.
            assertThat(savedChannel().getName()).isEqualTo("renamed");
        }

        @Test
        @DisplayName("A channel that is not a live channel of the organization is not found")
        void unknownChannel_isNotFound() {
            // Arrange: the organization has no such live channel.
            when(chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the update is refused with KAZ_NOT_015.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL)))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND.getCode());
        }

        @Test
        @DisplayName("A voice channel cannot take the pull requests purpose")
        void voiceChannelToPullRequests_isRefusedWithVal112() {
            // Arrange: the channel is a general voice channel.
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setType(ChatChannelType.VOICE);

            // Act and Assert: the update is refused with KAZ_VAL_112 and nothing is stored.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_VOICE_PURPOSE.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("An update without a visibility keeps the channel public")
        void withoutVisibility_keepsTheChannelPublic() {
            // Arrange: a public channel; an older client sends no visibility.
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);

            // Act: the admin changes the channel.
            service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(null, ChatChannelPurpose.GENERAL));

            // Assert: the channel is still public.
            assertThat(channel.getVisibility()).isEqualTo(ChatChannelVisibility.PUBLIC);
        }

        @Test
        @DisplayName("An update asking for a direct conversation is refused and nothing is saved")
        void directVisibility_isRefusedWithVal065() {
            // Arrange: a public channel; the request asks for the visibility of a direct message.
            aStoredPublicChannel(ChatChannelPurpose.GENERAL);

            // Act and Assert: the update is refused with KAZ_VAL_065 and nothing is stored.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.DIRECT, ChatChannelPurpose.GENERAL)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_DIRECT_NOT_ALLOWED.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A rename replaces the channel's name and returns it")
        void rename_replacesTheName() {
            // Arrange: a public channel named "release".
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);

            // Act: the admin renames it to "renamed".
            ChatChannelResponse changedChannel = service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert: the stored and the returned name are "renamed".
            assertThat(channel.getName()).isEqualTo("renamed");
            assertThat(changedChannel.name()).isEqualTo("renamed");
        }

        @Test
        @DisplayName("Every update tells the clients once as a plain change")
        void update_publishesOneUpdatedEvent() {
            // Arrange: a public channel.
            aStoredPublicChannel(ChatChannelPurpose.GENERAL);

            // Act: the admin changes the channel.
            service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert: one UPDATED event is published.
            assertThat(publishedEvents()).extracting(ChatChannelChangedEvent::type)
                    .containsExactly(ChatChannelChangedEvent.Type.UPDATED);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = ChatChannelPurpose.class, names = {"DAILY_UPDATES", "PULL_REQUESTS"})
        @DisplayName("Taking a purpose another live channel holds is refused, and the channel stays as it was")
        void purposeHeldByAnotherChannel_isRefusedWithSta016(ChatChannelPurpose purpose) {
            // Arrange: a channel with the other purpose; another live channel holds the purpose.
            ChatChannel channel = aStoredPublicChannel(theOtherPurpose(purpose));
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, purpose.name()))
                    .thenReturn(Optional.of(UUID.randomUUID()));

            // Act and Assert: the update is refused with KAZ_STA_016; the channel keeps its purpose, nothing is stored or published.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, purpose)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            assertThat(channel.getPurpose()).isEqualTo(theOtherPurpose(purpose));
            verify(chatChannelRepository, never()).saveAndFlush(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = ChatChannelPurpose.class, names = {"DAILY_UPDATES", "PULL_REQUESTS"})
        @DisplayName("The channel that holds a purpose keeps it on a rename, without a lookup")
        void holderRenamedKeepingThePurpose_keepsItWithoutALookup(ChatChannelPurpose purpose) {
            // Arrange: the channel holds the purpose.
            ChatChannel channel = aStoredPublicChannel(purpose);

            // Act: the admin renames it and names the same purpose again.
            service.updateChannel(admin, organizationId, channelId, anUpdateRequest(ChatChannelVisibility.PUBLIC, purpose));

            // Assert: the channel keeps the purpose and no holder is looked up.
            assertThat(channel.getPurpose()).isEqualTo(purpose);
            verify(chatChannelRepository, never()).findChannelIdByPurpose(any(), any());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = ChatChannelPurpose.class, names = {"DAILY_UPDATES", "PULL_REQUESTS"})
        @DisplayName("A purpose no live channel holds is taken; a deleted holder does not count")
        void purposeWithNoLiveHolder_isTaken(ChatChannelPurpose purpose) {
            // Arrange: a channel with the other purpose; the live-channel lookup finds no holder, which leaves a deleted one out.
            ChatChannel channel = aStoredPublicChannel(theOtherPurpose(purpose));
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, purpose.name()))
                    .thenReturn(Optional.empty());

            // Act: the admin gives the channel the purpose.
            service.updateChannel(admin, organizationId, channelId, anUpdateRequest(ChatChannelVisibility.PUBLIC, purpose));

            // Assert: the channel is saved with the purpose.
            assertThat(channel.getPurpose()).isEqualTo(purpose);
            verify(chatChannelRepository).saveAndFlush(channel);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = ChatChannelPurpose.class, names = {"DAILY_UPDATES", "PULL_REQUESTS"})
        @DisplayName("A purpose a concurrent change took after the check is refused by the unique index, and nothing is published")
        void purposeTakenConcurrently_isRefusedWithSta016(ChatChannelPurpose purpose) {
            // Arrange: a channel with the other purpose; the check finds no holder, but the unique purpose index refuses the write.
            aStoredPublicChannel(theOtherPurpose(purpose));
            when(chatChannelRepository.findChannelIdByPurpose(organizationId, purpose.name()))
                    .thenReturn(Optional.empty());
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class)))
                    .thenThrow(anIntegrityViolation(ChatConstant.CHANNEL_PURPOSE_UNIQUE_INDEX));

            // Act and Assert: the update is refused with KAZ_STA_016 and nobody is told.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, purpose)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A rename to a name with another base moves the slug, ignoring the channel's own row")
        void renameToANewBase_movesTheSlug() {
            // Arrange: the channel has the slug "release"; another channel holds "renamed".
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setSlug("release");
            when(chatChannelRepository.existsByOrganizationIdAndSlugAndIdNot(organizationId, "renamed", channelId))
                    .thenReturn(true);

            // Act: the admin renames the channel to "renamed".
            service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL));

            // Assert: the slug moves to "renamed-1", found by the lookup that leaves the channel out.
            assertThat(channel.getSlug()).isEqualTo("renamed-1");
            verify(chatChannelRepository, never()).existsByOrganizationIdAndSlug(any(), any());
        }

        @Test
        @DisplayName("A rename looks up the new slug before it changes the channel, so the channel is written once")
        void rename_looksUpTheSlugBeforeChangingTheChannel() {
            // Arrange: the channel has the slug "release"; "renamed" is free.
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setSlug("release");
            ChatChannelUpdateRequest request = anUpdateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act: the admin renames the channel to "renamed".
            service.updateChannel(admin, organizationId, channelId, request);

            // Assert: the slug lookup runs before the entity changes, and the change is saved after both.
            InOrder order = inOrder(chatChannelRepository, chatChannelMapper);
            order.verify(chatChannelRepository).existsByOrganizationIdAndSlugAndIdNot(organizationId, "renamed",
                    channelId);
            order.verify(chatChannelMapper).updateEntity(channel, request);
            order.verify(chatChannelRepository).saveAndFlush(channel);
            assertThat(channel.getSlug()).isEqualTo("renamed");
        }

        @Test
        @DisplayName("A rename that keeps the base of the slug keeps the slug, without a lookup")
        void renameKeepingTheBase_keepsTheSlug() {
            // Arrange: the channel has the slug "renamed-3".
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setSlug("renamed-3");

            // Act: the admin renames the channel to "RENAMED!", whose base slug is "renamed".
            service.updateChannel(admin, organizationId, channelId,
                    new ChatChannelUpdateRequest("RENAMED!", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL,
                            null, null, null, null));

            // Assert: the slug stays "renamed-3" and no slug is looked up.
            assertThat(channel.getSlug()).isEqualTo("renamed-3");
            verify(chatChannelRepository, never()).existsByOrganizationIdAndSlugAndIdNot(any(), any(), any());
        }

        @Test
        @DisplayName("A new slug a concurrent write took is refused with a conflict that names the new name, and nothing is published")
        void slugTakenConcurrently_isRefusedWithSta017() {
            // Arrange: the channel has the slug "release"; the unique slug index refuses the write.
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setSlug("release");
            when(chatChannelRepository.saveAndFlush(any(ChatChannel.class)))
                    .thenThrow(anIntegrityViolation(ChatConstant.CHANNEL_SLUG_UNIQUE_INDEX));

            // Act and Assert: the update is refused with KAZ_STA_017 naming "renamed", and nobody is told.
            assertThatThrownBy(() -> service.updateChannel(admin, organizationId, channelId,
                    anUpdateRequest(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL)))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_SLUG_TAKEN.getCode());
                        assertThat(exception.getErrorValues()).containsEntry(ChatConstant.FIELD_NAME, "renamed");
                    });
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("Deleting a channel")
    class DeleteChannel {

        @Test
        @DisplayName("Deleting a channel soft-deletes it")
        void delete_softDeletesTheChannel() {
            // Arrange: a public channel.
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);

            // Act: the admin deletes it.
            service.deleteChannel(admin, organizationId, channelId);

            // Assert: the repository's soft delete runs on it.
            verify(chatChannelRepository).delete(channel);
        }

        @Test
        @DisplayName("Deleting a channel tells the clients once, naming the channel and no user")
        void delete_publishesOneDeletedEvent() {
            // Arrange: a public channel.
            aStoredPublicChannel(ChatChannelPurpose.GENERAL);

            // Act: the admin deletes it.
            service.deleteChannel(admin, organizationId, channelId);

            // Assert: one DELETED event names the channel and no affected user.
            List<ChatChannelChangedEvent> events = publishedEvents();
            assertThat(events).extracting(ChatChannelChangedEvent::type)
                    .containsExactly(ChatChannelChangedEvent.Type.DELETED);
            assertThat(events.getFirst().channelId()).isEqualTo(channelId);
            assertThat(events.getFirst().affectedUserIds()).isEmpty();
        }

        @Test
        @DisplayName("A channel of another organization is not found and nothing is deleted")
        void channelOfAnotherOrganization_isNotFoundAndDeletesNothing() {
            // Arrange: the organization has no such live channel.
            when(chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the delete is refused and nothing is deleted.
            assertThatThrownBy(() -> service.deleteChannel(admin, organizationId, channelId))
                    .isInstanceOf(NotFoundException.class);
            verify(chatChannelRepository, never()).delete(any(ChatChannel.class));
        }

        @Test
        @DisplayName("Deleting a voice channel ends its call")
        void voiceChannel_endsItsCall() {
            // Arrange: a general voice channel.
            ChatChannel channel = aStoredPublicChannel(ChatChannelPurpose.GENERAL);
            channel.setType(ChatChannelType.VOICE);

            // Act: the admin deletes it.
            service.deleteChannel(admin, organizationId, channelId);

            // Assert: its participants go and its room closes.
            verify(chatVoiceService).endChannel(channelId);
        }

        @Test
        @DisplayName("Deleting a text channel touches no call")
        void textChannel_touchesNoCall() {
            // Arrange: a general text channel.
            aStoredPublicChannel(ChatChannelPurpose.GENERAL);

            // Act: the admin deletes it.
            service.deleteChannel(admin, organizationId, channelId);

            // Assert: the voice service is never called.
            verifyNoInteractions(chatVoiceService);
        }
    }

    @Nested
    @DisplayName("Creating the channels of a new organization")
    class OnOrganizationCreated {

        @Test
        @DisplayName("A new organization gets its default space first and General goes into it")
        void newOrganization_createsTheSpaceThenTheInitialChannelsInIt() {
            // Arrange: the insert creates the initial channels in the default space.
            when(chatChannelRepository.insertInitialChannelsIfAbsent(organizationId, defaultSpaceId)).thenReturn(3);

            // Act: the organization is created.
            service.onOrganizationCreated(new OrganizationCreatedEvent(organizationId));

            // Assert: the default space is found or created, and the initial channels are inserted into it.
            verify(chatSpaceService).findOrCreateDefaultSpace(organizationId);
            verify(chatChannelRepository).insertInitialChannelsIfAbsent(organizationId, defaultSpaceId);
        }

        @Test
        @DisplayName("Handling the event twice creates nothing the second time and publishes nothing")
        void eventHandledTwice_isIdempotent() {
            // Arrange: the first insert creates the channels, the second finds them there.
            when(chatChannelRepository.insertInitialChannelsIfAbsent(organizationId, defaultSpaceId)).thenReturn(3, 0);
            OrganizationCreatedEvent event = new OrganizationCreatedEvent(organizationId);

            // Act and Assert: both runs succeed, each inserts only what is absent, and nobody is told.
            assertThatCode(() -> {
                service.onOrganizationCreated(event);
                service.onOrganizationCreated(event);
            }).doesNotThrowAnyException();
            verify(chatChannelRepository, times(2)).insertInitialChannelsIfAbsent(organizationId, defaultSpaceId);
            verifyNoInteractions(applicationEventPublisher);
        }
    }
}
