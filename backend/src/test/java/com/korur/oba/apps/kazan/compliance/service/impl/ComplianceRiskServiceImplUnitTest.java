package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDrillQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskLinkValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Pins the risk writes: every write checks the approval and the acceptance on the fields the request sets and the
 * assets against the organization, a new risk gets its number and key before its first flush, an update replaces the
 * assets, and a delete is a soft delete.
 *
 * Bigger picture:
 * The risk register is what an organization presents for ISO/IEC 27001 risk assessment and treatment, so a refused
 * write must not use up a number, and a deleted risk stays in the database for the records that cite it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing compliance risks")
class ComplianceRiskServiceImplUnitTest {

    // The organization that owns the risks.
    private final UUID organizationId = UUID.randomUUID();

    // The risk that the update and delete tests change.
    private final UUID riskId = UUID.randomUUID();

    // The admin who writes the risk.
    private final User user = User.builder().id(UUID.randomUUID()).build();

    // The one asset every request names.
    private final ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).build();

    // Saves and soft deletes the risks.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // Finds the risk and checks approval and acceptance.
    @Mock
    private ComplianceRiskValidator riskValidator;

    // Checks that every asset belongs to the organization.
    @Mock
    private ComplianceAssetValidator assetValidator;

    // Builds the answer after the write.
    @Mock
    private ComplianceRiskQueryService riskQueryService;

    // Issues the next risk number.
    @Mock
    private KeySequenceService settingService;

    // Reads the risk key prefix.
    @Mock
    private KeySequenceQueryService settingQueryService;

    // Answers which live vulnerabilities of the organization exist, for the vulnerability links of an update.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    // Names the drills that test a risk.
    @Mock
    private ComplianceDrillQueryService drillQueryService;

    // Records each write.
    @Mock
    private LoggingService loggingService;

    // The service under test, built with the real generated mapper.
    private ComplianceRiskServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real risk mapper and mapper helper and lets a save answer the risk it was given.
     *
     * Bigger picture:
     * The real mapper keeps the test honest about which request field lands on the risk, and the real helper about
     * which assets a create links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceRiskServiceImpl(riskRepository, Mappers.getMapper(ComplianceRiskMapper.class),
                riskValidator, new ComplianceRiskMapperHelper(assetValidator, riskValidator,
                        new ComplianceRiskLinkValidator(vulnerabilityQueryService, loggingService),
                        new ComplianceLinkSetReplacer()),
                riskQueryService, settingService, settingQueryService, drillQueryService, loggingService);
        lenient().when(riskRepository.saveAndFlush(any(ComplianceRisk.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    /**
     * Purpose:
     * Builds an approved, open risk create request with likelihood 4, impact 3 and the one test asset.
     *
     * Bigger picture:
     * Tests vary only the treatment and the acceptance justification, the fields the acceptance rule reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param treatment the chosen treatment
     * @param justification the acceptance justification, or null
     * @return the risk create request
     */
    private ComplianceRiskCreateRequest aCreateRequest(ComplianceRiskTreatment treatment, String justification) {
        return new ComplianceRiskCreateRequest("Leak", "Data", null, "CISO", 4, 3, treatment, null,
                ComplianceRiskLevel.LOW, ComplianceRiskStatus.OPEN, ComplianceRiskApproval.APPROVED,
                LocalDate.of(2026, 11, 18), "Ada Lovelace (CISO)", justification, List.of(asset.getId()));
    }

    /**
     * Purpose:
     * Builds the same risk fields as {@link #aCreateRequest} as an update request based on the given version, with
     * the given assets and no requirements or vulnerabilities.
     *
     * Bigger picture:
     * An update carries the full link lists, which replace the stored links, and names the version it was edited
     * against, so the tests can send the stored one or a stale one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param treatment the chosen treatment
     * @param justification the acceptance justification, or null
     * @param assetIds the assets the risk must be linked to after the update
     * @param version the risk version the edit is based on
     * @return the risk update request
     */
    private ComplianceRiskUpdateRequest anUpdateRequest(ComplianceRiskTreatment treatment, String justification,
                                                        List<UUID> assetIds, long version) {
        return new ComplianceRiskUpdateRequest("Leak", "Data", null, "CISO", 4, 3, treatment, null,
                ComplianceRiskLevel.LOW, ComplianceRiskStatus.OPEN, ComplianceRiskApproval.APPROVED,
                LocalDate.of(2026, 11, 18), "Ada Lovelace (CISO)", justification, assetIds, List.of(), List.of(),
                version);
    }

    /**
     * Purpose:
     * Captures the one risk handed to the save.
     *
     * Bigger picture:
     * The service builds the entity itself, so the test reads it back from the save to check its fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return the saved risk
     */
    private ComplianceRisk theSavedRisk() {
        ArgumentCaptor<ComplianceRisk> savedRisk = ArgumentCaptor.forClass(ComplianceRisk.class);
        verify(riskRepository).saveAndFlush(savedRisk.capture());
        return savedRisk.getValue();
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceRiskServiceImpl#createRisk} records a new risk.
     *
     * Bigger picture:
     * A create is the only write that issues a number, so the order of the checks and the counter matters most here,
     * and the checks must read the texts as they will be stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Recording a new risk")
    class CreateRisk {

        /**
         * Purpose:
         * Pins that a valid create checks approval and acceptance, then takes number 4 and key KRSK-04 from the
         * counter and the prefix, links the asset and records the creator, all before the flush.
         *
         * Bigger picture:
         * The key must be set before the first flush, since the column is required, and the checks come first so a
         * refused risk takes no number.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A valid risk is checked first, then numbered and keyed before its first flush")
        void validRequest_checksTheAssessmentAndIssuesTheKeyBeforeTheFlush() {
            // Arrange: the asset belongs to the organization, the next risk number is 4 and the key prefix is KRSK.
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));
            when(settingService.nextNumber(organizationId, KeySequenceKind.RISK)).thenReturn(4);
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.RISK)).thenReturn("KRSK");

            // Act: the admin records a risk treated by reduction.
            service.createRisk(user, organizationId, aCreateRequest(ComplianceRiskTreatment.REDUCTION, null));

            // Assert
            // The risk is KRSK-04 of the organization, on the asset, created and edited by the admin.
            ComplianceRisk risk = theSavedRisk();
            assertThat(risk.getOrganizationId()).isEqualTo(organizationId);
            assertThat(risk.getNumber()).isEqualTo(4);
            assertThat(risk.getKey()).isEqualTo("KRSK-04");
            assertThat(risk.getAssets()).containsExactly(asset);
            assertThat(risk.getCreatedById()).isEqualTo(user.getId());
            assertThat(risk.getUpdatedById()).isEqualTo(user.getId());
            // The approval and acceptance checks ran before the number was issued, the risk was saved and answered.
            InOrder writeOrder = inOrder(riskValidator, settingService, riskRepository, riskQueryService);
            writeOrder.verify(riskValidator).validateApproval(ComplianceRiskApproval.APPROVED,
                    LocalDate.of(2026, 11, 18), "Ada Lovelace (CISO)");
            writeOrder.verify(riskValidator).validateAcceptance(ComplianceRiskTreatment.REDUCTION, null);
            writeOrder.verify(settingService).nextNumber(organizationId, KeySequenceKind.RISK);
            writeOrder.verify(riskRepository).saveAndFlush(risk);
            writeOrder.verify(riskQueryService).toDetailResponse(organizationId, risk);
        }

        /**
         * Purpose:
         * Pins that an accepted risk without a justification is refused before a number is issued or anything is
         * saved.
         *
         * Bigger picture:
         * ISO/IEC 27001 asks risk owners to approve a retained risk, and a gap in the numbers would look like a
         * deleted risk in an audit.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An accepted risk without a justification is refused before a number is issued")
        void acceptanceWithoutJustification_isRefusedBeforeANumberIsIssued() {
            // Arrange: the acceptance rule refuses an accepted risk without a justification.
            doThrow(new ValidationException(
                    ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_ACCEPTANCE_JUSTIFICATION_REQUIRED, Map.of()))
                    .when(riskValidator).validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, null);

            // Act and Assert: the create is refused as invalid.
            assertThatThrownBy(() -> service.createRisk(user, organizationId,
                    aCreateRequest(ComplianceRiskTreatment.ACCEPTANCE, null))).isInstanceOf(ValidationException.class);

            // Assert: no number was issued and nothing was saved.
            verify(settingService, never()).nextNumber(organizationId, KeySequenceKind.RISK);
            verify(riskRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Pins that a create strips the title and the owner role, stores the blank category, description and
         * treatment plan as null and strips the approver and the justification before the checks read them.
         *
         * Bigger picture:
         * A blank category would show as an empty value instead of none, and the acceptance check must see the
         * stripped justification.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Padded texts are stripped and blank optional texts stored as none before the checks")
        void paddedTextsAndBlankOptionals_stripsAndClearsBeforeTheChecks() {
            // Arrange: the asset belongs to the organization and the key prefix is KRSK.
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.RISK)).thenReturn("KRSK");

            // Act: the admin records an accepted risk with padded texts and blank optional texts.
            service.createRisk(user, organizationId, new ComplianceRiskCreateRequest("  Token leak  ", "  ", " ",
                    "  CISO  ", 4, 3, ComplianceRiskTreatment.ACCEPTANCE, "   ", ComplianceRiskLevel.LOW,
                    ComplianceRiskStatus.OPEN, ComplianceRiskApproval.APPROVED, LocalDate.of(2026, 11, 18),
                    "  Ada Lovelace (CISO)  ", "  small  ", List.of(asset.getId())));

            // Assert
            // The padded texts are stripped and the blank ones are null.
            ComplianceRisk risk = theSavedRisk();
            assertThat(risk.getTitle()).isEqualTo("Token leak");
            assertThat(risk.getOwnerRole()).isEqualTo("CISO");
            assertThat(risk.getCategory()).isNull();
            assertThat(risk.getDescription()).isNull();
            assertThat(risk.getTreatmentPlan()).isNull();
            assertThat(risk.getApprovedBy()).isEqualTo("Ada Lovelace (CISO)");
            assertThat(risk.getAcceptanceJustification()).isEqualTo("small");
            // The checks read the stripped approver and justification.
            verify(riskValidator).validateApproval(ComplianceRiskApproval.APPROVED, LocalDate.of(2026, 11, 18),
                    "Ada Lovelace (CISO)");
            verify(riskValidator).validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, "small");
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceRiskServiceImpl#updateRisk} edits a risk.
     *
     * Bigger picture:
     * An update replaces the assessment and the links but never the identity of the risk, and must not overwrite a
     * save it has not seen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Editing a risk")
    class UpdateRisk {

        /**
         * Purpose:
         * Pins that an update replaces the title, keeps key KRSK-02, makes the asset links exactly the requested
         * list, records the editor and checks the acceptance again.
         *
         * Bigger picture:
         * Records that cite KRSK-02 must still point at the same risk after any edit, and the asset list of the body
         * is the whole new set, so an asset left out is unlinked.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit replaces the assets with the requested list and keeps the key")
        void validRequest_replacesTheAssetsAndKeepsTheKey() {
            // Arrange
            // KRSK-02 is linked to an old asset; the edit names the test asset of the organization instead.
            ComplianceAsset oldAsset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).number(2)
                    .key("KRSK-02").build();
            risk.getAssets().add(oldAsset);
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));

            // Act: the admin saves the risk with the new asset list.
            service.updateRisk(user, organizationId, riskId,
                    anUpdateRequest(ComplianceRiskTreatment.REDUCTION, null, List.of(asset.getId()), 0L));

            // Assert
            // The risk is on the test asset only, still KRSK-02, with the new title and the admin as editor.
            ComplianceRisk updatedRisk = theSavedRisk();
            assertThat(updatedRisk.getAssets()).containsExactly(asset);
            assertThat(updatedRisk.getKey()).isEqualTo("KRSK-02");
            assertThat(updatedRisk.getTitle()).isEqualTo("Leak");
            assertThat(updatedRisk.getUpdatedById()).isEqualTo(user.getId());
            // The edit was checked against its version and the acceptance rule.
            verify(riskValidator).ensureVersion(organizationId, risk, 0L);
            verify(riskValidator).validateAcceptance(ComplianceRiskTreatment.REDUCTION, null);
        }

        /**
         * Purpose:
         * Pins that an asset id outside the organization refuses the whole update, so neither the fields nor the
         * links are saved.
         *
         * Bigger picture:
         * A risk may only point at assets of its own organization, and a half-applied edit would leave the register
         * in a state nobody asked for.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An asset outside the organization refuses the whole edit")
        void unknownAsset_isRefusedAndNothingIsSaved() {
            // Arrange: the edit names an asset the organization does not have.
            UUID unknownAssetId = UUID.randomUUID();
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).build();
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
            when(assetValidator.ensureAssetsExist(organizationId, List.of(unknownAssetId))).thenThrow(
                    new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND, Map.of()));

            // Act and Assert: the edit is refused as invalid.
            assertThatThrownBy(() -> service.updateRisk(user, organizationId, riskId,
                    anUpdateRequest(ComplianceRiskTreatment.REDUCTION, null, List.of(unknownAssetId), 0L)))
                    .isInstanceOf(ValidationException.class);

            // Assert: nothing was saved.
            verify(riskRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Pins that a stale version is refused before any field changes or anything is saved.
         *
         * Bigger picture:
         * Someone saved the risk or its links after this client read it, so the edit must not overwrite that change.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on a stale version is refused and changes nothing")
        void staleVersion_throwsConflictAndChangesNothing() {
            // Arrange: the risk "Old" is at version 5; the edit is based on version 4.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).title("Old")
                    .version(5L).build();
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_RISK_VERSION_OUTDATED, Map.of()))
                    .when(riskValidator).ensureVersion(organizationId, risk, 4L);

            // Act and Assert: the edit is refused as a conflict.
            assertThatThrownBy(() -> service.updateRisk(user, organizationId, riskId,
                    anUpdateRequest(ComplianceRiskTreatment.REDUCTION, null, List.of(asset.getId()), 4L)))
                    .isInstanceOf(ConflictException.class);

            // Assert
            // The title is unchanged.
            assertThat(risk.getTitle()).isEqualTo("Old");
            // No asset was looked up and nothing was saved.
            verify(assetValidator, never()).ensureAssetsExist(any(), any());
            verify(riskRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Pins that an update stores a blank approver and justification as null, so the checks see no value instead
         * of spaces.
         *
         * Bigger picture:
         * An approval needs a named approver and an acceptance a justification, and spaces must not pass for either.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A blank approver and justification reach the checks as none, not as spaces")
        void blankOptionals_reachTheChecksAsNull() {
            // Arrange: the organization has KRSK-02 and the asset.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).number(2)
                    .key("KRSK-02").build();
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));

            // Act: the admin saves a draft with padded texts and a blank approver and justification.
            service.updateRisk(user, organizationId, riskId, new ComplianceRiskUpdateRequest(" Leak ", " Data ", null,
                    " CISO ", 4, 3, ComplianceRiskTreatment.REDUCTION, "  Rotate keys  ", ComplianceRiskLevel.LOW,
                    ComplianceRiskStatus.OPEN, ComplianceRiskApproval.DRAFT, null, "  ", " ", List.of(asset.getId()),
                    List.of(), List.of(), 0L));

            // Assert
            // The padded texts are stripped and the blank approver and justification are null.
            ComplianceRisk updatedRisk = theSavedRisk();
            assertThat(updatedRisk.getTitle()).isEqualTo("Leak");
            assertThat(updatedRisk.getCategory()).isEqualTo("Data");
            assertThat(updatedRisk.getOwnerRole()).isEqualTo("CISO");
            assertThat(updatedRisk.getTreatmentPlan()).isEqualTo("Rotate keys");
            assertThat(updatedRisk.getApprovedBy()).isNull();
            assertThat(updatedRisk.getAcceptanceJustification()).isNull();
            // The checks saw no approver and no justification.
            verify(riskValidator).validateApproval(ComplianceRiskApproval.DRAFT, null, null);
            verify(riskValidator).validateAcceptance(ComplianceRiskTreatment.REDUCTION, null);
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceRiskServiceImpl#deleteRisk} removes a risk from the register.
     *
     * Bigger picture:
     * A deleted risk is hidden, not removed, so its history stays.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Deleting a risk")
    class DeleteRisk {

        /**
         * Purpose:
         * Pins that a delete marks the risk deleted through the repository and never removes the row.
         *
         * Bigger picture:
         * The links and the row stay so the audit trail of a removed risk is kept.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A deleted risk is marked deleted and keeps its row and links")
        void riskOfTheOrganization_isMarkedDeletedWithoutRemovingItsLinks() {
            // Arrange: the organization has the risk.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).build();
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);

            // Act: the admin deletes the risk.
            service.deleteRisk(user, organizationId, riskId);

            // Assert: the risk is marked deleted and its row is never removed.
            verify(riskRepository).deleteByIdWithoutRelations(riskId);
            verify(riskRepository, never()).delete(any(ComplianceRisk.class));
        }

        @Test
        @DisplayName("A risk that drills test is refused and stays")
        void riskTestedByDrills_isRefusedAndStays() {
            // Arrange: two drills test the risk, and the validator refuses the delete for them.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).build();
            List<String> drillKeys = List.of("KDRL-01", "KDRL-02");
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
            when(drillQueryService.getKeysByRiskId(organizationId, riskId)).thenReturn(drillKeys);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_RISK_HAS_DRILLS,
                    Map.of("drillKeys", drillKeys))).when(riskValidator).ensureNotTestedByDrills(risk, drillKeys);

            // Act and Assert: the delete is refused and the risk is not marked deleted.
            assertThatThrownBy(() -> service.deleteRisk(user, organizationId, riskId))
                    .isInstanceOf(ConflictException.class);
            verify(riskRepository, never()).deleteByIdWithoutRelations(any(UUID.class));
        }
    }
}
