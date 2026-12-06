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

class ComplianceFrameworkMapperUnitTest {

    private ComplianceFrameworkMapper frameworkMapper;
    private ComplianceRequirement requirement;

    @BeforeEach
    void setUp() {
        frameworkMapper = new ComplianceFrameworkMapperImpl();
        ComplianceFramework framework = ComplianceFramework.builder().id(UUID.randomUUID()).key("ISO27001:2022")
                .build();
        requirement = ComplianceRequirement.builder().id(UUID.randomUUID()).framework(framework)
                .key("ISO27001:2022/A.8.13").code("A.8.13").title("Information backup")
                .description("Backups are made and tested.").guidance("Automated backups and test restores.")
                .theme(ComplianceRequirementTheme.TECHNOLOGICAL).sortOrder(72).build();
    }

    @Test
    void toRequirementResponse_noApplicabilityRow_isApplicableWithoutDecider() {
        ComplianceRequirementResponse response = frameworkMapper.toRequirementResponse(requirement, null,
                ComplianceRequirementStatus.NOT_IMPLEMENTED, List.of());

        assertThat(response.id()).isEqualTo(requirement.getId());
        assertThat(response.frameworkKey()).isEqualTo("ISO27001:2022");
        assertThat(response.code()).isEqualTo("A.8.13");
        assertThat(response.description()).isEqualTo("Backups are made and tested.");
        assertThat(response.guidance()).isEqualTo("Automated backups and test restores.");
        assertThat(response.theme()).isEqualTo(ComplianceRequirementTheme.TECHNOLOGICAL);
        assertThat(response.sortOrder()).isEqualTo(72);
        assertThat(response.applicable()).isTrue();
        assertThat(response.justification()).isNull();
        assertThat(response.applicabilityUpdatedAt()).isNull();
        assertThat(response.applicabilityUpdatedById()).isNull();
        assertThat(response.status()).isEqualTo(ComplianceRequirementStatus.NOT_IMPLEMENTED);
        assertThat(response.controls()).isEmpty();
    }

    @Test
    void toRequirementResponse_rowWithDecider_showsTheDecisionAndTheDecidersName() {
        User decider = User.builder().id(UUID.randomUUID())
                .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
        ComplianceApplicability row = ComplianceApplicability.builder().applicable(false)
                .justification("No premises").updatedBy(decider).build();
        ComplianceRequirementControlLinkProjection link = mock(ComplianceRequirementControlLinkProjection.class);
        UUID controlId = UUID.randomUUID();
        when(link.getControlId()).thenReturn(controlId);
        when(link.getControlKey()).thenReturn("KCTL-01");
        when(link.getControlName()).thenReturn("Backups");
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);

        ComplianceRequirementResponse response = frameworkMapper.toRequirementResponse(requirement, row,
                ComplianceRequirementStatus.NOT_APPLICABLE, List.of(link));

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

    @Test
    void toRequirementResponse_deletedDecider_leavesTheDeciderFieldsNull() {
        ComplianceApplicability row = ComplianceApplicability.builder().applicable(true).build();

        ComplianceRequirementResponse response = frameworkMapper.toRequirementResponse(requirement, row,
                ComplianceRequirementStatus.NOT_IMPLEMENTED, List.of());

        assertThat(response.applicable()).isTrue();
        assertThat(response.applicabilityUpdatedById()).isNull();
        assertThat(response.applicabilityUpdatedByFirstName()).isNull();
    }

    @Test
    void toRequirementResponse_deciderWithoutProfile_showsOnlyTheId() {
        User decider = User.builder().id(UUID.randomUUID()).profile(null).build();
        ComplianceApplicability row = ComplianceApplicability.builder().applicable(true).updatedBy(decider).build();

        ComplianceRequirementResponse response = frameworkMapper.toRequirementResponse(requirement, row,
                ComplianceRequirementStatus.NOT_IMPLEMENTED, List.of());

        assertThat(response.applicabilityUpdatedById()).isEqualTo(decider.getId());
        assertThat(response.applicabilityUpdatedByFirstName()).isNull();
        assertThat(response.applicabilityUpdatedByLastName()).isNull();
    }
}
