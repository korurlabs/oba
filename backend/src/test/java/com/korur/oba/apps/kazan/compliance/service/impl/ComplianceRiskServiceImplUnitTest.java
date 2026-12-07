package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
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
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskLinkValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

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
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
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
    private ComplianceSettingService settingService;

    // Reads the risk key prefix.
    @Mock
    private ComplianceSettingQueryService settingQueryService;

    // Answers which live vulnerabilities of the organization exist, for the vulnerability links of an update.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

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
                        new ComplianceRiskLinkValidator(vulnerabilityQueryService, loggingService)), riskQueryService, settingService, settingQueryService, loggingService);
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
     * @updated 2026-12-06
     * @param treatment the chosen treatment
     * @param justification the acceptance justification, or null
     * @return the risk create request
     */
    private ComplianceRiskCreateRequest createRequest(ComplianceRiskTreatment treatment, String justification) {
        return new ComplianceRiskCreateRequest("Leak", "Data", null, "CISO", 4, 3, treatment, null,
                ComplianceRiskLevel.LOW, ComplianceRiskStatus.OPEN, ComplianceRiskApproval.APPROVED,
                LocalDate.of(2026, 11, 18), "Ada Lovelace (CISO)", justification, List.of(asset.getId()));
    }

    /**
     * Purpose:
     * Builds the same risk fields as {@link #createRequest} as an update request based on the given version, with
     * the given assets and no requirements or vulnerabilities.
     *
     * Bigger picture:
     * An update carries the full link lists, which replace the stored links, and names the version it was edited
     * against, so the tests can send the stored one or a stale one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param treatment the chosen treatment
     * @param justification the acceptance justification, or null
     * @param assetIds the assets the risk must be linked to after the update
     * @param version the risk version the edit is based on
     * @return the risk update request
     */
    private ComplianceRiskUpdateRequest updateRequest(ComplianceRiskTreatment treatment, String justification,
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
     * @updated 2026-12-06
     * @return the saved risk
     */
    private ComplianceRisk saved() {
        ArgumentCaptor<ComplianceRisk> captor = ArgumentCaptor.forClass(ComplianceRisk.class);
        verify(riskRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    /**
     * Purpose:
     * Groups the tests of a risk create.
     *
     * Bigger picture:
     * A create is the only write that issues a number, so the order of the checks and the counter matters most here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class CreateRisk {

        /**
         * Purpose:
         * Pins that a valid create checks approval and acceptance, then takes number 4 and key KRSK-04 from the counter
         * and the prefix, links the asset and records the creator, all before the flush.
         *
         * Bigger picture:
         * The key must be set before the first flush, since the column is required, and the checks come first so a
         * refused risk takes no number.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void validRequest_checksTheAssessmentAndIssuesTheKeyBeforeTheFlush() {
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));
            when(settingService.nextRiskNumber(organizationId)).thenReturn(4);
            when(settingQueryService.getRiskKeyPrefix(organizationId)).thenReturn("KRSK");

            service.createRisk(user, organizationId, createRequest(ComplianceRiskTreatment.REDUCTION, null));

            ComplianceRisk risk = saved();
            assertThat(risk.getOrganizationId()).isEqualTo(organizationId);
            assertThat(risk.getNumber()).isEqualTo(4);
            assertThat(risk.getKey()).isEqualTo("KRSK-04");
            assertThat(risk.getAssets()).containsExactly(asset);
            assertThat(risk.getCreatedById()).isEqualTo(user.getId());
            assertThat(risk.getUpdatedById()).isEqualTo(user.getId());
            InOrder order = inOrder(riskValidator, settingService, riskRepository, riskQueryService);
            order.verify(riskValidator).validateApproval(ComplianceRiskApproval.APPROVED, LocalDate.of(2026, 11, 18),
                    "Ada Lovelace (CISO)");
            order.verify(riskValidator).validateAcceptance(ComplianceRiskTreatment.REDUCTION, null);
            order.verify(settingService).nextRiskNumber(organizationId);
            order.verify(riskRepository).saveAndFlush(risk);
            order.verify(riskQueryService).toDetailResponse(organizationId, risk);
        }

        /**
         * Purpose:
         * Pins that an accepted risk without a justification is refused before a number is issued or anything is saved.
         *
         * Bigger picture:
         * ISO/IEC 27001 asks risk owners to approve a retained risk, and a gap in the numbers would look like a deleted
         * risk in an audit.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void acceptanceWithoutJustification_isRefusedBeforeANumberIsIssued() {
            doThrow(new ValidationException(
                    ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_ACCEPTANCE_JUSTIFICATION_REQUIRED, Map.of()))
                    .when(riskValidator).validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, null);

            assertThatThrownBy(() -> service.createRisk(user, organizationId,
                    createRequest(ComplianceRiskTreatment.ACCEPTANCE, null))).isInstanceOf(ValidationException.class);

            verify(settingService, never()).nextRiskNumber(organizationId);
            verify(riskRepository, never()).saveAndFlush(any());
        }
    }

    /**
     * Purpose:
     * Groups the tests of a risk update.
     *
     * Bigger picture:
     * An update replaces the assessment and the links but never the identity of the risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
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
         * @updated 2026-12-06
         */
        @Test
        void validRequest_replacesTheAssetsAndKeepsTheKey() {
            ComplianceAsset old = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).number(2)
                    .key("KRSK-02").build();
            risk.getAssets().add(old);
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));

            service.updateRisk(user, organizationId, riskId,
                    updateRequest(ComplianceRiskTreatment.REDUCTION, null, List.of(asset.getId()), 0L));

            ComplianceRisk updated = saved();
            assertThat(updated.getAssets()).containsExactly(asset);
            assertThat(updated.getKey()).isEqualTo("KRSK-02");
            assertThat(updated.getTitle()).isEqualTo("Leak");
            assertThat(updated.getUpdatedById()).isEqualTo(user.getId());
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
         * @updated 2026-12-06
         */
        @Test
        void unknownAsset_isRefusedAndNothingIsSaved() {
            UUID unknown = UUID.randomUUID();
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).build();
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
            when(assetValidator.ensureAssetsExist(organizationId, List.of(unknown))).thenThrow(new ValidationException(
                    ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND, Map.of()));

            assertThatThrownBy(() -> service.updateRisk(user, organizationId, riskId,
                    updateRequest(ComplianceRiskTreatment.REDUCTION, null, List.of(unknown), 0L)))
                    .isInstanceOf(ValidationException.class);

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
         * @updated 2026-12-06
         */
        @Test
        void staleVersion_throwsConflictAndChangesNothing() {
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).title("Old")
                    .version(5L).build();
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_RISK_VERSION_OUTDATED, Map.of()))
                    .when(riskValidator).ensureVersion(organizationId, risk, 4L);

            assertThatThrownBy(() -> service.updateRisk(user, organizationId, riskId,
                    updateRequest(ComplianceRiskTreatment.REDUCTION, null, List.of(asset.getId()), 4L)))
                    .isInstanceOf(ConflictException.class);

            assertThat(risk.getTitle()).isEqualTo("Old");
            verify(assetValidator, never()).ensureAssetsExist(any(), any());
            verify(riskRepository, never()).saveAndFlush(any());
        }
    }

    /**
     * Purpose:
     * Groups the tests of the text normalisation of a risk create and update.
     *
     * Bigger picture:
     * The mapper copies texts as sent, so the service strips them and stores a blank optional text as null before the
     * approval and acceptance checks read them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    class NormalizeTexts {

        /**
         * Purpose:
         * Pins that a create strips the title and the owner role, stores the blank category, description and treatment
         * plan as null and strips the approver and the justification before the checks read them.
         *
         * Bigger picture:
         * A blank category would show as an empty value instead of none, and the acceptance check must see the stripped
         * justification.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        void create_paddedTextsAndBlankOptionals_stripsAndClearsBeforeTheChecks() {
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));
            when(settingQueryService.getRiskKeyPrefix(organizationId)).thenReturn("KRSK");

            service.createRisk(user, organizationId, new ComplianceRiskCreateRequest("  Token leak  ", "  ", " ",
                    "  CISO  ", 4, 3, ComplianceRiskTreatment.ACCEPTANCE, "   ", ComplianceRiskLevel.LOW,
                    ComplianceRiskStatus.OPEN, ComplianceRiskApproval.APPROVED, LocalDate.of(2026, 11, 18),
                    "  Ada Lovelace (CISO)  ", "  small  ", List.of(asset.getId())));

            ComplianceRisk risk = saved();
            assertThat(risk.getTitle()).isEqualTo("Token leak");
            assertThat(risk.getOwnerRole()).isEqualTo("CISO");
            assertThat(risk.getCategory()).isNull();
            assertThat(risk.getDescription()).isNull();
            assertThat(risk.getTreatmentPlan()).isNull();
            assertThat(risk.getApprovedBy()).isEqualTo("Ada Lovelace (CISO)");
            assertThat(risk.getAcceptanceJustification()).isEqualTo("small");
            verify(riskValidator).validateApproval(ComplianceRiskApproval.APPROVED, LocalDate.of(2026, 11, 18),
                    "Ada Lovelace (CISO)");
            verify(riskValidator).validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, "small");
        }

        /**
         * Purpose:
         * Pins that an update stores a blank approver and justification as null, so the checks see no value instead of
         * spaces.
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
        void update_blankOptionals_reachTheChecksAsNull() {
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).number(2)
                    .key("KRSK-02").build();
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));

            service.updateRisk(user, organizationId, riskId, new ComplianceRiskUpdateRequest(" Leak ", " Data ", null,
                    " CISO ", 4, 3, ComplianceRiskTreatment.REDUCTION, "  Rotate keys  ", ComplianceRiskLevel.LOW,
                    ComplianceRiskStatus.OPEN, ComplianceRiskApproval.DRAFT, null, "  ", " ", List.of(asset.getId()),
                    List.of(), List.of(), 0L));

            ComplianceRisk updated = saved();
            assertThat(updated.getTitle()).isEqualTo("Leak");
            assertThat(updated.getCategory()).isEqualTo("Data");
            assertThat(updated.getOwnerRole()).isEqualTo("CISO");
            assertThat(updated.getTreatmentPlan()).isEqualTo("Rotate keys");
            assertThat(updated.getApprovedBy()).isNull();
            assertThat(updated.getAcceptanceJustification()).isNull();
            verify(riskValidator).validateApproval(ComplianceRiskApproval.DRAFT, null, null);
            verify(riskValidator).validateAcceptance(ComplianceRiskTreatment.REDUCTION, null);
        }
    }

    /**
     * Purpose:
     * Groups the tests of a risk delete.
     *
     * Bigger picture:
     * A deleted risk is hidden, not removed, so its history stays.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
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
         * @updated 2026-12-06
         */
        @Test
        void riskOfTheOrganization_isMarkedDeletedWithoutRemovingItsLinks() {
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).build();
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);

            service.deleteRisk(user, organizationId, riskId);

            verify(riskRepository).deleteByIdWithoutRelations(riskId);
            verify(riskRepository, never()).delete(any(ComplianceRisk.class));
        }
    }
}
