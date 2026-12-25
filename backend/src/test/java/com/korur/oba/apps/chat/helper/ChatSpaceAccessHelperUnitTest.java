package com.korur.oba.apps.chat.helper;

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
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
@DisplayName("Chat space access helper")
class ChatSpaceAccessHelperUnitTest {

    private static final Set<OrganizationMemberRole> SPACE_WIDE_ROLES = Set.of(OrganizationMemberRole.OWNER,
            OrganizationMemberRole.ADMIN);

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private ChatSpaceMemberRepository chatSpaceMemberRepository;
    @Mock
    private LoggingService loggingService;

    private ChatSpaceAccessHelper helper;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID spaceId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        helper = new ChatSpaceAccessHelper(organizationMemberQueryService, chatSpaceMemberRepository, loggingService);
    }

    @Nested
    @DisplayName("Finding the owners and admins")
    class FindOwnersAndAdmins {

        @Test
        @DisplayName("The active owners and admins are the people who read every space")
        void ownersAndAdmins_areReturned() {
            // Arrange: the organization has one active owner.
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId, SPACE_WIDE_ROLES))
                    .thenReturn(Set.of(userId));
            // Act: the owners and admins are looked up.
            Set<UUID> ownersAndAdmins = helper.findOwnersAndAdmins(organizationId);
            // Assert: the owner is among them.
            assertThat(ownersAndAdmins).containsExactly(userId);
        }
    }

    @Nested
    @DisplayName("Deciding whether a user may read a space")
    class IsAllowedToReadSpace {

        @Test
        @DisplayName("An owner or admin may read the space without being one of its readers")
        void ownerOrAdmin_mayReadWithoutReaderLookup() {
            // Arrange: the user is an active admin of the organization.
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId, SPACE_WIDE_ROLES))
                    .thenReturn(Set.of(userId));
            // Act: the rule is asked.
            boolean allowed = helper.isAllowedToReadSpace(organizationId, spaceId, userId);
            // Assert: the admin may read it, and the space's readers were not looked up.
            assertThat(allowed).isTrue();
            verify(chatSpaceMemberRepository, never()).existsReader(any(), any());
        }

        @Test
        @DisplayName("A reader of the space may read it")
        void reader_mayRead() {
            // Arrange: the user has no space-wide role but reads the space.
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId, SPACE_WIDE_ROLES))
                    .thenReturn(Set.of());
            when(chatSpaceMemberRepository.existsReader(spaceId, userId)).thenReturn(true);
            // Act: the rule is asked.
            boolean allowed = helper.isAllowedToReadSpace(organizationId, spaceId, userId);
            // Assert: the reader may read it.
            assertThat(allowed).isTrue();
        }

        @Test
        @DisplayName("Someone who is neither an owner, an admin nor a reader may not read the space")
        void outsider_mayNotRead() {
            // Arrange: the user has no space-wide role and does not read the space.
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId, SPACE_WIDE_ROLES))
                    .thenReturn(Set.of(UUID.randomUUID()));
            when(chatSpaceMemberRepository.existsReader(spaceId, userId)).thenReturn(false);
            // Act: the rule is asked.
            boolean allowed = helper.isAllowedToReadSpace(organizationId, spaceId, userId);
            // Assert: the user may not read it.
            assertThat(allowed).isFalse();
        }
    }
}
