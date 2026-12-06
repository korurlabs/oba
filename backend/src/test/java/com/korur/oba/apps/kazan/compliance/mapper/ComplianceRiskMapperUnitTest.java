package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilitySeverity;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilityStatus;
import com.korur.oba.shrine.identity.entity.User;

/**
 * What the risk mapper stores and builds: stripped required texts, blank optional texts
 * as none, the fields only the service and the database may set left unset, the level
 * of the caller placed in the response, the controls of a risk derived from its
 * requirements, and the editor fields of the saved editor.
 */
class ComplianceRiskMapperUnitTest {

    private final ComplianceRiskMapper riskMapper = new ComplianceRiskMapperImpl();

    private static ComplianceRiskRequest riskRequest(String title, String category, ComplianceRiskTreatment treatment,
                                                     String justification) {
        return new ComplianceRiskRequest(title, category, "   ", "  CTO  ", 4, 3, treatment, "  plan  ",
                ComplianceRiskLevel.LOW, ComplianceRiskStatus.OPEN, ComplianceRiskApproval.DRAFT, null, "  ",
                justification, List.of(UUID.randomUUID()));
    }

    private static ComplianceRiskRequirementLinkProjection requirementLink(UUID riskId, UUID requirementId) {
        ComplianceRiskRequirementLinkProjection link = mock(ComplianceRiskRequirementLinkProjection.class);
        when(link.getRiskId()).thenReturn(riskId);
        when(link.getRequirementId()).thenReturn(requirementId);
        when(link.getRequirementKey()).thenReturn("ISO27001-A.5.15");
        when(link.getCode()).thenReturn("A.5.15");
        when(link.getTitle()).thenReturn("Access control");
        return link;
    }

    private static ComplianceRiskVulnerabilityLinkProjection vulnerabilityLink(UUID riskId, UUID vulnerabilityId) {
        ComplianceRiskVulnerabilityLinkProjection link = mock(ComplianceRiskVulnerabilityLinkProjection.class);
        when(link.getRiskId()).thenReturn(riskId);
        when(link.getVulnerabilityId()).thenReturn(vulnerabilityId);
        when(link.getVulnerabilityKey()).thenReturn("ZAF-01");
        when(link.getVulnerabilityTitle()).thenReturn("Heap overflow");
        when(link.getImpactScore()).thenReturn(new BigDecimal("9.1"));
        when(link.getStatus()).thenReturn(VulnerabilityStatus.OPEN);
        return link;
    }

    private static ComplianceRequirementControlLinkProjection controlLink(UUID requirementId, UUID controlId,
                                                                          String controlKey, String controlName,
                                                                          ComplianceControlOutcome outcome) {
        ComplianceRequirementControlLinkProjection link = mock(ComplianceRequirementControlLinkProjection.class);
        when(link.getRequirementId()).thenReturn(requirementId);
        when(link.getControlId()).thenReturn(controlId);
        when(link.getControlKey()).thenReturn(controlKey);
        when(link.getControlName()).thenReturn(controlName);
        when(link.getOutcome()).thenReturn(outcome);
        return link;
    }

    @Test
    void toEntity_paddedTextsAndBlankOptionals_stripsAndClears() {
        ComplianceRisk risk = riskMapper.toEntity(riskRequest("  Token leak  ", "  ", ComplianceRiskTreatment.REDUCTION,
                null));

        assertThat(risk.getTitle()).isEqualTo("Token leak");
        assertThat(risk.getOwnerRole()).isEqualTo("CTO");
        assertThat(risk.getCategory()).isNull();
        assertThat(risk.getDescription()).isNull();
        assertThat(risk.getApprovedBy()).isNull();
        assertThat(risk.getTreatmentPlan()).isEqualTo("plan");
        assertThat(risk.getLikelihood()).isEqualTo(4);
        assertThat(risk.getImpact()).isEqualTo(3);
    }

    @Test
    void toEntity_fullRequest_leavesTheFieldsOfTheServiceAndTheDatabaseUnset() {
        ComplianceRisk risk = riskMapper.toEntity(riskRequest("t", "Access", ComplianceRiskTreatment.ACCEPTANCE,
                "  small  "));

        assertThat(risk.getId()).isNull();
        assertThat(risk.getOrganizationId()).isNull();
        assertThat(risk.getNumber()).isZero();
        assertThat(risk.getKey()).isNull();
        assertThat(risk.getScore()).isZero();
        assertThat(risk.getCreatedBy()).isNull();
        assertThat(risk.getAssets()).isEmpty();
        assertThat(risk.getAcceptanceJustification()).isEqualTo("small");
    }

    @Test
    void updateEntity_nullOptional_clearsIt() {
        ComplianceRisk risk = ComplianceRisk.builder().title("old").category("Access").description("old").build();

        riskMapper.updateEntity(risk, riskRequest("new", null, ComplianceRiskTreatment.REDUCTION, null));

        assertThat(risk.getTitle()).isEqualTo("new");
        assertThat(risk.getCategory()).isNull();
        assertThat(risk.getDescription()).isNull();
    }

