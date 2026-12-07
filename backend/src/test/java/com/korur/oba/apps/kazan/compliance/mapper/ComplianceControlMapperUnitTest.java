package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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

    @Nested
    @DisplayName("Mapping a control to the detail the edit screen loads")
    class ToDetailResponse {

        @Test
        @DisplayName("The detail carries the control's fields and version and the requirement and asset IDs in the order the service chose")
        void control_carriesFieldsVersionAndLinkedIdsInOrder() {
            // Arrange
            // The service sorted two requirement IDs and one asset ID.
            UUID firstRequirementId = UUID.randomUUID();
            UUID secondRequirementId = UUID.randomUUID();
            List<UUID> requirementIds = new ArrayList<>();
            requirementIds.add(firstRequirementId);
            requirementIds.add(secondRequirementId);
            UUID protectedAssetId = UUID.randomUUID();
            List<UUID> assetIds = new ArrayList<>();
            assetIds.add(protectedAssetId);

            // Act: the edit screen loads the control.
            ComplianceControlDetailResponse controlDetail = controlMapper.toDetailResponse(control, requirementIds,
                    assetIds);

            // Assert: every field and the version are copied, and the IDs keep the service's order.
            assertThat(controlDetail.id()).isEqualTo(control.getId());
            assertThat(controlDetail.version()).isEqualTo(4L);
            assertThat(controlDetail.key()).isEqualTo("KCTL-7");
            assertThat(controlDetail.number()).isEqualTo(7);
            assertThat(controlDetail.name()).isEqualTo("Backups");
            assertThat(controlDetail.expected()).isEqualTo("Restores are tested");
            assertThat(controlDetail.weight()).isEqualTo(10);
            assertThat(controlDetail.outcome()).isEqualTo(ComplianceControlOutcome.PASS);
            assertThat(controlDetail.status()).isEqualTo(ComplianceControlStatus.DONE);
            assertThat(controlDetail.requirementIds()).containsExactly(firstRequirementId, secondRequirementId);
            assertThat(controlDetail.assetIds()).containsExactly(protectedAssetId);
        }

        @Test
        @DisplayName("A control without links is shown with empty lists, because the update refuses a missing list")
        void controlWithoutLinks_isShownWithEmptyLists() {
            // Arrange
            // The control has no requirement IDs and no asset IDs.
            List<UUID> noRequirementIds = new ArrayList<>();
            List<UUID> noAssetIds = new ArrayList<>();

            // Act: the edit screen loads the control.
            ComplianceControlDetailResponse controlDetail = controlMapper.toDetailResponse(control, noRequirementIds,
                    noAssetIds);

            // Assert: the requirement and asset lists are empty, not missing.
            assertThat(controlDetail.requirementIds()).isNotNull().isEmpty();
            assertThat(controlDetail.assetIds()).isNotNull().isEmpty();
        }
    }

    @Nested
    @DisplayName("Mapping controls to the rows of the register")
    class ToListResponses {

        @Test
        @DisplayName("The rows keep the order of the controls the query chose and carry their fields")
        void controls_keepTheQueryOrderAndCarryTheirFields() {
            // Arrange
            // The query returned two controls in this order.
            ComplianceControl accessControl = ComplianceControl.builder().id(UUID.randomUUID()).number(8).key("KCTL-8")
                    .name("Access").expected("MFA").weight(5).build();
            List<ComplianceControl> controls = new ArrayList<>();
            controls.add(control);
            controls.add(accessControl);

            // Act: the register is loaded.
            List<ComplianceControlListResponse> rows = controlMapper.toListResponses(controls);

            // Assert: two rows in the same order, with their fields.
            assertThat(rows).hasSize(2);
            assertThat(rows.get(0).key()).isEqualTo("KCTL-7");
            assertThat(rows.get(0).outcome()).isEqualTo(ComplianceControlOutcome.PASS);
            assertThat(rows.get(1).key()).isEqualTo("KCTL-8");
        }
    }
}
