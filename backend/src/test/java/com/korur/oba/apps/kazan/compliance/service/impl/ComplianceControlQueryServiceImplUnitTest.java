package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.mapstruct.factory.Mappers;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins how {@link ComplianceControlQueryServiceImpl#getControl} answers one control with
 * its version and the IDs of its linked requirements.
 *
 * Bigger picture:
 * The edit screen loads this detail and sends its version and requirement IDs back with
 * the update, so the IDs must be the control's whole link set, sorted the way PostgreSQL
 * sorts UUIDs, and never null.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceControlQueryServiceImplUnitTest {

    // The organization of the request.
    private final UUID organizationId = UUID.randomUUID();

    // The control the tests read.
    private final UUID controlId = UUID.randomUUID();

    // Supplies the stored control to the real validator.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Receives the validator's and the service's log lines; nothing is asserted on it.
    @Mock
    private LoggingService loggingService;

    // Only the list reads sort; the single read never touches it.
    @Mock
    private SortResolver sortResolver;

    // Built by hand so the real mapper and validator run.
    private ComplianceControlQueryServiceImpl service;

    // The stored control at version 3, without links unless a test adds them.
    private ComplianceControl control;

    /**
     * Purpose:
     * Builds the service with the generated mapper and the real validator over a mocked
     * repository that holds one control of the organization.
     *
     * Bigger picture:
     * The answer checked here is the one the client gets, from the sort in the service
     * and the field copy in {@link ComplianceControlMapper} together.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceControlQueryServiceImpl(controlRepository, Mappers.getMapper(ComplianceControlMapper.class),
                new ComplianceControlValidator(controlRepository, loggingService), sortResolver, loggingService);
        control = ComplianceControl.builder().id(controlId).organizationId(organizationId).number(7).key("KCTL-7")
                .name("Backups").expected("Restores are tested").weight(10).version(3).build();
        // Lenient because the detail of an already loaded control never reads the repository.
        lenient().when(controlRepository.findByIdAndOrganizationId(controlId, organizationId)).thenReturn(Optional.of(control));
    }

    @Nested
    @DisplayName("Reading one control with its version and linked requirements")
    class GetControl {

        @Test
        @DisplayName("Links of several frameworks are answered with the version and the IDs sorted by their text form, the order PostgreSQL gives UUIDs")
        void linksOfSeveralFrameworks_areAnsweredWithTheVersionAndIdsSortedByText() {
            // Arrange
            // The control is linked to three requirements; Java's signed UUID order would put the ff ID first.
            UUID highId = UUID.fromString("ff000000-0000-4000-8000-000000000001");
            UUID lowId = UUID.fromString("0a000000-0000-4000-8000-000000000002");
            UUID middleId = UUID.fromString("80000000-0000-4000-8000-000000000003");
            control.getRequirements().add(ComplianceRequirement.builder().id(highId).frameworkId(UUID.randomUUID()).build());
            control.getRequirements().add(ComplianceRequirement.builder().id(lowId).frameworkId(UUID.randomUUID()).build());
            control.getRequirements().add(ComplianceRequirement.builder().id(middleId).frameworkId(UUID.randomUUID())
                    .build());

            // Act: the edit screen loads the control.
            ComplianceControlDetailResponse controlDetail = service.getControl(organizationId, controlId);

            // Assert: the version and key are carried, and the IDs are sorted by text.
            assertThat(controlDetail.version()).isEqualTo(3L);
            assertThat(controlDetail.key()).isEqualTo("KCTL-7");
            assertThat(controlDetail.requirementIds()).containsExactly(lowId, middleId, highId);
        }

        @Test
        @DisplayName("A control without links is answered with an empty list, because the update refuses a missing list")
        void controlWithoutLinks_isAnsweredWithAnEmptyList() {
            // Arrange
            // The control has no links (see setUp).

            // Act: the edit screen loads the control.
            ComplianceControlDetailResponse controlDetail = service.getControl(organizationId, controlId);

            // Assert: the requirement and asset lists are empty, not missing.
            assertThat(controlDetail.requirementIds()).isNotNull().isEmpty();
            assertThat(controlDetail.assetIds()).isNotNull().isEmpty();
        }

        @Test
        @DisplayName("A control built without its link sets is still answered with empty lists, never null")
        void controlWithoutLinkSets_isAnsweredWithEmptyLists() {
            // Arrange
            // The control has no requirement set and no asset set at all.
            control.setRequirements(null);
            control.setAssets(null);

            // Act: the edit screen loads the control.
            ComplianceControlDetailResponse controlDetail = service.getControl(organizationId, controlId);

            // Assert: the requirement and asset lists are empty, not null.
            assertThat(controlDetail.requirementIds()).isNotNull().isEmpty();
            assertThat(controlDetail.assetIds()).isNotNull().isEmpty();
        }
    }

    @Nested
    @DisplayName("Shaping the detail of a control a write already holds")
    class ToDetailResponse {

        @Test
        @DisplayName("A loaded control is answered with its IDs sorted by text, matching a fresh read, without a second read")
        void loadedControl_isAnsweredWithIdsSortedByTextWithoutReadingAgain() {
            // Arrange
            // The control a write holds is linked to two requirements, the ff ID added first.
            UUID highId = UUID.fromString("ff000000-0000-4000-8000-000000000004");
            UUID lowId = UUID.fromString("0b000000-0000-4000-8000-000000000005");
            control.getRequirements().add(ComplianceRequirement.builder().id(highId).frameworkId(UUID.randomUUID()).build());
            control.getRequirements().add(ComplianceRequirement.builder().id(lowId).frameworkId(UUID.randomUUID()).build());

            // Act: a control write answers with the control it saved.
            ComplianceControlDetailResponse controlDetail = service.toDetailResponse(control);

            // Assert: the control's identity and version are carried, the IDs are sorted, and no repository was read.
            assertThat(controlDetail.id()).isEqualTo(controlId);
            assertThat(controlDetail.version()).isEqualTo(3L);
            assertThat(controlDetail.requirementIds()).containsExactly(lowId, highId);
            verifyNoInteractions(controlRepository);
        }

        @Test
        @DisplayName("The protected assets are answered sorted by text, the same order as the requirements, so the edit screen can compare an unchanged set")
        void linkedAssets_areAnsweredSortedByText() {
            // Arrange
            // The control protects two assets, the ff ID added first; Java's signed UUID order would keep it first.
            UUID highAssetId = UUID.fromString("ff000000-0000-4000-8000-000000000006");
            UUID lowAssetId = UUID.fromString("0c000000-0000-4000-8000-000000000007");
            control.getAssets().add(ComplianceAsset.builder().id(highAssetId).build());
            control.getAssets().add(ComplianceAsset.builder().id(lowAssetId).build());

            // Act: a control write answers with the control it saved.
            ComplianceControlDetailResponse controlDetail = service.toDetailResponse(control);

            // Assert: the asset IDs are sorted by text.
            assertThat(controlDetail.assetIds()).containsExactly(lowAssetId, highAssetId);
        }
    }

    @Nested
    @DisplayName("Reading controls by ID for another domain")
    class GetEntitiesByIds {

        @Test
        @DisplayName("The controls of the organization among the IDs are returned")
        void ids_returnsControlsOfTheOrganization() {
            // Arrange
            List<UUID> ids = List.of(controlId);
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(control));

            // Act
            List<ComplianceControl> result = service.getEntitiesByIds(organizationId, ids);

            // Assert
            assertThat(result).containsExactly(control);
        }

        @Test
        @DisplayName("No IDs read no controls")
        void noIds_returnsEmptyWithoutQuery() {
            // Act
            List<ComplianceControl> result = service.getEntitiesByIds(organizationId, List.of());

            // Assert
            assertThat(result).isEmpty();
            verifyNoInteractions(controlRepository);
        }
    }

    @Nested
    @DisplayName("Reading control summaries by ID for another domain")
    class GetSummariesByIds {

        @Test
        @DisplayName("No IDs answer an empty map without a repository read")
        void noIds_answersEmptyMapWithoutQuery() {
            // Arrange
            Collection<UUID> noIds = List.of();

            // Act: another domain asks for no controls.
            Map<UUID, ComplianceRequirementControlResponse> summaries = service.getSummariesByIds(organizationId, noIds);

            // Assert
            assertThat(summaries).isEmpty();
            verifyNoInteractions(controlRepository);
        }

        @Test
        @DisplayName("Controls of the organization are answered per ID in the order the repository gives, which is the control number order")
        void controlsOfOrganization_areAnsweredPerIdInRepositoryOrder() {
            // Arrange
            UUID secondId = UUID.randomUUID();
            ComplianceControl second = ComplianceControl.builder().id(secondId).organizationId(organizationId)
                    .number(9).key("KCTL-9").name("Patching").expected("Patched").weight(5).version(1).build();
            List<UUID> ids = List.of(secondId, controlId);
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, ids))
                    .thenReturn(List.of(control, second));

            // Act: another domain asks for two controls.
            Map<UUID, ComplianceRequirementControlResponse> summaries = service.getSummariesByIds(organizationId, ids);

            // Assert: both are keyed by ID, in control number order, with key and name.
            assertThat(summaries.keySet()).containsExactly(controlId, secondId);
            assertThat(summaries.get(controlId).key()).isEqualTo("KCTL-7");
            assertThat(summaries.get(controlId).name()).isEqualTo("Backups");
            assertThat(summaries.get(secondId).key()).isEqualTo("KCTL-9");
            verify(controlRepository).findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, ids);
        }

        @Test
        @DisplayName("An ID the repository does not return, such as a foreign or deleted control, has no summary")
        void unknownId_hasNoSummary() {
            // Arrange
            UUID foreignId = UUID.randomUUID();
            List<UUID> ids = List.of(controlId, foreignId);
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, ids))
                    .thenReturn(List.of(control));

            // Act
            Map<UUID, ComplianceRequirementControlResponse> summaries = service.getSummariesByIds(organizationId, ids);

            // Assert
            assertThat(summaries).containsOnlyKeys(controlId);
        }
    }
}
