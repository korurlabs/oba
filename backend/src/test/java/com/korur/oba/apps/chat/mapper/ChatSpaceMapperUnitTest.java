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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.projection.ChatSpaceOrganizationGroupProjection;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.entity.ChatSpaceMember;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.OrganizationGroupType;

@ExtendWith(MockitoExtension.class)
class ChatSpaceMapperUnitTest {

    @Mock
    private ChatSpaceMemberRepository chatSpaceMemberRepository;
    @Mock
    private ChatSpaceGroupRepository chatSpaceGroupRepository;
    @Mock
    private ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;

    private ChatSpaceMapper mapper;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID readerId = UUID.randomUUID();
    private final Instant createdAt = Instant.parse("2026-12-22T08:15:00Z");

    @BeforeEach
    void setUp() {
        mapper = new ChatSpaceMapper(chatSpaceMemberRepository, chatSpaceGroupRepository,
                chatSpaceOrganizationGroupRepository, new LoggingService());
    }

    /** A row of the organization group query. */
    private record GroupRow(UUID getSpaceId, UUID getGroupId, String getName, String getType)
            implements ChatSpaceOrganizationGroupProjection {
    }

    @Nested
    @DisplayName("toListResponses: mapping the spaces of an organization for one reader")
    class ToListResponses {

        @Test
        @DisplayName("An owner or admin gets every field, the organization group names and named members included")
        void ownerOrAdmin_getsEveryFieldWithGroupNames() {
            // Arrange
            ChatSpace space = space("Engineering", 2);
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Releases").position(1).spaceId(space.getId())
                    .organizationId(organizationId).build();
            group.setId(UUID.randomUUID());
            UUID organizationGroupId = UUID.randomUUID();
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, readerId))
                    .thenReturn(List.of(space.getId()));
            when(chatSpaceMemberRepository.findReaderIds(space.getId()))
                    .thenReturn(List.of(readerId, UUID.randomUUID()));
            when(chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(List.of(space.getId())))
                    .thenReturn(List.of(group));
            when(chatSpaceOrganizationGroupRepository.findOrganizationGroupsBySpaceIds(List.of(space.getId())))
                    .thenReturn(List.of(new GroupRow(space.getId(), organizationGroupId, "Developers", "CUSTOM")));
            ChatSpaceMember named = ChatSpaceMember.builder().spaceId(space.getId()).userId(readerId).build();
            when(chatSpaceMemberRepository.findBySpaceIdInOrderBySpaceIdAscUserIdAsc(List.of(space.getId())))
                    .thenReturn(List.of(named));

            // Act
            List<ChatSpaceResponse> responses = mapper.toListResponses(readerId, true, List.of(space));

