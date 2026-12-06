package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * Purpose:
 * Pins how {@link ComplianceControlMapper} turns a control into its
 * {@link ComplianceControlListResponse} row and its {@link ComplianceControlDetailResponse}.
 *
 * Bigger picture:
 * The edit screen sends the detail's version and requirement IDs back with its update,
 * so the IDs must be the control's whole link set in a stable order and never null,
 * while the list row stays free of the lazy link set.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceControlMapperUnitTest {

    // The generated MapStruct implementation, so the mapping checked here is the production one.
    private ComplianceControlMapper controlMapper;

    // One stored control at version 4, shared by all cases.
    private ComplianceControl control;

    /**
     * Purpose:
     * Creates the mapper and a control at version 4 without links before each test.
     *
     * Bigger picture:
     * Each test then adds only the links it maps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        controlMapper = new ComplianceControlMapperImpl();
        control = ComplianceControl.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID()).number(7)
                .key("KCTL-7").name("Backups").expected("Restores are tested").weight(10)
                .outcome(ComplianceControlOutcome.PASS).status(ComplianceControlStatus.DONE).version(4).build();
    }

    /**
     * Purpose:
     * Checks that the detail carries the version and the IDs of links of two frameworks,
     * sorted by their text form.
     *
     * Bigger picture:
     * The text order is the order PostgreSQL gives UUIDs, so the list is stable between reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toDetailResponse_carriesTheVersionAndTheSortedIdsOfEveryFramework() {
        UUID high = UUID.fromString("ff000000-0000-4000-8000-000000000001");
        UUID low = UUID.fromString("0a000000-0000-4000-8000-000000000002");
        UUID middle = UUID.fromString("80000000-0000-4000-8000-000000000003");
        control.getRequirements().add(ComplianceRequirement.builder().id(high).frameworkId(UUID.randomUUID()).build());
        control.getRequirements().add(ComplianceRequirement.builder().id(low).frameworkId(UUID.randomUUID()).build());
        control.getRequirements().add(ComplianceRequirement.builder().id(middle).frameworkId(UUID.randomUUID())
                .build());

        ComplianceControlDetailResponse response = controlMapper.toDetailResponse(control);

        assertThat(response.version()).isEqualTo(4L);
        assertThat(response.key()).isEqualTo("KCTL-7");
        assertThat(response.requirementIds()).containsExactly(low, middle, high);
    }

    /**
     * Purpose:
     * Checks that a control without links answers an empty list, never null.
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
    void toDetailResponse_withoutLinks_answersAnEmptyList() {
        ComplianceControlDetailResponse response = controlMapper.toDetailResponse(control);

        assertThat(response.requirementIds()).isNotNull().isEmpty();
    }

    /**
     * Purpose:
     * Checks that a missing link set reads as no links.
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
    void toRequirementIds_nullSet_answersAnEmptyList() {
        assertThat(controlMapper.toRequirementIds(null)).isNotNull().isEmpty();
    }

    /**
     * Purpose:
     * Checks that the list rows keep the order of the controls and copy their fields.
     *
     * Bigger picture:
     * The register shows the order the query chose; the row type has no version and no
     * requirement IDs, so mapping it needs no link lookup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toListResponses_keepTheOrderAndCopyTheFields() {
        ComplianceControl second = ComplianceControl.builder().id(UUID.randomUUID()).number(8).key("KCTL-8")
                .name("Access").expected("MFA").weight(5).build();
        List<ComplianceControl> controls = new ArrayList<>();
        controls.add(control);
        controls.add(second);

        List<ComplianceControlListResponse> rows = controlMapper.toListResponses(controls);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).key()).isEqualTo("KCTL-7");
        assertThat(rows.get(0).outcome()).isEqualTo(ComplianceControlOutcome.PASS);
        assertThat(rows.get(1).key()).isEqualTo("KCTL-8");
    }
}
