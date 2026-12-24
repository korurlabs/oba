package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.response.ChatMemberResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.helper.ChatSpaceAccessHelper;
import com.korur.oba.apps.chat.mapper.ChatMessageMapperImpl;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.kazan.ticket.mapper.TicketEmbeddedMapperImpl;
import com.korur.oba.connect.realtime.service.RealtimeSessionRegistry;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberKindSummaryProjection;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class ChatMemberQueryServiceImplUnitTest {

    @Mock
    private ChatChannelMemberRepository chatChannelMemberRepository;
    @Mock
    private AppAccessQueryService appAccessQueryService;
    @Mock
    private ChatMessageRepository chatMessageRepository;
    @Mock
    private ChatChannelQueryService chatChannelQueryService;
    @Mock
    private ChatSpaceQueryService chatSpaceQueryService;
    @Mock
    private ChatSpaceRepository chatSpaceRepository;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private RealtimeSessionRegistry realtimeSessionRegistry;
    @Mock
    private LoggingService loggingService;

    private ChatMemberQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final User reader = ChatMocks.user("Ada", "Lovelace");

    private final MemberRow ada = new MemberRow(reader.getId(), "ada@example.com", "Ada", "Lovelace", "OWNER");
    private final MemberRow grace = new MemberRow(UUID.randomUUID(), "grace@example.com", "Grace", "Hopper", "MEMBER");
    private final MemberRow alan = new MemberRow(UUID.randomUUID(), "turing@example.com", "Alan", "Turing", "GUEST");

    @BeforeEach
    void setUp() {
        service = new ChatMemberQueryServiceImpl(chatChannelMemberRepository, chatMessageRepository,
                chatSpaceRepository, chatChannelQueryService, chatSpaceQueryService,
                new ChatSpaceAccessHelper(organizationMemberQueryService, chatSpaceQueryService, loggingService),
                organizationMemberQueryService, appAccessQueryService, realtimeSessionRegistry, new ChatMessageMapperImpl(new TicketEmbeddedMapperImpl()),
                loggingService);
    }

    @Test
    void noSearch_listsEveryMemberOnlineFirstThenByNameWithKazanAccess() {
        // Arrange
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace, ada, alan));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(grace.getUserId()));
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                List.of(grace.getUserId(), ada.getUserId(), alan.getUserId())))
                .thenReturn(Set.of(grace.getUserId(), ada.getUserId()));
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT,
                List.of(grace.getUserId(), ada.getUserId(), alan.getUserId())))
                .thenReturn(Set.of(ada.getUserId()));

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, null, null, false, false);

        // Assert
        assertThat(members).containsExactly(
                new ChatMemberResponse(grace.getUserId(), "Grace", "Hopper", "grace@example.com",
                        OrganizationMemberRole.MEMBER, true, true, false),
                new ChatMemberResponse(ada.getUserId(), "Ada", "Lovelace", "ada@example.com",
                        OrganizationMemberRole.OWNER, false, true, true),
                new ChatMemberResponse(alan.getUserId(), "Alan", "Turing", "turing@example.com",
                        OrganizationMemberRole.GUEST, false, false, false));
        verify(organizationMemberQueryService).listActiveMemberKindSummaries(any(UUID.class), any(Instant.class));
    }

    @Test
    void search_matchesNamesFullNameAndEmailIgnoringCaseAndPadding() {
        // Arrange
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace, ada, alan));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());

        // Act and Assert
        assertThat(service.listMembers(reader, organizationId, "  HOP ", null, null, false, false))
                .extracting(ChatMemberResponse::userId).containsExactly(grace.getUserId());
        assertThat(service.listMembers(reader, organizationId, "ada love", null, null, false, false))
                .extracting(ChatMemberResponse::userId).containsExactly(ada.getUserId());
        assertThat(service.listMembers(reader, organizationId, "turing@", null, null, false, false))
                .extracting(ChatMemberResponse::userId).containsExactly(alan.getUserId());
        assertThat(service.listMembers(reader, organizationId, "a", null, null, false, false))
                .extracting(ChatMemberResponse::userId)
                .containsExactly(ada.getUserId(), alan.getUserId(), grace.getUserId());
        assertThat(service.listMembers(reader, organizationId, "nobody", null, null, false, false)).isEmpty();
    }

    @Test
    void blankSearch_listsEveryone() {
        // Arrange
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace, ada));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, "   ", null, null, false, false);

        // Assert
        assertThat(members).extracting(ChatMemberResponse::userId)
                .containsExactly(ada.getUserId(), grace.getUserId());
    }

    @Test
    void memberWithoutName_sortsFirstAmongTheOfflineAndDoesNotFail() {
        // Arrange
        MemberRow nameless = new MemberRow(UUID.randomUUID(), "new@example.com", null, null, "MEMBER");
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(ada, nameless));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, "example", null, null, false,
                false);

        // Assert
        assertThat(members).extracting(ChatMemberResponse::userId)
                .containsExactly(nameless.getUserId(), ada.getUserId());
    }

    @Test
    void memberWithoutName_isMappedWithNullNamesAndItsRole() {
        // Arrange
        MemberRow nameless = new MemberRow(UUID.randomUUID(), "new@example.com", null, null, "ADMIN");
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(nameless));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(nameless.getUserId()));

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, null, null, false, false);

        // Assert
        assertThat(members).containsExactly(new ChatMemberResponse(nameless.getUserId(), null, null,
                "new@example.com", OrganizationMemberRole.ADMIN, true, false, false));
    }

    @Test
    @DisplayName("The member list of a group chat holds only its members")
    void groupChat_listsOnlyItsMembers() {
        // Arrange
        // The reader opens a group chat of Ada and Grace.
        ChatChannel channel = channel(ChatChannelVisibility.DIRECT);
        when(chatChannelQueryService.verifyChannelAccess(organizationId, reader.getId(), channel.getId()))
                .thenReturn(channel);
        when(chatChannelMemberRepository.findUserIdsByChannelId(channel.getId()))
                .thenReturn(List.of(ada.getUserId(), grace.getUserId()));
        // Grace, Ada and Alan are active in the organization; nobody is online.
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace, ada, alan));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());

        // Act: the reader lists the group chat's members.
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, channel.getId(), null, false,
                false);

        // Assert: only Ada and Grace are listed, not Alan.
        assertThat(members).extracting(ChatMemberResponse::userId)
                .containsExactly(ada.getUserId(), grace.getUserId());
    }

    @Test
    @DisplayName("In a Kazan purpose channel only members who may open Kazan are marked as mentionable")
    void purposeChannel_marksWhoMayOpenKazan() {
        // Arrange: a Kazan purpose channel; only Ada may open Kazan.
        ChatChannel channel = channel(ChatChannelVisibility.PUBLIC);
        when(chatChannelQueryService.verifyChannelAccess(organizationId, reader.getId(), channel.getId()))
                .thenReturn(channel);
        when(chatChannelQueryService.findReaderApp(channel.getId())).thenReturn(App.KAZAN);
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(ada, grace));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                List.of(ada.getUserId(), grace.getUserId()))).thenReturn(Set.of(ada.getUserId()));
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT,
                List.of(ada.getUserId(), grace.getUserId()))).thenReturn(Set.of());

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, channel.getId(), null, false,
                false);

        // Assert: Ada may be mentioned there, Grace may not.
        assertThat(members).extracting(ChatMemberResponse::userId, ChatMemberResponse::kazanAccess)
                .containsExactly(tuple(ada.getUserId(), true), tuple(grace.getUserId(), false));
    }

    @Test
    @DisplayName("In a general channel only members who may open Chat are marked as mentionable")
    void generalChannel_marksWhoMayOpenChat() {
        // Arrange: a general channel; only Grace may open Chat.
        ChatChannel channel = channel(ChatChannelVisibility.PUBLIC);
        when(chatChannelQueryService.verifyChannelAccess(organizationId, reader.getId(), channel.getId()))
                .thenReturn(channel);
        when(chatChannelQueryService.findReaderApp(channel.getId())).thenReturn(App.CHAT);
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(ada, grace));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT,
                List.of(ada.getUserId(), grace.getUserId()))).thenReturn(Set.of(grace.getUserId()));

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, channel.getId(), null, false,
                false);

        // Assert: Grace may be mentioned there, Ada may not.
        assertThat(members).extracting(ChatMemberResponse::userId, ChatMemberResponse::kazanAccess)
                .containsExactly(tuple(ada.getUserId(), false), tuple(grace.getUserId(), true));
    }

    @Test
    @DisplayName("Without a channel a member who holds only Chat may be added to a conversation but not picked in Kazan")
    void noChannel_memberWithOnlyChat_hasChatAccessButNoKazanAccess() {
        // Arrange: Grace may open Chat but not Kazan.
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, List.of(grace.getUserId())))
                .thenReturn(Set.of());
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT, List.of(grace.getUserId())))
                .thenReturn(Set.of(grace.getUserId()));

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, null, null, false, false);

        // Assert: Chat access is set, Kazan access is not.
        assertThat(members).extracting(ChatMemberResponse::userId, ChatMemberResponse::kazanAccess,
                        ChatMemberResponse::chatAccess)
                .containsExactly(tuple(grace.getUserId(), false, true));
    }

    @Test
    @DisplayName("Without a channel a member who holds only Kazan may be picked in Kazan but not added to a conversation")
    void noChannel_memberWithOnlyKazan_hasKazanAccessButNoChatAccess() {
        // Arrange: Alan may open Kazan but not Chat.
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(alan));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, List.of(alan.getUserId())))
                .thenReturn(Set.of(alan.getUserId()));
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT, List.of(alan.getUserId())))
                .thenReturn(Set.of());

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, null, null, false, false);

        // Assert: Kazan access is set, Chat access is not.
        assertThat(members).extracting(ChatMemberResponse::userId, ChatMemberResponse::kazanAccess,
                        ChatMemberResponse::chatAccess)
                .containsExactly(tuple(alan.getUserId(), true, false));
    }

    @Test
    @DisplayName("In a Kazan purpose channel Chat access is still read against Chat, not the channel's app")
    void purposeChannel_reportsChatAccessAgainstChat() {
        // Arrange: a Kazan purpose channel; Grace may open Chat but not Kazan.
        ChatChannel channel = channel(ChatChannelVisibility.PUBLIC);
        when(chatChannelQueryService.verifyChannelAccess(organizationId, reader.getId(), channel.getId()))
                .thenReturn(channel);
        when(chatChannelQueryService.findReaderApp(channel.getId())).thenReturn(App.KAZAN);
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, List.of(grace.getUserId())))
                .thenReturn(Set.of());
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT, List.of(grace.getUserId())))
                .thenReturn(Set.of(grace.getUserId()));

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, channel.getId(), null, false,
                false);

        // Assert: Grace cannot be mentioned there but holds Chat.
        assertThat(members).extracting(ChatMemberResponse::userId, ChatMemberResponse::kazanAccess,
                        ChatMemberResponse::chatAccess)
                .containsExactly(tuple(grace.getUserId(), false, true));
    }

    @Test
    void authorsOnly_listsTheAuthorsOfTheChannel() {
        // Arrange
        ChatChannel channel = channel(ChatChannelVisibility.PUBLIC);
        when(chatChannelQueryService.verifyChannelAccess(organizationId, reader.getId(), channel.getId()))
                .thenReturn(channel);
        when(chatMessageRepository.findAuthorIdsByChannelId(channel.getId())).thenReturn(List.of(alan.getUserId()));
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace, ada, alan));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, channel.getId(), null, true,
                false);

        // Assert
        assertThat(members).extracting(ChatMemberResponse::userId).containsExactly(alan.getUserId());
    }

    @Test
    void agentMember_isLeftOutOfTheListAndTheAccessRead() {
        // Arrange
        MemberRow agent = new MemberRow(UUID.randomUUID(), "agent@agents.oba.invalid", "Scout", "Agent", "MEMBER",
                "AGENT", "CYBERSECURITY_ENGINEER", "ROUTINE", "ANTHROPIC");
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(agent, ada));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(agent.getUserId()));
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, List.of(ada.getUserId())))
                .thenReturn(Set.of(ada.getUserId()));
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT, List.of(ada.getUserId())))
                .thenReturn(Set.of(ada.getUserId()));

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, null, null, false, false);

        // Assert
        assertThat(members).extracting(ChatMemberResponse::userId).containsExactly(ada.getUserId());
        verify(appAccessQueryService).findUserIdsWithAppAccess(organizationId, App.KAZAN, List.of(ada.getUserId()));
    }

    /** The mention list offers an agent, with the Kazan access a mention of it is checked against. */
    @Test
    void includeAgents_listsTheAgentsWithTheirKazanAccess() {
        // Arrange: one agent may use Kazan, the other may not.
        MemberRow scout = new MemberRow(UUID.randomUUID(), "scout@agents.oba.invalid", "Scout", "Agent", "MEMBER",
                "AGENT", "CYBERSECURITY_ENGINEER", "ROUTINE", "ANTHROPIC");
        MemberRow keeper = new MemberRow(UUID.randomUUID(), "keeper@agents.oba.invalid", "Keeper", "Agent", "MEMBER",
                "AGENT", "CYBERSECURITY_ENGINEER", "ROUTINE", "ANTHROPIC");
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(scout, ada, keeper));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                List.of(scout.getUserId(), ada.getUserId(), keeper.getUserId())))
                .thenReturn(Set.of(scout.getUserId(), ada.getUserId()));
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT,
                List.of(scout.getUserId(), ada.getUserId(), keeper.getUserId())))
                .thenReturn(Set.of(ada.getUserId()));

        // Act
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, null, null, false, true);

        // Assert: both agents are listed, and only the one with Kazan may be mentioned.
        assertThat(members).extracting(ChatMemberResponse::userId, ChatMemberResponse::kazanAccess)
                .containsExactly(
                        tuple(ada.getUserId(), true),
                        tuple(keeper.getUserId(), false),
                        tuple(scout.getUserId(), true));
    }

    @Test
    @DisplayName("A space channel lists the readers of its space, never the whole organization")
    void spaceChannel_listsOnlyTheReadersOfItsSpace() {
        // Arrange: Grace reads the channel's space, Alan does not.
        ChatChannel channel = channel(ChatChannelVisibility.PUBLIC);
        channel.setSpaceId(UUID.randomUUID());
        when(chatChannelQueryService.verifyChannelAccess(organizationId, reader.getId(), channel.getId()))
                .thenReturn(channel);
        when(chatChannelQueryService.findReaderIds(channel)).thenReturn(Set.of(ada.getUserId(), grace.getUserId()));
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace, ada, alan));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());

        // Act: list the members of the space channel.
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, channel.getId(), null,
                false, false);

        // Assert: only the space's readers are listed, Alan is left out.
        assertThat(members).extracting(ChatMemberResponse::userId)
                .containsExactly(ada.getUserId(), grace.getUserId());
    }

    @Test
    @DisplayName("A space the caller reads lists its readers by name and through groups")
    void spaceTheCallerReads_listsItsReaders() {
        // Arrange: a member who reads the space; Ada and Alan read it, Grace does not.
        UUID spaceId = UUID.randomUUID();
        givenRole(OrganizationMemberRole.MEMBER);
        when(chatSpaceRepository.existsByIdAndOrganizationId(spaceId, organizationId)).thenReturn(true);
        when(chatSpaceQueryService.isMember(spaceId, reader.getId())).thenReturn(true);
        when(chatSpaceQueryService.findMemberIds(spaceId)).thenReturn(List.of(ada.getUserId(), alan.getUserId()));
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace, ada, alan));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());

        // Act: list the members of the space, naming no channel.
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, null, spaceId, false,
                false);

        // Assert: the space's readers are listed and Grace is not.
        assertThat(members).extracting(ChatMemberResponse::userId)
                .containsExactly(ada.getUserId(), alan.getUserId());
    }

    @Test
    @DisplayName("An owner or admin lists the readers of any space of the organization")
    void adminOutsideTheSpace_listsItsReaders() {
        // Arrange: an admin who does not read the space; only Grace reads it.
        UUID spaceId = UUID.randomUUID();
        givenRole(OrganizationMemberRole.ADMIN);
        when(chatSpaceRepository.existsByIdAndOrganizationId(spaceId, organizationId)).thenReturn(true);
        when(chatSpaceQueryService.findMemberIds(spaceId)).thenReturn(List.of(grace.getUserId()));
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace, ada, alan));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());

        // Act: the admin lists the members of the space.
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, null, spaceId, false,
                false);

        // Assert: the admin sees the space's reader.
        assertThat(members).extracting(ChatMemberResponse::userId).containsExactly(grace.getUserId());
    }

    @Test
    @DisplayName("A member who does not read the space lists nobody, so its readers stay hidden")
    void spaceTheCallerDoesNotRead_listsNobody() {
        // Arrange: a plain member who does not read the live space.
        UUID spaceId = UUID.randomUUID();
        givenRole(OrganizationMemberRole.MEMBER);
        when(chatSpaceRepository.existsByIdAndOrganizationId(spaceId, organizationId)).thenReturn(true);
        when(chatSpaceQueryService.isMember(spaceId, reader.getId())).thenReturn(false);
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace, ada, alan));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());

        // Act: the member lists the members of the space.
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, null, spaceId, false,
                false);

        // Assert: nobody is listed and the space's readers are never read.
        assertThat(members).isEmpty();
        verify(chatSpaceQueryService, never()).findMemberIds(spaceId);
    }

    @Test
    @DisplayName("A space of another organization lists nobody")
    void spaceOfAnotherOrganization_listsNobody() {
        // Arrange: the space is not a live space of the caller's organization.
        UUID spaceId = UUID.randomUUID();
        when(chatSpaceRepository.existsByIdAndOrganizationId(spaceId, organizationId)).thenReturn(false);
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace, ada, alan));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());

        // Act: list the members of that space.
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, null, spaceId, false,
                false);

        // Assert: nobody is listed and neither the caller's reading nor the space's readers are asked for.
        assertThat(members).isEmpty();
        verifyNoInteractions(chatSpaceQueryService);
    }

    @Test
    @DisplayName("A named channel wins over a space: the space is not read")
    void channelAndSpaceNamed_listsByTheChannel() {
        // Arrange: a channel without a space, which every member reads, and a space ID beside it.
        ChatChannel channel = channel(ChatChannelVisibility.PUBLIC);
        UUID spaceId = UUID.randomUUID();
        when(chatChannelQueryService.verifyChannelAccess(organizationId, reader.getId(), channel.getId()))
                .thenReturn(channel);
        when(organizationMemberQueryService.listActiveMemberKindSummaries(any(UUID.class), any(Instant.class)))
                .thenReturn(List.of(grace, ada, alan));
        when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of());

        // Act: list the members with both the channel and the space named.
        List<ChatMemberResponse> members = service.listMembers(reader, organizationId, null, channel.getId(),
                spaceId, false, false);

        // Assert: the whole organization is listed and the space is never looked up.
        assertThat(members).hasSize(3);
        verifyNoInteractions(chatSpaceRepository, chatSpaceQueryService);
    }

    private void givenRole(OrganizationMemberRole role) {
        Set<UUID> ownersAndAdmins = Set.of();
        if (role == OrganizationMemberRole.OWNER || role == OrganizationMemberRole.ADMIN) {
            ownersAndAdmins = Set.of(reader.getId());
        }
        when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                Set.of(OrganizationMemberRole.OWNER, OrganizationMemberRole.ADMIN))).thenReturn(ownersAndAdmins);
    }

    private ChatChannel channel(ChatChannelVisibility visibility) {
        ChatChannel channel = ChatChannel.builder()
                .name("Release")
                .organizationId(organizationId)
                .visibility(visibility)
                .build();
        channel.setId(UUID.randomUUID());
        return channel;
    }

    private record MemberRow(UUID getUserId, String getEmail, String getFirstName, String getLastName,
                             String getRole, String getKind, String getAgentRole, String getAgentFlow,
                             String getAgentProvider) implements OrganizationMemberKindSummaryProjection {

        private MemberRow(UUID userId, String email, String firstName, String lastName, String role) {
            this(userId, email, firstName, lastName, role, "HUMAN", null, null, null);
        }
    }
}
