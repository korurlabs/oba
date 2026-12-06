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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilitySeverity;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilityStatus;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins what the risk mapper stores and builds: stripped required texts, blank optional texts as none, the fields only
 * the service and the database may set left unset, the level the caller passes placed in the response, the controls of
 * a risk derived from its requirements, and the editor fields of the saved editor.
 *
 * Bigger picture:
 * The risk register is what an organization presents for ISO/IEC 27001 risk treatment, so the score must come from the
 * database, the key from the counter and the controls from the requirements the risk is linked to, never from the
 * request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceRiskMapperUnitTest {

    // The generated mapper needs no Spring context, so the test builds it directly.
    private final ComplianceRiskMapper riskMapper = new ComplianceRiskMapperImpl();

    /**
     * Purpose:
     * Builds an open draft risk request with likelihood 4, impact 3, padded texts and one asset.
     *
     * Bigger picture:
     * Tests vary only the title, category, treatment and acceptance justification, the fields whose mapping they
     * check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param title the risk title
     * @param category the category, possibly blank or null
     * @param treatment the chosen treatment
     * @param justification the acceptance justification, or null
     * @return the {@link ComplianceRiskCreateRequest}
     */
    private static ComplianceRiskCreateRequest riskRequest(String title, String category,
                                                           ComplianceRiskTreatment treatment, String justification) {
        return new ComplianceRiskCreateRequest(title, category, "   ", "  CTO  ", 4, 3, treatment, "  plan  ",
                ComplianceRiskLevel.LOW, ComplianceRiskStatus.OPEN, ComplianceRiskApproval.DRAFT, null, "  ",
                justification, List.of(UUID.randomUUID()));
    }

    /**
     * Purpose:
     * Builds an open draft risk update request with likelihood 4, impact 3, padded texts, one asset, one requirement,
     * one vulnerability and the given version.
     *
     * Bigger picture:
     * An update carries its link sets, which the service replaces, and names the version the client read; tests pass
     * a version that differs from the risk's to show the mapper never copies it, and links to show it never reads
     * them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param title the risk title
     * @param category the category, possibly blank or null
     * @param version the version the client read
     * @return the {@link ComplianceRiskUpdateRequest}
     */
    private static ComplianceRiskUpdateRequest riskUpdateRequest(String title, String category, long version) {
        return new ComplianceRiskUpdateRequest(title, category, null, "  CTO  ", 4, 3, ComplianceRiskTreatment.REDUCTION,
                "  plan  ", ComplianceRiskLevel.LOW, ComplianceRiskStatus.OPEN, ComplianceRiskApproval.DRAFT, null, "  ",
                null, List.of(UUID.randomUUID()), List.of(UUID.randomUUID()), List.of(UUID.randomUUID()), version);
    }

    /**
     * Purpose:
     * Mocks one row of the risk to requirement join, for Annex A control A.5.15.
     *
     * Bigger picture:
     * The mapper reads links as projections, so a mock stands in for the query row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param riskId the id of the linked risk
     * @param requirementId the id of the linked requirement
     * @return the mocked link row
     */
    private static ComplianceRiskRequirementLinkProjection requirementLink(UUID riskId, UUID requirementId) {
        ComplianceRiskRequirementLinkProjection link = mock(ComplianceRiskRequirementLinkProjection.class);
        when(link.getRiskId()).thenReturn(riskId);
        when(link.getRequirementId()).thenReturn(requirementId);
        when(link.getRequirementKey()).thenReturn("ISO27001-A.5.15");
        when(link.getCode()).thenReturn("A.5.15");
        when(link.getTitle()).thenReturn("Access control");
        return link;
    }

    /**
     * Purpose:
     * Mocks one row of the risk to vulnerability join, an open vulnerability with impact score 9.1.
     *
     * Bigger picture:
     * The impact score lets the test check that the mapper derives the critical severity from it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param riskId the id of the linked risk
     * @param vulnerabilityId the id of the linked vulnerability
     * @return the mocked link row
     */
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

    /**
     * Purpose:
     * Mocks one row of the requirement to control join.
     *
     * Bigger picture:
     * The controls of a risk come from these rows, filtered by the risk's requirements.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param requirementId the id of the requirement the control satisfies
     * @param controlId the id of the control
     * @param controlKey the key of the control
     * @param controlName the name of the control
     * @param outcome the outcome of the control
     * @return the mocked link row
     */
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

    /**
     * Purpose:
     * Checks that required texts are stripped, blank optional texts are stored as none and the scales are copied.
     *
     * Bigger picture:
     * A blank category or description would otherwise show as an empty value instead of no value.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

    /**
     * Purpose:
     * Checks that id, organization, number, key, score, creator and links stay unset, and the acceptance justification
     * is stripped.
     *
     * Bigger picture:
     * The score is a generated column and the rest are set by the service, so a request can never choose them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toEntity_fullRequest_leavesTheFieldsOfTheServiceAndTheDatabaseUnset() {
        ComplianceRisk risk = riskMapper.toEntity(riskRequest("t", "Access", ComplianceRiskTreatment.ACCEPTANCE,
                "  small  "));

        assertThat(risk.getId()).isNull();
        assertThat(risk.getOrganizationId()).isNull();
        assertThat(risk.getNumber()).isZero();
        assertThat(risk.getKey()).isNull();
        assertThat(risk.getScore()).isZero();
        assertThat(risk.getCreatedById()).isNull();
        assertThat(risk.getUpdatedById()).isNull();
        assertThat(risk.getAssets()).isEmpty();
        assertThat(risk.getAcceptanceJustification()).isEqualTo("small");
        assertThat(risk.getVersion()).isZero();
    }

    /**
     * Purpose:
     * Checks that an update replaces the title, clears optional texts sent as null, keeps the stored version and
     * leaves the links alone.
     *
     * Bigger picture:
     * An update replaces the whole risk, so leaving a field out removes its old value. The version in the request is
     * only compared by the service; copying it would let a client reset the optimistic lock. The link sets are
     * replaced by the service against the organization's own assets, requirements and vulnerabilities, so the mapper
     * must not touch them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void updateEntity_nullOptional_clearsItAndKeepsTheVersion() {
        ComplianceRisk risk = ComplianceRisk.builder().title("old").category("Access").description("old").version(2)
                .build();

        riskMapper.updateEntity(risk, riskUpdateRequest("new", null, 9));

        assertThat(risk.getTitle()).isEqualTo("new");
        assertThat(risk.getCategory()).isNull();
        assertThat(risk.getDescription()).isNull();
        assertThat(risk.getVersion()).isEqualTo(2);
        assertThat(risk.getAssets()).isEmpty();
        assertThat(risk.getRequirements()).isEmpty();
        assertThat(risk.getVulnerabilities()).isEmpty();
    }

    /**
     * Purpose:
     * Checks that the list row carries the score, the given level, the assets, the requirements, only the controls of
     * the linked requirements and the vulnerabilities with their derived severity.
     *
     * Bigger picture:
     * The risk detail shows what is threatened, which requirements apply and which controls treat the risk in one
     * response; a control of an unlinked requirement must not appear.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toListResponse_links_carriesLevelAssetsRequirementsControlsAndVulnerabilities() {
        UUID assetId = UUID.randomUUID();
        UUID requirementId = UUID.randomUUID();
        UUID otherRequirementId = UUID.randomUUID();
        UUID controlId = UUID.randomUUID();
        UUID vulnerabilityId = UUID.randomUUID();
        ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).number(7).key("KRSK-07")
                .title("Token leak").ownerRole("CTO").likelihood(3).impact(4).score(12)
                .treatment(ComplianceRiskTreatment.REDUCTION).status(ComplianceRiskStatus.OPEN)
                .approval(ComplianceRiskApproval.DRAFT).build();
        ComplianceAssetSummaryResponse asset = new ComplianceAssetSummaryResponse(assetId, "KAST-03", "Oba",
                ComplianceAssetLevel.HIGH);
        ComplianceRequirementControlLinkProjection controlLink = controlLink(requirementId, controlId,
                "KCTL-01", "MFA", ComplianceControlOutcome.PASS);
        ComplianceRequirementControlLinkProjection otherLink = controlLink(otherRequirementId,
                UUID.randomUUID(), "KCTL-02", "Backups", ComplianceControlOutcome.FAIL);

        ComplianceRiskListResponse response = riskMapper.toListResponse(risk, null, ComplianceRiskLevel.HIGH,
                List.of(asset),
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

    /**
     * Purpose:
     * Checks that the detail response carries the id and name of the last editor and the version.
     *
     * Bigger picture:
     * Reviewers of the risk register see who last changed a risk, and the client sends the version back with its next
     * write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toDetailResponse_savedEditor_carriesTheEditorFieldsAndTheVersion() {
        User editor = User.builder().id(UUID.randomUUID()).build();
        editor.getProfile().setFirstName("Ada");
        editor.getProfile().setLastName("Lovelace");
        ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).updatedById(editor.getId()).version(5)
                .build();

        ComplianceRiskListResponse row = riskMapper.toListResponse(risk, editor, ComplianceRiskLevel.LOW, List.of(),
                List.of(), List.of(), List.of());
        ComplianceRiskDetailResponse response = riskMapper.toDetailResponse(row, risk);

        assertThat(response.updatedById()).isEqualTo(editor.getId());
        assertThat(response.updatedByFirstName()).isEqualTo("Ada");
        assertThat(response.updatedByLastName()).isEqualTo("Lovelace");
        assertThat(response.version()).isEqualTo(5);
    }

    /**
     * Purpose:
     * Checks that the detail response carries the IDs of the risk's stored asset, requirement and vulnerability links,
     * each list sorted by text, and empty lists for a risk without links.
     *
     * Bigger picture:
     * The edit screen sends these lists back unchanged as the full sets of the update, so they must hold every stored
     * link, also one the display lists leave out, in a stable order and never null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toDetailResponse_storedLinks_carriesSortedIdListsAndEmptyListsWithoutLinks() {
        UUID low = UUID.fromString("00000000-0000-4000-8000-000000000001");
        UUID high = UUID.fromString("ffffffff-0000-4000-8000-000000000001");
        ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).build();
        risk.getAssets().add(ComplianceAsset.builder().id(high).build());
        risk.getAssets().add(ComplianceAsset.builder().id(low).build());
        risk.getRequirements().add(ComplianceRequirement.builder().id(high).build());
        risk.getRequirements().add(ComplianceRequirement.builder().id(low).build());
        risk.getVulnerabilities().add(Vulnerability.builder().id(high).build());
        risk.getVulnerabilities().add(Vulnerability.builder().id(low).build());
        ComplianceRisk unlinked = ComplianceRisk.builder().id(UUID.randomUUID()).build();

        ComplianceRiskDetailResponse response = riskMapper.toDetailResponse(riskMapper.toListResponse(risk, null,
                ComplianceRiskLevel.LOW, List.of(), List.of(), List.of(), List.of()), risk);
        ComplianceRiskDetailResponse empty = riskMapper.toDetailResponse(riskMapper.toListResponse(unlinked, null,
                ComplianceRiskLevel.LOW, List.of(), List.of(), List.of(), List.of()), unlinked);

        assertThat(response.assetIds()).containsExactly(low, high);
        assertThat(response.requirementIds()).containsExactly(low, high);
        assertThat(response.vulnerabilityIds()).containsExactly(low, high);
        assertThat(empty.assetIds()).isEmpty();
        assertThat(empty.requirementIds()).isEmpty();
        assertThat(empty.vulnerabilityIds()).isEmpty();
    }

    /**
     * Purpose:
     * Checks that a control satisfying two linked requirements is listed once, in the order of the links.
     *
     * Bigger picture:
     * One control treats the risk once however many requirements it satisfies, and a stable order keeps the list from
     * shuffling between reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

    /**
     * Purpose:
     * Checks that a risk without requirements has no controls.
     *
     * Bigger picture:
     * Controls reach a risk only through its requirements.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void deriveControls_noRequirement_isEmpty() {
        List<ComplianceRequirementControlLinkProjection> links = List.of(controlLink(UUID.randomUUID(),
                UUID.randomUUID(), "KCTL-01", "MFA", ComplianceControlOutcome.PASS));

        assertThat(riskMapper.deriveControls(Set.of(), links)).isEmpty();
    }

    /**
     * Purpose:
     * Checks that a vulnerability link row becomes a risk summary with the risk ID, key, title and the level the caller
     * passes.
     *
     * Bigger picture:
     * A vulnerability shows the risks it is linked to; the level comes from the level calculator, never from the row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toSummaryResponse_vulnerabilityLink_carriesTheRiskAndItsLevel() {
        UUID riskId = UUID.randomUUID();
        ComplianceRiskVulnerabilityLinkProjection link = mock(ComplianceRiskVulnerabilityLinkProjection.class);
        when(link.getRiskId()).thenReturn(riskId);
        when(link.getRiskKey()).thenReturn("KRSK-07");
        when(link.getRiskTitle()).thenReturn("Data leak");

        ComplianceRiskSummaryResponse summary = riskMapper.toSummaryResponse(link, ComplianceRiskLevel.HIGH);

        assertThat(summary).isEqualTo(new ComplianceRiskSummaryResponse(riskId, "KRSK-07", "Data leak",
                ComplianceRiskLevel.HIGH));
    }
}