    @Test
    void toResponse_links_carriesLevelAssetsRequirementsControlsAndVulnerabilities() {
        UUID assetId = UUID.randomUUID();
        UUID requirementId = UUID.randomUUID();
        UUID otherRequirementId = UUID.randomUUID();
        UUID controlId = UUID.randomUUID();
        UUID vulnerabilityId = UUID.randomUUID();
        ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).number(7).key("RSK-07")
                .title("Token leak").ownerRole("CTO").likelihood(3).impact(4).score(12)
                .treatment(ComplianceRiskTreatment.REDUCTION).status(ComplianceRiskStatus.OPEN)
                .approval(ComplianceRiskApproval.DRAFT).build();
        ComplianceAssetSummaryResponse asset = new ComplianceAssetSummaryResponse(assetId, "BM-03", "Oba",
                ComplianceAssetLevel.HIGH);
        ComplianceRequirementControlLinkProjection controlLink = controlLink(requirementId, controlId,
                "KCTL-01", "MFA", ComplianceControlOutcome.PASS);
        ComplianceRequirementControlLinkProjection otherLink = controlLink(otherRequirementId,
                UUID.randomUUID(), "KCTL-02", "Backups", ComplianceControlOutcome.FAIL);

        ComplianceRiskResponse response = riskMapper.toResponse(risk, ComplianceRiskLevel.HIGH, List.of(asset),
                List.of(requirementLink(risk.getId(), requirementId)), List.of(controlLink, otherLink),
                List.of(vulnerabilityLink(risk.getId(), vulnerabilityId)));

        assertThat(response.score()).isEqualTo(12);
        assertThat(response.level()).isEqualTo(ComplianceRiskLevel.HIGH);
        assertThat(response.assets()).containsExactly(asset);
        assertThat(response.requirements()).hasSize(1);
        assertThat(response.requirements().get(0).code()).isEqualTo("A.5.15");
        assertThat(response.controls()).hasSize(1);
        assertThat(response.controls().get(0).id()).isEqualTo(controlId);
        assertThat(response.vulnerabilities()).hasSize(1);
        assertThat(response.vulnerabilities().get(0).id()).isEqualTo(vulnerabilityId);
        assertThat(response.vulnerabilities().get(0).severity()).isEqualTo(VulnerabilitySeverity.CRITICAL);
        assertThat(response.updatedById()).isNull();
    }

    @Test
    void toResponse_savedEditor_carriesTheEditorFields() {
        User editor = User.builder().id(UUID.randomUUID()).build();
        editor.getProfile().setFirstName("Ada");
        editor.getProfile().setLastName("Lovelace");
        ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).updatedBy(editor).build();

        ComplianceRiskResponse response = riskMapper.toResponse(risk, ComplianceRiskLevel.LOW, List.of(), List.of(),
                List.of(), List.of());

        assertThat(response.updatedById()).isEqualTo(editor.getId());
        assertThat(response.updatedByFirstName()).isEqualTo("Ada");
        assertThat(response.updatedByLastName()).isEqualTo("Lovelace");
    }

    @Test
    void deriveControls_controlOfTwoRequirements_isListedOnceInLinkOrder() {
        UUID firstRequirement = UUID.randomUUID();
        UUID secondRequirement = UUID.randomUUID();
        UUID firstControl = UUID.randomUUID();
        UUID secondControl = UUID.randomUUID();
        List<ComplianceRequirementControlLinkProjection> links = List.of(
                controlLink(firstRequirement, firstControl, "KCTL-01", "MFA",
                        ComplianceControlOutcome.PASS),
                controlLink(secondRequirement, firstControl, "KCTL-01", "MFA",
                        ComplianceControlOutcome.PASS),
                controlLink(secondRequirement, secondControl, "KCTL-02", "Backups",
                        ComplianceControlOutcome.FAIL));

        List<ComplianceRequirementControlResponse> controls = riskMapper.deriveControls(
                Set.of(firstRequirement, secondRequirement), links);

        assertThat(controls).hasSize(2);
        assertThat(controls.get(0).id()).isEqualTo(firstControl);
        assertThat(controls.get(1).id()).isEqualTo(secondControl);
    }

    @Test
    void deriveControls_noRequirement_isEmpty() {
        List<ComplianceRequirementControlLinkProjection> links = List.of(controlLink(UUID.randomUUID(),
                UUID.randomUUID(), "KCTL-01", "MFA", ComplianceControlOutcome.PASS));

        assertThat(riskMapper.deriveControls(Set.of(), links)).isEmpty();
    }

    @Test
    void toSummaryResponse_vulnerabilityLink_carriesTheRiskAndItsLevel() {
        UUID riskId = UUID.randomUUID();
        ComplianceRiskVulnerabilityLinkProjection link = mock(ComplianceRiskVulnerabilityLinkProjection.class);
        when(link.getRiskId()).thenReturn(riskId);
        when(link.getRiskKey()).thenReturn("RSK-07");
        when(link.getRiskTitle()).thenReturn("Data leak");

        ComplianceRiskSummaryResponse summary = riskMapper.toSummaryResponse(link, ComplianceRiskLevel.HIGH);

        assertThat(summary).isEqualTo(new ComplianceRiskSummaryResponse(riskId, "RSK-07", "Data leak",
                ComplianceRiskLevel.HIGH));
    }
}
