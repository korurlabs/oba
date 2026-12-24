package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatMessage;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.mapper.ChatChannelMapperImpl;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class ChatChannelQueryServiceImplUnitTest {

    @Mock
    private ChatChannelRepository chatChannelRepository;
    @Mock
    private ChatChannelMemberRepository chatChannelMemberRepository;
    @Mock
    private ChatMessageRepository chatMessageRepository;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private AppAccessQueryService appAccessQueryService;

    private ChatChannelQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final User user = ChatMocks.user("Ada", "Lovelace");

    @BeforeEach
    void setUp() {
        service = new ChatChannelQueryServiceImpl(chatChannelRepository, chatChannelMemberRepository,
                chatMessageRepository, new ChatChannelMapperImpl(), organizationMemberQueryService,
                appAccessQueryService, new LoggingService());
        // Most readers may open both apps; a test about the app rule narrows this.
        givenApps(true, true);
    }

    private void givenApps(boolean kazan, boolean chat) {
        lenient().when(appAccessQueryService.hasAppAccess(organizationId, user.getId(), App.KAZAN)).thenReturn(kazan);
        lenient().when(appAccessQueryService.hasAppAccess(organizationId, user.getId(), App.CHAT)).thenReturn(chat);
    }

    private ChatChannel channel(String name, ChatChannelVisibility visibility, ChatChannelPurpose purpose) {
        ChatChannel channel = ChatChannel.builder()
                .name(name)
                .organizationId(organizationId)
                .visibility(visibility)
                .purpose(purpose)
                .build();
        channel.setId(UUID.randomUUID());
        channel.setCreatedAt(Instant.parse("2026-10-20T08:15:00Z"));
        return channel;
    }

    @Nested
    @DisplayName("Listing the channels a reader sees")
    class ListChannels {

        @Test
        @DisplayName("A member sees every public channel, oldest first, with everyone active in the organization as its head count")
        void member_seesPublicChannelsInCreationOrder() {
            // Arrange
            // The organization has two public channels.
            ChatChannel general = channel("General", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            ChatChannel updates = channel("Updates", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            when(chatChannelRepository.findByOrganizationIdAndVisibilityNotOrderByCreatedAtAscIdAsc(organizationId, ChatChannelVisibility.DIRECT))
                    .thenReturn(List.of(general, updates));
            // Twelve people are active in the organization.
            when(organizationMemberQueryService.countActiveMembers(organizationId)).thenReturn(12L);

            // Act: the member opens the channel list.
            List<ChatChannelResponse> channelList = service.listChannels(user, organizationId);

            // Assert: both channels are listed, oldest first; the member counts as in them and sees twelve people.
            assertThat(channelList).extracting(ChatChannelResponse::id)
                    .containsExactly(general.getId(), updates.getId());
            assertThat(channelList.get(0).member()).isTrue();
            assertThat(channelList.get(0).memberCount()).isEqualTo(12);
        }

        @Test
        @DisplayName("The list reads no member rows and no organization role, because every listed channel is public")
        void publicChannels_readNoMemberRowsAndNoRole() {
            // Arrange: the organization has one public channel and four active people.
            ChatChannel general = channel("General", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            when(chatChannelRepository.findByOrganizationIdAndVisibilityNotOrderByCreatedAtAscIdAsc(organizationId, ChatChannelVisibility.DIRECT))
                    .thenReturn(List.of(general));
            when(organizationMemberQueryService.countActiveMembers(organizationId)).thenReturn(4L);

            // Act: the reader opens the channel list.
            List<ChatChannelResponse> channels = service.listChannels(user, organizationId);

            // Assert: the channel counts four people; no member list and no role was looked up.
            assertThat(channels).extracting(ChatChannelResponse::memberCount).containsExactly(4);
            verifyNoInteractions(chatChannelMemberRepository);
            verify(organizationMemberQueryService, never()).findMember(any(), any());
        }

        @Test
        @DisplayName("An empty list does not count the organization's members")
        void noChannels_countsNoMembers() {
            // Arrange: the organization has no channel the reader may see.
            when(chatChannelRepository.findByOrganizationIdAndVisibilityNotOrderByCreatedAtAscIdAsc(organizationId, ChatChannelVisibility.DIRECT))
                    .thenReturn(List.of());

            // Act: the reader opens the channel list.
            List<ChatChannelResponse> channels = service.listChannels(user, organizationId);

            // Assert: the list is empty and nobody was counted.
            assertThat(channels).isEmpty();
            verify(organizationMemberQueryService, never()).countActiveMembers(any());
        }

        @Test
        @DisplayName("A reader who may open only Kazan sees the purpose channels and no other channel")
        void kazanOnlyReader_seesOnlyPurposeChannels() {
            // Arrange: a general channel and the daily updates channel; the reader holds Kazan only.
            ChatChannel general = channel("General", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            ChatChannel updates = channel("Updates", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            givenApps(true, false);
            when(chatChannelRepository.findByOrganizationIdAndVisibilityNotOrderByCreatedAtAscIdAsc(organizationId, ChatChannelVisibility.DIRECT))
                    .thenReturn(List.of(general, updates));
            when(organizationMemberQueryService.countActiveMembers(organizationId)).thenReturn(4L);

            // Act
            List<ChatChannelResponse> channels = service.listChannels(user, organizationId);

            // Assert: only the daily updates channel is listed.
            assertThat(channels).extracting(ChatChannelResponse::id).containsExactly(updates.getId());
        }

        @Test
        @DisplayName("A reader who may open only Chat never sees the purpose channels")
        void chatOnlyReader_neverSeesPurposeChannels() {
            // Arrange: a general channel and the pull requests channel; the reader holds Chat only.
            ChatChannel general = channel("General", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            ChatChannel pulls = channel("Pulls", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS);
            givenApps(false, true);
            when(chatChannelRepository.findByOrganizationIdAndVisibilityNotOrderByCreatedAtAscIdAsc(organizationId, ChatChannelVisibility.DIRECT))
                    .thenReturn(List.of(general, pulls));
            when(organizationMemberQueryService.countActiveMembers(organizationId)).thenReturn(4L);

            // Act
            List<ChatChannelResponse> channels = service.listChannels(user, organizationId);

            // Assert: only the general channel is listed.
            assertThat(channels).extracting(ChatChannelResponse::id).containsExactly(general.getId());
        }
    }

    @Nested
    class VerifyChannelAccess {

        @Test
        void publicChannel_isReturnedWithoutAMemberLookup() {
            // Arrange
            ChatChannel general = channel("General", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            when(chatChannelRepository.findByIdAndOrganizationId(general.getId(), organizationId))
                    .thenReturn(Optional.of(general));

            // Act
            ChatChannel found = service.verifyChannelAccess(organizationId, user.getId(), general.getId());

            // Assert
            assertThat(found).isSameAs(general);
            verify(chatChannelMemberRepository, never()).existsByChannelIdAndUserId(any(), any());
        }

        @Test
        @DisplayName("A member of a group chat reads it")
        void groupChat_memberReads() {
            // Arrange
            // A group chat of the organization.
            ChatChannel release = channel("Release", ChatChannelVisibility.DIRECT, ChatChannelPurpose.GENERAL);
            when(chatChannelRepository.findByIdAndOrganizationId(release.getId(), organizationId))
                    .thenReturn(Optional.of(release));
            // The user is on its member list.
            when(chatChannelMemberRepository.existsByChannelIdAndUserId(release.getId(), user.getId()))
                    .thenReturn(true);

            // Act: the user opens the group chat.
            ChatChannel found = service.verifyChannelAccess(organizationId, user.getId(), release.getId());

            // Assert: the group chat is returned.
            assertThat(found).isSameAs(release);
        }

        @Test
        @DisplayName("A user off a group chat's member list gets not found, so its existence stays hidden")
        void groupChat_nonMemberGetsNotFound() {
            // Arrange
            // A group chat of the organization.
            ChatChannel release = channel("Release", ChatChannelVisibility.DIRECT, ChatChannelPurpose.GENERAL);
            when(chatChannelRepository.findByIdAndOrganizationId(release.getId(), organizationId))
                    .thenReturn(Optional.of(release));
            // The user is not on its member list.
            when(chatChannelMemberRepository.existsByChannelIdAndUserId(release.getId(), user.getId()))
                    .thenReturn(false);

            // Act and Assert: opening it is refused with KAZ_NOT_015.
            assertThatThrownBy(() -> service.verifyChannelAccess(organizationId, user.getId(), release.getId()))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND.getCode());
        }

        @Test
        @DisplayName("A purpose channel is not found for a reader who may not open Kazan")
        void purposeChannelWithoutKazan_getsNotFound() {
            // Arrange: the daily updates channel and a reader who holds Chat only.
            ChatChannel updates = channel("Updates", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            givenApps(false, true);
            when(chatChannelRepository.findByIdAndOrganizationId(updates.getId(), organizationId))
                    .thenReturn(Optional.of(updates));

            // Act and Assert
            assertThatThrownBy(() -> service.verifyChannelAccess(organizationId, user.getId(), updates.getId()))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND.getCode());
        }

        @Test
        @DisplayName("A general channel is not found for a reader who may not open Chat")
        void generalChannelWithoutChat_getsNotFound() {
            // Arrange: a public general channel and a reader who holds Kazan only.
            ChatChannel general = channel("General", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            givenApps(true, false);
            when(chatChannelRepository.findByIdAndOrganizationId(general.getId(), organizationId))
                    .thenReturn(Optional.of(general));

            // Act and Assert
            assertThatThrownBy(() -> service.verifyChannelAccess(organizationId, user.getId(), general.getId()))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND.getCode());
        }

        @Test
        void deletedOrForeignChannel_getsNotFound() {
            // Arrange
            UUID channelId = UUID.randomUUID();
            when(chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.verifyChannelAccess(organizationId, user.getId(), channelId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND.getCode());
        }

        @Test
        void missingChannelId_getsNotFoundWithoutALookup() {
            // Act and Assert
            assertThatThrownBy(() -> service.verifyChannelAccess(organizationId, user.getId(), null))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND.getCode());
            verifyNoInteractions(chatChannelRepository);
        }
    }

    @Nested
    class CanRead {

        @Test
        void readableChannel_returnsTheExistsResult() {
            // Arrange
            UUID channelId = UUID.randomUUID();
            when(chatChannelRepository.existsReadableChannel(organizationId, user.getId(), channelId, true, true))
                    .thenReturn(true);

            // Act and Assert
            assertThat(service.canRead(organizationId, user.getId(), channelId)).isTrue();
        }

        @Test
        void unreadableChannel_returnsFalseWithoutThrowing() {
            // Arrange
            UUID channelId = UUID.randomUUID();
            when(chatChannelRepository.existsReadableChannel(organizationId, user.getId(), channelId, true, true))
                    .thenReturn(false);

            // Act and Assert
            assertThat(service.canRead(organizationId, user.getId(), channelId)).isFalse();
        }

        @Test
        @DisplayName("The query is told which apps the reader may open")
        void kazanOnlyReader_asksForPurposeChannelsOnly() {
            // Arrange: the reader holds Kazan only.
            UUID channelId = UUID.randomUUID();
            givenApps(true, false);
            when(chatChannelRepository.existsReadableChannel(organizationId, user.getId(), channelId, true, false))
                    .thenReturn(true);

            // Act and Assert
            assertThat(service.canRead(organizationId, user.getId(), channelId)).isTrue();
        }
    }

    @Nested
    @DisplayName("Finding the IDs of the channels a reader can read")
    class FindReadableChannelIds {

        @Test
        @DisplayName("The query is told which apps the reader may open")
        void chatOnlyReader_asksForGeneralChannelsOnly() {
            // Arrange: the reader holds Chat only.
            UUID channelId = UUID.randomUUID();
            givenApps(false, true);
            when(chatChannelRepository.findReadableChannelIds(organizationId, user.getId(), false, true))
                    .thenReturn(List.of(channelId));

            // Act
            List<UUID> readable = service.findReadableChannelIds(organizationId, user.getId());

            // Assert
            assertThat(readable).containsExactly(channelId);
        }
    }

    @Nested
    @DisplayName("Telling which app a channel's readers need")
    class FindReaderApp {

        @Test
        @DisplayName("A channel with a purpose belongs to Kazan")
        void purposeChannel_isKazan() {
            // Arrange
            ChatChannel pulls = channel("Pulls", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.PULL_REQUESTS);

            // Act and Assert
            assertThat(service.findReaderApp(pulls)).isEqualTo(App.KAZAN);
        }

        @Test
        @DisplayName("A general channel belongs to Chat")
        void generalChannel_isChat() {
            // Arrange
            ChatChannel general = channel("General", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            when(chatChannelRepository.findById(general.getId())).thenReturn(Optional.of(general));

            // Act and Assert
            assertThat(service.findReaderApp(general.getId())).isEqualTo(App.CHAT);
        }

        @Test
        @DisplayName("A channel no longer found counts as a Chat channel")
        void missingChannel_isChat() {
            // Arrange
            UUID channelId = UUID.randomUUID();
            when(chatChannelRepository.findById(channelId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThat(service.findReaderApp(channelId)).isEqualTo(App.CHAT);
        }
    }

    @Nested
    class FindDailyUpdateChannelId {

        @Test
        void organizationWithUpdatesChannel_returnsIt() {
            // Arrange
            UUID channelId = UUID.randomUUID();
            when(chatChannelRepository.findDailyUpdateChannelId(organizationId)).thenReturn(Optional.of(channelId));

            // Act and Assert
            assertThat(service.findDailyUpdateChannelId(organizationId)).contains(channelId);
        }

        @Test
        void organizationWithoutUpdatesChannel_returnsEmpty() {
            // Arrange
            when(chatChannelRepository.findDailyUpdateChannelId(organizationId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThat(service.findDailyUpdateChannelId(organizationId)).isEmpty();
        }
    }

    @Nested
    class FindPullRequestShareMessages {

        @Test
        void sharesWithLiveEntries_returnsTheEntriesByShareIdInOneLookup() {
            // Arrange
            UUID firstShareId = UUID.randomUUID();
            UUID secondShareId = UUID.randomUUID();
            ChatMessage first = ChatMocks.pullRequestShareMessage(user, organizationId, firstShareId);
            ChatMessage second = ChatMocks.pullRequestShareMessage(user, organizationId, secondShareId);
            List<UUID> shareIds = List.of(firstShareId, secondShareId);
            when(chatMessageRepository.findAllByPullRequestShareIdIn(shareIds)).thenReturn(List.of(first, second));

            // Act
            Map<UUID, ChatMessage> result = service.findPullRequestShareMessages(shareIds);

            // Assert
            assertThat(result).containsOnlyKeys(firstShareId, secondShareId);
            assertThat(result.get(firstShareId)).isSameAs(first);
            assertThat(result.get(secondShareId)).isSameAs(second);
            verify(chatMessageRepository).findAllByPullRequestShareIdIn(shareIds);
        }

        @Test
        void shareWithoutLiveEntry_isAbsentFromTheResult() {
            // Arrange
            UUID postedShareId = UUID.randomUUID();
            UUID goneShareId = UUID.randomUUID();
            ChatMessage posted = ChatMocks.pullRequestShareMessage(user, organizationId, postedShareId);
            List<UUID> shareIds = List.of(postedShareId, goneShareId);
            when(chatMessageRepository.findAllByPullRequestShareIdIn(shareIds)).thenReturn(List.of(posted));

            // Act
            Map<UUID, ChatMessage> result = service.findPullRequestShareMessages(shareIds);

            // Assert
            assertThat(result).containsOnlyKeys(postedShareId);
        }

        @Test
        void nullOrEmptyIds_returnEmptyWithoutAQuery() {
            // Act
            Map<UUID, ChatMessage> forNull = service.findPullRequestShareMessages(null);
            Map<UUID, ChatMessage> forEmpty = service.findPullRequestShareMessages(List.of());

            // Assert
            assertThat(forNull).isEmpty();
            assertThat(forEmpty).isEmpty();
            verifyNoInteractions(chatMessageRepository);
        }
    }

    @Nested
    class GetMessageEntityById {

        @Test
        void liveMessage_isReturnedFromAnyOrganization() {
            // Arrange
            ChatMessage message = ChatMocks.message(user, UUID.randomUUID(), "Hello");
            message.setId(UUID.randomUUID());
            when(chatMessageRepository.findById(message.getId())).thenReturn(Optional.of(message));

            // Act
            ChatMessage found = service.getMessageEntityById(message.getId());

            // Assert
            assertThat(found).isSameAs(message);
        }

        @Test
        void missingMessage_getsNotFound() {
            // Arrange
            UUID messageId = UUID.randomUUID();
            when(chatMessageRepository.findById(messageId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.getMessageEntityById(messageId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_CHAT_MESSAGE_FOUND.getCode());
        }
    }
}
