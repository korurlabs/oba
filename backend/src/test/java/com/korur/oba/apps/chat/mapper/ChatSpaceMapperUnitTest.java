package com.korur.oba.apps.chat.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.projection.ChatSpaceOrganizationGroupProjection;
import com.korur.oba.apps.chat.dto.projection.ChatSpaceReaderCountProjection;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupUpdateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceLayoutResponse;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.dto.response.ChatUserResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.entity.ChatSpaceMember;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.OrganizationGroupType;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class ChatSpaceMapperUnitTest {

    @Mock
    private ChatSpaceMemberRepository chatSpaceMemberRepository;
    @Mock
    private ChatSpaceGroupRepository chatSpaceGroupRepository;
    @Mock
    private ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private UserQueryService userQueryService;

    private ChatSpaceMapper mapper;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID readerId = UUID.randomUUID();
    private final Instant createdAt = Instant.parse("2026-12-22T08:15:00Z");
    private final Instant now = Instant.parse("2026-12-25T09:30:00Z");

    @BeforeEach
    void setUp() {
        mapper = new ChatSpaceMapper(chatSpaceMemberRepository, chatSpaceGroupRepository,
                chatSpaceOrganizationGroupRepository, organizationMemberQueryService, userQueryService,
                new LoggingService(), Clock.fixed(now, ZoneOffset.UTC));
    }

    /** A row of the organization group query. */
    private record GroupRow(UUID getSpaceId, UUID getGroupId, String getName, String getType)
            implements ChatSpaceOrganizationGroupProjection {
    }

    /**
     * A row of the reader count query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private record ReaderCountRow(UUID getSpaceId, Long getReaderCount) implements ChatSpaceReaderCountProjection {
    }

    @Nested
    @DisplayName("toListResponses: mapping the spaces of an organization for one reader")
    class ToListResponses {

        @Test
        @DisplayName("An owner or admin gets every field, the organization group names and named users included")
        void ownerOrAdmin_getsEveryFieldWithGroupNames() {
            // Arrange: a space the reader reads, with two readers, one space group and one organization group.
            ChatSpace space = space("Engineering", 2);
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Releases").position(1).spaceId(space.getId())
                    .organizationId(organizationId).version(2L).build();
            group.setId(UUID.randomUUID());
            UUID organizationGroupId = UUID.randomUUID();
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, readerId))
                    .thenReturn(List.of(space.getId()));
            when(chatSpaceMemberRepository.countReadersBySpaces(List.of(space.getId())))
                    .thenReturn(List.of(new ReaderCountRow(space.getId(), 2L)));
            when(chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(List.of(space.getId())))
                    .thenReturn(List.of(group));
            when(chatSpaceOrganizationGroupRepository.findOrganizationGroupsBySpaceIds(List.of(space.getId())))
                    .thenReturn(List.of(new GroupRow(space.getId(), organizationGroupId, "Developers", "CUSTOM")));
            // Three named users: an active member, one whose membership is disabled and one without an account.
            User active = ChatMocks.user("Ada", "Lovelace");
            User disabled = ChatMocks.user("Alan", "Turing");
            UUID goneId = UUID.randomUUID();
            when(chatSpaceMemberRepository.findBySpaceIdInOrderBySpaceIdAscUserIdAsc(List.of(space.getId())))
                    .thenReturn(List.of(named(space, active.getId()), named(space, disabled.getId()),
                            named(space, goneId)));
            when(organizationMemberQueryService.listActiveMemberSummaries(organizationId, now))
                    .thenReturn(List.of(ChatMocks.member(active)));
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId,
                    List.of(disabled.getId(), goneId))).thenReturn(List.of(disabled));

            // Act: map the space for an owner or admin.
            List<ChatSpaceResponse> responses = mapper.toListResponses(readerId, true, List.of(space));

            // Assert: every field is filled, the organization group name and the named user's name included.
            assertThat(responses).containsExactly(ChatSpaceResponse.builder()
                    .id(space.getId())
                    .name("Engineering")
                    .position(2)
                    .member(true)
                    .memberCount(2)
                    .groups(List.of(ChatSpaceResponse.Group.builder()
                            .id(group.getId()).name("Releases").position(1).version(2L).build()))
                    .organizationGroups(List.of(ChatSpaceResponse.OrganizationGroup.builder()
                            .id(organizationGroupId).name("Developers").type(OrganizationGroupType.CUSTOM).build()))
                    .memberIds(List.of(active.getId(), disabled.getId(), goneId))
                    .users(Map.of(
                            active.getId(), new ChatUserResponse(active.getId(), "Ada", "Lovelace",
                                    "ada@example.com", true),
                            disabled.getId(), new ChatUserResponse(disabled.getId(), "Alan", "Turing",
                                    "alan@example.com", false),
                            goneId, new ChatUserResponse(goneId, null, null, null, false)))
                    .createdAt(createdAt)
                    .version(4L)
                    .build());
        }

        @Test
        @DisplayName("A named user whose account was deleted keeps their name, with member false")
        void deletedUser_keepsTheirName() {
            // Arrange: a space that names one user, whose account was soft deleted after they were named.
            ChatSpace space = space("Engineering", 0);
            User deleted = ChatMocks.user("Grace", "Hopper");
            deleted.setDeleted(true);
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, readerId)).thenReturn(List.of());
            when(chatSpaceMemberRepository.countReadersBySpaces(List.of(space.getId()))).thenReturn(List.of());
            when(chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(List.of(space.getId())))
                    .thenReturn(List.of());
            when(chatSpaceOrganizationGroupRepository.findOrganizationGroupsBySpaceIds(List.of(space.getId())))
                    .thenReturn(List.of());
            when(chatSpaceMemberRepository.findBySpaceIdInOrderBySpaceIdAscUserIdAsc(List.of(space.getId())))
                    .thenReturn(List.of(named(space, deleted.getId())));
            when(organizationMemberQueryService.listActiveMemberSummaries(organizationId, now))
                    .thenReturn(List.of());
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(deleted.getId())))
                    .thenReturn(List.of(deleted));

            // Act: map the space for an owner or admin.
            List<ChatSpaceResponse> responses = mapper.toListResponses(readerId, true, List.of(space));

            // Assert: the deleted user shows with the name on their account and member false.
            assertThat(responses.getFirst().users()).containsExactly(Map.entry(deleted.getId(),
                    new ChatUserResponse(deleted.getId(), "Grace", "Hopper", "grace@example.com", false)));
        }

        @Test
        @DisplayName("A user named on two spaces shows on both, each space gets only its own users, and names are "
                + "looked up once for the list")
        void userNamedOnTwoSpaces_isLookedUpOnce() {
            // Arrange: both spaces name an active member, and only the first also names a disabled one.
            ChatSpace engineering = space("Engineering", 0);
            ChatSpace sales = space("Sales", 1);
            List<UUID> listedSpaces = List.of(engineering.getId(), sales.getId());
            User active = ChatMocks.user("Ada", "Lovelace");
            User disabled = ChatMocks.user("Alan", "Turing");
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, readerId)).thenReturn(List.of());
            when(chatSpaceMemberRepository.countReadersBySpaces(listedSpaces)).thenReturn(List.of());
            when(chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(listedSpaces)).thenReturn(List.of());
            when(chatSpaceOrganizationGroupRepository.findOrganizationGroupsBySpaceIds(listedSpaces))
                    .thenReturn(List.of());
            when(chatSpaceMemberRepository.findBySpaceIdInOrderBySpaceIdAscUserIdAsc(listedSpaces))
                    .thenReturn(List.of(named(engineering, active.getId()), named(engineering, disabled.getId()),
                            named(sales, active.getId())));
            when(organizationMemberQueryService.listActiveMemberSummaries(organizationId, now))
                    .thenReturn(List.of(ChatMocks.member(active)));
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(disabled.getId())))
                    .thenReturn(List.of(disabled));

            // Act: map both spaces for an owner or admin.
            List<ChatSpaceResponse> responses = mapper.toListResponses(readerId, true, List.of(engineering, sales));

            // Assert: each space lists its own users with their names, and each lookup ran once for both spaces.
            ChatUserResponse ada = new ChatUserResponse(active.getId(), "Ada", "Lovelace", "ada@example.com", true);
            ChatUserResponse alan = new ChatUserResponse(disabled.getId(), "Alan", "Turing", "alan@example.com",
                    false);
            assertThat(responses).extracting(ChatSpaceResponse::memberIds)
                    .containsExactly(List.of(active.getId(), disabled.getId()), List.of(active.getId()));
            assertThat(responses).extracting(ChatSpaceResponse::users)
                    .containsExactly(Map.of(active.getId(), ada, disabled.getId(), alan),
                            Map.of(active.getId(), ada));
            verify(organizationMemberQueryService, times(1)).listActiveMemberSummaries(any(), any());
            verify(userQueryService, times(1)).getUserEntitiesByIdsIncludingDeleted(any(), any());
        }

        @Test
        @DisplayName("A reader who is not an owner or admin gets no organization group names and no named members")
        void member_getsNoGroupNames() {
            // Arrange: a space without groups that the reader does not read.
            ChatSpace space = space("Engineering", 0);
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, readerId)).thenReturn(List.of());
            when(chatSpaceMemberRepository.countReadersBySpaces(List.of(space.getId()))).thenReturn(List.of());
            when(chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(List.of(space.getId())))
                    .thenReturn(List.of());

            // Act: map the space for a reader who is not an owner or admin.
            List<ChatSpaceResponse> responses = mapper.toListResponses(readerId, false, List.of(space));

            // Assert: no group lists, member false, and the organization groups are never read.
            assertThat(responses.getFirst().organizationGroups()).isEmpty();
            assertThat(responses.getFirst().memberIds()).isEmpty();
            assertThat(responses.getFirst().users()).isEmpty();
            assertThat(responses.getFirst().groups()).isEmpty();
            assertThat(responses.getFirst().member()).isFalse();
            verifyNoInteractions(chatSpaceOrganizationGroupRepository);
            verify(chatSpaceMemberRepository, never()).findBySpaceIdInOrderBySpaceIdAscUserIdAsc(any());
            verifyNoInteractions(organizationMemberQueryService, userQueryService);
        }

        @Test
        @DisplayName("The readers of every space are counted in one lookup, a space without readers counting zero")
        void readersOfEverySpace_areCountedInOneLookup() {
            // Arrange: two spaces, only the first with readers.
            ChatSpace engineering = space("Engineering", 0);
            ChatSpace sales = space("Sales", 1);
            List<UUID> listedSpaces = List.of(engineering.getId(), sales.getId());
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, readerId)).thenReturn(List.of());
            when(chatSpaceMemberRepository.countReadersBySpaces(listedSpaces))
                    .thenReturn(List.of(new ReaderCountRow(engineering.getId(), 3L)));
            when(chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(listedSpaces)).thenReturn(List.of());

            // Act: map both spaces for a reader who is not an owner or admin.
            List<ChatSpaceResponse> responses = mapper.toListResponses(readerId, false, List.of(engineering, sales));

            // Assert: one count lookup for both spaces, none per space, and zero for the space without readers.
            assertThat(responses).extracting(ChatSpaceResponse::memberCount).containsExactly(3, 0);
            verify(chatSpaceMemberRepository, times(1)).countReadersBySpaces(listedSpaces);
            verify(chatSpaceMemberRepository, never()).findReaderIds(any());
        }

        @Test
        @DisplayName("No spaces map to no responses without a lookup")
        void noSpaces_mapToNothing() {
            // Act: map an empty list of spaces.
            List<ChatSpaceResponse> responses = mapper.toListResponses(readerId, true, List.of());

            // Assert: nothing is mapped and no repository is asked.
            assertThat(responses).isEmpty();
            verifyNoInteractions(chatSpaceMemberRepository, chatSpaceGroupRepository,
                    chatSpaceOrganizationGroupRepository);
        }
    }

    /**
     * A row naming a user on a space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     */
    private static ChatSpaceMember named(ChatSpace space, UUID userId) {
        return ChatSpaceMember.builder().spaceId(space.getId()).userId(userId).build();
    }

    private ChatSpace space(String name, int position) {
        ChatSpace space = ChatSpace.builder().name(name).position(position).organizationId(organizationId)
                .version(4L).build();
        space.setId(UUID.randomUUID());
        space.setCreatedAt(createdAt);
        return space;
    }

    @Nested
    @DisplayName("toLayoutResponse: answering a layout save with the channel versions")
    class ToLayoutResponse {

        @Test
        @DisplayName("The space is kept and each channel is answered with its ID and version")
        void channels_areAnsweredWithTheirVersions() {
            // Arrange: a mapped space and two flushed channels, one moved twice before.
            ChatSpaceResponse space = ChatSpaceResponse.builder().name("Team").build();
            ChatChannel general = ChatChannel.builder().name("general").build();
            general.setId(UUID.randomUUID());
            ChatChannel release = ChatChannel.builder().name("release").version(2L).build();
            release.setId(UUID.randomUUID());

            // Act: the layout response is built.
            ChatSpaceLayoutResponse response = mapper.toLayoutResponse(space, List.of(general, release));

            // Assert: the space is the one given and both channels carry their versions, in order.
            assertThat(response.space()).isSameAs(space);
            assertThat(response.channels()).containsExactly(new ChatSpaceLayoutResponse.Channel(general.getId(), 0L),
                    new ChatSpaceLayoutResponse.Channel(release.getId(), 2L));
        }
    }

    @Nested
    @DisplayName("toEntity: building a new space from a create request")
    class ToEntity {

        @Test
        @DisplayName("The name is stored trimmed in the given organization")
        void request_buildsTrimmedSpaceOfTheOrganization() {
            // Arrange: a create request whose name has surrounding spaces.
            ChatSpaceCreateRequest request = new ChatSpaceCreateRequest("  Engineering ", List.of(), List.of());

            // Act: the request is mapped.
            ChatSpace space = mapper.toEntity(organizationId, request);

            // Assert: the name is trimmed and the organization is set.
            assertThat(space.getName()).isEqualTo("Engineering");
            assertThat(space.getOrganizationId()).isEqualTo(organizationId);
        }
    }

    @Nested
    @DisplayName("updateEntity: applying a rename")
    class UpdateEntity {

        @Test
        @DisplayName("The new name is stored trimmed")
        void request_setsTrimmedName() {
            // Arrange: a stored space named Old.
            ChatSpace space = ChatSpace.builder().name("Old").organizationId(organizationId).build();

            // Act: a rename with surrounding spaces is applied.
            mapper.updateEntity(space, new ChatSpaceUpdateRequest(" Design  ", 0L));

            // Assert: the name is stored trimmed.
            assertThat(space.getName()).isEqualTo("Design");
        }
    }

    @Nested
    @DisplayName("toGroupEntity: building a new group of a space")
    class ToGroupEntity {

        @Test
        @DisplayName("The name is stored trimmed, in the organization of the space")
        void request_buildsTrimmedGroupOfTheOrganization() {
            // Arrange: a request named " Projects ".
            ChatSpaceGroupCreateRequest request = new ChatSpaceGroupCreateRequest(" Projects ");

            // Act: the request is mapped for the organization.
            ChatSpaceGroup group = mapper.toGroupEntity(organizationId, request);

            // Assert: the group is named "Projects" and belongs to the organization; the service sets the rest.
            assertThat(group.getName()).isEqualTo("Projects");
            assertThat(group.getOrganizationId()).isEqualTo(organizationId);
            assertThat(group.getSpaceId()).isNull();
            assertThat(group.getCreatedBy()).isNull();
        }
    }

    @Nested
    @DisplayName("updateGroupEntity: applying a group rename")
    class UpdateGroupEntity {

        @Test
        @DisplayName("The new name is stored trimmed")
        void request_setsTrimmedName() {
            // Arrange: a stored group named "Old".
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Old").organizationId(organizationId).build();

            // Act: the rename to " Roadmap  " is applied.
            mapper.updateGroupEntity(group, new ChatSpaceGroupUpdateRequest(" Roadmap  ", 0L));

            // Assert: the group is named "Roadmap".
            assertThat(group.getName()).isEqualTo("Roadmap");
        }
    }

    @Nested
    @DisplayName("toResponse: mapping one space for its reader")
    class ToResponse {

        @Test
        @DisplayName("Every field of the single space is filled as in a list")
        void space_isMappedWithEveryField() {
            // Arrange: a space the reader and one other user read, without groups.
            ChatSpace space = ChatSpace.builder().name("Board").position(3).organizationId(organizationId)
                    .version(5L).build();
            space.setId(UUID.randomUUID());
            space.setCreatedAt(createdAt);
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, readerId))
                    .thenReturn(List.of(space.getId()));
            when(chatSpaceMemberRepository.countReadersBySpaces(List.of(space.getId())))
                    .thenReturn(List.of(new ReaderCountRow(space.getId(), 2L)));
            when(chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(List.of(space.getId())))
                    .thenReturn(List.of());
            when(chatSpaceOrganizationGroupRepository.findOrganizationGroupsBySpaceIds(List.of(space.getId())))
                    .thenReturn(List.of());

            // Act: the single space is mapped for the reader.
            ChatSpaceResponse response = mapper.toResponse(readerId, true, space);

            // Assert: every field is filled as the list fills it, the readers counted by the grouped lookup.
            assertThat(response.id()).isEqualTo(space.getId());
            assertThat(response.name()).isEqualTo("Board");
            assertThat(response.position()).isEqualTo(3);
            assertThat(response.member()).isTrue();
            assertThat(response.memberCount()).isEqualTo(2);
            assertThat(response.groups()).isEmpty();
            assertThat(response.organizationGroups()).isEmpty();
            assertThat(response.createdAt()).isEqualTo(createdAt);
            assertThat(response.version()).isEqualTo(5L);
            verify(chatSpaceMemberRepository, never()).findReaderIds(any());
        }
    }
}
