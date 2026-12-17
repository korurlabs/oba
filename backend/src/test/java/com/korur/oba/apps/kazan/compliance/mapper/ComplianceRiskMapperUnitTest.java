package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskApproverResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskOwnerResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskVulnerabilityResponse;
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
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Pins what the risk mapper stores and builds: stripped required texts, blank optional texts as none, the fields only
 * the service and the database may set left unset, the level the caller passes placed in the response, the controls
 * chosen to treat a risk and the requirements derived from them, and the editor fields of the saved editor.
 *
 * Bigger picture:
 * The risk register is what an organization presents for ISO/IEC 27001 risk treatment, so the score must come from the
 * database, the key from the counter and the requirements from the controls the risk is linked to, never from the
 * request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 */
class ComplianceRiskMapperUnitTest {

    // The generated mapper needs no Spring context, so the test builds it directly.
    private final ComplianceRiskMapper riskMapper = new ComplianceRiskMapperImpl();

    // The member who owns the risks of the requests.
    private static final UUID OWNER_ID = UUID.fromString("0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b");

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
    private static ComplianceRiskCreateRequest aRiskCreateRequest(String title, String category,
                                                                  ComplianceRiskTreatment treatment,
                                                                  String justification) {
        return new ComplianceRiskCreateRequest(title, category, "   ", OWNER_ID, 4, 3, treatment, "  plan  ",
                ComplianceRiskLevel.LOW, ComplianceRiskStatus.OPEN, justification, List.of(UUID.randomUUID()));
    }

