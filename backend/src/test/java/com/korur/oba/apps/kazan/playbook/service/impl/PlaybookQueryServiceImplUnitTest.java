package com.korur.oba.apps.kazan.playbook.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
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
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookQueryRequest;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookListResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookRunbookResponse;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.entity.PlaybookRunbook;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapperImpl;
import com.korur.oba.apps.kazan.playbook.repository.PlaybookRepository;
import com.korur.oba.apps.kazan.playbook.validator.PlaybookValidator;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Pins what the playbook query service answers: the list with runbook counts, one playbook with the key and title
 * of each entry's runbook and its last editor, the keys of live playbooks among some IDs, and the playbooks that
 * use a runbook.
 *
 * Bigger picture:
 * The agent and the playbook screens read a playbook through these methods, and the runbook domain refuses a delete
 * from the keys answered here, so a foreign or deleted playbook must never come back.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading playbooks")
class PlaybookQueryServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The playbook a single read asks for.
    private final UUID playbookId = UUID.randomUUID();

    // Answers the playbook reads, scoped to the organization.
    @Mock
    private PlaybookRepository playbookRepository;

    // Answers the runbook of each entry.
    @Mock
    private RunbookQueryService runbookQueryService;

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
        PlaybookValidator validator = new PlaybookValidator(playbookRepository, runbookQueryService, loggingService);
        service = new PlaybookQueryServiceImpl(playbookRepository, new PlaybookMapperImpl(), validator,
                runbookQueryService, userQueryService, new SortResolver(loggingService), loggingService);
    }

    private Playbook aPlaybookWithOneEntry(UUID runbookId, UUID editorId) {
        Playbook playbook = Playbook.builder().id(playbookId).organizationId(organizationId).number(2)
                .key("KPBK-02").title("Outage").updatedById(editorId).version(4).build();
        PlaybookRunbook entry = PlaybookRunbook.builder().id(UUID.randomUUID()).runbookId(runbookId).position(0)
                .condition("If the database is down").playbook(playbook).build();
        playbook.getRunbooks().add(entry);
        return playbook;
    }

    private void stubLiveRunbook(UUID runbookId) {
        Runbook runbook = Runbook.builder().id(runbookId).key("KRBK-05").title("Fail over").build();
        when(runbookQueryService.getEntitiesByIds(organizationId, List.of(runbookId)))
                .thenReturn(Map.of(runbookId, runbook));
    }

    @Nested
    @DisplayName("Listing the playbooks")
    class ListPlaybooks {

        @Test
        @DisplayName("Every matching playbook is listed in order with how many runbooks it combines")
        void matchingPlaybooks_areListedWithTheirRunbookCount() {
            // Arrange: the organization has one playbook with one entry.
            Playbook playbook = aPlaybookWithOneEntry(UUID.randomUUID(), null);
            when(playbookRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(playbook));

            // Act: the list is asked for without filters.
            List<PlaybookListResponse> list = service.listPlaybooks(organizationId, new PlaybookQueryRequest());

            // Assert: the playbook is listed with its key and one runbook.
            assertThat(list).extracting(PlaybookListResponse::key, PlaybookListResponse::runbookCount)
                    .containsExactly(tuple("KPBK-02", 1));
        }
    }

    @Nested
    @DisplayName("Reading one playbook")
    class GetPlaybook {

        @Test
        @DisplayName("A playbook the organization does not have is answered with 404")
        void missingPlaybook_isNotFound() {
            // Arrange: the organization has no live playbook with the ID.
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the read is refused and no runbook is read.
            assertThatThrownBy(() -> service.getPlaybook(organizationId, playbookId))
                    .isInstanceOf(NotFoundException.class);
            verify(runbookQueryService, never()).getEntitiesByIds(any(UUID.class), anyCollection());
        }

        @Test
        @DisplayName("A live playbook is answered with its entries and version")
        void livePlaybook_isAnsweredWithItsEntries() {
            // Arrange: the playbook runs one live runbook.
            UUID runbookId = UUID.randomUUID();
            Playbook playbook = aPlaybookWithOneEntry(runbookId, null);
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                    .thenReturn(Optional.of(playbook));
            stubLiveRunbook(runbookId);

            // Act: the playbook is read.
            PlaybookDetailResponse detail = service.getPlaybook(organizationId, playbookId);

            // Assert: the detail carries the entry and the version.
            assertThat(detail.key()).isEqualTo("KPBK-02");
            assertThat(detail.version()).isEqualTo(4);
            assertThat(detail.runbooks()).extracting(PlaybookRunbookResponse::runbookKey).containsExactly("KRBK-05");
        }
    }

    @Nested
    @DisplayName("Building the detail of a playbook")
    class ToDetailResponse {

        @Test
        @DisplayName("Each entry carries its runbook's key and title, and the editor's name is shown")
        void detail_carriesRunbookKeyTitleAndEditor() {
            // Arrange: the playbook runs one runbook and was last saved by a known member.
            UUID runbookId = UUID.randomUUID();
            UUID editorId = UUID.randomUUID();
            Playbook playbook = aPlaybookWithOneEntry(runbookId, editorId);
            stubLiveRunbook(runbookId);
            User editor = User.builder().id(editorId)
                    .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
            when(userQueryService.getUserEntitiesByIds(anyList())).thenReturn(List.of(editor));

            // Act: the detail is built.
            PlaybookDetailResponse detail = service.toDetailResponse(playbook);

            // Assert: the entry and the editor are shown.
            assertThat(detail.runbooks())
                    .extracting(PlaybookRunbookResponse::runbookId, PlaybookRunbookResponse::runbookKey,
                            PlaybookRunbookResponse::runbookTitle, PlaybookRunbookResponse::condition)
                    .containsExactly(tuple(runbookId, "KRBK-05", "Fail over", "If the database is down"));
            assertThat(detail.updatedByFirstName()).isEqualTo("Ada");
            assertThat(detail.updatedByLastName()).isEqualTo("Lovelace");
        }

        @Test
        @DisplayName("A playbook whose editor was deleted shows no name and asks the identity domain nothing")
        void deletedEditor_showsNoName() {
            // Arrange: the editor ID was cleared when the user was deleted.
            UUID runbookId = UUID.randomUUID();
            Playbook playbook = aPlaybookWithOneEntry(runbookId, null);
            stubLiveRunbook(runbookId);

            // Act: the detail is built.
            PlaybookDetailResponse detail = service.toDetailResponse(playbook);

            // Assert: no editor is shown.
            assertThat(detail.updatedById()).isNull();
            assertThat(detail.updatedByFirstName()).isNull();
            verify(userQueryService, never()).getUserEntitiesByIds(anyList());
        }

        @Test
        @DisplayName("The runbooks of all entries are read in one call and shown in the playbook's order")
        void severalEntries_readTheirRunbooksOnce() {
            // Arrange: the playbook runs a second runbook after the first.
            UUID firstRunbookId = UUID.randomUUID();
            UUID secondRunbookId = UUID.randomUUID();
            Playbook playbook = aPlaybookWithOneEntry(firstRunbookId, null);
            playbook.getRunbooks().add(PlaybookRunbook.builder().id(UUID.randomUUID()).runbookId(secondRunbookId)
                    .position(1).condition("If the pods crash-loop").playbook(playbook).build());
            Runbook first = Runbook.builder().id(firstRunbookId).key("KRBK-05").title("Fail over").build();
            Runbook second = Runbook.builder().id(secondRunbookId).key("KRBK-02").title("Restart").build();
            when(runbookQueryService.getEntitiesByIds(organizationId, List.of(firstRunbookId, secondRunbookId)))
                    .thenReturn(Map.of(firstRunbookId, first, secondRunbookId, second));

            // Act: the detail is built.
            PlaybookDetailResponse detail = service.toDetailResponse(playbook);

            // Assert: both entries are shown in order, and the runbooks were read with one call.
            assertThat(detail.runbooks()).extracting(PlaybookRunbookResponse::runbookKey)
                    .containsExactly("KRBK-05", "KRBK-02");
            verify(runbookQueryService).getEntitiesByIds(organizationId, List.of(firstRunbookId, secondRunbookId));
        }

        @Test
        @DisplayName("An entry whose runbook was deleted since is left out instead of failing the read")
        void deletedRunbook_isSkipped() {
            // Arrange: the entry's runbook is no longer a live runbook of the organization.
            UUID runbookId = UUID.randomUUID();
            Playbook playbook = aPlaybookWithOneEntry(runbookId, null);
            when(runbookQueryService.getEntitiesByIds(organizationId, List.of(runbookId))).thenReturn(Map.of());

            // Act: the detail is built.
            PlaybookDetailResponse detail = service.toDetailResponse(playbook);

            // Assert: the detail is answered without the entry.
            assertThat(detail.key()).isEqualTo("KPBK-02");
            assertThat(detail.runbooks()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Reading the keys of several playbooks")
    class GetKeysByIds {

        @Test
        @DisplayName("Each live playbook of the organization among the IDs is answered with its key")
        void livePlaybooks_areAnsweredWithTheirKeys() {
            // Arrange: of two IDs asked, only one is a live playbook of the organization.
            UUID livePlaybookId = UUID.randomUUID();
            Playbook livePlaybook = Playbook.builder().id(livePlaybookId).key("KPBK-03").build();
            when(playbookRepository.findByOrganizationIdAndIdIn(any(UUID.class), anyCollection()))
                    .thenReturn(List.of(livePlaybook));

            // Act: another feature asks the keys of both.
            Map<UUID, String> keys = service.getKeysByIds(organizationId, List.of(livePlaybookId, UUID.randomUUID()));

            // Assert: only the live playbook is answered.
            assertThat(keys).containsExactly(Map.entry(livePlaybookId, "KPBK-03"));
        }

        @Test
        @DisplayName("Null entries are skipped, and without any real ID no query runs")
        void onlyNullEntries_runNoQuery() {
            // Arrange: the page names no playbook.
            List<UUID> playbookIds = new ArrayList<>();
            playbookIds.add(null);

            // Act: another feature asks the keys.
            Map<UUID, String> keys = service.getKeysByIds(organizationId, playbookIds);

            // Assert: nothing is answered and nothing is read.
            assertThat(keys).isEmpty();
            verify(playbookRepository, never()).findByOrganizationIdAndIdIn(any(UUID.class), anyCollection());
        }

        @Test
        @DisplayName("Only the real IDs are looked up")
        void realIds_areLookedUp() {
            // Arrange: the IDs hold a real ID and a null.
            UUID realPlaybookId = UUID.randomUUID();
            List<UUID> playbookIds = new ArrayList<>();
            playbookIds.add(realPlaybookId);
            playbookIds.add(null);
            when(playbookRepository.findByOrganizationIdAndIdIn(organizationId, Set.of(realPlaybookId)))
                    .thenReturn(List.of());

            // Act: another feature asks the keys.
            Map<UUID, String> keys = service.getKeysByIds(organizationId, playbookIds);

            // Assert: the real ID matched nothing.
            assertThat(keys).isEmpty();
        }
    }

    @Nested
    @DisplayName("Reading several playbooks")
    class GetEntitiesByIds {

        @Test
        @DisplayName("Each live playbook of the organization among the IDs is answered under its ID")
        void livePlaybooks_areAnsweredById() {
            // Arrange: of two IDs asked, only one is a live playbook of the organization.
            UUID foreignPlaybookId = UUID.randomUUID();
            Playbook playbook = aPlaybookWithOneEntry(UUID.randomUUID(), null);
            when(playbookRepository.findByOrganizationIdAndIdIn(organizationId, Set.of(playbookId, foreignPlaybookId)))
                    .thenReturn(List.of(playbook));

            // Act: the ticket domain asks for both.
            Map<UUID, Playbook> playbooks = service.getEntitiesByIds(organizationId,
                    List.of(playbookId, foreignPlaybookId));

            // Assert: only the live playbook is answered.
            assertThat(playbooks).containsExactly(Map.entry(playbookId, playbook));
        }

        @Test
        @DisplayName("Without any real ID no query runs")
        void noIds_runNoQuery() {
            // Act: the ticket domain asks with no playbook named.
            Map<UUID, Playbook> playbooks = service.getEntitiesByIds(organizationId, List.of());

            // Assert: nothing is answered and nothing is read.
            assertThat(playbooks).isEmpty();
            verify(playbookRepository, never()).findByOrganizationIdAndIdIn(any(UUID.class), anyCollection());
        }
    }

    @Nested
    @DisplayName("Listing the playbooks that use a runbook")
    class ListKeysByRunbookId {

        @Test
        @DisplayName("The keys of the live playbooks that list the runbook are answered in number order")
        void playbooksUsingTheRunbook_areAnswered() {
            // Arrange: two playbooks list the runbook.
            UUID runbookId = UUID.randomUUID();
            when(playbookRepository.findKeysByOrganizationIdAndRunbookId(organizationId, runbookId))
                    .thenReturn(List.of("KPBK-01", "KPBK-04"));

            // Act: the runbook domain asks before a delete.
            List<String> keys = service.listKeysByRunbookId(organizationId, runbookId);

            // Assert: both keys come back in order.
            assertThat(keys).containsExactly("KPBK-01", "KPBK-04");
        }
    }
}
