package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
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

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskApprovalCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskReviewCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRiskReview;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskReviewOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskReviewRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskLinkValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Pins the risk writes: every write checks the owner and the acceptance on the fields the request sets and the
 * assets against the organization, a new risk is a draft and gets its number and key before its first flush, an update
 * replaces the assets, a review is stored and moves the review days but never the approval, and a delete is a soft
 * delete.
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

    // The member who owns the risks of the requests.
    private static final UUID OWNER_ID = UUID.fromString("0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b");

    // The day of the owner's last approval of an approved risk.
    private static final LocalDate APPROVED_ON = LocalDate.of(2025, 12, 1);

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

    // Answers which controls of the organization exist, for the control links of an update.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Answers which live vulnerabilities of the organization exist, for the vulnerability links of an update.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    // Records each write.
    @Mock
    private LoggingService loggingService;

    // Stores the reviews of a risk.
    @Mock
    private ComplianceRiskReviewRepository reviewRepository;

    // The moment every write of these tests happens at.
    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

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
                riskValidator, new ComplianceRiskMapperHelper(assetValidator,
                        new ComplianceRiskLinkValidator(controlRepository, vulnerabilityQueryService, loggingService),
                        new ComplianceLinkSetReplacer()),
                riskQueryService, settingService, settingQueryService, loggingService, reviewRepository,
                Clock.fixed(NOW, ZoneOffset.UTC));
        lenient().when(riskRepository.saveAndFlush(any(ComplianceRisk.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    /**
     * Purpose:
     * Builds an open risk create request with likelihood 4, impact 3 and the one test asset.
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
        return new ComplianceRiskCreateRequest("Leak", "Data", null, OWNER_ID, 4, 3, treatment, null,
                ComplianceRiskLevel.LOW, ComplianceRiskStatus.OPEN, justification, List.of(asset.getId()));
    }

    /**
     * Purpose:
     * Builds the same risk fields as {@link #aCreateRequest} as an update request based on the given version, with
     * the given assets and no controls or vulnerabilities.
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
        return new ComplianceRiskUpdateRequest("Leak", "Data", null, OWNER_ID, 4, 3, treatment, null,
                ComplianceRiskLevel.LOW, ComplianceRiskStatus.OPEN, justification, assetIds, List.of(), List.of(),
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
         * Pins that a valid create is a draft, checks owner and acceptance, then takes number 4 and key KRSK-04 from the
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
            // A new risk is a draft without approval, waiting for its owner's approval.
            assertThat(risk.getApproval()).isEqualTo(ComplianceRiskApproval.DRAFT);
            assertThat(risk.getApprovedOn()).isNull();
            assertThat(risk.getApprovedById()).isNull();
            // The owner and acceptance checks ran before the number was issued, the risk was saved and answered.
            InOrder writeOrder = inOrder(riskValidator, settingService, riskRepository, riskQueryService);
            writeOrder.verify(riskValidator).ensureOwnerIsMember(organizationId, OWNER_ID);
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
         * Pins that a create strips the title, stores the blank category, description and
         * treatment plan as null and strips the justification before the checks read them.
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
                    OWNER_ID, 4, 3, ComplianceRiskTreatment.ACCEPTANCE, "   ", ComplianceRiskLevel.LOW,
                    ComplianceRiskStatus.OPEN, "  small  ", List.of(asset.getId())));

            // Assert
            // The padded texts are stripped and the blank ones are null.
            ComplianceRisk risk = theSavedRisk();
            assertThat(risk.getTitle()).isEqualTo("Token leak");
            assertThat(risk.getOwnerId()).isEqualTo(OWNER_ID);
            assertThat(risk.getCategory()).isNull();
            assertThat(risk.getDescription()).isNull();
            assertThat(risk.getTreatmentPlan()).isNull();
            assertThat(risk.getAcceptanceJustification()).isEqualTo("small");
            // The check reads the stripped justification.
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
            when(riskValidator.ensureRiskExistsForUpdate(organizationId, riskId)).thenReturn(risk);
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
            // The time of the edit always writes the risk row, so the version is raised once.
            assertThat(updatedRisk.getUpdatedAt()).isEqualTo(NOW);
            // The edit was checked against its version and the acceptance rule.
            verify(riskValidator).ensureVersion(organizationId, risk, 0L);
            verify(riskValidator).ensureOwnerIsMember(organizationId, OWNER_ID);
            verify(riskValidator).validateAcceptance(ComplianceRiskTreatment.REDUCTION, null);
        }

        /**
         * Purpose:
         * Pins that an edit naming an owner outside the organization saves nothing.
         *
         * Bigger picture:
         * The owner approves the treatment and accepts the residual risk, so only a member may be named.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("An owner who is no active member refuses the whole edit")
        void ownerNotMember_isRefusedAndNothingIsSaved() {
            // Arrange: the owner check refuses the named owner.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).number(2)
                    .key("KRSK-02").build();
            when(riskValidator.ensureRiskExistsForUpdate(organizationId, riskId)).thenReturn(risk);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_OWNER_NOT_MEMBER, Map.of()))
                    .when(riskValidator).ensureOwnerIsMember(organizationId, OWNER_ID);

            // Act and Assert: the edit is refused as invalid.
            assertThatThrownBy(() -> service.updateRisk(user, organizationId, riskId,
                    anUpdateRequest(ComplianceRiskTreatment.REDUCTION, null, List.of(asset.getId()), 0L)))
                    .isInstanceOf(ValidationException.class);

            // Assert: nothing was saved.
            verify(riskRepository, never()).saveAndFlush(any());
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
            when(riskValidator.ensureRiskExistsForUpdate(organizationId, riskId)).thenReturn(risk);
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
            when(riskValidator.ensureRiskExistsForUpdate(organizationId, riskId)).thenReturn(risk);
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
         * Pins that an update stores a blank justification as null, so the check sees no value instead of spaces.
         *
         * Bigger picture:
         * An acceptance needs a justification, and spaces must not pass for one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A blank justification reaches the check as none, not as spaces")
        void blankOptionals_reachTheChecksAsNull() {
            // Arrange: the organization has KRSK-02 and the asset.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).number(2)
                    .key("KRSK-02").build();
            when(riskValidator.ensureRiskExistsForUpdate(organizationId, riskId)).thenReturn(risk);
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));

            // Act: the admin saves a risk with padded texts and a blank justification.
            service.updateRisk(user, organizationId, riskId, new ComplianceRiskUpdateRequest(" Leak ", " Data ", null,
                    OWNER_ID, 4, 3, ComplianceRiskTreatment.REDUCTION, "  Rotate keys  ", ComplianceRiskLevel.LOW,
                    ComplianceRiskStatus.OPEN, " ", List.of(asset.getId()), List.of(), List.of(), 0L));

            // Assert
            // The padded texts are stripped and the blank justification is null.
            ComplianceRisk updatedRisk = theSavedRisk();
            assertThat(updatedRisk.getTitle()).isEqualTo("Leak");
            assertThat(updatedRisk.getCategory()).isEqualTo("Data");
            assertThat(updatedRisk.getOwnerId()).isEqualTo(OWNER_ID);
            assertThat(updatedRisk.getTreatmentPlan()).isEqualTo("Rotate keys");
            assertThat(updatedRisk.getAcceptanceJustification()).isNull();
            // The check saw no justification.
            verify(riskValidator).validateAcceptance(ComplianceRiskTreatment.REDUCTION, null);
        }

        /**
         * Purpose:
         * Builds an APPROVED risk whose assessment matches the update request of {@link #anUpdateRequest} with
         * REDUCTION, except for the one named field, which differs.
         *
         * Bigger picture:
         * Each reset case changes exactly one approved field, so the test shows that this field alone resets.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         * @param differingField the approved field that differs from the request, or null for none
         * @return the approved risk, returned by the locked lookup
         */
        private ComplianceRisk anApprovedRiskDifferingIn(String differingField) {
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).number(2)
                    .key("KRSK-02").title("Old title").category("Old").description("Old description")
                    .ownerId(OWNER_ID).likelihood(4).impact(3).treatment(ComplianceRiskTreatment.REDUCTION)
                    .residualLevel(ComplianceRiskLevel.LOW).status(ComplianceRiskStatus.IN_TREATMENT)
                    .approval(ComplianceRiskApproval.APPROVED).approvedOn(APPROVED_ON).approvedById(OWNER_ID).build();
            // Make the one field differ from what the request sends.
            if ("likelihood".equals(differingField)) {
                risk.setLikelihood(2);
            } else if ("impact".equals(differingField)) {
                risk.setImpact(5);
            } else if ("treatment".equals(differingField)) {
                risk.setTreatment(ComplianceRiskTreatment.AVOIDANCE);
            } else if ("treatmentPlan".equals(differingField)) {
                risk.setTreatmentPlan("Encrypt the backups.");
            } else if ("residualLevel".equals(differingField)) {
                risk.setResidualLevel(ComplianceRiskLevel.MEDIUM);
            } else if ("ownerId".equals(differingField)) {
                risk.setOwnerId(UUID.randomUUID());
            }
            when(riskValidator.ensureRiskExistsForUpdate(organizationId, riskId)).thenReturn(risk);
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));
            return risk;
        }

        /**
         * Purpose:
         * Pins that a change to any field the owner approved moves an APPROVED risk to IN_REVIEW and keeps the day
         * and the approver of that approval.
         *
         * Bigger picture:
         * ISO/IEC 27001 6.1.3 f): the owner approved one rating, treatment, plan, residual level and owner of record;
         * a different one waits for the owner's new approval.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         * @param field the approved field the edit changes
         */
        @ParameterizedTest
        @ValueSource(strings = {"likelihood", "impact", "treatment", "treatmentPlan", "residualLevel", "ownerId"})
        @DisplayName("A change to an approved field sends an approved risk back to IN_REVIEW, keeping the last approval")
        void approvedFieldChanged_movesTheRiskToInReview(String field) {
            // Arrange: an approved risk that differs from the request in the one field.
            anApprovedRiskDifferingIn(field);

            // Act: the admin saves the edit.
            service.updateRisk(user, organizationId, riskId,
                    anUpdateRequest(ComplianceRiskTreatment.REDUCTION, null, List.of(asset.getId()), 0L));

            // Assert: the risk is IN_REVIEW, with the day and the approver of its last approval.
            ComplianceRisk savedRisk = theSavedRisk();
            assertThat(savedRisk.getApproval()).isEqualTo(ComplianceRiskApproval.IN_REVIEW);
            assertThat(savedRisk.getApprovedOn()).isEqualTo(APPROVED_ON);
            assertThat(savedRisk.getApprovedById()).isEqualTo(OWNER_ID);
        }

        /**
         * Purpose:
         * Pins that an edit of the title, category, description and status keeps an APPROVED risk approved.
         *
         * Bigger picture:
         * Wording and progress are not what the owner approved, so editing them needs no new approval.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("An edit of the title, category, description or status keeps the approval")
        void otherFieldsChanged_keepTheApproval() {
            // Arrange: an approved risk with the request's assessment and other texts and status.
            anApprovedRiskDifferingIn(null);

            // Act: the admin saves the edit, which changes only the texts and the status.
            service.updateRisk(user, organizationId, riskId,
                    anUpdateRequest(ComplianceRiskTreatment.REDUCTION, null, List.of(asset.getId()), 0L));

            // Assert: the risk keeps its approval and takes the new texts.
            ComplianceRisk savedRisk = theSavedRisk();
            assertThat(savedRisk.getApproval()).isEqualTo(ComplianceRiskApproval.APPROVED);
            assertThat(savedRisk.getApprovedOn()).isEqualTo(APPROVED_ON);
            assertThat(savedRisk.getTitle()).isEqualTo("Leak");
            assertThat(savedRisk.getStatus()).isEqualTo(ComplianceRiskStatus.OPEN);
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
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceRiskServiceImpl#reviewRisk} records a review and applies it to the risk.
     *
     * Bigger picture:
     * A review is the dated owner approval and the planned reassessment ISO/IEC 27001 asks for, so each outcome must
     * leave the risk in the state the register promises.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    @Nested
    @DisplayName("Reviewing a risk")
    class ReviewRisk {

        // The day of the review.
        private final LocalDate reviewedOn = LocalDate.of(2026, 12, 1);

        // The planned day of the next review.
        private final LocalDate nextReviewOn = LocalDate.of(2027, 12, 1);

        /**
         * Purpose:
         * Builds a review request at version 4 with a padded note.
         *
         * Bigger picture:
         * The cases vary only the outcome; the note is padded to pin the strip.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @param outcome the outcome of the review
         * @return the request
         */
        private ComplianceRiskReviewCreateRequest aReview(ComplianceRiskReviewOutcome outcome) {
            return new ComplianceRiskReviewCreateRequest(reviewedOn, outcome, "  Reviewed with the owners.  ",
                    List.of(), nextReviewOn, 4L);
        }

        /**
         * Purpose:
         * Builds a draft risk at version 4 without an approval, and lets the lookup answer it.
         *
         * Bigger picture:
         * A draft shows whether an outcome approves the risk or leaves the approval alone.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @return the risk
         */
        private ComplianceRisk aDraftRisk() {
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId)
                    .approval(ComplianceRiskApproval.DRAFT).version(4L).build();
            when(riskValidator.ensureRiskExistsForUpdate(organizationId, riskId)).thenReturn(risk);
            when(reviewRepository.save(any(ComplianceRiskReview.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));
            return risk;
        }

        /**
         * Purpose:
         * Pins that a CHANGED or NO_CHANGE review moves only the review days and keeps the approval.
         *
         * Bigger picture:
         * A reassessment without an owner approval must not make a draft look approved.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @param outcome the outcome that does not approve
         */
        @ParameterizedTest
        @EnumSource(value = ComplianceRiskReviewOutcome.class, names = {"CHANGED", "NO_CHANGE"})
        @DisplayName("A review that does not approve moves the review days and keeps the approval as it was")
        void otherOutcome_keepsTheApproval(ComplianceRiskReviewOutcome outcome) {
            // Arrange: a draft risk reviewed by the admin alone.
            ComplianceRisk risk = aDraftRisk();
            ComplianceRiskReviewCreateRequest request = aReview(outcome);
            when(riskValidator.ensureReviewIsValid(organizationId, risk, request, user)).thenReturn(List.of(user));

            // Act: the admin records the review.
            service.reviewRisk(user, organizationId, riskId, request);

            // Assert
            // The risk is read under the row lock and checked before the review is stored.
            InOrder order = inOrder(riskValidator, reviewRepository);
            order.verify(riskValidator).ensureRiskExistsForUpdate(organizationId, riskId);
            order.verify(riskValidator).ensureReviewIsValid(organizationId, risk, request, user);
            order.verify(reviewRepository).save(any(ComplianceRiskReview.class));
            // The review is stored with the organization, the risk, the stripped note, the creator and the reviewer.
            ArgumentCaptor<ComplianceRiskReview> storedReview = ArgumentCaptor.forClass(ComplianceRiskReview.class);
            verify(reviewRepository).save(storedReview.capture());
            assertThat(storedReview.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(storedReview.getValue().getRiskId()).isEqualTo(riskId);
            assertThat(storedReview.getValue().getNote()).isEqualTo("Reviewed with the owners.");
            assertThat(storedReview.getValue().getOutcome()).isEqualTo(outcome);
            assertThat(storedReview.getValue().getCreatedById()).isEqualTo(user.getId());
            assertThat(storedReview.getValue().getReviewerIds()).containsExactly(user.getId());
            // The risk stays a draft without approval data, and its review days follow the review.
            ComplianceRisk savedRisk = theSavedRisk();
            assertThat(savedRisk.getApproval()).isEqualTo(ComplianceRiskApproval.DRAFT);
            assertThat(savedRisk.getApprovedOn()).isNull();
            assertThat(savedRisk.getApprovedById()).isNull();
            assertThat(savedRisk.getLastReviewedOn()).isEqualTo(reviewedOn);
            assertThat(savedRisk.getNextReviewOn()).isEqualTo(nextReviewOn);
            // The time of the review always writes the risk row, so the version is raised once.
            assertThat(savedRisk.getUpdatedAt()).isEqualTo(NOW);
        }

        /**
         * Purpose:
         * Pins that a CHANGED or NO_CHANGE review of an APPROVED risk keeps its approval, approval day and approver,
         * and moves only the review days.
         *
         * Bigger picture:
         * Only the risk owner approves a risk (ISO/IEC 27001 6.1.3 f), so a reassessment an admin records neither
         * grants nor withdraws the owner's approval.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         * @param outcome the reassessment outcome
         */
        @ParameterizedTest
        @EnumSource(value = ComplianceRiskReviewOutcome.class, names = {"CHANGED", "NO_CHANGE"})
        @DisplayName("A reassessment of an approved risk keeps its approval, approval day and approver")
        void reassessmentOfApprovedRisk_keepsTheApproval(ComplianceRiskReviewOutcome outcome) {
            // Arrange: a risk the owner approved on the first of June.
            ComplianceRisk risk = aDraftRisk();
            LocalDate approvedOn = LocalDate.of(2026, 6, 1);
            risk.setApproval(ComplianceRiskApproval.APPROVED);
            risk.setApprovedOn(approvedOn);
            UUID approverId = UUID.randomUUID();
            risk.setApprovedById(approverId);
            ComplianceRiskReviewCreateRequest request = aReview(outcome);
            when(riskValidator.ensureReviewIsValid(organizationId, risk, request, user)).thenReturn(List.of(user));

            // Act: the admin records the reassessment.
            service.reviewRisk(user, organizationId, riskId, request);

            // Assert: the approval stays as the owner gave it, and the review days follow the review.
            ComplianceRisk savedRisk = theSavedRisk();
            assertThat(savedRisk.getApproval()).isEqualTo(ComplianceRiskApproval.APPROVED);
            assertThat(savedRisk.getApprovedOn()).isEqualTo(approvedOn);
            assertThat(savedRisk.getApprovedById()).isEqualTo(approverId);
            assertThat(savedRisk.getLastReviewedOn()).isEqualTo(reviewedOn);
            assertThat(savedRisk.getNextReviewOn()).isEqualTo(nextReviewOn);
        }

        /**
         * Purpose:
         * Pins that a refused review stores nothing and leaves the risk as it was.
         *
         * Bigger picture:
         * A stale or invalid review must not raise the version or leave a half-written history.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A refused review stores nothing and leaves the risk unsaved")
        void refusedReview_storesNothing() {
            // Arrange: the risk changed since the client read it.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).version(5L).build();
            when(riskValidator.ensureRiskExistsForUpdate(organizationId, riskId)).thenReturn(risk);
            ComplianceRiskReviewCreateRequest request = aReview(ComplianceRiskReviewOutcome.NO_CHANGE);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_RISK_VERSION_OUTDATED, Map.of()))
                    .when(riskValidator).ensureReviewIsValid(organizationId, risk, request, user);

            // Act and Assert: the review is refused as a conflict.
            assertThatThrownBy(() -> service.reviewRisk(user, organizationId, riskId, request))
                    .isInstanceOf(ConflictException.class);

            // Assert: nothing was saved.
            verify(reviewRepository, never()).save(any());
            verify(riskRepository, never()).saveAndFlush(any());
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceRiskServiceImpl#approveRisk} records the owner's approval.
     *
     * Bigger picture:
     * ISO/IEC 27001 6.1.3 f): the risk owner approves the treatment plan and accepts the residual risk; the approval
     * must show on the risk and stay in its history.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Nested
    @DisplayName("Approving a risk")
    class ApproveRisk {

        // The day of the approval, as the validator returns it.
        private final LocalDate today = LocalDate.of(2026, 12, 9);

        // The next review the owner plans.
        private final LocalDate nextReviewOn = LocalDate.of(2027, 12, 9);

        /**
         * Purpose:
         * Makes the locked lookup return the risk and the review save return its argument.
         *
         * Bigger picture:
         * The approval reads the risk under the row lock and stores one review.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         * @param risk the risk to approve
         */
        private void givenTheRisk(ComplianceRisk risk) {
            when(riskValidator.ensureRiskExistsForUpdate(organizationId, riskId)).thenReturn(risk);
            when(reviewRepository.save(any(ComplianceRiskReview.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));
        }

        /**
         * Purpose:
         * Pins that the owner's approval of a draft approves it today by the owner, moves its review days, and stores
         * an APPROVED review by the owner with the default note when none is given.
         *
         * Bigger picture:
         * The register shows who approved and when, and the history keeps every approval.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("The owner's approval approves the risk today, moves its review days and is kept in the history")
        void ownerApproval_approvesTheRiskAndStoresTheReview() {
            // Arrange: a draft risk owned by the user, and a valid approval without a note.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId)
                    .ownerId(user.getId()).approval(ComplianceRiskApproval.DRAFT).version(4L).build();
            givenTheRisk(risk);
            ComplianceRiskApprovalCreateRequest request = new ComplianceRiskApprovalCreateRequest(nextReviewOn, " ",
                    4L);
            when(riskValidator.ensureApprovalIsValid(organizationId, risk, request, user)).thenReturn(today);

            // Act: the owner approves.
            service.approveRisk(user, organizationId, riskId, request);

            // Assert
            // The risk is read under the row lock and checked before the review is stored.
            InOrder order = inOrder(riskValidator, reviewRepository);
            order.verify(riskValidator).ensureRiskExistsForUpdate(organizationId, riskId);
            order.verify(riskValidator).ensureApprovalIsValid(organizationId, risk, request, user);
            order.verify(reviewRepository).save(any(ComplianceRiskReview.class));
            // The review is the owner's APPROVED review of today, with the default note.
            ArgumentCaptor<ComplianceRiskReview> storedReview = ArgumentCaptor.forClass(ComplianceRiskReview.class);
            verify(reviewRepository).save(storedReview.capture());
            ComplianceRiskReview review = storedReview.getValue();
            assertThat(review.getOrganizationId()).isEqualTo(organizationId);
            assertThat(review.getRiskId()).isEqualTo(riskId);
            assertThat(review.getOutcome()).isEqualTo(ComplianceRiskReviewOutcome.APPROVED);
            assertThat(review.getReviewedOn()).isEqualTo(today);
            assertThat(review.getNextReviewOn()).isEqualTo(nextReviewOn);
            assertThat(review.getNote()).isEqualTo(ComplianceRiskConstant.APPROVAL_DEFAULT_NOTE);
            assertThat(review.getCreatedById()).isEqualTo(user.getId());
            assertThat(review.getReviewerIds()).containsExactly(user.getId());
            // The risk is approved today by the owner, and its review days follow the approval.
            ComplianceRisk savedRisk = theSavedRisk();
            assertThat(savedRisk.getApproval()).isEqualTo(ComplianceRiskApproval.APPROVED);
            assertThat(savedRisk.getApprovedOn()).isEqualTo(today);
            assertThat(savedRisk.getApprovedById()).isEqualTo(user.getId());
            assertThat(savedRisk.getLastReviewedOn()).isEqualTo(today);
            assertThat(savedRisk.getNextReviewOn()).isEqualTo(nextReviewOn);
            assertThat(savedRisk.getUpdatedById()).isEqualTo(user.getId());
            assertThat(savedRisk.getUpdatedAt()).isEqualTo(NOW);
        }

        /**
         * Purpose:
         * Pins that the owner approves an APPROVED risk again, moving its approval day, with the stripped note.
         *
         * Bigger picture:
         * ISO/IEC 27001 8.2: the owner re-approves at planned intervals, so an approved risk is not refused.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("The owner approves an approved risk again, with the new day and the stripped note")
        void approvedRisk_isApprovedAgain() {
            // Arrange: a risk the owner approved a year ago.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId)
                    .ownerId(user.getId()).approval(ComplianceRiskApproval.APPROVED).approvedOn(APPROVED_ON)
                    .approvedById(user.getId()).version(7L).build();
            givenTheRisk(risk);
            ComplianceRiskApprovalCreateRequest request = new ComplianceRiskApprovalCreateRequest(nextReviewOn,
                    "  Residual risk still accepted.  ", 7L);
            when(riskValidator.ensureApprovalIsValid(organizationId, risk, request, user)).thenReturn(today);

            // Act: the owner approves again.
            service.approveRisk(user, organizationId, riskId, request);

            // Assert: the risk carries today's approval and the review the stripped note.
            ComplianceRisk savedRisk = theSavedRisk();
            assertThat(savedRisk.getApproval()).isEqualTo(ComplianceRiskApproval.APPROVED);
            assertThat(savedRisk.getApprovedOn()).isEqualTo(today);
            ArgumentCaptor<ComplianceRiskReview> storedReview = ArgumentCaptor.forClass(ComplianceRiskReview.class);
            verify(reviewRepository).save(storedReview.capture());
            assertThat(storedReview.getValue().getNote()).isEqualTo("Residual risk still accepted.");
        }

        /**
         * Purpose:
         * Pins that a refused approval stores nothing and leaves the risk unsaved.
         *
         * Bigger picture:
         * A member who is not the owner must leave no trace in the history and raise no version.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("A refused approval stores nothing and leaves the risk unsaved")
        void refusedApproval_storesNothing() {
            // Arrange: the caller does not own the risk.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).ownerId(OWNER_ID).version(1L).build();
            when(riskValidator.ensureRiskExistsForUpdate(organizationId, riskId)).thenReturn(risk);
            ComplianceRiskApprovalCreateRequest request = new ComplianceRiskApprovalCreateRequest(nextReviewOn, null,
                    1L);
            doThrow(new ForbiddenException(ExceptionDomainKazanError.SEC_COMPLIANCE_RISK_NOT_OWNER, Map.of()))
                    .when(riskValidator).ensureApprovalIsValid(organizationId, risk, request, user);

            // Act and Assert: the approval is refused.
            assertThatThrownBy(() -> service.approveRisk(user, organizationId, riskId, request))
                    .isInstanceOf(ForbiddenException.class);

            // Assert: nothing was saved.
            verify(reviewRepository, never()).save(any());
            verify(riskRepository, never()).saveAndFlush(any());
        }
    }
}
