package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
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
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetInventoryRule;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.otak.relation.service.RelationQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins the asset rules: a lookup never leaks another organization's asset, a list of IDs must all be assets of the
 * organization, the owner is an active member, the supplier is a supplier in Otak, the retirement reason follows the status, and an asset that risks
 * link to cannot be deleted.
 *
 * Bigger picture:
 * Assets are what controls protect and risks threaten in the ISO/IEC 27001 asset inventory; the validator is the only
 * place that keeps these rules, so the services stay free of checks.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-19
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Asset rules of the compliance register")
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

    // Answers the membership of the owner an asset write names.
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    // Answers whether the supplier an asset write names is a supplier of the organization in Otak.
    @Mock
    private RelationQueryService relationQueryService;

    // The real inventory rule, so the tests show which assets may be linked.
    @Spy
    private ComplianceAssetInventoryRule inventoryRule = new ComplianceAssetInventoryRule();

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
     * Builds the asset every lookup asks for.
     *
     * Bigger picture:
     * The lookups compare the asset they get with this one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @return the asset with the shared ID
     */
    private ComplianceAsset anAsset() {
        return ComplianceAsset.builder().id(assetId).build();
    }

    /**
     * Purpose:
     * Builds a risk that carries only its key.
     *
     * Bigger picture:
     * The delete refusal names the blocking risks by key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param key the risk key
     * @return the risk
     */
    private static ComplianceRisk aRiskWithKey(String key) {
        return ComplianceRisk.builder().key(key).build();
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
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Looking up one asset of the organization")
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An asset of the organization is returned as stored")
        void assetOfTheOrganization_isReturnedAsStored() {
            // Arrange: the organization owns the asset.
            ComplianceAsset storedAsset = anAsset();
            when(assetRepository.findByIdAndOrganizationId(assetId, organizationId))
                    .thenReturn(Optional.of(storedAsset));

            // Act: an asset endpoint looks the asset up.
            ComplianceAsset foundAsset = validator.ensureAssetExists(organizationId, assetId);

            // Assert: the stored asset comes back.
            assertThat(foundAsset).isSameAs(storedAsset);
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An asset the organization does not own reads as missing")
        void assetOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no asset with the ID.
            when(assetRepository.findByIdAndOrganizationId(assetId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the asset code.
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
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Checking the assets a risk or control should link to")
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An empty list is accepted without asking the database")
        void noAssets_areAcceptedWithoutAQuery() {
            // Act: a risk save checks an empty asset list.
            List<ComplianceAsset> linkedAssets = validator.ensureAssetsExist(organizationId, List.of());

            // Assert: nothing comes back, and the assets were not read.
            assertThat(linkedAssets).isEmpty();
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Assets of the organization are accepted, and one named twice counts once")
        void assetsOfTheOrganization_areAcceptedAndCountedOnce() {
            // Arrange: the organization owns the asset the request names twice.
            ComplianceAsset storedAsset = anAsset();
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(storedAsset));

            // Act: a risk save checks the requested assets.
            List<ComplianceAsset> linkedAssets = validator.ensureAssetsExist(organizationId, List.of(assetId, assetId));

            // Assert: the asset comes back once.
            assertThat(linkedAssets).containsExactly(storedAsset);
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An asset of another organization is refused naming only that asset")
        void assetOfAnotherOrganization_isRefusedNamingIt() {
            // Arrange: the organization owns the first asset, the second belongs elsewhere.
            UUID foreignAssetId = UUID.randomUUID();
            ComplianceAsset storedAsset = anAsset();
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(storedAsset));

            // Act and Assert: the check refuses with the asset code and names only the foreign asset.
            assertThatThrownBy(() -> validator.ensureAssetsExist(organizationId, List.of(assetId, foreignAssetId)))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, List.of(foreignAssetId)));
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
        @DisplayName("A find reviewed as in scope is accepted next to a hand-made asset")
        void inScopeFindNextToAManualAsset_isAccepted() {
            // Arrange: the organization owns a hand-made asset and a find reviewed as IN_SCOPE.
            ComplianceAsset manual = anAsset();
            ComplianceAsset inScope = find(UUID.randomUUID(), ComplianceAssetDiscoveryStatus.IN_SCOPE);
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(manual, inScope));

            // Act: a risk save checks both assets.
            List<ComplianceAsset> linkedAssets = validator.ensureAssetsExist(organizationId,
                    List.of(assetId, inScope.getId()));

            // Assert: both come back in the order of the database.
            assertThat(linkedAssets).containsExactly(manual, inScope);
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
        @DisplayName("A find outside the inventory is refused naming only that find")
        void findOutsideTheInventory_isRefusedNamingIt(ComplianceAssetDiscoveryStatus status) {
            // Arrange: the organization owns a hand-made asset and a find that is not in the inventory.
            ComplianceAsset manual = anAsset();
            ComplianceAsset unkeyed = find(UUID.randomUUID(), status);
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(manual, unkeyed));

            // Act and Assert: the check refuses with the not-keyed code and names only the find.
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
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Keeping the retirement reason in step with the status")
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A retired asset with a reason and an active asset without one are both consistent")
        void retiredWithReasonOrActiveWithout_isAccepted() {
            // Act and Assert: both consistent states pass the check.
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A retired asset without a reason is refused")
        void retiredWithoutReason_isRefused() {
            // Act and Assert: the check refuses with the retirement code.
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An active asset with a retirement reason is refused")
        void activeWithReason_isRefused() {
            // Act and Assert: the check refuses with the retirement code.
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
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Refusing to delete an asset that risks depend on")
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An asset no risk links to may be deleted")
        void noRiskLinksToIt_isDeletable() {
            // Arrange: no risk of the organization names the asset.
            when(riskRepository.findByOrganizationIdAndAssets_Id(organizationId, assetId)).thenReturn(List.of());

            // Act and Assert: the delete check passes.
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An asset that risks link to is refused naming the risk keys in order")
        void risksLinkToIt_isRefusedNamingTheirKeys() {
            // Arrange: two risks of the organization name the asset.
            when(riskRepository.findByOrganizationIdAndAssets_Id(organizationId, assetId)).thenReturn(List.of(
                    aRiskWithKey("KRSK-01"), aRiskWithKey("KRSK-04")));

            // Act and Assert: the delete check refuses with a conflict naming both risk keys.
            assertThatThrownBy(() -> validator.ensureDeletable(asset))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_HAS_RISKS);
                        assertThat(exception.getErrorValues()).isEqualTo(
                                Map.of(ComplianceAssetConstant.FIELD_RISK_KEYS, List.of("KRSK-01", "KRSK-04")));
                    });
        }

        /**
         * Purpose:
         * Checks that a discovered asset is refused with KAZ_STA_030 before any risk is read.
         *
         * Bigger picture:
         * A find of Azure or GitHub leaves the inventory through its review as ignored, not through a delete, as
         * the error message tells the user.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A discovered asset is refused without asking for its risks")
        void discoveredAsset_isRefusedWithoutAskingForRisks() {
            // Arrange: the asset came from an Azure discovery and was reviewed as in scope.
            ComplianceAsset discovered = ComplianceAsset.builder().id(assetId).organizationId(organizationId)
                    .source(ComplianceAssetSource.AZURE).resourceType(ComplianceAssetResourceType.AZURE_KEY_VAULT)
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.IN_SCOPE).build();

            // Act and Assert: the delete check refuses with the discovered code and reads no risk.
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
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Refusing an asset edit based on an outdated version")
    class EnsureVersion {

        // The ID of the asset the cases check.
        private final UUID assetId = UUID.randomUUID();

        /**
         * Purpose:
         * Builds the asset the version cases edit, stored at version 3.
         *
         * Bigger picture:
         * Every version case compares the client's version with this stored one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         * @return the stored asset
         */
        private ComplianceAsset anAssetAtVersion3() {
            return ComplianceAsset.builder().id(assetId).version(3L).build();
        }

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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on the stored version is accepted without a refusal log")
        void storedVersion_isAccepted() {
            // Arrange: the asset is stored at version 3.
            ComplianceAsset storedAsset = anAssetAtVersion3();

            // Act and Assert: an edit based on version 3 passes, and nothing is refused.
            assertThatCode(() -> validator.ensureVersion(organizationId, storedAsset, 3L)).doesNotThrowAnyException();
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on an older version is refused naming the asset and the stored version")
        void olderVersion_isRefusedWithTheStoredVersion() {
            // Arrange: the asset is stored at version 3.
            ComplianceAsset storedAsset = anAssetAtVersion3();

            // Act and Assert: an edit based on version 2 is refused with the stored version.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, storedAsset, 2L))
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on a version that was never stored is refused")
        void newerVersion_isRefused() {
            // Arrange: the asset is stored at version 3.
            ComplianceAsset storedAsset = anAssetAtVersion3();

            // Act and Assert: an edit based on version 4 is refused.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, storedAsset, 4L))
                    .isInstanceOf(ConflictException.class);
        }
    }

    @Nested
    @DisplayName("Refusing the delete of an asset a backup source reads")
    class EnsureNoLiveBackupSource {

        @Test
        @DisplayName("An asset no backup source reads may be deleted")
        void noSources_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureNoLiveBackupSource(anAsset(), List.of())).doesNotThrowAnyException();
            verifyNoInteractions(loggingService);
        }

        @Test
        @DisplayName("An asset a live backup source reads is refused with KAZ_STA_038 naming the sources")
        void liveSources_areRefusedNamingThem() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureNoLiveBackupSource(anAsset(), List.of("Prod DB", "Dev DB")))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_HAS_BACKUP_SOURCES.getCode());
                        assertThat(exception.getErrorCode()).isEqualTo("KAZ_STA_038");
                        assertThat(exception.getErrorValues())
                                .containsEntry(ComplianceAssetConstant.FIELD_BACKUP_SOURCE_NAMES,
                                        List.of("Prod DB", "Dev DB"));
                    });
        }
    }

    /**
     * Purpose:
     * Groups the rule that the owner of an asset is a person with an active membership in the organization.
     *
     * Bigger picture:
     * ISO/IEC 27001 A.5.9 asks for an owner of every inventory asset who is accountable for its protection, which only
     * a member of the organization can be.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Nested
    @DisplayName("Checking the owner of an asset")
    class EnsureOwnerIsMember {

        /**
         * Purpose:
         * Checks that an active member may own an asset.
         *
         * Bigger picture:
         * The owner answers for the protection of the asset.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("An active member may own an asset")
        void activeMember_isAccepted() {
            // Arrange: the owner is an active member.
            UUID ownerId = UUID.randomUUID();
            OrganizationMember member = OrganizationMember.builder().user(User.builder().id(ownerId).build())
                    .status(OrganizationMemberStatus.ACTIVE).build();
            when(organizationMemberQueryService.findMember(organizationId, ownerId)).thenReturn(Optional.of(member));

            // Act and Assert: the owner passes.
            assertThatCode(() -> validator.ensureOwnerIsMember(organizationId, ownerId)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that a user without a membership here fails with KAZ_VAL_105 naming the owner.
         *
         * Bigger picture:
         * An unknown user reads the same as a member of another organization, so nothing outside the tenant leaks.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A user who is no member of the organization is refused as owner, naming the owner")
        void outsider_isRefusedNamingTheOwner() {
            // Arrange: the owner has no membership in the organization.
            UUID outsiderId = UUID.randomUUID();
            when(organizationMemberQueryService.findMember(organizationId, outsiderId)).thenReturn(Optional.empty());

            // Act and Assert: the owner is refused, named in the error values.
            assertThatThrownBy(() -> validator.ensureOwnerIsMember(organizationId, outsiderId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_OWNER_NOT_MEMBER);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_OWNER_ID, outsiderId.toString()));
                    });
        }

        /**
         * Purpose:
         * Checks that a disabled member fails as owner with KAZ_VAL_105.
         *
         * Bigger picture:
         * A disabled membership counts as none, so someone who left cannot be named as the owner.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A disabled member is refused as owner")
        void disabledMember_isRefused() {
            // Arrange: the owner's membership is disabled.
            UUID disabledId = UUID.randomUUID();
            OrganizationMember disabled = OrganizationMember.builder().user(User.builder().id(disabledId).build())
                    .status(OrganizationMemberStatus.DISABLED).build();
            when(organizationMemberQueryService.findMember(organizationId, disabledId))
                    .thenReturn(Optional.of(disabled));

            // Act and Assert: the owner is refused.
            assertThatThrownBy(() -> validator.ensureOwnerIsMember(organizationId, disabledId))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_OWNER_NOT_MEMBER));
        }

        /**
         * Purpose:
         * Checks that an agent with an active membership fails as owner with KAZ_VAL_105 naming it.
         *
         * Bigger picture:
         * The owner is accountable for the asset, which only a person can be.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("An agent is refused as owner, naming it, even with an active membership")
        void activeAgent_isRefusedNamingTheOwner() {
            // Arrange: the owner is an agent with an active membership.
            UUID agentId = UUID.randomUUID();
            OrganizationMember agent = OrganizationMember.builder()
                    .user(User.builder().id(agentId).kind(UserKind.AGENT).build())
                    .status(OrganizationMemberStatus.ACTIVE).build();
            when(organizationMemberQueryService.findMember(organizationId, agentId)).thenReturn(Optional.of(agent));

            // Act and Assert: the agent is refused, named in the error values.
            assertThatThrownBy(() -> validator.ensureOwnerIsMember(organizationId, agentId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_OWNER_NOT_MEMBER);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_OWNER_ID, agentId.toString()));
                    });
        }
    }

    /**
     * Purpose:
     * Groups the checks of the supplier an asset write names.
     *
     * Bigger picture:
     * ISO/IEC 27001 A.5.19 to A.5.22 ask which supplier provides each service, and only Otak's suppliers of the
     * organization may be named.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Nested
    @DisplayName("Checking the supplier of an asset")
    class EnsureSupplierIsSupplier {

        /**
         * Purpose:
         * Checks that an asset without a supplier passes without asking Otak.
         *
         * Bigger picture:
         * The supplier is optional for every category.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An asset without a supplier passes without a lookup")
        void noSupplier_passesWithoutLookup() {
            // Act and Assert: no supplier passes.
            assertThatCode(() -> validator.ensureSupplierIsSupplier(organizationId, null)).doesNotThrowAnyException();
            // Assert: Otak was not asked.
            verifyNoInteractions(relationQueryService);
        }

        /**
         * Purpose:
         * Checks that a supplier relation of the organization may be named.
         *
         * Bigger picture:
         * Otak holds the suppliers, so the asset names one of them.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A supplier relation of the organization may be named")
        void supplierOfTheOrganization_isAccepted() {
            // Arrange: Otak holds the relation as a supplier of the organization.
            UUID supplierId = UUID.randomUUID();
            when(relationQueryService.isSupplier(organizationId, supplierId)).thenReturn(true);

            // Act and Assert: the supplier passes.
            assertThatCode(() -> validator.ensureSupplierIsSupplier(organizationId, supplierId))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that a relation that is no supplier of the organization fails with KAZ_VAL_110 naming it.
         *
         * Bigger picture:
         * An unknown id, a relation of another organization, a lead and a customer all read as no supplier in Otak,
         * so the answer reveals nothing outside the tenant.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A relation that is no supplier of the organization is refused, naming it")
        void notASupplier_isRefusedNamingIt() {
            // Arrange: Otak holds no supplier with the id in the organization.
            UUID relationId = UUID.randomUUID();
            when(relationQueryService.isSupplier(organizationId, relationId)).thenReturn(false);

            // Act and Assert: the relation is refused, named in the error values.
            assertThatThrownBy(() -> validator.ensureSupplierIsSupplier(organizationId, relationId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_SUPPLIER_NOT_SUPPLIER);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_SUPPLIER_ID, relationId.toString()));
                    });
        }
    }
}
