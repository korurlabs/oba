package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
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
 * Pins the asset rules: a lookup never leaks another organization's asset, a list of IDs must all be assets of the
 * organization, the retirement reason follows the status, and an asset that risks link to cannot be deleted.
 *
 * Bigger picture:
 * Assets are what controls protect and risks threaten in the ISO/IEC 27001 asset inventory; the validator is the only
 * place that keeps these rules, so the services stay free of checks.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceAssetValidatorUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The asset every lookup asks for.
    private final UUID assetId = UUID.randomUUID();

    // Answers the asset lookups, scoped to the organization.
    @Mock
    private ComplianceAssetRepository assetRepository;

    // Answers which risks link to an asset before its delete.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test, built with the mocks above.
    @InjectMocks
    private ComplianceAssetValidator validator;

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
     * Builds a GitHub find with the given ID and discovery status.
     *
     * Bigger picture:
     * Whether an asset may take risks and controls depends on its source and discovery status only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param id the ID of the find
     * @param status the discovery status
     * @return the find
     */
    private static ComplianceAsset find(UUID id, ComplianceAssetDiscoveryStatus status) {
        return ComplianceAsset.builder()
                .id(id)
                .source(ComplianceAssetSource.GITHUB)
                .discoveryStatus(status)
                .resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                .build();
    }

    /**
     * Purpose:
     * Groups the single asset lookup by ID within the organization.
     *
     * Bigger picture:
     * Every asset endpoint starts with this lookup, so it decides whether another organization's asset can leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureAssetExists {

        /**
         * Purpose:
         * Checks that an asset of the organization is returned as stored.
         *
         * Bigger picture:
         * Callers work on the entity the lookup returns, so it must be the stored one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void assetOfTheOrganization_returnsIt() {
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).build();
            when(assetRepository.findByIdAndOrganizationId(assetId, organizationId)).thenReturn(Optional.of(asset));

            assertThat(validator.ensureAssetExists(organizationId, assetId)).isSameAs(asset);
        }

        /**
         * Purpose:
         * Checks that an asset the organization does not own answers not found (KAZ_NOT_027).
         *
         * Bigger picture:
         * Answering not found instead of forbidden keeps another organization's assets invisible.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void assetOfAnotherOrganization_throwsNotFound() {
            when(assetRepository.findByIdAndOrganizationId(assetId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureAssetExists(organizationId, assetId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception ->
                            assertCode(exception, ExceptionDomainKazanError.NOT_COMPLIANCE_ASSET_FOUND));
        }
    }

    /**
     * Purpose:
     * Groups the check of a list of asset IDs, as risks and controls send them for their links.
     *
     * Bigger picture:
     * Link tables carry no organization column, so this check is the only guard against linking a foreign asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureAssetsExist {

        /**
         * Purpose:
         * Checks that an empty list returns no assets and runs no query.
         *
         * Bigger picture:
         * An empty list clears the links, so it is valid and needs no database round trip.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void noIds_returnsNoneWithoutAQuery() {
            assertThat(validator.ensureAssetsExist(organizationId, List.of())).isEmpty();
            verify(assetRepository, never()).findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId),
                    anyCollection());
        }

        /**
         * Purpose:
         * Checks that a list naming the same asset twice passes and returns the asset once.
         *
         * Bigger picture:
         * A repeated ID in a request is harmless, so it must not count as a missing asset.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void allAssetsOfTheOrganization_returnsThemAndCountsDuplicatesOnce() {
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).build();
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(asset));

            assertThat(validator.ensureAssetsExist(organizationId, List.of(assetId, assetId))).containsExactly(asset);
        }

        /**
         * Purpose:
         * Checks that an ID outside the organization fails with KAZ_VAL_072 and names only that ID in the error values.
         *
         * Bigger picture:
         * The client can point the user at the one wrong asset instead of rejecting the whole selection blindly.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void anIdOfAnotherOrganization_throwsValidationNamingIt() {
            UUID foreign = UUID.randomUUID();
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).build();
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(asset));

            assertThatThrownBy(() -> validator.ensureAssetsExist(organizationId, List.of(assetId, foreign)))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, List.of(foreign)));
                    });
        }

        /**
         * Purpose:
         * Checks that a find reviewed as IN_SCOPE passes next to a hand-made asset.
         *
         * Bigger picture:
         * Both belong to the inventory with a key, owner and C/I/A, so risks and controls may name them.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void aManualAssetAndAnInScopeFind_returnsBoth() {
            ComplianceAsset manual = ComplianceAsset.builder().id(assetId).build();
            ComplianceAsset inScope = find(UUID.randomUUID(), ComplianceAssetDiscoveryStatus.IN_SCOPE);
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(manual, inScope));

            assertThat(validator.ensureAssetsExist(organizationId, List.of(assetId, inScope.getId())))
                    .containsExactly(manual, inScope);
        }

        /**
         * Purpose:
         * Checks that a NEW, LINKED or IGNORED find fails with KAZ_VAL_080 and names only those finds in the error
         * values.
         *
         * Bigger picture:
         * Such a find is outside the inventory and has no key or C/I/A, so a risk or a control on it could not be
         * rated or audited.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         * @param status the discovery status of a find outside the inventory
         */
        @ParameterizedTest
        @EnumSource(value = ComplianceAssetDiscoveryStatus.class, names = {"NEW", "LINKED", "IGNORED"})
        void aFindOutsideTheInventory_throwsValidationNamingIt(ComplianceAssetDiscoveryStatus status) {
            ComplianceAsset manual = ComplianceAsset.builder().id(assetId).build();
            ComplianceAsset unkeyed = find(UUID.randomUUID(), status);
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(manual, unkeyed));

            assertThatThrownBy(() -> validator.ensureAssetsExist(organizationId, List.of(assetId, unkeyed.getId())))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_KEYED);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, List.of(unkeyed.getId())));
                    });
        }
    }

    /**
     * Purpose:
     * Groups the rule that a retirement reason goes with the RETIRED status and only with it.
     *
     * Bigger picture:
     * The asset register must show why an asset left service, and an active asset must not carry a stale reason.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class ValidateRetirement {

        /**
         * Purpose:
         * Checks that a retired asset with a reason and an active asset without one both pass.
         *
         * Bigger picture:
         * These are the two consistent states of an asset.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void retiredWithReasonOrActiveWithout_passes() {
            assertThatCode(() -> validator.validateRetirement(ComplianceAssetStatus.RETIRED, "Replaced"))
                    .doesNotThrowAnyException();
            assertThatCode(() -> validator.validateRetirement(ComplianceAssetStatus.ACTIVE, null))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that a retired asset without a reason fails with the retirement error.
         *
         * Bigger picture:
         * An auditor reading the register must be able to see why the asset was retired.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void retiredWithoutReason_throwsValidation() {
            assertThatThrownBy(() -> validator.validateRetirement(ComplianceAssetStatus.RETIRED, null))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_RETIREMENT_INCONSISTENT));
        }

        /**
         * Purpose:
         * Checks that an active asset with a retirement reason fails with the retirement error.
         *
         * Bigger picture:
         * A reason on an active asset would suggest a retirement that never happened.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void activeWithReason_throwsValidation() {
            assertThatThrownBy(() -> validator.validateRetirement(ComplianceAssetStatus.ACTIVE, "Replaced"))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_RETIREMENT_INCONSISTENT));
        }
    }

    /**
     * Purpose:
     * Groups the rule that an asset cannot be deleted while risks link to it.
     *
     * Bigger picture:
     * Every risk needs at least one asset, so deleting a linked asset would leave risks without their subject.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureDeletable {

        // The asset of the organization that the delete targets.
        private final ComplianceAsset asset = ComplianceAsset.builder().id(assetId).organizationId(organizationId)
                .build();

        /**
         * Purpose:
         * Checks that an asset no risk links to may be deleted.
         *
         * Bigger picture:
         * Only risk links block a delete; control links go with the asset.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void noRiskLinksToIt_passes() {
            when(riskRepository.findByOrganizationIdAndAssets_Id(organizationId, assetId)).thenReturn(List.of());

            assertThatCode(() -> validator.ensureDeletable(asset)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that linked risks block the delete with a conflict (KAZ_STA_026) naming their keys in order.
         *
         * Bigger picture:
         * The keys tell the user which risks to unlink before the asset can go.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void risksLinkToIt_throwsConflictNamingTheirKeys() {
            when(riskRepository.findByOrganizationIdAndAssets_Id(organizationId, assetId)).thenReturn(List.of(
                    ComplianceRisk.builder().key("KRSK-01").build(), ComplianceRisk.builder().key("KRSK-04").build()));

            assertThatThrownBy(() -> validator.ensureDeletable(asset))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_HAS_RISKS);
                        assertThat(exception.getErrorValues()).isEqualTo(
                                Map.of(ComplianceAssetConstant.FIELD_RISK_KEYS, List.of("KRSK-01", "KRSK-04")));
                    });
        }

        @Test
        void discoveredAsset_throwsConflictWithoutAskingForRisks() {
            ComplianceAsset discovered = ComplianceAsset.builder().id(assetId).organizationId(organizationId)
                    .source(ComplianceAssetSource.AZURE).resourceType(ComplianceAssetResourceType.AZURE_KEY_VAULT)
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.IN_SCOPE).build();

            assertThatThrownBy(() -> validator.ensureDeletable(discovered))
                    .isInstanceOfSatisfying(ConflictException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_DISCOVERED));
            verify(riskRepository, never()).findByOrganizationIdAndAssets_Id(organizationId, assetId);
        }
    }

    /**
     * Purpose:
     * Groups the checks of the version a client write of an asset is based on.
     *
     * Bigger picture:
     * The version check keeps two admins from overwriting each other's edit of the same asset unseen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureVersion {

        // The ID of the asset the cases check.
        private final UUID assetId = UUID.randomUUID();

        /**
         * Purpose:
         * Checks that the stored version passes and nothing is logged.
         *
         * Bigger picture:
         * A client that read the asset as it is now may write it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void storedVersion_passes() {
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).version(3L).build();

            assertThatCode(() -> validator.ensureVersion(organizationId, asset, 3L)).doesNotThrowAnyException();
            verifyNoInteractions(loggingService);
        }

        /**
         * Purpose:
         * Checks that an older version is refused with KAZ_STA_032, the asset ID and the stored version.
         *
         * Bigger picture:
         * Someone saved the asset after the client read it, so the client must reload first.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void olderVersion_throwsConflictWithTheStoredVersion() {
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).version(3L).build();

            assertThatThrownBy(() -> validator.ensureVersion(organizationId, asset, 2L))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_VERSION_OUTDATED.getCode());
                        assertThat(exception.getErrorValues())
                                .containsEntry("version", 3L)
                                .containsEntry("assetId", assetId.toString());
                    });
        }

        /**
         * Purpose:
         * Checks that a version newer than the stored one is refused too.
         *
         * Bigger picture:
         * No client can have read a version that was never stored, so it is not trusted either.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void newerVersion_throwsConflict() {
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).version(3L).build();

            assertThatThrownBy(() -> validator.ensureVersion(organizationId, asset, 4L))
                    .isInstanceOf(ConflictException.class);
        }
    }
}
