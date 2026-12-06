package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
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

    /**
     * Purpose:
     * Checks that a requirement without an applicability row maps as applicable, with no
     * justification and no decider, and copies the requirement fields.
     *
     * Bigger picture:
     * Every requirement applies until the organization decides otherwise, so a missing row is the normal start state.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toRequirementResponse_noApplicabilityRow_isApplicableWithoutDecider() {
        ComplianceRequirementResponse response = frameworkMapper.toRequirementResponse(requirement, "ISO27001:2022",
                null, null, ComplianceRequirementStatus.NOT_IMPLEMENTED, List.of());

        assertThat(response.id()).isEqualTo(requirement.getId());
        assertThat(response.frameworkKey()).isEqualTo("ISO27001:2022");
        assertThat(response.code()).isEqualTo("A.8.13");
        assertThat(response.description()).isEqualTo("Backups are made and tested.");
        assertThat(response.guidance()).isEqualTo("Automated backups and test restores.");
        assertThat(response.theme()).isEqualTo(ComplianceRequirementTheme.TECHNOLOGICAL);
        assertThat(response.applicable()).isTrue();
        assertThat(response.justification()).isNull();
        assertThat(response.applicabilityUpdatedAt()).isNull();
        assertThat(response.applicabilityUpdatedById()).isNull();
        assertThat(response.status()).isEqualTo(ComplianceRequirementStatus.NOT_IMPLEMENTED);
        assertThat(response.controls()).isEmpty();
    }

    /**
     * Purpose:
     * Checks that a row with a decider shows the decision, the justification, the decider's
     * id and name, and the linked control.
     *
     * Bigger picture:
     * An auditor reads who excluded a requirement and why, next to the controls that serve it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toRequirementResponse_rowWithDecider_showsTheDecisionAndTheDecidersName() {
        User decider = User.builder().id(UUID.randomUUID())
                .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
        ComplianceApplicability row = ComplianceApplicability.builder().applicable(false)
                .justification("No premises").updatedById(decider.getId()).build();
        ComplianceRequirementControlLinkProjection link = mock(ComplianceRequirementControlLinkProjection.class);
        UUID controlId = UUID.randomUUID();
        when(link.getControlId()).thenReturn(controlId);
        when(link.getControlKey()).thenReturn("KCTL-01");
        when(link.getControlName()).thenReturn("Backups");
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);

        ComplianceRequirementResponse response = frameworkMapper.toRequirementResponse(requirement, "ISO27001:2022",
                row, decider, ComplianceRequirementStatus.NOT_APPLICABLE, List.of(link));

        assertThat(response.applicable()).isFalse();
        assertThat(response.justification()).isEqualTo("No premises");
        assertThat(response.applicabilityUpdatedById()).isEqualTo(decider.getId());
        assertThat(response.applicabilityUpdatedByFirstName()).isEqualTo("Ada");
        assertThat(response.applicabilityUpdatedByLastName()).isEqualTo("Lovelace");
        assertThat(response.controls()).hasSize(1);
        assertThat(response.controls().getFirst().id()).isEqualTo(controlId);
        assertThat(response.controls().getFirst().key()).isEqualTo("KCTL-01");
        assertThat(response.controls().getFirst().name()).isEqualTo("Backups");
        assertThat(response.controls().getFirst().outcome()).isEqualTo(ComplianceControlOutcome.PASS);
    }

    /**
     * Purpose:
     * Checks that a row whose decider is gone leaves the decider fields null.
     *
     * Bigger picture:
     * Deleting a user sets the reference to null; the decision itself must still show.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toRequirementResponse_deletedDecider_leavesTheDeciderFieldsNull() {
        ComplianceApplicability row = ComplianceApplicability.builder().applicable(true).build();

        ComplianceRequirementResponse response = frameworkMapper.toRequirementResponse(requirement, "ISO27001:2022",
                row, null, ComplianceRequirementStatus.NOT_IMPLEMENTED, List.of());

        assertThat(response.applicable()).isTrue();
        assertThat(response.applicabilityUpdatedById()).isNull();
        assertThat(response.applicabilityUpdatedByFirstName()).isNull();
    }

    /**
     * Purpose:
     * Checks that a decider without a profile shows only the id, with null names.
     *
     * Bigger picture:
     * Some users have no profile yet; the row must not fail on them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toRequirementResponse_deciderWithoutProfile_showsOnlyTheId() {
        User decider = User.builder().id(UUID.randomUUID()).profile(null).build();
        ComplianceApplicability row = ComplianceApplicability.builder().applicable(true).updatedById(decider.getId())
                .build();

        ComplianceRequirementResponse response = frameworkMapper.toRequirementResponse(requirement, "ISO27001:2022",
                row, decider, ComplianceRequirementStatus.NOT_IMPLEMENTED, List.of());

        assertThat(response.applicabilityUpdatedById()).isEqualTo(decider.getId());
        assertThat(response.applicabilityUpdatedByFirstName()).isNull();
        assertThat(response.applicabilityUpdatedByLastName()).isNull();
    }
}
