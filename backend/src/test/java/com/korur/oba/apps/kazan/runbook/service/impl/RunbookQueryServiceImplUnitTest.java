package com.korur.oba.apps.kazan.runbook.service.impl;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookDetailResponse;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.mapper.RunbookMapperImpl;
import com.korur.oba.apps.kazan.runbook.repository.RunbookRepository;
import com.korur.oba.apps.kazan.runbook.validator.RunbookValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Pins what the runbook query service answers: the keys of the live runbooks of the organization among the IDs
 * asked, one runbook by ID that never leaks another organization's, and the last editor's name on a detail.
 *
 * Bigger picture:
 * Vulnerabilities and drill tickets show and check the runbook they name through these reads, so a
 * foreign or deleted runbook must never come back.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading runbooks")
class RunbookQueryServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the runbook reads, scoped to the organization.
    @Mock
    private RunbookRepository runbookRepository;

    // Answers the name of the last editor of a detail.
    @Mock
    private UserQueryService userQueryService;

    // Answers which controls are controls of the organization, and their summaries.
    @Mock
    private ComplianceControlQueryService controlQueryService;

    // Answers which assets may be linked, and their summaries.
    @Mock
    private ComplianceAssetQueryService assetQueryService;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private RunbookQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        RunbookValidator validator = new RunbookValidator(runbookRepository, loggingService);
        service = new RunbookQueryServiceImpl(runbookRepository, new RunbookMapperImpl(),
                validator, userQueryService, controlQueryService, assetQueryService, new SortResolver(loggingService),
                loggingService);
    }

    @Nested
    @DisplayName("Reading the keys of several runbooks")
    class GetKeysByIds {

        @Test
        @DisplayName("Each live runbook of the organization among the IDs is answered with its key")
        void liveRunbooks_areAnsweredWithTheirKeys() {
            // Arrange: of two IDs asked, only one is a live runbook of the organization.
            UUID liveRunbookId = UUID.randomUUID();
            UUID foreignRunbookId = UUID.randomUUID();
            Runbook liveRunbook = Runbook.builder().id(liveRunbookId).key("KRBK-03").build();
            when(runbookRepository.findByOrganizationIdAndIdIn(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(liveRunbook));

            // Act: another feature asks the keys of both.
            Map<UUID, String> keys = service.getKeysByIds(organizationId, List.of(liveRunbookId, foreignRunbookId));

            // Assert: only the live runbook is answered.
            assertThat(keys).containsExactly(Map.entry(liveRunbookId, "KRBK-03"));
        }

        @Test
        @DisplayName("Null entries name no runbook and are not looked up")
        void nullEntries_areNotLookedUp() {
            // Arrange: the IDs hold a real ID and a null left by a vulnerability without a runbook.
            UUID runbookId = UUID.randomUUID();
            List<UUID> runbookIds = new ArrayList<>();
            runbookIds.add(runbookId);
            runbookIds.add(null);
            when(runbookRepository.findByOrganizationIdAndIdIn(organizationId, Set.of(runbookId)))
                    .thenReturn(List.of());

            // Act: another feature asks the keys.
            Map<UUID, String> keys = service.getKeysByIds(organizationId, runbookIds);

            // Assert: only the real ID was looked up, and nothing matched.
            assertThat(keys).isEmpty();
        }

        @Test
        @DisplayName("Without any ID no query runs and the answer is empty")
        void noIds_runNoQuery() {
            // Arrange: the page names no runbook.
            List<UUID> runbookIds = new ArrayList<>();
            runbookIds.add(null);

            // Act: another feature asks the keys.
            Map<UUID, String> keys = service.getKeysByIds(organizationId, runbookIds);

            // Assert: the answer is empty and the database was not asked.
            assertThat(keys).isEmpty();
            verify(runbookRepository, never()).findByOrganizationIdAndIdIn(eq(organizationId), anyCollection());
        }
    }

    @Nested
    @DisplayName("Reading several runbooks for another feature")
    class GetEntitiesByIds {

        @Test
        @DisplayName("Each live runbook of the organization among the IDs is answered under its ID, with one query")
        void liveRunbooks_areAnsweredById() {
            // Arrange: of two IDs asked, only one is a live runbook of the organization.
            UUID liveRunbookId = UUID.randomUUID();
            UUID deletedRunbookId = UUID.randomUUID();
            Runbook liveRunbook = Runbook.builder().id(liveRunbookId).key("KRBK-03").build();
            when(runbookRepository.findByOrganizationIdAndIdIn(organizationId, Set.of(liveRunbookId, deletedRunbookId)))
                    .thenReturn(List.of(liveRunbook));

            // Act: another feature asks for both.
            Map<UUID, Runbook> runbooks = service.getEntitiesByIds(organizationId,
                    List.of(liveRunbookId, deletedRunbookId));

            // Assert: only the live runbook is answered; the deleted one is missing, not an error.
            assertThat(runbooks).containsExactly(Map.entry(liveRunbookId, liveRunbook));
        }

        @Test
        @DisplayName("Without any ID no query runs and the answer is empty")
        void noIds_runNoQuery() {
            // Arrange: the caller names no runbook.
            List<UUID> runbookIds = new ArrayList<>();
            runbookIds.add(null);

            // Act: another feature asks for the runbooks.
            Map<UUID, Runbook> runbooks = service.getEntitiesByIds(organizationId, runbookIds);

            // Assert: the answer is empty and the database was not asked.
            assertThat(runbooks).isEmpty();
            verify(runbookRepository, never()).findByOrganizationIdAndIdIn(eq(organizationId), anyCollection());
        }
    }

    @Nested
    @DisplayName("Reading one runbook for another feature")
    class GetEntityById {

        @Test
        @DisplayName("A runbook of the organization is returned as stored")
        void runbookOfTheOrganization_isReturnedAsStored() {
            // Arrange: the organization owns the runbook.
            UUID runbookId = UUID.randomUUID();
            Runbook storedRunbook = Runbook.builder().id(runbookId).build();
            when(runbookRepository.findByIdAndOrganizationId(runbookId, organizationId))
                    .thenReturn(Optional.of(storedRunbook));

            // Act: another feature reads the runbook.
            Runbook foundRunbook = service.getEntityById(organizationId, runbookId);

            // Assert: the stored runbook comes back.
            assertThat(foundRunbook).isSameAs(storedRunbook);
        }

        @Test
        @DisplayName("A runbook the organization does not own reads as missing")
        void runbookOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no live runbook with the ID.
            UUID runbookId = UUID.randomUUID();
            when(runbookRepository.findByIdAndOrganizationId(runbookId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the read answers not found.
            assertThatThrownBy(() -> service.getEntityById(organizationId, runbookId))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Building the detail of a runbook")
    class ToDetailResponse {

        @Test
        @DisplayName("The detail names the last editor the identity domain finds")
        void foundEditor_isNamedOnTheDetail() {
            // Arrange: the runbook was last saved by a member who still exists.
            UUID editorId = UUID.randomUUID();
            User editor = User.builder()
                    .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build())
                    .build();
            editor.setId(editorId);
            Runbook runbook = Runbook.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .key("KRBK-01").title("Restore").updatedById(editorId).build();
            when(userQueryService.getUserEntitiesByIds(List.of(editorId))).thenReturn(List.of(editor));

            // Act: the detail is built.
            RunbookDetailResponse detail = service.toDetailResponse(runbook);

            // Assert: the editor's names are shown.
            assertThat(detail.updatedById()).isEqualTo(editorId);
            assertThat(detail.updatedByFirstName()).isEqualTo("Ada");
            assertThat(detail.updatedByLastName()).isEqualTo("Lovelace");
        }

        @Test
        @DisplayName("Without a last editor no user is looked up and the detail shows no name")
        void deletedEditor_isNotLookedUp() {
            // Arrange: the editor was deleted, which cleared the stored ID.
            Runbook runbook = Runbook.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .key("KRBK-01").title("Restore").build();

            // Act: the detail is built.
            RunbookDetailResponse detail = service.toDetailResponse(runbook);

            // Assert: no name is shown and the identity domain was not asked.
            assertThat(detail.updatedByFirstName()).isNull();
            assertThat(detail.updatedByLastName()).isNull();
            verify(userQueryService, never()).getUserEntitiesByIds(anyList());
        }

        /**
         * The detail shows the linked controls and assets as the compliance domain summarises them.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("The detail shows the controls the runbook implements and the assets it acts on, "
                + "each read in one call")
        void linkedControlsAndAssets_areShownFromOneReadEach() {
            // Arrange: the runbook links one control and one asset, and the compliance domain summarises them.
            ComplianceControl control = ComplianceControl.builder().id(UUID.randomUUID()).build();
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            Runbook runbook = Runbook.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .key("KRBK-01").title("Restore").build();
            runbook.getControls().add(control);
            runbook.getAssets().add(asset);
            ComplianceRequirementControlResponse controlSummary = new ComplianceRequirementControlResponse(
                    control.getId(), "KCTL-13", "Immutable backups", ComplianceControlOutcome.PASS);
            ComplianceAssetSummaryResponse assetSummary = new ComplianceAssetSummaryResponse(asset.getId(),
                    "KAST-03", "Production database", ComplianceAssetLevel.HIGH);
            Map<UUID, ComplianceRequirementControlResponse> controlSummaries = new LinkedHashMap<>();
            controlSummaries.put(control.getId(), controlSummary);
            Map<UUID, ComplianceAssetSummaryResponse> assetSummaries = new LinkedHashMap<>();
            assetSummaries.put(asset.getId(), assetSummary);
            when(controlQueryService.getSummariesByIds(organizationId, List.of(control.getId())))
                    .thenReturn(controlSummaries);
            when(assetQueryService.getAssetSummariesByIds(organizationId, List.of(asset.getId())))
                    .thenReturn(assetSummaries);

            // Act: the detail is built.
            RunbookDetailResponse detail = service.toDetailResponse(runbook);

            // Assert: the control and the asset are shown with their key and name.
            assertThat(detail.controls()).containsExactly(controlSummary);
            assertThat(detail.assets()).containsExactly(assetSummary);
        }
    }

    @Nested
    @DisplayName("Reading the assets several runbooks act on")
    class ListAssetIdsByRunbookIds {

        /**
         * The assets of the runbooks are read in one query, scoped to the organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("The assets of the runbooks are read in one query of the organization")
        void runbooks_haveTheirAssetsReadInOneQuery() {
            // Arrange: two runbooks of the organization act on one asset.
            List<UUID> runbookIds = List.of(UUID.randomUUID(), UUID.randomUUID());
            UUID assetId = UUID.randomUUID();
            when(runbookRepository.findAssetIdsByRunbookIds(organizationId, runbookIds)).thenReturn(List.of(assetId));

            // Act: the assets are read.
            List<UUID> assetIds = service.listAssetIdsByRunbookIds(organizationId, runbookIds);

            // Assert: the asset is answered.
            assertThat(assetIds).containsExactly(assetId);
        }

        /**
         * Without runbooks there is nothing to read and no query runs.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("Without runbooks no query runs and no asset is answered")
        void noRunbooks_runNoQuery() {
            // Arrange: no runbook is named.
            List<UUID> runbookIds = new ArrayList<>();

            // Act: the assets are read.
            List<UUID> assetIds = service.listAssetIdsByRunbookIds(organizationId, runbookIds);

            // Assert: nothing is answered and the repository was not asked.
            assertThat(assetIds).isEmpty();
            verify(runbookRepository, never()).findAssetIdsByRunbookIds(eq(organizationId), anyCollection());
        }
    }
}
