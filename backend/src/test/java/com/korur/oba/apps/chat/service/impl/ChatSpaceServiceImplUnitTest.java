package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceOrganizationGroup;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.service.OrganizationGroupQueryService;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

@ExtendWith(MockitoExtension.class)
class ChatSpaceServiceImplUnitTest {

    @Mock
    private ChatSpaceRepository chatSpaceRepository;
    @Mock
    private ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;
    @Mock
    private OrganizationQueryService organizationQueryService;
    @Mock
    private OrganizationGroupQueryService organizationGroupQueryService;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ChatSpaceServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();

    // Saving a space gives it an id, as the database does.
    @BeforeEach
    void setUp() {
        lenient().when(chatSpaceRepository.save(any(ChatSpace.class))).thenAnswer(invocation -> {
            ChatSpace saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });
    }

    private void givenOrganizationNamed(String name) {
        Organization organization = Organization.builder().name(name).build();
        organization.setId(organizationId);
        when(organizationQueryService.getOrganizationEntityById(organizationId)).thenReturn(organization);
    }

    private ChatSpace savedSpace() {
        ArgumentCaptor<ChatSpace> saved = ArgumentCaptor.forClass(ChatSpace.class);
        verify(chatSpaceRepository).save(saved.capture());
        return saved.getValue();
    }

    @Nested
    @DisplayName("findOrCreateDefaultSpace: finding the space a general channel goes into")
    class FindOrCreateDefaultSpace {

        @Test
        @DisplayName("An organization with a live space keeps using its first one and nothing is created")
        void organizationWithSpace_returnsItsFirstSpace() {
            // Arrange
            ChatSpace first = ChatSpace.builder().name("Team").organizationId(organizationId).build();
            first.setId(UUID.randomUUID());
            when(chatSpaceRepository.findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(organizationId))
                    .thenReturn(Optional.of(first));

            // Act
            UUID spaceId = service.findOrCreateDefaultSpace(organizationId);

            // Assert
            assertThat(spaceId).isEqualTo(first.getId());
            verify(chatSpaceRepository, never()).save(any());
            verifyNoInteractions(chatSpaceOrganizationGroupRepository, organizationGroupQueryService);
        }

        @Test
        @DisplayName("An organization without a space gets one named after it with its Everyone group assigned")
        void organizationWithoutSpace_createsItWithEveryone() {
            // Arrange
            UUID everyoneGroupId = UUID.randomUUID();
            givenOrganizationNamed("Korur");
            when(chatSpaceRepository.findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(organizationId))
                    .thenReturn(Optional.empty());
            when(organizationGroupQueryService.findEveryoneGroupId(organizationId))
                    .thenReturn(Optional.of(everyoneGroupId));

            // Act
            UUID spaceId = service.findOrCreateDefaultSpace(organizationId);

            // Assert
            ChatSpace space = savedSpace();
            assertThat(spaceId).isEqualTo(space.getId());
            assertThat(space.getName()).isEqualTo("Korur");
            assertThat(space.getPosition()).isZero();
            assertThat(space.getOrganizationId()).isEqualTo(organizationId);
            assertThat(space.getCreatedBy()).isNull();
            ArgumentCaptor<ChatSpaceOrganizationGroup> link = ArgumentCaptor.forClass(ChatSpaceOrganizationGroup.class);
            verify(chatSpaceOrganizationGroupRepository).save(link.capture());
            assertThat(link.getValue().getSpaceId()).isEqualTo(spaceId);
            assertThat(link.getValue().getGroupId()).isEqualTo(everyoneGroupId);
        }

        @Test
        @DisplayName("A name longer than a space name is cut to 80 characters, as the backfill cuts it")
        void longOrganizationName_isCutToEightyCharacters() {
            // Arrange
            givenOrganizationNamed("🚀".repeat(100));
            when(chatSpaceRepository.findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(organizationId))
                    .thenReturn(Optional.empty());
            when(organizationGroupQueryService.findEveryoneGroupId(organizationId)).thenReturn(Optional.empty());

            // Act
            service.findOrCreateDefaultSpace(organizationId);

            // Assert
            assertThat(savedSpace().getName()).isEqualTo("🚀".repeat(80));
        }

        @Test
        @DisplayName("An organization without a live Everyone group gets the space without a group")
        void organizationWithoutEveryone_createsTheSpaceWithoutGroup() {
            // Arrange
            givenOrganizationNamed("Korur");
            when(chatSpaceRepository.findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(organizationId))
                    .thenReturn(Optional.empty());
            when(organizationGroupQueryService.findEveryoneGroupId(organizationId)).thenReturn(Optional.empty());

            // Act
            UUID spaceId = service.findOrCreateDefaultSpace(organizationId);

            // Assert
            assertThat(spaceId).isEqualTo(savedSpace().getId());
            verifyNoInteractions(chatSpaceOrganizationGroupRepository);
        }
    }
}
