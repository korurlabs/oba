package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.sql.SQLException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlOutcomeUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlStatusUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreSnapshotEventType;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.keysequence.enums.KeySequenceKind;
import com.korur.oba.apps.kazan.keysequence.service.KeySequenceQueryService;
import com.korur.oba.apps.kazan.keysequence.service.KeySequenceService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class ComplianceControlServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID controlId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @Mock
    private ComplianceControlRepository controlRepository;

    @Mock
    private ComplianceScoreService complianceScoreService;

    @Mock
    private KeySequenceService settingService;

    @Mock
    private KeySequenceQueryService settingQueryService;

    @Mock
    private LoggingService loggingService;

    // Resolves the requirement IDs of an update; returns no requirements unless a test says otherwise.
    @Mock
    private ComplianceFrameworkValidator frameworkValidator;

    // Backs the real helper's asset lookups; the asset replacement itself is stubbed below.
    @Mock
    private ComplianceAssetValidator assetValidator;

    // A spy on the real helper: requirement links run the production rules, asset links are stubbed so
    // these tests check when the update replaces them, not how it matches assets.
    private ComplianceControlMapperHelper controlMapperHelper;

    // Only list reads sort; the detail answer of a write never touches it.
    @Mock
    private SortResolver sortResolver;

    private ComplianceControlServiceImpl service;
    private User user;

    @BeforeEach
    void setUp() {
        // The real mapper, validator and query service run over the mocked repository, so mapping rules, error codes and the
        // detail answer are the production ones.
        ComplianceControlValidator validator = new ComplianceControlValidator(controlRepository, loggingService);
        controlMapperHelper = spy(new ComplianceControlMapperHelper(frameworkValidator, assetValidator,
                new ComplianceLinkSetReplacer()));
        ComplianceControlMapper mapper = Mappers.getMapper(ComplianceControlMapper.class);
        ComplianceControlQueryServiceImpl queryService = new ComplianceControlQueryServiceImpl(controlRepository, mapper,
                validator, sortResolver, loggingService);
        service = new ComplianceControlServiceImpl(controlRepository, mapper, validator, controlMapperHelper, queryService,
                complianceScoreService, settingService, settingQueryService, loggingService);
        user = User.builder().id(userId).build();
        lenient().when(controlRepository.saveAndFlush(any(ComplianceControl.class))).thenAnswer(call -> call.getArgument(0));
        lenient().when(settingService.nextNumber(organizationId, KeySequenceKind.CONTROL)).thenReturn(89);
        lenient().when(settingQueryService.getPrefix(organizationId, KeySequenceKind.CONTROL)).thenReturn("KCTL");
        lenient().doReturn(new ComplianceLinkReplacementInternal<ComplianceAsset>(List.of(), 0, 0))
                .when(controlMapperHelper).replaceAssets(any(), any(), any());
    }

    private static ComplianceControlCreateRequest request(String name, int weight, ComplianceControlCategory category,
                                                          ComplianceControlOutcome outcome, ComplianceControlStatus status) {
        return new ComplianceControlCreateRequest(name, "description", "expected", weight, category, outcome, status);
    }

    /**
     * Purpose:
     * Builds an update request without requirement links, based on version 0, the version of every stored
     * control of these tests.
     *
     * Bigger picture:
     * Every edit names the version it read, so the update cases send the stored one and pass
     * {@link ComplianceControlValidator#ensureVersion}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param name the new name
     * @param weight the new weight
     * @param category the new category, or null
     * @param outcome the new outcome, or null to keep it
     * @param status the new status, or null
     * @return the update request
     */
    private static ComplianceControlUpdateRequest update(String name, int weight, ComplianceControlCategory category,
                                                         ComplianceControlOutcome outcome, ComplianceControlStatus status) {
        return new ComplianceControlUpdateRequest(name, "description", "expected", weight, category, outcome, status,
                List.of(), List.of(), 0L);
    }

    private ComplianceControl stored(int weight, ComplianceControlCategory category, ComplianceControlOutcome outcome, ComplianceControlStatus status) {
        return ComplianceControl.builder().id(controlId).organizationId(organizationId).name("name").description("d")
                .expected("e").weight(weight).category(category).outcome(outcome).status(status).build();
    }

    private void givenStored(ComplianceControl control) {
        when(controlRepository.findByIdAndOrganizationId(controlId, organizationId)).thenReturn(Optional.of(control));
    }

    @Nested
    class CreateControl {

        @Test
        void noOutcomeAndNoStatus_startsAsTodoNotStartedAndRecalculates() {
            ComplianceControlDetailResponse response = service.createControl(user, organizationId,
                    request("n", 5, ComplianceControlCategory.DEVICES, null, null));

            assertThat(response.outcome()).isEqualTo(ComplianceControlOutcome.TODO);
            assertThat(response.status()).isEqualTo(ComplianceControlStatus.NOT_STARTED);
            assertThat(response.version()).isZero();
            assertThat(response.requirementIds()).isNotNull().isEmpty();
            InOrder order = inOrder(complianceScoreService, controlRepository);
            order.verify(complianceScoreService).lockScore(organizationId);
            order.verify(controlRepository).saveAndFlush(any(ComplianceControl.class));
            order.verify(complianceScoreService).recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_CREATED, userId);
        }

        @Test
        void keyIsThePrefixInForceAndTheNextNumberWithoutPadding() {
            ComplianceControlDetailResponse response = service.createControl(user, organizationId,
                    request("n", 5, null, null, null));

            assertThat(response.key()).isEqualTo("KCTL-89");
            assertThat(response.number()).isEqualTo(89);
            InOrder order = inOrder(complianceScoreService, settingService, settingQueryService, controlRepository);
            order.verify(complianceScoreService).lockScore(organizationId);
            order.verify(settingService).nextNumber(organizationId, KeySequenceKind.CONTROL);
            order.verify(settingQueryService).getPrefix(organizationId, KeySequenceKind.CONTROL);
            order.verify(controlRepository).saveAndFlush(any(ComplianceControl.class));
        }

        @Test
        void organizationComesFromTheCallerNotTheBody() {
            service.createControl(user, organizationId, request("n", 5, null, null, null));

            verify(controlRepository).saveAndFlush(org.mockito.ArgumentMatchers.argThat(
                    control -> organizationId.equals(control.getOrganizationId())));
        }

        @Test
        void outcomeInTheBody_derivesTheStatusFromIt() {
            ComplianceControlDetailResponse response = service.createControl(user, organizationId,
                    request("n", 5, null, ComplianceControlOutcome.PASS, null));

            assertThat(response.status()).isEqualTo(ComplianceControlStatus.DONE);
        }

        @Test
        void statusInTheBody_winsOverTheDerivedOne() {
            ComplianceControlDetailResponse response = service.createControl(user, organizationId,
                    request("n", 5, null, ComplianceControlOutcome.PASS, ComplianceControlStatus.IN_PROGRESS));

            assertThat(response.status()).isEqualTo(ComplianceControlStatus.IN_PROGRESS);
        }

        @Test
        void nameTaken_throwsConflictAndSavesNothing() {
            when(controlRepository.existsByOrganizationIdAndName(organizationId, "n")).thenReturn(true);

            assertThatThrownBy(() -> service.createControl(user, organizationId, request("n", 5, null, null, null)))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.STA_CONTROL_NAME_DUPLICATE.getCode()));

            verify(controlRepository, never()).saveAndFlush(any());
            verify(complianceScoreService, never()).recalculate(any(), any(), any());
        }

        @Test
        void nameRaceLostOnTheUniqueConstraint_throwsConflict() {
            when(controlRepository.saveAndFlush(any(ComplianceControl.class))).thenThrow(raceOn("compliance_controls_organization_id_name_uk"));

            assertThatThrownBy(() -> service.createControl(user, organizationId, request("n", 5, null, null, null)))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.STA_CONTROL_NAME_DUPLICATE.getCode()));

            verify(complianceScoreService, never()).recalculate(any(), any(), any());
        }

        @Test
        void otherIntegrityFailure_isRethrownUnchanged() {
            DataIntegrityViolationException other = raceOn("compliance_controls_weight_range_ck");
            when(controlRepository.saveAndFlush(any(ComplianceControl.class))).thenThrow(other);

            assertThatThrownBy(() -> service.createControl(user, organizationId, request("n", 5, null, null, null)))
                    .isSameAs(other);
        }

        private DataIntegrityViolationException raceOn(String constraint) {
            return new DataIntegrityViolationException("violation",
                    new ConstraintViolationException("violation", new SQLException("violation"), constraint));
        }
    }

    @Nested
    class UpdateControl {

        @Test
        void controlOfAnotherOrganization_throwsNotFoundAndWritesNothing() {
            when(controlRepository.findByIdAndOrganizationId(controlId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.updateControl(user, organizationId, controlId,
                    update("n", 5, null, null, null)))
                    .isInstanceOfSatisfying(NotFoundException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.NOT_CONTROL_FOUND.getCode()));

            verify(controlRepository, never()).saveAndFlush(any());
        }

        @Test
        void textOnlyEdit_keepsOutcomeAndStatusAndDoesNotRecalculate() {
            givenStored(stored(5, ComplianceControlCategory.DEVICES, ComplianceControlOutcome.PASS, ComplianceControlStatus.IN_PROGRESS));

            ComplianceControlDetailResponse response = service.updateControl(user, organizationId, controlId,
                    update("renamed", 5, ComplianceControlCategory.DEVICES, null, null));

            assertThat(response.name()).isEqualTo("renamed");
            assertThat(response.outcome()).isEqualTo(ComplianceControlOutcome.PASS);
            assertThat(response.status()).isEqualTo(ComplianceControlStatus.IN_PROGRESS);
            verify(complianceScoreService).lockScore(organizationId);
            verify(complianceScoreService, never()).recalculate(any(), any(), any());
        }

        /**
         * Purpose:
         * Checks that the asset list of the update body is handed to the mapper helper for the stored control, so
         * the links become exactly that list.
         *
         * Bigger picture:
         * The asset links of a control are edited together with its other fields, in one versioned update.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void assetList_isReplacedThroughTheMapperHelper() {
            ComplianceControl control = stored(5, null, ComplianceControlOutcome.TODO, ComplianceControlStatus.NOT_STARTED);
            givenStored(control);
            List<UUID> assetIds = List.of(UUID.randomUUID(), UUID.randomUUID());

            service.updateControl(user, organizationId, controlId,
                    new ComplianceControlUpdateRequest("n", "d", "e", 5, null, null, null, List.of(), assetIds, 0L));

            verify(controlMapperHelper).replaceAssets(organizationId, control, assetIds);
            verify(controlRepository).saveAndFlush(control);
        }

        @Test
        void statusOnlyEditThroughTheBody_doesNotRecalculate() {
            givenStored(stored(5, null, ComplianceControlOutcome.TODO, ComplianceControlStatus.NOT_STARTED));

            ComplianceControlDetailResponse response = service.updateControl(user, organizationId, controlId,
                    update("name", 5, null, ComplianceControlOutcome.TODO, ComplianceControlStatus.IN_PROGRESS));

            assertThat(response.status()).isEqualTo(ComplianceControlStatus.IN_PROGRESS);
            verify(complianceScoreService, never()).recalculate(any(), any(), any());
        }

        @Test
        void weightChange_recalculatesAsUpdated() {
            givenStored(stored(5, ComplianceControlCategory.DEVICES, ComplianceControlOutcome.PASS, ComplianceControlStatus.DONE));

            service.updateControl(user, organizationId, controlId, update("name", 9, ComplianceControlCategory.DEVICES, null, null));

            verify(complianceScoreService).recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_UPDATED, userId);
        }

        @Test
        void categoryChange_recalculatesAsUpdated() {
            givenStored(stored(5, ComplianceControlCategory.DEVICES, ComplianceControlOutcome.PASS, ComplianceControlStatus.DONE));

            service.updateControl(user, organizationId, controlId, update("name", 5, null, null, null));

            verify(complianceScoreService).recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_UPDATED, userId);
        }

        @Test
        void outcomeOnlyChange_recalculatesAsOutcomeChangedAndDerivesTheStatus() {
            givenStored(stored(5, ComplianceControlCategory.DEVICES, ComplianceControlOutcome.TODO, ComplianceControlStatus.NOT_STARTED));

            ComplianceControlDetailResponse response = service.updateControl(user, organizationId, controlId,
                    update("name", 5, ComplianceControlCategory.DEVICES, ComplianceControlOutcome.FAIL, null));

            assertThat(response.status()).isEqualTo(ComplianceControlStatus.DONE);
            verify(complianceScoreService).recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED, userId);
        }

        @Test
        void weightAndOutcomeChangeTogether_recalculatesOnceAsUpdated() {
            givenStored(stored(5, ComplianceControlCategory.DEVICES, ComplianceControlOutcome.TODO, ComplianceControlStatus.NOT_STARTED));

            service.updateControl(user, organizationId, controlId,
                    update("name", 8, ComplianceControlCategory.DEVICES, ComplianceControlOutcome.PASS, null));

            verify(complianceScoreService).recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_UPDATED, userId);
            verify(complianceScoreService, org.mockito.Mockito.times(1)).recalculate(any(), any(), any());
        }

        @Test
        void outcomeChangeWithStatusInTheBody_bodyStatusWins() {
            givenStored(stored(5, null, ComplianceControlOutcome.TODO, ComplianceControlStatus.NOT_STARTED));

            ComplianceControlDetailResponse response = service.updateControl(user, organizationId, controlId,
                    update("name", 5, null, ComplianceControlOutcome.PASS, ComplianceControlStatus.IN_PROGRESS));

            assertThat(response.status()).isEqualTo(ComplianceControlStatus.IN_PROGRESS);
            verify(complianceScoreService).recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED, userId);
        }

        @Test
        void renameToNameOfAnotherControl_throwsConflict() {
            givenStored(stored(5, null, ComplianceControlOutcome.TODO, ComplianceControlStatus.NOT_STARTED));
            when(controlRepository.existsByOrganizationIdAndNameAndIdNot(organizationId, "taken", controlId)).thenReturn(true);

            assertThatThrownBy(() -> service.updateControl(user, organizationId, controlId,
                    update("taken", 5, null, null, null))).isInstanceOf(ConflictException.class);

            verify(controlRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Checks that an edit based on another version than the stored one is refused with
         * KAZ_STA_031 and the stored version, and nothing is written or recalculated.
         *
         * Bigger picture:
         * An admin who loaded the control before someone else saved it must not overwrite that change unseen.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void staleVersion_throwsConflictWithTheStoredVersionAndWritesNothing() {
            ComplianceControl control = stored(5, null, ComplianceControlOutcome.TODO, ComplianceControlStatus.NOT_STARTED);
            control.setVersion(4L);
            givenStored(control);

            assertThatThrownBy(() -> service.updateControl(user, organizationId, controlId,
                    new ComplianceControlUpdateRequest("n", "d", "e", 9, null, null, null, List.of(), List.of(), 3L)))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_CONTROL_VERSION_OUTDATED.getCode());
                        assertThat(exception.getErrorValues()).containsEntry("version", 4L);
                    });

            verify(controlRepository, never()).saveAndFlush(any());
            verify(complianceScoreService, never()).recalculate(any(), any(), any());
            verify(controlMapperHelper, never()).replaceAssets(any(), any(), any());
        }

        /**
         * Purpose:
         * Checks that the requirement IDs replace the control's links as the full set, over
         * every framework, duplicates collapsed, and that links do not recalculate the score.
         *
         * Bigger picture:
         * The update carries the control's whole link set, so a link missing from the list
         * goes and a new one is added in the same write.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void requirementIds_replaceTheLinksAsTheFullSetWithoutRecalculating() {
            ComplianceRequirement dropped = ComplianceRequirement.builder().id(UUID.randomUUID())
                    .frameworkId(UUID.randomUUID()).build();
            ComplianceRequirement kept = ComplianceRequirement.builder().id(UUID.randomUUID())
                    .frameworkId(UUID.randomUUID()).build();
            ComplianceRequirement added = ComplianceRequirement.builder().id(UUID.randomUUID())
                    .frameworkId(UUID.randomUUID()).build();
            ComplianceControl control = stored(5, null, ComplianceControlOutcome.TODO, ComplianceControlStatus.NOT_STARTED);
            control.getRequirements().add(dropped);
            control.getRequirements().add(kept);
            givenStored(control);
            Set<UUID> wanted = new LinkedHashSet<>(List.of(kept.getId(), added.getId()));
            when(frameworkValidator.ensureRequirementsExist(wanted, controlId, organizationId))
                    .thenReturn(List.of(kept, added));

            ComplianceControlDetailResponse response = service.updateControl(user, organizationId, controlId,
                    new ComplianceControlUpdateRequest("name", "description", "expected", 5, null, null, null,
                            List.of(kept.getId(), added.getId(), kept.getId()), List.of(), 0L));

            assertThat(control.getRequirements()).containsExactlyInAnyOrder(kept, added);
            // The answer carries the new set sorted by text, so the client can send it back on its next edit.
            List<UUID> expectedIds = List.of(kept.getId(), added.getId());
            // The random IDs may come in either order; the expected list follows the text order the service uses.
            if (kept.getId().toString().compareTo(added.getId().toString()) > 0) {
                expectedIds = List.of(added.getId(), kept.getId());
            }
            assertThat(response.requirementIds()).containsExactlyElementsOf(expectedIds);
            verify(controlRepository).saveAndFlush(control);
            verify(complianceScoreService, never()).recalculate(any(), any(), any());
        }

        /**
         * Purpose:
         * Checks that an unknown requirement ID refuses the update before anything changes.
         *
         * Bigger picture:
         * A refused update must leave the control's fields and links as they were.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void unknownRequirementId_throwsValidationAndWritesNothing() {
            ComplianceControl control = stored(5, null, ComplianceControlOutcome.TODO, ComplianceControlStatus.NOT_STARTED);
            givenStored(control);
            UUID unknown = UUID.randomUUID();
            when(frameworkValidator.ensureRequirementsExist(Set.of(unknown), controlId, organizationId))
                    .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_REQUIREMENT_NOT_FOUND,
                            Map.of("requirementIds", List.of(unknown))));

            assertThatThrownBy(() -> service.updateControl(user, organizationId, controlId,
                    new ComplianceControlUpdateRequest("renamed", "d", "e", 9, null, null, null, List.of(unknown),
                            List.of(), 0L)))
                    .isInstanceOf(ValidationException.class);

            assertThat(control.getName()).isEqualTo("name");
            verify(controlRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class SetControlOutcome {

        @ParameterizedTest
        @CsvSource({"TODO,NOT_STARTED", "NOT_APPLICABLE,NOT_APPLICABLE", "PASS,DONE", "PARTIAL,DONE", "FAIL,DONE",
                "NO_LICENSE,DONE"})
        void changedOutcome_derivesTheStatusAndRecalculates(ComplianceControlOutcome outcome, ComplianceControlStatus expected) {
            ComplianceControlOutcome current = outcome == ComplianceControlOutcome.FAIL ? ComplianceControlOutcome.PASS : ComplianceControlOutcome.FAIL;
            givenStored(stored(5, null, current, ComplianceControlStatus.IN_PROGRESS));

            ComplianceControlDetailResponse response = service.setControlOutcome(user, organizationId, controlId,
                    new ComplianceControlOutcomeUpdateRequest(outcome, 0L));

            assertThat(response.outcome()).isEqualTo(outcome);
            assertThat(response.status()).isEqualTo(expected);
            verify(complianceScoreService).recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED, userId);
        }

        @Test
        void sameOutcome_setsTheDerivedStatusWithoutRecalculating() {
            givenStored(stored(5, null, ComplianceControlOutcome.PASS, ComplianceControlStatus.IN_PROGRESS));

            ComplianceControlDetailResponse response = service.setControlOutcome(user, organizationId, controlId,
                    new ComplianceControlOutcomeUpdateRequest(ComplianceControlOutcome.PASS, 0L));

            assertThat(response.status()).isEqualTo(ComplianceControlStatus.DONE);
            verify(complianceScoreService, never()).recalculate(any(), any(), any());
        }

        @Test
        void controlOfAnotherOrganization_throwsNotFound() {
            when(controlRepository.findByIdAndOrganizationId(controlId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.setControlOutcome(user, organizationId, controlId,
                    new ComplianceControlOutcomeUpdateRequest(ComplianceControlOutcome.PASS, 0L))).isInstanceOf(NotFoundException.class);
        }

        /**
         * Purpose:
         * Checks that an outcome based on another version than the stored one is refused and nothing is written.
         *
         * Bigger picture:
         * The outcome feeds the score, so a stale one must not replace a newer recorded result.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void staleVersion_throwsConflictAndWritesNothing() {
            ComplianceControl control = stored(5, null, ComplianceControlOutcome.FAIL, ComplianceControlStatus.DONE);
            control.setVersion(2L);
            givenStored(control);

            assertThatThrownBy(() -> service.setControlOutcome(user, organizationId, controlId,
                    new ComplianceControlOutcomeUpdateRequest(ComplianceControlOutcome.PASS, 1L)))
                    .isInstanceOf(ConflictException.class);

            assertThat(control.getOutcome()).isEqualTo(ComplianceControlOutcome.FAIL);
            verify(controlRepository, never()).saveAndFlush(any());
            verify(complianceScoreService, never()).recalculate(any(), any(), any());
        }
    }

    @Nested
    class SetControlStatus {

        @Test
        void validStatus_setsItWithoutRecalculatingButStillLocks() {
            givenStored(stored(5, null, ComplianceControlOutcome.PASS, ComplianceControlStatus.DONE));

            ComplianceControlDetailResponse response = service.setControlStatus(organizationId, controlId,
                    new ComplianceControlStatusUpdateRequest(ComplianceControlStatus.IN_PROGRESS, 0L));

            assertThat(response.status()).isEqualTo(ComplianceControlStatus.IN_PROGRESS);
            assertThat(response.outcome()).isEqualTo(ComplianceControlOutcome.PASS);
            verify(complianceScoreService).lockScore(organizationId);
            verify(complianceScoreService, never()).recalculate(any(), any(), any());
        }

        @Test
        void controlOfAnotherOrganization_throwsNotFound() {
            when(controlRepository.findByIdAndOrganizationId(controlId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.setControlStatus(organizationId, controlId,
                    new ComplianceControlStatusUpdateRequest(ComplianceControlStatus.DONE, 0L))).isInstanceOf(NotFoundException.class);
        }

        /**
         * Purpose:
         * Checks that a status based on another version than the stored one is refused and nothing is written.
         *
         * Bigger picture:
         * A status change also overwrites the row, so it must not undo a newer change either.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void staleVersion_throwsConflictAndWritesNothing() {
            ComplianceControl control = stored(5, null, ComplianceControlOutcome.PASS, ComplianceControlStatus.DONE);
            control.setVersion(7L);
            givenStored(control);

            assertThatThrownBy(() -> service.setControlStatus(organizationId, controlId,
                    new ComplianceControlStatusUpdateRequest(ComplianceControlStatus.IN_PROGRESS, 8L)))
                    .isInstanceOf(ConflictException.class);

            assertThat(control.getStatus()).isEqualTo(ComplianceControlStatus.DONE);
            verify(controlRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class DeleteControl {

        @Test
        void existingControl_deletesFlushesThenRecalculatesAsDeleted() {
            ComplianceControl control = stored(5, null, ComplianceControlOutcome.PASS, ComplianceControlStatus.DONE);
            givenStored(control);

            service.deleteControl(user, organizationId, controlId);

            InOrder order = inOrder(complianceScoreService, controlRepository);
            order.verify(complianceScoreService).lockScore(organizationId);
            order.verify(controlRepository).delete(control);
            order.verify(controlRepository).flush();
            order.verify(complianceScoreService).recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_DELETED, userId);
        }

        @Test
        void controlOfAnotherOrganization_throwsNotFoundAndDeletesNothing() {
            when(controlRepository.findByIdAndOrganizationId(controlId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.deleteControl(user, organizationId, controlId))
                    .isInstanceOf(NotFoundException.class);

            verify(controlRepository, never()).delete(any(ComplianceControl.class));
            verify(complianceScoreService, never()).recalculate(any(), eq(ComplianceScoreSnapshotEventType.CONTROL_DELETED), any());
        }
    }
}
