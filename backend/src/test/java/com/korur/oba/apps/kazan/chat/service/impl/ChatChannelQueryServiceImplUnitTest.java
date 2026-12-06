package com.korur.oba.apps.kazan.chat.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.projection.ChatChannelMemberCountProjection;
import com.korur.oba.apps.kazan.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatChannel;
import com.korur.oba.apps.kazan.chat.entity.ChatMessage;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.kazan.chat.mapper.ChatChannelMapperImpl;
import com.korur.oba.apps.kazan.chat.mock_data.ChatMocks;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.kazan.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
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

    private ChatChannelQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final User user = ChatMocks.user("Ada", "Lovelace");

    @BeforeEach
    void setUp() {
        service = new ChatChannelQueryServiceImpl(chatChannelRepository, chatChannelMemberRepository,
                chatMessageRepository, new ChatChannelMapperImpl(), organizationMemberQueryService,
                new LoggingService());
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

    /** A public channel of the organization: everyone in the organization may see it and counts as in it. */
    private ChatChannel aPublicChannel(String name) {
        return channel(name, ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
    }

    /** A private channel of the organization: only its members, owners and admins may see it. */
    private ChatChannel aPrivateChannel(String name) {
        return channel(name, ChatChannelVisibility.PRIVATE, ChatChannelPurpose.GENERAL);
    }

    /** The user holds this role in the organization, and the organization has these channels, oldest first. */
    private void anOrganizationWhereTheUserIsA(OrganizationMemberRole role, ChatChannel... organizationChannels) {
        when(organizationMemberQueryService.findMember(organizationId, user.getId())).thenReturn(Optional.of(OrganizationMember.builder().role(role).build()));
        when(chatChannelRepository.findByOrganizationIdAndVisibilityNotOrderByCreatedAtAscIdAsc(organizationId, ChatChannelVisibility.DIRECT)).thenReturn(List.of(organizationChannels));
    }

    @Nested
    @DisplayName("Listing the channels a user may see")
    class ListChannels {

        @Test
        @DisplayName("A public channel is shown to everyone, with everyone active in the organization as its head count")
        void publicChannel_isShownToEveryoneWithTheOrganizationHeadCount() {
            // Arrange
            // A guest, the lowest role, belongs to an organization with one public channel.
            ChatChannel general = aPublicChannel("General");
            anOrganizationWhereTheUserIsA(OrganizationMemberRole.GUEST, general);
            // Twelve people are active in the organization.
            when(organizationMemberQueryService.countActiveMembers(organizationId)).thenReturn(12L);

            // Act: the user opens the channel list.
            List<ChatChannelResponse> channelList = service.listChannels(user, organizationId);

            // Assert: the guest sees the channel, counts as in it, and sees twelve people in it.
            assertThat(channelList).extracting(ChatChannelResponse::id).containsExactly(general.getId());
            assertThat(channelList.getFirst().member()).isTrue();
            assertThat(channelList.getFirst().memberCount()).isEqualTo(12);
        }

        @Test
        @DisplayName("A private channel is hidden from an ordinary member who has not joined it")
        void privateChannelNotJoined_isHiddenFromAMember() {
            // Arrange
            // An ordinary member belongs to an organization with a public and a private channel.
            ChatChannel general = aPublicChannel("General");
            ChatChannel board = aPrivateChannel("Board");
            anOrganizationWhereTheUserIsA(OrganizationMemberRole.MEMBER, general, board);
            // The member has not joined the private channel.
            when(chatChannelMemberRepository.findChannelIdsByUserIdAndChannelIds(user.getId(), List.of(board.getId()))).thenReturn(List.of());

            // Act: the user opens the channel list.
            List<ChatChannelResponse> channelList = service.listChannels(user, organizationId);

            // Assert: only the public channel is listed.
            assertThat(channelList).extracting(ChatChannelResponse::id).containsExactly(general.getId());
        }

        @Test
        @DisplayName("A private channel the member has joined is shown after older channels, marked as joined, with its own head count")
        void privateChannelJoined_isShownInCreationOrderWithItsOwnHeadCount() {
            // Arrange
            // An ordinary member belongs to an organization with a public channel and, created after it, a private one.
            ChatChannel general = aPublicChannel("General");
            ChatChannel release = aPrivateChannel("Release");
            anOrganizationWhereTheUserIsA(OrganizationMemberRole.MEMBER, general, release);
            // The member has joined the private channel, which three people are in.
            when(chatChannelMemberRepository.findChannelIdsByUserIdAndChannelIds(user.getId(), List.of(release.getId()))).thenReturn(List.of(release.getId()));
            when(chatChannelMemberRepository.countMembersByChannelIds(List.of(release.getId()))).thenReturn(List.of(new MemberCount(release.getId(), 3)));
            // Twelve people are active in the organization.
            when(organizationMemberQueryService.countActiveMembers(organizationId)).thenReturn(12L);

            // Act: the user opens the channel list.
            List<ChatChannelResponse> channelList = service.listChannels(user, organizationId);

            // Assert: both channels are listed, oldest first; the private one says the member is in it and shows its three people.
            assertThat(channelList).extracting(ChatChannelResponse::id).containsExactly(general.getId(), release.getId());
            assertThat(channelList.get(1).member()).isTrue();
            assertThat(channelList.get(1).memberCount()).isEqualTo(3);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = OrganizationMemberRole.class, names = {"OWNER", "ADMIN"})
        @DisplayName("An owner or admin sees a private channel they have not joined, marked as not in it")
        void ownerOrAdmin_seesAPrivateChannelNotJoinedMarkedAsNotInIt(OrganizationMemberRole role) {
            // Arrange
            // An owner or admin belongs to an organization with one private channel.
            ChatChannel board = aPrivateChannel("Board");
            anOrganizationWhereTheUserIsA(role, board);
            // They have not joined it.
            when(chatChannelMemberRepository.findChannelIdsByUserIdAndChannelIds(user.getId(), List.of(board.getId()))).thenReturn(List.of());

            // Act: the user opens the channel list.
            List<ChatChannelResponse> channelList = service.listChannels(user, organizationId);

            // Assert: the channel is listed, and the list says they are not in it.
            assertThat(channelList).extracting(ChatChannelResponse::id).containsExactly(board.getId());
            assertThat(channelList.getFirst().member()).isFalse();
        }

        @Test
        @DisplayName("Without a private channel, no channel membership is looked up")
        void noPrivateChannel_looksUpNoMemberships() {
            // Arrange
            // An ordinary member belongs to an organization with only a public channel; four people are active in it.
            ChatChannel general = aPublicChannel("General");
            anOrganizationWhereTheUserIsA(OrganizationMemberRole.MEMBER, general);
            when(organizationMemberQueryService.countActiveMembers(organizationId)).thenReturn(4L);

            // Act: the user opens the channel list.
            List<ChatChannelResponse> channelList = service.listChannels(user, organizationId);

            // Assert: the channel shows the four people, and no member list was read.
            assertThat(channelList).extracting(ChatChannelResponse::memberCount).containsExactly(4);
            verifyNoInteractions(chatChannelMemberRepository);
        }

        @Test
        @DisplayName("When every channel is private, the organization's head count is not read")
        void onlyPrivateChannels_readsNoOrganizationHeadCount() {
            // Arrange
            // An ordinary member has joined the organization's only channel, a private one with three people.
            ChatChannel release = aPrivateChannel("Release");
            anOrganizationWhereTheUserIsA(OrganizationMemberRole.MEMBER, release);
            when(chatChannelMemberRepository.findChannelIdsByUserIdAndChannelIds(user.getId(), List.of(release.getId()))).thenReturn(List.of(release.getId()));
            when(chatChannelMemberRepository.countMembersByChannelIds(List.of(release.getId()))).thenReturn(List.of(new MemberCount(release.getId(), 3)));

            // Act: the user opens the channel list.
            List<ChatChannelResponse> channelList = service.listChannels(user, organizationId);

            // Assert: the channel shows its own three people, and the organization's head count was never asked for.
            assertThat(channelList).extracting(ChatChannelResponse::memberCount).containsExactly(3);
            verify(organizationMemberQueryService, never()).countActiveMembers(any());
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
        void privateChannel_memberReads() {
            // Arrange
            ChatChannel release = channel("Release", ChatChannelVisibility.PRIVATE, ChatChannelPurpose.GENERAL);
            when(chatChannelRepository.findByIdAndOrganizationId(release.getId(), organizationId))
                    .thenReturn(Optional.of(release));
            when(chatChannelMemberRepository.existsByChannelIdAndUserId(release.getId(), user.getId()))
                    .thenReturn(true);

            // Act
            ChatChannel found = service.verifyChannelAccess(organizationId, user.getId(), release.getId());

            // Assert
            assertThat(found).isSameAs(release);
        }

        @Test
        void privateChannel_nonMemberGetsNotFound() {
            // Arrange
            ChatChannel release = channel("Release", ChatChannelVisibility.PRIVATE, ChatChannelPurpose.GENERAL);
            when(chatChannelRepository.findByIdAndOrganizationId(release.getId(), organizationId))
                    .thenReturn(Optional.of(release));
            when(chatChannelMemberRepository.existsByChannelIdAndUserId(release.getId(), user.getId()))
                    .thenReturn(false);

            // Act and Assert
            assertThatThrownBy(() -> service.verifyChannelAccess(organizationId, user.getId(), release.getId()))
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
            when(chatChannelRepository.existsReadableChannel(organizationId, user.getId(), channelId))
                    .thenReturn(true);

            // Act and Assert
            assertThat(service.canRead(organizationId, user.getId(), channelId)).isTrue();
        }

        @Test
        void unreadableChannel_returnsFalseWithoutThrowing() {
            // Arrange
            UUID channelId = UUID.randomUUID();
            when(chatChannelRepository.existsReadableChannel(organizationId, user.getId(), channelId))
                    .thenReturn(false);

            // Act and Assert
            assertThat(service.canRead(organizationId, user.getId(), channelId)).isFalse();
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
            verify(chatChannelMemberRepository, never()).findChannelIdsByUserIdAndChannelIds(any(), anyCollection());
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

    private record MemberCount(UUID getChannelId, Integer getMemberCount) implements ChatChannelMemberCountProjection {
    }
}
