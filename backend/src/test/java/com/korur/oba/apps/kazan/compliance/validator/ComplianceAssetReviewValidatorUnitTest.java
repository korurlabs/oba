package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins the rules of a discovery review: only finds of the organization are reviewed, IN_SCOPE needs owner role and
 * C/I/A, a parent must be an active inventory asset outside the review, IGNORED needs a reason, and no risk may link
 * to an asset the review takes out of the inventory.
 *
 * Bigger picture:
 * The review service writes nothing until these checks pass, so a refused review leaves every asset as it was. The
 * real asset validator and the real inventory rule are used, so the parent check follows the same inventory rule as
 * the risk and control links.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Rules of a discovery review")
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

    // Answers the owner memberships of the real asset validator; the review rules here never ask it.
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    // The validator under test, built on a real asset validator over the mocks above.
    private ComplianceAssetReviewValidator validator;

    /**
     * Purpose:
     * Builds the validator under test on a real asset validator.
     *
     * Bigger picture:
     * The parent check depends on the parent lookup and the inventory rule, which mocks would hide.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @BeforeEach
    void setUp() {
        ComplianceAssetInventoryRule inventoryRule = new ComplianceAssetInventoryRule();
        ComplianceAssetValidator assetValidator = new ComplianceAssetValidator(assetRepository, riskRepository,
                inventoryRule, organizationMemberQueryService, mock(RelationQueryService.class), loggingService);
        validator = new ComplianceAssetReviewValidator(assetRepository, riskRepository, assetValidator,
                inventoryRule, loggingService);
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
    private static ComplianceAsset aFind(ComplianceAssetDiscoveryStatus status) {
        return ComplianceAsset.builder()
                .id(UUID.randomUUID())
                .source(ComplianceAssetSource.GITHUB)
                .discoveryStatus(status)
                .resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                .build();
    }

    /**
     * Purpose:
     * Builds an IN_SCOPE review with the given owner role and C/I/A.
     *
     * Bigger picture:
     * The IN_SCOPE rule reads only these fields of the request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
     * @param ownerId the user id of the owner, may be null
     * @param level the level used for confidentiality, integrity and availability, may be null
     * @return the request
     */
    private static ComplianceAssetReviewUpdateRequest anInScopeReview(UUID ownerId, ComplianceAssetLevel level) {
        return new ComplianceAssetReviewUpdateRequest(List.of(new ComplianceAssetReviewEmbeddedUpdateRequest(UUID.randomUUID(), 0)),
                ComplianceAssetDiscoveryStatus.IN_SCOPE, ownerId, level, level, level, null, null);
    }

    @Nested
    @DisplayName("Naming only finds of the organization in a review")
    class EnsureAllDiscovered {

        @Test
        @DisplayName("Finds of the organization are handed back as stored, in the order of their numbers")
        void allFindsOfTheOrganization_areHandedBack() {
            // Arrange: the organization holds the two reviewed finds.
            ComplianceAsset firstFind = aFind(ComplianceAssetDiscoveryStatus.NEW);
            ComplianceAsset secondFind = aFind(ComplianceAssetDiscoveryStatus.IGNORED);
            Set<UUID> reviewedAssets = new LinkedHashSet<>(List.of(firstFind.getId(), secondFind.getId()));
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, reviewedAssets))
                    .thenReturn(List.of(firstFind, secondFind));

            // Act: the review names both finds.
            List<ComplianceAsset> finds = validator.ensureAllDiscovered(organizationId, reviewedAssets);

            // Assert: both finds come back as stored.
            assertThat(finds).containsExactly(firstFind, secondFind);
        }

        @Test
        @DisplayName("A hand-made asset in a review is refused as not found, naming it")
        void handMadeAsset_isRefusedAsNotFoundNamingIt() {
            // Arrange: the review names a find and an asset an admin made by hand.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.NEW);
            ComplianceAsset handMadeAsset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            Set<UUID> reviewedAssets = new LinkedHashSet<>(List.of(find.getId(), handMadeAsset.getId()));
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, reviewedAssets))
                    .thenReturn(List.of(find, handMadeAsset));

            // Act: the review is checked.
            // Assert: it is refused as not found, naming only the hand-made asset.
            assertThatThrownBy(() -> validator.ensureAllDiscovered(organizationId, reviewedAssets))
                    .isInstanceOfSatisfying(NotFoundException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.NOT_COMPLIANCE_DISCOVERED_ASSET_FOUND);
                        assertThat(exception.getErrorValues()).isEqualTo(
                                Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, List.of(handMadeAsset.getId())));
                    });
        }

        @Test
        @DisplayName("An asset of another organization is refused as not found, naming it")
        void assetOfAnotherOrganization_isRefusedAsNotFoundNamingIt() {
            // Arrange: the review names a find and an ID the organization does not hold.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.NEW);
            UUID foreignAsset = UUID.randomUUID();
            Set<UUID> reviewedAssets = new LinkedHashSet<>(List.of(find.getId(), foreignAsset));
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, reviewedAssets))
                    .thenReturn(List.of(find));

            // Act: the review is checked.
            // Assert: it is refused as not found, naming only the foreign ID.
            assertThatThrownBy(() -> validator.ensureAllDiscovered(organizationId, reviewedAssets))
                    .isInstanceOfSatisfying(NotFoundException.class, exception ->
                            assertThat(exception.getErrorValues())
                                    .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, List.of(foreignAsset))));
        }
    }

    @Nested
    @DisplayName("Requiring an owner and C/I/A for an IN_SCOPE review")
    class ValidateInScopeComplete {

        @Test
        @DisplayName("Owner and C/I/A given by the review are enough")
        void valuesFromTheReview_pass() {
            // Arrange: a new find without owner or C/I/A.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.NEW);

            // Act: the review gives owner and C/I/A.
            // Assert: the review passes.
            assertThatCode(() -> validator.validateInScopeComplete(organizationId, List.of(find),
                    anInScopeReview(UUID.randomUUID(), ComplianceAssetLevel.HIGH))).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Owner and C/I/A kept from an earlier review are enough")
        void valuesKeptOnTheFind_pass() {
            // Arrange: a find that kept owner and C/I/A from an earlier review.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.NEW);
            find.setOwnerId(UUID.randomUUID());
            find.setConfidentiality(ComplianceAssetLevel.LOW);
            find.setIntegrity(ComplianceAssetLevel.LOW);
            find.setAvailability(ComplianceAssetLevel.LOW);

            // Act: the review gives none of the four.
            // Assert: the review passes.
            assertThatCode(() -> validator.validateInScopeComplete(organizationId, List.of(find),
                    anInScopeReview(null, null))).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A find without an owner is refused when the review names none, naming the find")
        void noOwnerOnTheFindOrTheReview_isRefusedNamingIt() {
            // Arrange: a new find without an owner.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.NEW);

            // Act: the review gives C/I/A but no owner.
            // Assert: the review is refused as incomplete, naming the find.
            assertThatThrownBy(() -> validator.validateInScopeComplete(organizationId, List.of(find),
                    anInScopeReview(null, ComplianceAssetLevel.HIGH)))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_INCOMPLETE);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_ASSET_ID, find.getId()));
                    });
        }

        @Test
        @DisplayName("A find left without C/I/A is refused")
        void missingCia_isRefused() {
            // Arrange: a new find without C/I/A.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.NEW);

            // Act: the review gives an owner but no C/I/A.
            // Assert: the review is refused as incomplete.
            assertThatThrownBy(() -> validator.validateInScopeComplete(organizationId, List.of(find),
                    anInScopeReview(UUID.randomUUID(), null)))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_INCOMPLETE));
        }
    }

    @Nested
    @DisplayName("Choosing the parent of a LINKED review")
    class EnsureParent {

        @Test
        @DisplayName("An active hand-made asset may take parts")
        void activeHandMadeAsset_isTheParent() {
            // Arrange: the organization holds an active hand-made asset.
            ComplianceAsset handMadeAsset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            when(assetRepository.findByIdAndOrganizationId(handMadeAsset.getId(), organizationId))
                    .thenReturn(Optional.of(handMadeAsset));

            // Act: the review links finds under it.
            ComplianceAsset parent = validator.ensureParent(organizationId, Set.of(UUID.randomUUID()),
                    handMadeAsset.getId());

            // Assert: the asset is the parent.
            assertThat(parent).isSameAs(handMadeAsset);
        }

        @Test
        @DisplayName("An active find reviewed as in scope may take parts")
        void activeInScopeFind_isTheParent() {
            // Arrange: the organization holds an active in-scope find.
            ComplianceAsset inScopeFind = aFind(ComplianceAssetDiscoveryStatus.IN_SCOPE);
            when(assetRepository.findByIdAndOrganizationId(inScopeFind.getId(), organizationId))
                    .thenReturn(Optional.of(inScopeFind));

            // Act: the review links finds under it.
            ComplianceAsset parent = validator.ensureParent(organizationId, Set.of(UUID.randomUUID()),
                    inScopeFind.getId());

            // Assert: the find is the parent.
            assertThat(parent).isSameAs(inScopeFind);
        }

        @Test
        @DisplayName("A LINKED review without a parent is refused")
        void noParent_isRefused() {
            // Arrange: nothing beyond the review itself.

            // Act: the review gives no parent.
            // Assert: the review is refused with the invalid parent code.
            assertThatThrownBy(() -> validator.ensureParent(organizationId, Set.of(UUID.randomUUID()), null))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID));
        }

        @Test
        @DisplayName("A parent of another organization reads as not found")
        void parentOfAnotherOrganization_isNotFound() {
            // Arrange: the organization holds no asset under the parent's ID.
            UUID foreignParent = UUID.randomUUID();
            when(assetRepository.findByIdAndOrganizationId(foreignParent, organizationId))
                    .thenReturn(Optional.empty());

            // Act: the review links finds under that ID.
            // Assert: the parent reads as not found.
            assertThatThrownBy(() -> validator.ensureParent(organizationId, Set.of(UUID.randomUUID()), foreignParent))
                    .isInstanceOfSatisfying(NotFoundException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.NOT_COMPLIANCE_ASSET_FOUND));
        }

        @Test
        @DisplayName("A retired parent is refused, naming it")
        void retiredParent_isRefusedNamingIt() {
            // Arrange: the organization holds a retired hand-made asset.
            ComplianceAsset retiredAsset = ComplianceAsset.builder().id(UUID.randomUUID())
                    .status(ComplianceAssetStatus.RETIRED).build();
            when(assetRepository.findByIdAndOrganizationId(retiredAsset.getId(), organizationId))
                    .thenReturn(Optional.of(retiredAsset));

            // Act: the review links finds under it.
            // Assert: the review is refused, naming the parent.
            assertThatThrownBy(() -> validator.ensureParent(organizationId, Set.of(UUID.randomUUID()),
                    retiredAsset.getId()))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID);
                        assertThat(exception.getErrorValues()).isEqualTo(
                                Map.of(ComplianceAssetConstant.FIELD_PART_OF_ASSET_ID, retiredAsset.getId()));
                    });
        }

        @Test
        @DisplayName("A find that is itself linked cannot take parts")
        void linkedFind_isRefused() {
            // Arrange: the organization holds a find that is part of another asset.
            ComplianceAsset linkedFind = aFind(ComplianceAssetDiscoveryStatus.LINKED);
            when(assetRepository.findByIdAndOrganizationId(linkedFind.getId(), organizationId))
                    .thenReturn(Optional.of(linkedFind));

            // Act: the review links finds under it.
            // Assert: the review is refused with the invalid parent code.
            assertThatThrownBy(() -> validator.ensureParent(organizationId, Set.of(UUID.randomUUID()),
                    linkedFind.getId()))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID));
        }

        @Test
        @DisplayName("A parent that is itself under review is refused")
        void parentInsideTheReview_isRefused() {
            // Arrange: the organization holds an in-scope find that the review also names.
            ComplianceAsset reviewedFind = aFind(ComplianceAssetDiscoveryStatus.IN_SCOPE);
            when(assetRepository.findByIdAndOrganizationId(reviewedFind.getId(), organizationId))
                    .thenReturn(Optional.of(reviewedFind));

            // Act: the review links its finds under one of them.
            // Assert: the review is refused with the invalid parent code.
            assertThatThrownBy(() -> validator.ensureParent(organizationId, Set.of(reviewedFind.getId()),
                    reviewedFind.getId()))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_PARENT_INVALID));
        }
    }

    @Nested
    @DisplayName("Requiring a reason for an IGNORED review")
    class ValidateReviewNote {

        @Test
        @DisplayName("An IGNORED review with a reason passes")
        void reasonGiven_passes() {
            // Arrange: one find under review.
            Set<UUID> reviewedAssets = Set.of(UUID.randomUUID());

            // Act: the review gives a reason.
            // Assert: the review passes.
            assertThatCode(() -> validator.validateReviewNote(organizationId, reviewedAssets, "dev sandbox"))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An IGNORED review without a reason is refused")
        void noReason_isRefused() {
            // Arrange: one find under review.
            Set<UUID> reviewedAssets = Set.of(UUID.randomUUID());

            // Act: the review gives no reason.
            // Assert: the review is refused with the reason-required code.
            assertThatThrownBy(() -> validator.validateReviewNote(organizationId, reviewedAssets, null))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_NOTE_REQUIRED));
        }
    }

    @Nested
    @DisplayName("Keeping assets with risks in the inventory")
    class EnsureNoRisks {

        @Test
        @DisplayName("Finds without risks may leave the inventory")
        void noRisks_passes() {
            // Arrange: no risk links to the reviewed find.
            Set<UUID> reviewedAssets = Set.of(UUID.randomUUID());
            when(riskRepository.findAssetLinksByAssetIds(organizationId, reviewedAssets)).thenReturn(List.of());

            // Act: the review ignores the find.
            // Assert: the review passes.
            assertThatCode(() -> validator.ensureNoRisks(organizationId, reviewedAssets,
                    ComplianceAssetDiscoveryStatus.IGNORED)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A find with risks is refused, named once however many risks it has")
        void findWithRisks_isRefusedNamingItOnce() {
            // Arrange: two risks link to the same reviewed find, none to the other.
            UUID findWithRisks = UUID.randomUUID();
            Set<UUID> reviewedAssets = new LinkedHashSet<>(List.of(findWithRisks, UUID.randomUUID()));
            ComplianceRiskAssetLinkProjection firstRisk = mock(ComplianceRiskAssetLinkProjection.class);
            ComplianceRiskAssetLinkProjection secondRisk = mock(ComplianceRiskAssetLinkProjection.class);
            when(firstRisk.getAssetId()).thenReturn(findWithRisks);
            when(secondRisk.getAssetId()).thenReturn(findWithRisks);
            when(riskRepository.findAssetLinksByAssetIds(organizationId, reviewedAssets))
                    .thenReturn(List.of(firstRisk, secondRisk));

            // Act: the review ignores both finds.
            // Assert: the review is refused, naming the find with risks once.
            assertThatThrownBy(() -> validator.ensureNoRisks(organizationId, reviewedAssets,
                    ComplianceAssetDiscoveryStatus.IGNORED))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_REVIEW_HAS_RISKS);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, List.of(findWithRisks)));
                    });
        }
    }
}