            // Assert
            assertThat(responses).containsExactly(ChatSpaceResponse.builder()
                    .id(space.getId())
                    .name("Engineering")
                    .position(2)
                    .member(true)
                    .memberCount(2)
                    .groups(List.of(ChatSpaceResponse.Group.builder()
                            .id(group.getId()).name("Releases").position(1).build()))
                    .organizationGroups(List.of(ChatSpaceResponse.OrganizationGroup.builder()
                            .id(organizationGroupId).name("Developers").type(OrganizationGroupType.CUSTOM).build()))
                    .memberIds(List.of(readerId))
                    .createdAt(createdAt)
                    .build());
        }

        @Test
        @DisplayName("A reader who is not an owner or admin gets no organization group names and no named members")
        void member_getsNoGroupNames() {
            // Arrange
            ChatSpace space = space("Engineering", 0);
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, readerId)).thenReturn(List.of());
            when(chatSpaceMemberRepository.findReaderIds(space.getId())).thenReturn(List.of());
            when(chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(List.of(space.getId())))
                    .thenReturn(List.of());

            // Act
            List<ChatSpaceResponse> responses = mapper.toListResponses(readerId, false, List.of(space));

            // Assert
            assertThat(responses.getFirst().organizationGroups()).isEmpty();
            assertThat(responses.getFirst().memberIds()).isEmpty();
            assertThat(responses.getFirst().groups()).isEmpty();
            assertThat(responses.getFirst().member()).isFalse();
            verifyNoInteractions(chatSpaceOrganizationGroupRepository);
            verify(chatSpaceMemberRepository, never()).findBySpaceIdInOrderBySpaceIdAscUserIdAsc(any());
        }

        @Test
        @DisplayName("No spaces map to no responses without a lookup")
        void noSpaces_mapToNothing() {
            // Act
            List<ChatSpaceResponse> responses = mapper.toListResponses(readerId, true, List.of());

            // Assert
            assertThat(responses).isEmpty();
            verifyNoInteractions(chatSpaceMemberRepository, chatSpaceGroupRepository,
                    chatSpaceOrganizationGroupRepository);
        }
    }

    private ChatSpace space(String name, int position) {
        ChatSpace space = ChatSpace.builder().name(name).position(position).organizationId(organizationId).build();
        space.setId(UUID.randomUUID());
        space.setCreatedAt(createdAt);
        return space;
    }

    @Nested
    @DisplayName("toEntity: building a new space from a create request")
    class ToEntity {

        @Test
        @DisplayName("The name is stored trimmed in the given organization, without position or creator")
        void request_buildsTrimmedSpaceOfTheOrganization() {
            // Arrange
            ChatSpaceCreateRequest request = new ChatSpaceCreateRequest("  Engineering ", List.of(), null);

            // Act
            ChatSpace space = mapper.toEntity(organizationId, request);

            // Assert
            assertThat(space.getName()).isEqualTo("Engineering");
            assertThat(space.getOrganizationId()).isEqualTo(organizationId);
            assertThat(space.getPosition()).isZero();
            assertThat(space.getCreatedBy()).isNull();
        }
    }

    @Nested
    @DisplayName("updateEntity: applying a rename")
    class UpdateEntity {

        @Test
        @DisplayName("The new name is stored trimmed")
        void request_setsTrimmedName() {
            // Arrange
            ChatSpace space = ChatSpace.builder().name("Old").organizationId(organizationId).build();

            // Act
            mapper.updateEntity(space, new ChatSpaceUpdateRequest(" Design  "));

            // Assert
            assertThat(space.getName()).isEqualTo("Design");
        }
    }

    @Nested
    @DisplayName("toGroupEntity: building a new group of a space")
    class ToGroupEntity {

        @Test
        @DisplayName("The name is stored trimmed in the given space and organization, without position or creator")
        void request_buildsTrimmedGroupOfTheSpace() {
            // Arrange
            UUID spaceId = UUID.randomUUID();

            // Act
            ChatSpaceGroup group = mapper.toGroupEntity(organizationId, spaceId, new ChatSpaceGroupRequest(" Projects "));

            // Assert
            assertThat(group.getName()).isEqualTo("Projects");
            assertThat(group.getSpaceId()).isEqualTo(spaceId);
            assertThat(group.getOrganizationId()).isEqualTo(organizationId);
            assertThat(group.getPosition()).isZero();
            assertThat(group.getCreatedBy()).isNull();
        }
    }

    @Nested
    @DisplayName("updateGroupEntity: applying a group rename")
    class UpdateGroupEntity {

        @Test
        @DisplayName("The new name is stored trimmed")
        void request_setsTrimmedName() {
            // Arrange
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Old").organizationId(organizationId).build();

            // Act
            mapper.updateGroupEntity(group, new ChatSpaceGroupRequest(" Roadmap  "));

            // Assert
            assertThat(group.getName()).isEqualTo("Roadmap");
        }
    }

    @Nested
    @DisplayName("toResponse: mapping one space for its reader")
    class ToResponse {

        @Test
        @DisplayName("Every field of the single space is filled as in a list")
        void space_isMappedWithEveryField() {
            // Arrange
            ChatSpace space = ChatSpace.builder().name("Board").position(3).organizationId(organizationId).build();
            space.setId(UUID.randomUUID());
            space.setCreatedAt(createdAt);
            UUID otherReaderId = UUID.randomUUID();
            when(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, readerId))
                    .thenReturn(List.of(space.getId()));
            when(chatSpaceMemberRepository.findReaderIds(space.getId())).thenReturn(List.of(readerId, otherReaderId));
            when(chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(List.of(space.getId())))
                    .thenReturn(List.of());
            when(chatSpaceOrganizationGroupRepository.findOrganizationGroupsBySpaceIds(List.of(space.getId())))
                    .thenReturn(List.of());

            // Act
            ChatSpaceResponse response = mapper.toResponse(readerId, true, space);

            // Assert
            assertThat(response.id()).isEqualTo(space.getId());
            assertThat(response.name()).isEqualTo("Board");
            assertThat(response.position()).isEqualTo(3);
            assertThat(response.member()).isTrue();
            assertThat(response.memberCount()).isEqualTo(2);
            assertThat(response.groups()).isEmpty();
            assertThat(response.organizationGroups()).isEmpty();
            assertThat(response.createdAt()).isEqualTo(createdAt);
        }
    }
}
