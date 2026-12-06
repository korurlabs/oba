package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;

// 2. Third-party
import org.mapstruct.factory.Mappers;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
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

    // Receives the validator's log lines; nothing is asserted on it.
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
                new ComplianceControlValidator(controlRepository, loggingService), sortResolver);
        control = ComplianceControl.builder().id(controlId).organizationId(organizationId).number(7).key("KCTL-7")
                .name("Backups").expected("Restores are tested").weight(10).version(3).build();
        // Lenient because the detail of an already loaded control never reads the repository.
        lenient().when(controlRepository.findByIdAndOrganizationId(controlId, organizationId)).thenReturn(Optional.of(control));
    }

    /**
     * Purpose:
     * Checks that the detail carries the version and the IDs of links of several frameworks,
     * sorted by their text form.
     *
     * Bigger picture:
     * The text order is the order PostgreSQL gives UUIDs; Java's signed UUID order would put
     * the ff... ID first, so this case catches a switch to it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void getControl_linksOfSeveralFrameworks_answersTheVersionAndTheIdsSortedByText() {
        UUID high = UUID.fromString("ff000000-0000-4000-8000-000000000001");
        UUID low = UUID.fromString("0a000000-0000-4000-8000-000000000002");
        UUID middle = UUID.fromString("80000000-0000-4000-8000-000000000003");
        control.getRequirements().add(ComplianceRequirement.builder().id(high).frameworkId(UUID.randomUUID()).build());
        control.getRequirements().add(ComplianceRequirement.builder().id(low).frameworkId(UUID.randomUUID()).build());
        control.getRequirements().add(ComplianceRequirement.builder().id(middle).frameworkId(UUID.randomUUID())
                .build());

        ComplianceControlDetailResponse response = service.getControl(organizationId, controlId);

        assertThat(response.version()).isEqualTo(3L);
        assertThat(response.key()).isEqualTo("KCTL-7");
        assertThat(response.requirementIds()).containsExactly(low, middle, high);
    }

    /**
     * Purpose:
     * Checks that a control without links answers an empty list.
     *
     * Bigger picture:
     * A client sends the list back as is, and the update refuses a missing list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void getControl_noLinks_answersAnEmptyList() {
        ComplianceControlDetailResponse response = service.getControl(organizationId, controlId);

        assertThat(response.requirementIds()).isNotNull().isEmpty();
        assertThat(response.assetIds()).isNotNull().isEmpty();
    }

    /**
     * Purpose:
     * Checks that a control whose link sets are missing answers empty lists, never null.
     *
     * Bigger picture:
     * The answer must stay a list even for a control built without its set.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void getControl_missingLinkSet_answersAnEmptyList() {
        control.setRequirements(null);
        control.setAssets(null);

        ComplianceControlDetailResponse response = service.getControl(organizationId, controlId);

        assertThat(response.requirementIds()).isNotNull().isEmpty();
        assertThat(response.assetIds()).isNotNull().isEmpty();
    }

    /**
     * Purpose:
     * Checks that the detail of a control a write already holds is shaped from that control,
     * with the IDs sorted by text, without a second read.
     *
     * Bigger picture:
     * Every control write answers through this method, so its answer must match
     * {@link ComplianceControlQueryServiceImpl#getControl} for the same control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toDetailResponse_loadedControl_answersTheIdsSortedByTextWithoutReading() {
        UUID high = UUID.fromString("ff000000-0000-4000-8000-000000000004");
        UUID low = UUID.fromString("0b000000-0000-4000-8000-000000000005");
        control.getRequirements().add(ComplianceRequirement.builder().id(high).frameworkId(UUID.randomUUID()).build());
        control.getRequirements().add(ComplianceRequirement.builder().id(low).frameworkId(UUID.randomUUID()).build());

        ComplianceControlDetailResponse response = service.toDetailResponse(control);

        assertThat(response.id()).isEqualTo(controlId);
        assertThat(response.version()).isEqualTo(3L);
        assertThat(response.requirementIds()).containsExactly(low, high);
        verifyNoInteractions(controlRepository);
    }

    /**
     * Purpose:
     * Checks that the asset IDs of the detail are sorted by their text form, the same order
     * as the requirement IDs.
     *
     * Bigger picture:
     * The edit screen sends the asset list back as the full set; a stable order lets it
     * compare an unchanged set as an unchanged list. Java's signed UUID order would put
     * the "ff" ID first, so the test catches a sort by {@link UUID#compareTo}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toDetailResponse_linkedAssets_answersTheAssetIdsSortedByText() {
        UUID high = UUID.fromString("ff000000-0000-4000-8000-000000000006");
        UUID low = UUID.fromString("0c000000-0000-4000-8000-000000000007");
        control.getAssets().add(ComplianceAsset.builder().id(high).build());
        control.getAssets().add(ComplianceAsset.builder().id(low).build());

        ComplianceControlDetailResponse response = service.toDetailResponse(control);

        assertThat(response.assetIds()).containsExactly(low, high);
    }
}
