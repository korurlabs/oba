package com.korur.oba.apps.kazan.playbook.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapperImpl;
import com.korur.oba.apps.kazan.playbook.repository.PlaybookRepository;
import com.korur.oba.apps.kazan.playbook.validator.PlaybookValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Pins what the playbook query service answers: the keys of the live playbooks of the organization among the IDs
 * asked, one playbook by ID that never leaks another organization's, and the last editor's name on a detail.
 *
 * Bigger picture:
 * Vulnerabilities show and check the playbook they name through these reads, and drills will build on them, so a
 * foreign or deleted playbook must never come back.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading playbooks")
class PlaybookQueryServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the playbook reads, scoped to the organization.
    @Mock
    private PlaybookRepository playbookRepository;

    // Answers the name of the last editor of a detail.
    @Mock
    private UserQueryService userQueryService;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private PlaybookQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        PlaybookValidator validator = new PlaybookValidator(playbookRepository, loggingService);
        service = new PlaybookQueryServiceImpl(playbookRepository, new PlaybookMapperImpl(),
                validator, userQueryService, new SortResolver(loggingService), loggingService);
    }

    @Nested
    @DisplayName("Reading the keys of several playbooks")
    class GetKeysByIds {

        @Test
        @DisplayName("Each live playbook of the organization among the IDs is answered with its key")
        void livePlaybooks_areAnsweredWithTheirKeys() {
            // Arrange: of two IDs asked, only one is a live playbook of the organization.
            UUID livePlaybookId = UUID.randomUUID();
            UUID foreignPlaybookId = UUID.randomUUID();
            Playbook livePlaybook = Playbook.builder().id(livePlaybookId).key("KPBK-03").build();
            when(playbookRepository.findByOrganizationIdAndIdIn(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(livePlaybook));

            // Act: another feature asks the keys of both.
            Map<UUID, String> keys = service.getKeysByIds(organizationId, List.of(livePlaybookId, foreignPlaybookId));

            // Assert: only the live playbook is answered.
            assertThat(keys).containsExactly(Map.entry(livePlaybookId, "KPBK-03"));
        }

        @Test
        @DisplayName("Null entries name no playbook and are not looked up")
        void nullEntries_areNotLookedUp() {
            // Arrange: the IDs hold a real ID and a null left by a vulnerability without a playbook.
            UUID playbookId = UUID.randomUUID();
            List<UUID> playbookIds = new ArrayList<>();
            playbookIds.add(playbookId);
            playbookIds.add(null);
            when(playbookRepository.findByOrganizationIdAndIdIn(organizationId, Set.of(playbookId)))
                    .thenReturn(List.of());

            // Act: another feature asks the keys.
            Map<UUID, String> keys = service.getKeysByIds(organizationId, playbookIds);

            // Assert: only the real ID was looked up, and nothing matched.
            assertThat(keys).isEmpty();
        }

        @Test
        @DisplayName("Without any ID no query runs and the answer is empty")
        void noIds_runNoQuery() {
            // Arrange: the page names no playbook.
            List<UUID> playbookIds = new ArrayList<>();
            playbookIds.add(null);

            // Act: another feature asks the keys.
            Map<UUID, String> keys = service.getKeysByIds(organizationId, playbookIds);

            // Assert: the answer is empty and the database was not asked.
            assertThat(keys).isEmpty();
            verify(playbookRepository, never()).findByOrganizationIdAndIdIn(eq(organizationId), anyCollection());
        }
    }

    @Nested
    @DisplayName("Reading one playbook for another feature")
    class GetEntityById {

        @Test
        @DisplayName("A playbook of the organization is returned as stored")
        void playbookOfTheOrganization_isReturnedAsStored() {
            // Arrange: the organization owns the playbook.
            UUID playbookId = UUID.randomUUID();
            Playbook storedPlaybook = Playbook.builder().id(playbookId).build();
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                    .thenReturn(Optional.of(storedPlaybook));

            // Act: another feature reads the playbook.
            Playbook foundPlaybook = service.getEntityById(organizationId, playbookId);

            // Assert: the stored playbook comes back.
            assertThat(foundPlaybook).isSameAs(storedPlaybook);
        }

        @Test
        @DisplayName("A playbook the organization does not own reads as missing")
        void playbookOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no live playbook with the ID.
            UUID playbookId = UUID.randomUUID();
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the read answers not found.
            assertThatThrownBy(() -> service.getEntityById(organizationId, playbookId))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Building the detail of a playbook")
    class ToDetailResponse {

        @Test
        @DisplayName("The detail names the last editor the identity domain finds")
        void foundEditor_isNamedOnTheDetail() {
            // Arrange: the playbook was last saved by a member who still exists.
            UUID editorId = UUID.randomUUID();
            User editor = User.builder()
                    .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build())
                    .build();
            editor.setId(editorId);
            Playbook playbook = Playbook.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .key("KPBK-01").title("Restore").updatedById(editorId).build();
            when(userQueryService.getUserEntitiesByIds(List.of(editorId))).thenReturn(List.of(editor));

            // Act: the detail is built.
            PlaybookDetailResponse detail = service.toDetailResponse(playbook);

            // Assert: the editor's names are shown.
            assertThat(detail.updatedById()).isEqualTo(editorId);
            assertThat(detail.updatedByFirstName()).isEqualTo("Ada");
            assertThat(detail.updatedByLastName()).isEqualTo("Lovelace");
        }

        @Test
        @DisplayName("Without a last editor no user is looked up and the detail shows no name")
        void deletedEditor_isNotLookedUp() {
            // Arrange: the editor was deleted, which cleared the stored ID.
            Playbook playbook = Playbook.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .key("KPBK-01").title("Restore").build();

            // Act: the detail is built.
            PlaybookDetailResponse detail = service.toDetailResponse(playbook);

            // Assert: no name is shown and the identity domain was not asked.
            assertThat(detail.updatedByFirstName()).isNull();
            assertThat(detail.updatedByLastName()).isNull();
            verify(userQueryService, never()).getUserEntitiesByIds(anyList());
        }
    }
}
