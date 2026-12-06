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
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * Purpose:
 * Pins how {@link ComplianceControlMapper} turns a control into its
 * {@link ComplianceControlListResponse} row and its {@link ComplianceControlDetailResponse}.
 *
 * Bigger picture:
 * The edit screen sends the detail's version and requirement IDs back with its update,
 * so the detail must carry them as the service sorted them, while the list row stays
 * free of the lazy link set.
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
     * Creates the mapper and a control at version 4 before each test.
     *
     * Bigger picture:
     * Each test then passes only the requirement IDs it maps.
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
     * Checks that the detail copies the control's fields and version and the requirement and
     * asset IDs exactly in the order the service passed them.
     *
     * Bigger picture:
     * The service sorts the IDs; the mapper only copies them, so the order a client sees is
     * the one the service chose.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toDetailResponse_copiesTheFieldsTheVersionAndTheGivenIdsInOrder() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        List<UUID> requirementIds = new ArrayList<>();
        requirementIds.add(first);
        requirementIds.add(second);
        UUID asset = UUID.randomUUID();
        List<UUID> assetIds = new ArrayList<>();
        assetIds.add(asset);

        ComplianceControlDetailResponse response = controlMapper.toDetailResponse(control, requirementIds, assetIds);

        assertThat(response.id()).isEqualTo(control.getId());
        assertThat(response.version()).isEqualTo(4L);
        assertThat(response.key()).isEqualTo("KCTL-7");
        assertThat(response.number()).isEqualTo(7);
        assertThat(response.name()).isEqualTo("Backups");
        assertThat(response.expected()).isEqualTo("Restores are tested");
        assertThat(response.weight()).isEqualTo(10);
        assertThat(response.outcome()).isEqualTo(ComplianceControlOutcome.PASS);
        assertThat(response.status()).isEqualTo(ComplianceControlStatus.DONE);
        assertThat(response.requirementIds()).containsExactly(first, second);
        assertThat(response.assetIds()).containsExactly(asset);
    }

    /**
     * Purpose:
     * Checks that an empty ID list stays an empty list in the detail.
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
    void toDetailResponse_emptyIds_answersAnEmptyList() {
        ComplianceControlDetailResponse response = controlMapper.toDetailResponse(control, new ArrayList<>(),
                new ArrayList<>());

        assertThat(response.requirementIds()).isNotNull().isEmpty();
        assertThat(response.assetIds()).isNotNull().isEmpty();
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
