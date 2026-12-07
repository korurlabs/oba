package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.embedded.ComplianceAssetReviewEmbeddedUpdateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the rules of a discovery review: only finds of the organization are reviewed, IN_SCOPE needs owner role and
 * C/I/A, a parent must be an active inventory asset outside the review, IGNORED needs a reason, and no risk may link
 * to an asset the review takes out of the inventory.
 *
 * Bigger picture:
 * The review service writes nothing until these checks pass, so a refused review leaves every asset as it was. The
 * real asset validator is used, so the parent check follows the same inventory rule as the risk and control links.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceAssetReviewValidatorUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the asset lookups, scoped to the organization.
    @Mock
    private ComplianceAssetRepository assetRepository;

    // Answers which risks link to the reviewed assets.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test, built on a real asset validator over the mocks above.
    private ComplianceAssetReviewValidator validator;

    /**
     * Purpose:
     * Builds the validator under test on a real asset validator.
     *
     * Bigger picture:
     * The parent check depends on the asset validator's inventory rule, which a mock would hide.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        ComplianceAssetValidator assetValidator = new ComplianceAssetValidator(assetRepository, riskRepository,
                loggingService);
        validator = new ComplianceAssetReviewValidator(assetRepository, riskRepository, assetValidator,
                loggingService);
    }

    /**
     * Purpose:
     * Checks that the exception carries the expected Kazan error code.
     *
     * Bigger picture:
     * Clients map the error code to their message, so each refusal must answer the code the API documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param exception the exception the validator threw
     * @param error the error whose code is expected
     */
    private static void assertCode(Throwable exception, ExceptionDomainKazanError error) {
        assertThat(((ApplicationException) exception).getErrorCode()).isEqualTo(error.getCode());
    }

    /**
     * Purpose:
     * Builds a GitHub find with a new ID and the given discovery status.
     *
     * Bigger picture:
     * The review rules depend on the source, discovery status and status of an asset only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param status the discovery status
     * @return the find
     */
    private static ComplianceAsset find(ComplianceAssetDiscoveryStatus status) {
        return ComplianceAsset.builder()
                .id(UUID.randomUUID())
                .source(ComplianceAssetSource.GITHUB)
                .discoveryStatus(status)
                .resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                .build();
    }

    /**
     * Purpose:
     * Builds a review request with the given target, owner role and C/I/A.
     *
     * Bigger picture:
     * The IN_SCOPE rule reads only these fields of the request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param ownerRole the owner role, may be null or blank
     * @param level the level used for confidentiality, integrity and availability, may be null
     * @return the request
     */
    private static ComplianceAssetReviewUpdateRequest inScopeRequest(String ownerRole, ComplianceAssetLevel level) {
        return new ComplianceAssetReviewUpdateRequest(List.of(new ComplianceAssetReviewEmbeddedUpdateRequest(UUID.randomUUID(), 0)),
                ComplianceAssetDiscoveryStatus.IN_SCOPE, ownerRole, level, level, level, null, null);
    }

    /**
     * Purpose:
     * Groups the check that a review names only finds of the organization.
     *
     * Bigger picture:
     * A review of a hand-made asset or of another organization's asset must read as not found and write nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureAllDiscovered {

        /**
         * Purpose:
         * Checks that finds of the organization are returned as stored.
         *
         * Bigger picture:
         * The review changes the entities this check returns.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void allFindsOfTheOrganization_returnsThem() {
            ComplianceAsset first = find(ComplianceAssetDiscoveryStatus.NEW);
            ComplianceAsset second = find(ComplianceAssetDiscoveryStatus.IGNORED);
            Set<UUID> ids = new LinkedHashSet<>(List.of(first.getId(), second.getId()));
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, ids))
                    .thenReturn(List.of(first, second));

            assertThat(validator.ensureAllDiscovered(organizationId, ids)).containsExactly(first, second);
        }

        /**
         * Purpose:
         * Checks that a hand-made asset fails with KAZ_NOT_029 and is named in the error values.
         *
         * Bigger picture:
         * A hand-made asset has no discovery status to review.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void aManualAsset_throwsNotFoundNamingIt() {
            ComplianceAsset found = find(ComplianceAssetDiscoveryStatus.NEW);
            ComplianceAsset manual = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            Set<UUID> ids = new LinkedHashSet<>(List.of(found.getId(), manual.getId()));
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, ids))
                    .thenReturn(List.of(found, manual));

            assertThatThrownBy(() -> validator.ensureAllDiscovered(organizationId, ids))
                    .isInstanceOfSatisfying(NotFoundException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.NOT_COMPLIANCE_DISCOVERED_ASSET_FOUND);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, List.of(manual.getId())));
                    });
        }

        /**
         * Purpose:
         * Checks that an ID of another organization fails with KAZ_NOT_029 and is named in the error values.
         *
         * Bigger picture:
         * The lookup is scoped by organization, so a foreign ID is simply missing and its existence does not leak.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void anIdOfAnotherOrganization_throwsNotFoundNamingIt() {
            ComplianceAsset found = find(ComplianceAssetDiscoveryStatus.NEW);
            UUID foreign = UUID.randomUUID();
            Set<UUID> ids = new LinkedHashSet<>(List.of(found.getId(), foreign));
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, ids))
                    .thenReturn(List.of(found));

            assertThatThrownBy(() -> validator.ensureAllDiscovered(organizationId, ids))
                    .isInstanceOfSatisfying(NotFoundException.class, exception ->
                            assertThat(exception.getErrorValues())
                                    .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, List.of(foreign))));
        }
    }

    /**
     * Purpose:
     * Groups the rule that an IN_SCOPE review leaves every asset with owner role and C/I/A.
     *
     * Bigger picture:
     * An inventory asset must be owned and rated; values kept from an earlier review count.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class ValidateInScopeComplete {

        /**
         * Purpose:
         * Checks that values carried by the review pass for a find without any.
         *
         * Bigger picture:
         * The usual first review sets all four values for every selected find.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void valuesFromTheReview_pass() {
            ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.NEW);

            assertThatCode(() -> validator.validateInScopeComplete(organizationId, List.of(asset),
                    inScopeRequest("Platform Lead", ComplianceAssetLevel.HIGH))).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that values kept from an earlier review pass when the review carries none.
         *
         * Bigger picture:
         * A find set back to NEW keeps its ratings, so putting it in scope again needs no retyping.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void valuesKeptOnTheAsset_pass() {
            ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.NEW);
            asset.setOwnerRole("Platform Lead");
            asset.setConfidentiality(ComplianceAssetLevel.LOW);
            asset.setIntegrity(ComplianceAssetLevel.LOW);
            asset.setAvailability(ComplianceAssetLevel.LOW);

            assertThatCode(() -> validator.validateInScopeComplete(organizationId, List.of(asset),
                    inScopeRequest(null, null))).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that a blank owner role on a find without one fails with KAZ_VAL_077 naming the asset.
         *
         * Bigger picture:
         * A blank role is no owner, and the database check would refuse the row later.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void aBlankOwnerRoleOnAFindWithoutOne_throwsValidationNamingIt() {
            ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.NEW);

            assertThatThrownBy(() -> validator.validateInScopeComplete(organizationId, List.of(asset),
                    inScopeRequest("  ", ComplianceAssetLevel.HIGH)))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_INCOMPLETE);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_ASSET_ID, asset.getId()));
                    });
        }

        /**
         * Purpose:
         * Checks that a find missing C/I/A fails with KAZ_VAL_077 when the review carries none.
         *
         * Bigger picture:
         * Criticality is derived from C/I/A, so an inventory asset without them could not be rated.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void missingCia_throwsValidation() {
            ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.NEW);

            assertThatThrownBy(() -> validator.validateInScopeComplete(organizationId, List.of(asset),
                    inScopeRequest("Platform Lead", null)))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_INCOMPLETE));
        }
    }

    /**
     * Purpose:
     * Groups the parent rule of a LINKED review.
     *
     * Bigger picture:
     * Parts hang one level deep under an active inventory asset, so an auditor finds them under a keyed asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureParent {

        /**
         * Purpose:
         * Checks that an active hand-made asset outside the review is returned as the parent.
         *
         * Bigger picture:
         * The review sets this entity as the part-of of every selected find.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void anActiveManualAsset_returnsIt() {
            ComplianceAsset parent = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            when(assetRepository.findByIdAndOrganizationId(parent.getId(), organizationId))
                    .thenReturn(Optional.of(parent));

            assertThat(validator.ensureParent(organizationId, Set.of(UUID.randomUUID()), parent.getId()))
                    .isSameAs(parent);
        }

        /**
         * Purpose:
         * Checks that an active IN_SCOPE find is returned as the parent.
         *
         * Bigger picture:
         * A reviewed find is an inventory asset like a hand-made one, so it may take parts.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void anActiveInScopeFind_returnsIt() {
            ComplianceAsset parent = find(ComplianceAssetDiscoveryStatus.IN_SCOPE);
            when(assetRepository.findByIdAndOrganizationId(parent.getId(), organizationId))
                    .thenReturn(Optional.of(parent));

            assertThat(validator.ensureParent(organizationId, Set.of(UUID.randomUUID()), parent.getId()))
                    .isSameAs(parent);
        }

        /**
         * Purpose:
         * Checks that a review without a parent fails with KAZ_VAL_078.
         *
         * Bigger picture:
         * A LINKED find must say what it is part of, which the database check also requires.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void noParent_throwsValidation() {
            assertThatThrownBy(() -> validator.ensureParent(organizationId, Set.of(UUID.randomUUID()), null))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID));
        }

        /**
         * Purpose:
         * Checks that a parent of another organization fails with KAZ_NOT_027.
         *
         * Bigger picture:
         * A part never crosses organizations, and the existence of a foreign asset does not leak.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void aParentOfAnotherOrganization_throwsNotFound() {
            UUID parentId = UUID.randomUUID();
            when(assetRepository.findByIdAndOrganizationId(parentId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureParent(organizationId, Set.of(UUID.randomUUID()), parentId))
                    .isInstanceOfSatisfying(NotFoundException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.NOT_COMPLIANCE_ASSET_FOUND));
        }

        /**
         * Purpose:
         * Checks that a retired parent fails with KAZ_VAL_078 naming it.
         *
         * Bigger picture:
         * A retired asset left service, so new parts would hang under something no longer in use.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void aRetiredParent_throwsValidationNamingIt() {
            ComplianceAsset parent = ComplianceAsset.builder().id(UUID.randomUUID())
                    .status(ComplianceAssetStatus.RETIRED).build();
            when(assetRepository.findByIdAndOrganizationId(parent.getId(), organizationId))
                    .thenReturn(Optional.of(parent));

            assertThatThrownBy(() -> validator.ensureParent(organizationId, Set.of(UUID.randomUUID()), parent.getId()))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_PART_OF_ASSET_ID, parent.getId()));
                    });
        }

        /**
         * Purpose:
         * Checks that a parent that is itself LINKED fails with KAZ_VAL_078.
         *
         * Bigger picture:
         * Parts are one level deep, so a part cannot take parts of its own.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void aLinkedParent_throwsValidation() {
            ComplianceAsset parent = find(ComplianceAssetDiscoveryStatus.LINKED);
            when(assetRepository.findByIdAndOrganizationId(parent.getId(), organizationId))
                    .thenReturn(Optional.of(parent));

            assertThatThrownBy(() -> validator.ensureParent(organizationId, Set.of(UUID.randomUUID()), parent.getId()))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID));
        }

        /**
         * Purpose:
         * Checks that a parent that is one of the reviewed assets fails with KAZ_VAL_078.
         *
         * Bigger picture:
         * An asset cannot be part of itself, which the database check also refuses.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void aParentInsideTheReview_throwsValidation() {
            ComplianceAsset parent = find(ComplianceAssetDiscoveryStatus.IN_SCOPE);
            when(assetRepository.findByIdAndOrganizationId(parent.getId(), organizationId))
                    .thenReturn(Optional.of(parent));

            assertThatThrownBy(() -> validator.ensureParent(organizationId, Set.of(parent.getId()), parent.getId()))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID));
        }
    }

    /**
     * Purpose:
     * Groups the rule that an IGNORED review carries a reason.
     *
     * Bigger picture:
     * Ignoring takes a find out of the ISMS scope, and an auditor must be able to read why.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class ValidateReviewNote {

        /**
         * Purpose:
         * Checks that a reason passes and that no reason fails with KAZ_VAL_079.
         *
         * Bigger picture:
         * The service strips a blank reason to null before it asks, so null stands for both.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void aReasonPasses_noReasonThrowsValidation() {
            Set<UUID> ids = Set.of(UUID.randomUUID());

            assertThatCode(() -> validator.validateReviewNote(organizationId, ids, "dev sandbox"))
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> validator.validateReviewNote(organizationId, ids, null))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_NOTE_REQUIRED));
        }
    }

    /**
     * Purpose:
     * Groups the rule that no risk links to an asset a review takes out of the inventory.
     *
     * Bigger picture:
     * Risks attach only to inventory assets, so the user moves them before linking, ignoring or unscoping an asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureNoRisks {

        /**
         * Purpose:
         * Checks that assets without risks pass.
         *
         * Bigger picture:
         * Most finds never had a risk, so the review goes ahead.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void noRisks_passes() {
            Set<UUID> ids = Set.of(UUID.randomUUID());
            when(riskRepository.findAssetLinksByAssetIds(organizationId, ids)).thenReturn(List.of());

            assertThatCode(() -> validator.ensureNoRisks(organizationId, ids, ComplianceAssetDiscoveryStatus.IGNORED))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that risks on an asset fail with KAZ_STA_028, naming that asset once even when two risks link to it.
         *
         * Bigger picture:
         * The client marks the assets whose risks must move first, so each appears once.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void risksOnAnAsset_throwsConflictNamingItOnce() {
            UUID withRisks = UUID.randomUUID();
            Set<UUID> ids = new LinkedHashSet<>(List.of(withRisks, UUID.randomUUID()));
            ComplianceRiskAssetLinkProjection first = mock(ComplianceRiskAssetLinkProjection.class);
            ComplianceRiskAssetLinkProjection second = mock(ComplianceRiskAssetLinkProjection.class);
            when(first.getAssetId()).thenReturn(withRisks);
            when(second.getAssetId()).thenReturn(withRisks);
            when(riskRepository.findAssetLinksByAssetIds(organizationId, ids)).thenReturn(List.of(first, second));

            assertThatThrownBy(() -> validator.ensureNoRisks(organizationId, ids,
                    ComplianceAssetDiscoveryStatus.IGNORED))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_REVIEW_HAS_RISKS);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, List.of(withRisks)));
                    });
        }
    }
}
