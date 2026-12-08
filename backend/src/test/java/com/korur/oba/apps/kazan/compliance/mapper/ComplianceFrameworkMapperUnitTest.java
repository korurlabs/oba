package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementTheme;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Purpose:
 * Pins how {@link ComplianceFrameworkMapper} turns a requirement, the organization's
 * applicability row and the linked controls into one requirement row.
 *
 * Bigger picture:
 * The requirement row is what the Statement of Applicability shows: the applicability
 * decision, who made it and the controls that serve the requirement. A missing row,
 * a deleted decider or a decider without a profile must still map to a valid row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceFrameworkMapperUnitTest {

    // The generated MapStruct implementation, so the mapping checked here is the production one.
    private ComplianceFrameworkMapper frameworkMapper;

    // One seeded requirement with every field set, shared by all cases.
    private ComplianceRequirement requirement;

    /**
     * Purpose:
     * Creates the mapper and a fully populated ISO/IEC 27001 requirement before each test.
     *
     * Bigger picture:
     * Each test then varies only the applicability row and the links it maps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        frameworkMapper = new ComplianceFrameworkMapperImpl();
        ComplianceFramework framework = ComplianceFramework.builder().id(UUID.randomUUID()).key("ISO27001:2022")
                .build();
        requirement = ComplianceRequirement.builder().id(UUID.randomUUID()).frameworkId(framework.getId())
                .key("ISO27001:2022/A.8.13").code("A.8.13").title("Information backup")
                .description("Backups are made and tested.").guidance("Automated backups and test restores.")
                .theme(ComplianceRequirementTheme.TECHNOLOGICAL).build();
    }

    @Nested
    @DisplayName("Mapping a requirement to a row of the Statement of Applicability")
    class ToRequirementListResponse {

        @Test
        @DisplayName("A requirement without an applicability row shows the applicable flag the service passed, no justification and no decider")
        void requirementWithoutApplicabilityRow_showsTheGivenFlagAndNoDecider() {
            // Arrange
            // The requirement has no applicability row yet, which is the normal start state.

            // Act: the Statement of Applicability is loaded.
            ComplianceRequirementListResponse requirementRow = frameworkMapper.toRequirementListResponse(requirement,
                    "ISO27001:2022", null, null, true, ComplianceRequirementStatus.NOT_IMPLEMENTED, List.of());

            // Assert: the requirement fields are copied, the flag is the given one, and no decision data is shown.
            assertThat(requirementRow.id()).isEqualTo(requirement.getId());
            assertThat(requirementRow.frameworkKey()).isEqualTo("ISO27001:2022");
            assertThat(requirementRow.code()).isEqualTo("A.8.13");
            assertThat(requirementRow.description()).isEqualTo("Backups are made and tested.");
            assertThat(requirementRow.guidance()).isEqualTo("Automated backups and test restores.");
            assertThat(requirementRow.theme()).isEqualTo(ComplianceRequirementTheme.TECHNOLOGICAL);
            assertThat(requirementRow.applicable()).isTrue();
            assertThat(requirementRow.justification()).isNull();
            assertThat(requirementRow.applicabilityUpdatedAt()).isNull();
            assertThat(requirementRow.applicabilityUpdatedById()).isNull();
            assertThat(requirementRow.status()).isEqualTo(ComplianceRequirementStatus.NOT_IMPLEMENTED);
            assertThat(requirementRow.controls()).isEmpty();
        }

        @Test
        @DisplayName("An auditor sees the decision, its justification, who decided and the control that serves the requirement")
        void requirementWithDecider_showsTheDecisionTheDeciderAndTheControl() {
            // Arrange
            // An admin excluded the requirement with a justification, and one control serves it.
            User decider = User.builder().id(UUID.randomUUID())
                    .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
            ComplianceApplicability applicability = ComplianceApplicability.builder().applicable(false)
                    .justification("No premises").updatedById(decider.getId()).build();
            ComplianceRequirementControlLinkProjection link = mock(ComplianceRequirementControlLinkProjection.class);
            UUID controlId = UUID.randomUUID();
            when(link.getControlId()).thenReturn(controlId);
            when(link.getControlKey()).thenReturn("KCTL-01");
            when(link.getControlName()).thenReturn("Backups");
            when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);

            // Act: the Statement of Applicability is loaded.
            ComplianceRequirementListResponse requirementRow = frameworkMapper.toRequirementListResponse(requirement,
                    "ISO27001:2022", applicability, decider, false, ComplianceRequirementStatus.NOT_APPLICABLE,
                    List.of(link));

            // Assert: the decision, the justification, the decider's id and name and the control are all shown.
            assertThat(requirementRow.applicable()).isFalse();
            assertThat(requirementRow.justification()).isEqualTo("No premises");
            assertThat(requirementRow.applicabilityUpdatedById()).isEqualTo(decider.getId());
            assertThat(requirementRow.applicabilityUpdatedByFirstName()).isEqualTo("Ada");
            assertThat(requirementRow.applicabilityUpdatedByLastName()).isEqualTo("Lovelace");
            assertThat(requirementRow.controls()).hasSize(1);
            assertThat(requirementRow.controls().getFirst().id()).isEqualTo(controlId);
            assertThat(requirementRow.controls().getFirst().key()).isEqualTo("KCTL-01");
            assertThat(requirementRow.controls().getFirst().name()).isEqualTo("Backups");
            assertThat(requirementRow.controls().getFirst().outcome()).isEqualTo(ComplianceControlOutcome.PASS);
        }

        @Test
        @DisplayName("A decision whose decider was deleted still shows, with the decider fields empty")
        void deletedDecider_stillShowsTheDecisionWithoutDeciderFields() {
            // Arrange
            // The applicability row exists, but the user who made it was deleted.
            ComplianceApplicability applicability = ComplianceApplicability.builder().applicable(true).build();

            // Act: the Statement of Applicability is loaded.
            ComplianceRequirementListResponse requirementRow = frameworkMapper.toRequirementListResponse(requirement,
                    "ISO27001:2022", applicability, null, true, ComplianceRequirementStatus.NOT_IMPLEMENTED,
                    List.of());

            // Assert: the decision shows and the decider fields are null.
            assertThat(requirementRow.applicable()).isTrue();
            assertThat(requirementRow.applicabilityUpdatedById()).isNull();
            assertThat(requirementRow.applicabilityUpdatedByFirstName()).isNull();
        }

        @Test
        @DisplayName("A decider who has no profile yet is shown by id only, with empty names")
        void deciderWithoutProfile_isShownByIdOnly() {
            // Arrange
            // The decider has no profile.
            User decider = User.builder().id(UUID.randomUUID()).profile(null).build();
            ComplianceApplicability applicability = ComplianceApplicability.builder().applicable(true)
                    .updatedById(decider.getId()).build();

            // Act: the Statement of Applicability is loaded.
            ComplianceRequirementListResponse requirementRow = frameworkMapper.toRequirementListResponse(requirement,
                    "ISO27001:2022", applicability, decider, true, ComplianceRequirementStatus.NOT_IMPLEMENTED,
                    List.of());

            // Assert: the id is shown and both names are null.
            assertThat(requirementRow.applicabilityUpdatedById()).isEqualTo(decider.getId());
            assertThat(requirementRow.applicabilityUpdatedByFirstName()).isNull();
            assertThat(requirementRow.applicabilityUpdatedByLastName()).isNull();
        }
    }

    @Nested
    @DisplayName("Mapping a requirement row to the detail the applicability write answers with")
    class ToRequirementDetailResponse {

        @Test
        @DisplayName("The detail carries every value of the list row, so the table does not show a wrong row until reload")
        void listRow_isCarriedOverInFull() {
            // Arrange
            // An excluded requirement has been mapped to its list row, with an admin as decider.
            User decider = User.builder().id(UUID.randomUUID())
                    .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
            ComplianceApplicability applicability = ComplianceApplicability.builder()
                    .organizationId(UUID.randomUUID()).requirementId(requirement.getId()).applicable(false)
                    .justification("Not in scope.").updatedById(decider.getId()).build();
            ComplianceRequirementListResponse listRow = frameworkMapper.toRequirementListResponse(requirement,
                    "ISO27001:2022", applicability, decider, false, ComplianceRequirementStatus.NOT_APPLICABLE,
                    List.of());

            // Act: the applicability write answers with the detail.
            ComplianceRequirementDetailResponse detail = frameworkMapper.toRequirementDetailResponse(listRow);

            // Assert: the detail equals the list row value by value.
            assertThat(detail).usingRecursiveComparison().isEqualTo(listRow);
            assertThat(detail.applicabilityUpdatedByFirstName()).isEqualTo("Ada");
            assertThat(detail.justification()).isEqualTo("Not in scope.");
        }
    }
}