    /**
     * Purpose:
     * Builds an open draft risk update request with likelihood 4, impact 3, padded texts, one asset, one control,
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
    private static ComplianceRiskUpdateRequest aRiskUpdateRequest(String title, String category, long version) {
        return new ComplianceRiskUpdateRequest(title, category, null, OWNER_ID, 4, 3, ComplianceRiskTreatment.REDUCTION,
                "  plan  ", ComplianceRiskLevel.LOW, ComplianceRiskStatus.OPEN, null, List.of(UUID.randomUUID()),
                List.of(UUID.randomUUID()), List.of(UUID.randomUUID()), version);
    }

    /**
     * Purpose:
     * Mocks one requirement met by a control of the risk, Annex A control A.5.15.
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
    private static ComplianceRiskRequirementLinkProjection anAccessControlRequirementLink(UUID riskId,
                                                                                         UUID requirementId) {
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
    private static ComplianceRiskVulnerabilityLinkProjection anOpenHeapOverflowLink(UUID riskId, UUID vulnerabilityId) {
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
     * Mocks one row of the risk to control join.
     *
     * Bigger picture:
     * The controls of a risk come from these rows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-09
     * @param controlId the id of the control
     * @param controlKey the key of the control
     * @param controlName the name of the control
     * @param outcome the outcome of the control
     * @return the mocked link row
     */
    private static ComplianceControlLinkProjection aRiskControlLink(UUID controlId, String controlKey,
                                                                   String controlName,
                                                                   ComplianceControlOutcome outcome) {
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getControlId()).thenReturn(controlId);
        when(link.getControlKey()).thenReturn(controlKey);
        when(link.getControlName()).thenReturn(controlName);
        when(link.getOutcome()).thenReturn(outcome);
        return link;
    }

    /**
     * Purpose:
     * Builds a user with a name, as the last editor of a risk.
     *
     * Bigger picture:
     * The response shows the editor's name, which lives on the user's profile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param firstName the first name of the user
     * @param lastName the last name of the user
     * @return the user with a random id
     */
    private static User anEditor(String firstName, String lastName) {
        User editor = User.builder().id(UUID.randomUUID()).build();
        editor.getProfile().setFirstName(firstName);
        editor.getProfile().setLastName(lastName);
        return editor;
    }

    @Nested
    @DisplayName("Turning a create request into a new risk")
    class ToEntity {

        @Test
        @DisplayName("The texts and scales are copied exactly as sent, because stripping and clearing blanks is the service's job after the mapping")
        void paddedTextsAndBlankOptionals_areCopiedAsSent() {
            // Arrange: a request with a padded title and a blank category.
            ComplianceRiskCreateRequest createRequest = aRiskCreateRequest("  Token leak  ", "  ",
                    ComplianceRiskTreatment.REDUCTION, null);

            // Act: the request is mapped to a new risk.
            ComplianceRisk newRisk = riskMapper.toEntity(createRequest);

            // Assert: the texts and the likelihood and impact are copied unchanged.
            assertThat(newRisk.getTitle()).isEqualTo("  Token leak  ");
            assertThat(newRisk.getCategory()).isEqualTo("  ");
            assertThat(newRisk.getTreatmentPlan()).isEqualTo("  plan  ");
            assertThat(newRisk.getLikelihood()).isEqualTo(4);
            assertThat(newRisk.getImpact()).isEqualTo(3);
            assertThat(newRisk.getOwnerId()).isEqualTo(OWNER_ID);
        }

        @Test
        @DisplayName("The id, organization, number, key, score, editors, links and version stay unset, because the service and the database set them, while the acceptance justification is copied")
        void fullRequest_leavesTheFieldsOfTheServiceAndTheDatabaseUnset() {
            // Arrange: an accepted risk request with a padded justification.
            ComplianceRiskCreateRequest createRequest = aRiskCreateRequest("t", "Access",
                    ComplianceRiskTreatment.ACCEPTANCE, "  small  ");

            // Act: the request is mapped to a new risk.
            ComplianceRisk newRisk = riskMapper.toEntity(createRequest);

            // Assert: none of the fields the service or database sets were filled, and the justification is copied.
            assertThat(newRisk.getId()).isNull();
            assertThat(newRisk.getOrganizationId()).isNull();
            assertThat(newRisk.getNumber()).isZero();
            assertThat(newRisk.getKey()).isNull();
            assertThat(newRisk.getScore()).isZero();
            assertThat(newRisk.getCreatedById()).isNull();
            assertThat(newRisk.getUpdatedById()).isNull();
            assertThat(newRisk.getAssets()).isEmpty();
            assertThat(newRisk.getAcceptanceJustification()).isEqualTo("  small  ");
            assertThat(newRisk.getVersion()).isZero();
        }

        @Test
        @DisplayName("A new risk gets no approval from the request, because only its owner approves it")
        void createRequest_setsNoApproval() {
            // Arrange: a request for a new risk.
            ComplianceRiskCreateRequest createRequest = aRiskCreateRequest("t", null,
                    ComplianceRiskTreatment.REDUCTION, null);

            // Act: the request is mapped to a new risk.
            ComplianceRisk newRisk = riskMapper.toEntity(createRequest);

            // Assert: the approval, its day and its approver stay unset for the service.
            assertThat(newRisk.getApproval()).isNull();
            assertThat(newRisk.getApprovedOn()).isNull();
            assertThat(newRisk.getApprovedById()).isNull();
        }
    }

    @Nested
    @DisplayName("Applying an edit to a stored risk")
    class UpdateEntity {

        @Test
        @DisplayName("An edit replaces the title and clears optional texts sent as null, but keeps the stored version and the links, which only the service replaces")
        void nullOptional_isClearedAndTheVersionAndLinksAreKept() {
            // Arrange: a stored risk at version 2, and an edit read at version 9 with no category and one link of
            // each kind.
            ComplianceRisk storedRisk = ComplianceRisk.builder().title("old").category("Access").description("old")
                    .version(2).build();
            ComplianceRiskUpdateRequest updateRequest = aRiskUpdateRequest("new", null, 9);

            // Act: the edit is applied to the stored risk.
            riskMapper.updateEntity(storedRisk, updateRequest);

            // Assert: the title changes, the optional texts are cleared, the version and the link sets stay.
            assertThat(storedRisk.getTitle()).isEqualTo("new");
            assertThat(storedRisk.getCategory()).isNull();
            assertThat(storedRisk.getDescription()).isNull();
            assertThat(storedRisk.getVersion()).isEqualTo(2);
            assertThat(storedRisk.getAssets()).isEmpty();
            assertThat(storedRisk.getControls()).isEmpty();
            assertThat(storedRisk.getVulnerabilities()).isEmpty();
        }

        @Test
        @DisplayName("An edit keeps the stored approval, its day and its approver, because only the risk owner approves")
        void approvedRisk_keepsItsApproval() {
            // Arrange: a risk its owner approved on 1 December 2026.
            UUID approverId = UUID.randomUUID();
            ComplianceRisk storedRisk = ComplianceRisk.builder().approval(ComplianceRiskApproval.APPROVED)
                    .approvedOn(LocalDate.of(2026, 12, 1)).approvedById(approverId).build();

            // Act: an edit is applied to the stored risk.
            riskMapper.updateEntity(storedRisk, aRiskUpdateRequest("new", null, 0));

            // Assert: the approval, its day and its approver are as stored.
            assertThat(storedRisk.getApproval()).isEqualTo(ComplianceRiskApproval.APPROVED);
            assertThat(storedRisk.getApprovedOn()).isEqualTo(LocalDate.of(2026, 12, 1));
            assertThat(storedRisk.getApprovedById()).isEqualTo(approverId);
        }
    }

    @Nested
    @DisplayName("Building a row of the risk register")
    class ToListResponse {

        @Test
        @DisplayName("A row shows the stored score and places the level, assets, requirements, controls and vulnerabilities the caller decided")
        void linkedRisk_carriesLevelAssetsRequirementsControlsAndVulnerabilities() {
            // Arrange: a risk with score 12 linked to one asset, one passing control that meets one requirement and
            // one critical vulnerability.
            UUID assetId = UUID.randomUUID();
            UUID requirementId = UUID.randomUUID();
            UUID controlId = UUID.randomUUID();
            UUID vulnerabilityId = UUID.randomUUID();
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).number(7).key("KRSK-07")
                    .title("Token leak").ownerId(OWNER_ID).likelihood(3).impact(4).score(12)
                    .treatment(ComplianceRiskTreatment.REDUCTION).status(ComplianceRiskStatus.OPEN)
                    .approval(ComplianceRiskApproval.DRAFT).build();
            ComplianceAssetSummaryResponse threatenedAsset = new ComplianceAssetSummaryResponse(assetId, "KAST-03",
                    "Oba", ComplianceAssetLevel.HIGH);
            ComplianceRequirementControlResponse treatingControl = riskMapper.toControlResponse(
                    aRiskControlLink(controlId, "KCTL-01", "MFA", ComplianceControlOutcome.PASS));
            ComplianceRiskVulnerabilityResponse linkedVulnerability = riskMapper.toVulnerabilityResponse(
                    anOpenHeapOverflowLink(risk.getId(), vulnerabilityId), VulnerabilitySeverity.CRITICAL);

            // Act: the register row of the risk is built with a high level.
            ComplianceRiskListResponse riskRow = riskMapper.toListResponse(risk, null,
                    riskMapper.toOwnerResponse(OWNER_ID, null),
                    List.of(OrganizationMemberPosition.CISO, OrganizationMemberPosition.DPO),
                    riskMapper.toApproverResponse(OWNER_ID, null), ComplianceRiskLevel.HIGH,
                    List.of(threatenedAsset), List.of(anAccessControlRequirementLink(risk.getId(), requirementId)),
                    List.of(treatingControl), List.of(linkedVulnerability), true);

            // Assert: the score, level and every link are shown, and the editor fields are empty.
            assertThat(riskRow.score()).isEqualTo(12);
            assertThat(riskRow.level()).isEqualTo(ComplianceRiskLevel.HIGH);
            assertThat(riskRow.assets()).containsExactly(threatenedAsset);
            assertThat(riskRow.requirements()).hasSize(1);
            assertThat(riskRow.requirements().get(0).id()).isEqualTo(requirementId);
            assertThat(riskRow.requirements().get(0).code()).isEqualTo("A.5.15");
            assertThat(riskRow.controls()).containsExactly(treatingControl);
            assertThat(riskRow.vulnerabilities()).containsExactly(linkedVulnerability);
            assertThat(riskRow.updatedById()).isNull();
            assertThat(riskRow.updatedByFirstName()).isNull();
            assertThat(riskRow.reviewOverdue()).isTrue();
            assertThat(riskRow.owner().id()).isEqualTo(OWNER_ID);
            assertThat(riskRow.approvedBy().id()).isEqualTo(OWNER_ID);
            assertThat(riskRow.ownerPositions())
                    .containsExactly(OrganizationMemberPosition.CISO, OrganizationMemberPosition.DPO);
        }
    }

    @Nested
    @DisplayName("Describing the owner of a risk")
    class ToOwnerResponse {

        @Test
        @DisplayName("The owner is shown with the id stored on the risk and the names of the user behind it")
        void foundOwner_isShownWithNames() {
            // Arrange: Ada owns the risk.
            User owner = anEditor("Ada", "Lovelace");

            // Act: the owner is described.
            ComplianceRiskOwnerResponse riskOwner = riskMapper.toOwnerResponse(owner.getId(), owner);

            // Assert: the id and names are shown.
            assertThat(riskOwner.id()).isEqualTo(owner.getId());
            assertThat(riskOwner.firstName()).isEqualTo("Ada");
            assertThat(riskOwner.lastName()).isEqualTo("Lovelace");
        }

        @Test
        @DisplayName("An owner whose user is gone keeps the stored id and shows no name")
        void missingOwner_keepsTheIdWithoutNames() {
            // Act: the owner is described without a user.
            ComplianceRiskOwnerResponse riskOwner = riskMapper.toOwnerResponse(OWNER_ID, null);

            // Assert: the id stays and the names are empty.
            assertThat(riskOwner.id()).isEqualTo(OWNER_ID);
            assertThat(riskOwner.firstName()).isNull();
            assertThat(riskOwner.lastName()).isNull();
        }
    }

    @Nested
    @DisplayName("Describing the member who approved a risk")
    class ToApproverResponse {

        @Test
        @DisplayName("The approver is shown with the id stored on the risk and the names of the user behind it")
        void foundApprover_isShownWithNames() {
            // Arrange: Ada approved the risk as its owner.
            User approver = anEditor("Ada", "Lovelace");

            // Act: the approver is described.
            ComplianceRiskApproverResponse riskApprover = riskMapper.toApproverResponse(approver.getId(), approver);

            // Assert: the id and names are shown.
            assertThat(riskApprover.id()).isEqualTo(approver.getId());
            assertThat(riskApprover.firstName()).isEqualTo("Ada");
            assertThat(riskApprover.lastName()).isEqualTo("Lovelace");
        }

        @Test
        @DisplayName("An approver whose user is gone keeps the stored id and shows no name, as the approval is an audit record")
        void missingApprover_keepsTheIdWithoutNames() {
            // Act: the approver is described without a user.
            ComplianceRiskApproverResponse riskApprover = riskMapper.toApproverResponse(OWNER_ID, null);

            // Assert: the id stays and the names are empty.
            assertThat(riskApprover.id()).isEqualTo(OWNER_ID);
            assertThat(riskApprover.firstName()).isNull();
            assertThat(riskApprover.lastName()).isNull();
        }
    }

    @Nested
    @DisplayName("Describing a control that treats a risk")
    class ToControlResponse {

        @Test
        @DisplayName("A control chosen to treat the risk is shown with its key, name and outcome")
        void riskControlLink_isShownWithKeyNameAndOutcome() {
            // Arrange: a link to the failing Backups control.
            UUID controlId = UUID.randomUUID();
            ComplianceControlLinkProjection controlLink = aRiskControlLink(controlId, "KCTL-02", "Backups",
                    ComplianceControlOutcome.FAIL);

            // Act: the control is described.
            ComplianceRequirementControlResponse treatingControl = riskMapper.toControlResponse(controlLink);

            // Assert: the control's id, key, name and outcome are shown.
            assertThat(treatingControl.id()).isEqualTo(controlId);
            assertThat(treatingControl.key()).isEqualTo("KCTL-02");
            assertThat(treatingControl.name()).isEqualTo("Backups");
            assertThat(treatingControl.outcome()).isEqualTo(ComplianceControlOutcome.FAIL);
        }
    }

    @Nested
    @DisplayName("Describing a vulnerability linked to a risk")
    class ToVulnerabilityResponse {

        @Test
        @DisplayName("The vulnerability is shown with the severity the caller derived from its impact score, which the mapper only places")
        void vulnerabilityLink_carriesTheGivenSeverity() {
            // Arrange: a link to an open vulnerability with impact score 9.1.
            UUID vulnerabilityId = UUID.randomUUID();
            ComplianceRiskVulnerabilityLinkProjection vulnerabilityLink = anOpenHeapOverflowLink(UUID.randomUUID(),
                    vulnerabilityId);

            // Act: the vulnerability is described with a low severity.
            ComplianceRiskVulnerabilityResponse linkedVulnerability = riskMapper.toVulnerabilityResponse(
                    vulnerabilityLink, VulnerabilitySeverity.LOW);

            // Assert: the given severity is shown, not one derived from the score.
            assertThat(linkedVulnerability.id()).isEqualTo(vulnerabilityId);
            assertThat(linkedVulnerability.severity()).isEqualTo(VulnerabilitySeverity.LOW);
        }
    }

    @Nested
    @DisplayName("Building the detail of a risk")
    class ToDetailResponse {

        @Test
        @DisplayName("The detail shows who last changed the risk and the version the next write sends back")
        void savedEditor_isShownWithTheVersion() {
            // Arrange: a risk at version 5 last edited by Ada.
            User editor = anEditor("Ada", "Lovelace");
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).updatedById(editor.getId())
                    .version(5).build();

            // Act: the detail of the risk is built.
            ComplianceRiskDetailResponse riskDetail = riskMapper.toDetailResponse(risk, editor,
                    riskMapper.toOwnerResponse(editor.getId(), editor), List.of(), null, ComplianceRiskLevel.LOW,
                    List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), false, List.of());

            // Assert: the editor and the version are shown.
            assertThat(riskDetail.updatedById()).isEqualTo(editor.getId());
            assertThat(riskDetail.updatedByFirstName()).isEqualTo("Ada");
            assertThat(riskDetail.updatedByLastName()).isEqualTo("Lovelace");
            assertThat(riskDetail.version()).isEqualTo(5);
            assertThat(riskDetail.approvedBy()).isNull();
        }

        @Test
        @DisplayName("The asset, control and vulnerability IDs keep the order the caller sorted them in, and a risk without links still gets lists it can send back")
        void givenIds_keepTheCallersOrderAndEmptyStaysEmpty() {
            // Arrange: the caller sorted two asset IDs and one control ID, and found no vulnerability.
            UUID firstId = UUID.randomUUID();
            UUID secondId = UUID.randomUUID();
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).build();

            // Act: the detail of the risk is built with those IDs.
            ComplianceRiskDetailResponse riskDetail = riskMapper.toDetailResponse(risk, null,
                    riskMapper.toOwnerResponse(OWNER_ID, null), List.of(), null, ComplianceRiskLevel.LOW,
                    List.of(), List.of(), List.of(), List.of(), List.of(firstId, secondId), List.of(secondId),
                    List.of(), false, List.of());

            // Assert: the IDs keep the caller's order and the empty list stays an empty list.
            assertThat(riskDetail.assetIds()).containsExactly(firstId, secondId);
            assertThat(riskDetail.controlIds()).containsExactly(secondId);
            assertThat(riskDetail.vulnerabilityIds()).isNotNull().isEmpty();
        }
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
