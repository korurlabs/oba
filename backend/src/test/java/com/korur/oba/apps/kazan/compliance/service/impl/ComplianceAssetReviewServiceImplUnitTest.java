package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.mockito.InOrder;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.embedded.ComplianceAssetReviewEmbeddedUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetInventoryRule;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapperImpl;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetReviewValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.otak.relation.service.RelationQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins how a discovery review is applied: which rules run for each target, that keys are handed out only to IN_SCOPE
 * assets without one and before any other change, which fields each target sets or clears, and that a refused review
 * writes nothing, also when a selected find changed since the reviewer read it or names an owner who is no member.
 *
 * Bigger picture:
 * The rules themselves live in the review validator, pinned by its own test; this test makes sure the service asks
 * them before its first write and answers through the asset query service.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-16
 */
@DisplayName("Review of discovered assets")
class ComplianceAssetReviewServiceImplUnitTest {

    // The fixed time of every review.
    private static final Instant NOW = Instant.parse("2026-12-06T09:00:00Z");

    // Saves the reviewed assets.
    private final ComplianceAssetRepository assetRepository = mock(ComplianceAssetRepository.class);

    // Raises the asset key counter.
    private final KeySequenceService settingService = mock(KeySequenceService.class);

    // Reads the asset key prefix.
    private final KeySequenceQueryService settingQueryService = mock(KeySequenceQueryService.class);

    // The generated mapper, so the IN_SCOPE copy runs as in production.
    private final ComplianceAssetMapper assetMapper = new ComplianceAssetMapperImpl();

    // Answers the membership of the owner a review names.
    private final OrganizationMemberQueryService organizationMemberQueryService =
            mock(OrganizationMemberQueryService.class);

    // A real validator over mocked repositories, so the version and owner checks run as in production.
    private final ComplianceAssetValidator assetValidator = new ComplianceAssetValidator(
            mock(ComplianceAssetRepository.class), mock(ComplianceRiskRepository.class),
            new ComplianceAssetInventoryRule(), organizationMemberQueryService, mock(RelationQueryService.class),
            mock(LoggingService.class));

    // Builds the answer.
    private final ComplianceAssetQueryService assetQueryService = mock(ComplianceAssetQueryService.class);

    // The review rules, which pass unless a test says otherwise.
    private final ComplianceAssetReviewValidator reviewValidator = mock(ComplianceAssetReviewValidator.class);

    // The service under test.
    private final ComplianceAssetReviewServiceImpl service = new ComplianceAssetReviewServiceImpl(assetRepository,
            settingService, settingQueryService, assetMapper, assetValidator, assetQueryService, reviewValidator,
            Clock.fixed(NOW, ZoneOffset.UTC),
            mock(LoggingService.class));

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The reviewing admin.
    private final User reviewer = User.builder().id(UUID.randomUUID()).build();

    // The member an IN_SCOPE review names as owner.
    private final User owner = User.builder().id(UUID.randomUUID()).build();

    /**
     * Purpose:
     * Makes the given user an active member of the organization.
     *
     * Bigger picture:
     * An IN_SCOPE review may name only an active member as the owner of its finds.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param user the user to make a member
     */
    private void givenActiveMember(User user) {
        OrganizationMember member = OrganizationMember.builder().user(user)
                .status(OrganizationMemberStatus.ACTIVE).build();
        when(organizationMemberQueryService.findMember(organizationId, user.getId())).thenReturn(Optional.of(member));
    }

    /**
     * Purpose:
     * Builds a GitHub find with a random ID in the given review state, at version 2.
     *
     * Bigger picture:
     * Every review starts from finds of a sync, which carry a source, a resource type and a version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param status the review state of the find
     * @return the find
     */
    private static ComplianceAsset aFind(ComplianceAssetDiscoveryStatus status) {
        return ComplianceAsset.builder()
                .id(UUID.randomUUID())
                .source(ComplianceAssetSource.GITHUB)
                .discoveryStatus(status)
                .resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                .version(2)
                .build();
    }

    /**
     * Purpose:
     * Builds a review of the given finds, each with its current version, with one level for all three ratings.
     *
     * Bigger picture:
     * Tests vary only the target and the value its rule reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
     * @param finds the finds the review names
     * @param target the status the review sets
     * @param ownerId the user id of the owner, may be null
     * @param level the level for confidentiality, integrity and availability, may be null
     * @param parentId the parent of a LINKED review, or null
     * @param note the reason of an IGNORED review, or null
     * @return the review
     */
    private static ComplianceAssetReviewUpdateRequest aReviewOf(List<ComplianceAsset> finds,
                                                                ComplianceAssetDiscoveryStatus target,
                                                                UUID ownerId, ComplianceAssetLevel level,
                                                                UUID parentId, String note) {
        List<ComplianceAssetReviewEmbeddedUpdateRequest> items = new ArrayList<>();
        // Each find is sent with the version it has, as an up-to-date review table would send it.
        for (ComplianceAsset find : finds) {
            items.add(new ComplianceAssetReviewEmbeddedUpdateRequest(find.getId(), find.getVersion()));
        }
        return new ComplianceAssetReviewUpdateRequest(items, target, ownerId, level, level, level, parentId, note);
    }

    /**
     * Purpose:
     * Collects the IDs of the finds in their order, as the service passes them to the review rules.
     *
     * Bigger picture:
     * The review validator is stubbed with the set the service passes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param finds the finds of the review
     * @return their IDs, in order
     */
    private static Set<UUID> theFindsUnderReview(List<ComplianceAsset> finds) {
        Set<UUID> findsUnderReview = new LinkedHashSet<>();
        // The service looks the finds up by their IDs in the order sent.
        for (ComplianceAsset find : finds) {
            findsUnderReview.add(find.getId());
        }
        return findsUnderReview;
    }

    @Nested
    @DisplayName("Reviewing discovered assets")
    class ReviewAssets {

        @Test
        @DisplayName("IN_SCOPE hands a key only to finds without one and sets owner role, C/I/A and reviewer")
        void inScope_keysOnlyFindsWithoutOneAndSetsTheRatings() {
            // Arrange
            // One find has no key yet, the other kept KAST-03 from an earlier review.
            ComplianceAsset findWithoutKey = aFind(ComplianceAssetDiscoveryStatus.NEW);
            ComplianceAsset findWithKey = aFind(ComplianceAssetDiscoveryStatus.NEW);
            findWithKey.setNumber(3);
            findWithKey.setKey("KAST-03");
            List<ComplianceAsset> finds = List.of(findWithoutKey, findWithKey);
            ComplianceAssetReviewUpdateRequest review = aReviewOf(finds, ComplianceAssetDiscoveryStatus.IN_SCOPE,
                    owner.getId(), ComplianceAssetLevel.HIGH, null, null);
            givenActiveMember(owner);
            when(reviewValidator.ensureAllDiscovered(organizationId, theFindsUnderReview(finds))).thenReturn(finds);
            // The counter hands out 7 and the organization keys assets with KAST.
            when(settingService.nextNumber(organizationId, KeySequenceKind.ASSET)).thenReturn(7);
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.ASSET)).thenReturn("KAST");
            when(assetRepository.saveAllAndFlush(finds)).thenReturn(finds);
            List<ComplianceAssetListResponse> listRows = List.of();
            when(assetQueryService.toListResponses(organizationId, finds)).thenReturn(listRows);

            // Act: the admin puts both finds in scope.
            List<ComplianceAssetListResponse> reviewedRows = service.reviewAssets(reviewer, organizationId, review);

            // Assert: the answer is the list rows of the saved finds.
            assertThat(reviewedRows).isSameAs(listRows);
            // Assert: the IN_SCOPE rule ran and no risk check, since the finds stay in the inventory.
            verify(reviewValidator).validateInScopeComplete(organizationId, finds, review);
            verify(reviewValidator, never()).ensureNoRisks(any(), any(), any());
            // Assert: only the find without a key got the next number; the other kept its key.
            assertThat(findWithoutKey.getKey()).isEqualTo("KAST-07");
            assertThat(findWithoutKey.getNumber()).isEqualTo(7);
            assertThat(findWithKey.getKey()).isEqualTo("KAST-03");
            // Assert: every find is in scope with the owner, the rating, the reviewer and the time.
            for (ComplianceAsset find : finds) {
                assertThat(find.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.IN_SCOPE);
                assertThat(find.getOwnerId()).isEqualTo(owner.getId());
                assertThat(find.getConfidentiality()).isEqualTo(ComplianceAssetLevel.HIGH);
                assertThat(find.getReviewedById()).isEqualTo(reviewer.getId());
                assertThat(find.getReviewedAt()).isEqualTo(NOW);
            }
        }

        @Test
        @DisplayName("IN_SCOPE of several finds without a key reads the prefix once and takes one number per find")
        void inScopeOfSeveralUnkeyedFinds_readsThePrefixOnce() {
            // Arrange
            // Three finds without a key, put in scope together.
            List<ComplianceAsset> finds = List.of(aFind(ComplianceAssetDiscoveryStatus.NEW),
                    aFind(ComplianceAssetDiscoveryStatus.NEW), aFind(ComplianceAssetDiscoveryStatus.NEW));
            ComplianceAssetReviewUpdateRequest review = aReviewOf(finds, ComplianceAssetDiscoveryStatus.IN_SCOPE,
                    owner.getId(), ComplianceAssetLevel.HIGH, null, null);
            givenActiveMember(owner);
            when(reviewValidator.ensureAllDiscovered(organizationId, theFindsUnderReview(finds))).thenReturn(finds);
            // The counter hands out 11, 12 and 13, and the organization keys assets with KAST.
            when(settingService.nextNumber(organizationId, KeySequenceKind.ASSET)).thenReturn(11, 12, 13);
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.ASSET)).thenReturn("KAST");
            when(assetRepository.saveAllAndFlush(finds)).thenReturn(finds);

            // Act: the admin puts the three finds in scope.
            service.reviewAssets(reviewer, organizationId, review);

            // Assert: the prefix was read once for the whole review, and one number was taken per find.
            verify(settingQueryService).getPrefix(organizationId, KeySequenceKind.ASSET);
            verify(settingService, times(3)).nextNumber(organizationId, KeySequenceKind.ASSET);
            // Assert: the finds got the numbers in order, each with the same prefix.
            assertThat(finds.get(0).getKey()).isEqualTo("KAST-11");
            assertThat(finds.get(1).getKey()).isEqualTo("KAST-12");
            assertThat(finds.get(2).getKey()).isEqualTo("KAST-13");
        }

        @Test
        @DisplayName("An incomplete IN_SCOPE review uses no key number and writes nothing")
        void inScopeIncomplete_usesNoKeyAndWritesNothing() {
            // Arrange
            // A new find and a review without owner or C/I/A, which the IN_SCOPE rule refuses.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.NEW);
            List<ComplianceAsset> finds = List.of(find);
            ComplianceAssetReviewUpdateRequest review = aReviewOf(finds, ComplianceAssetDiscoveryStatus.IN_SCOPE,
                    null, null, null, null);
            when(reviewValidator.ensureAllDiscovered(organizationId, theFindsUnderReview(finds))).thenReturn(finds);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_INCOMPLETE))
                    .when(reviewValidator).validateInScopeComplete(organizationId, finds, review);

            // Act: the admin puts the find in scope.
            // Assert: the review is refused.
            assertThatThrownBy(() -> service.reviewAssets(reviewer, organizationId, review))
                    .isInstanceOf(ValidationException.class);

            // Assert: no number was taken, nothing was saved and the find is still NEW.
            verify(settingService, never()).nextNumber(any(), any());
            verify(assetRepository, never()).saveAllAndFlush(anyList());
            assertThat(find.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
        }

        @Test
        @DisplayName("LINKED checks the parent, then the risks, and hangs the find under the parent")
        void linked_checksTheParentThenTheRisksAndSetsThePart() {
            // Arrange
            // A new find and a hand-made parent that may take parts.
            ComplianceAsset part = aFind(ComplianceAssetDiscoveryStatus.NEW);
            ComplianceAsset parent = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            List<ComplianceAsset> finds = List.of(part);
            Set<UUID> findsUnderReview = theFindsUnderReview(finds);
            ComplianceAssetReviewUpdateRequest review = aReviewOf(finds, ComplianceAssetDiscoveryStatus.LINKED,
                    null, null, parent.getId(), null);
            when(reviewValidator.ensureAllDiscovered(organizationId, findsUnderReview)).thenReturn(finds);
            when(reviewValidator.ensureParent(organizationId, findsUnderReview, parent.getId())).thenReturn(parent);
            when(assetRepository.saveAllAndFlush(finds)).thenReturn(finds);

            // Act: the admin links the find under the parent.
            service.reviewAssets(reviewer, organizationId, review);

            // Assert: the parent was checked before the risks, and both before the save.
            InOrder reviewOrder = inOrder(reviewValidator, assetRepository);
            reviewOrder.verify(reviewValidator).ensureParent(organizationId, findsUnderReview, parent.getId());
            reviewOrder.verify(reviewValidator).ensureNoRisks(organizationId, findsUnderReview,
                    ComplianceAssetDiscoveryStatus.LINKED);
            reviewOrder.verify(assetRepository).saveAllAndFlush(finds);
            // Assert: the find is LINKED under the parent, with the reviewer.
            assertThat(part.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.LINKED);
            assertThat(part.getPartOfId()).isEqualTo(parent.getId());
            assertThat(part.getReviewedById()).isEqualTo(reviewer.getId());
        }

        @Test
        @DisplayName("IGNORED checks the stripped reason and the risks, and stores the reason")
        void ignored_checksTheStrippedNoteAndTheRisksAndStoresTheNote() {
            // Arrange: an in-scope find and an IGNORED review with a padded reason.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.IN_SCOPE);
            List<ComplianceAsset> finds = List.of(find);
            Set<UUID> findsUnderReview = theFindsUnderReview(finds);
            ComplianceAssetReviewUpdateRequest review = aReviewOf(finds, ComplianceAssetDiscoveryStatus.IGNORED,
                    null, null, null, "  dev sandbox ");
            when(reviewValidator.ensureAllDiscovered(organizationId, findsUnderReview)).thenReturn(finds);
            when(assetRepository.saveAllAndFlush(finds)).thenReturn(finds);

            // Act: the admin ignores the find.
            service.reviewAssets(reviewer, organizationId, review);

            // Assert: the stripped reason and the risks were checked.
            verify(reviewValidator).validateReviewNote(organizationId, findsUnderReview, "dev sandbox");
            verify(reviewValidator).ensureNoRisks(organizationId, findsUnderReview,
                    ComplianceAssetDiscoveryStatus.IGNORED);
            // Assert: the find is IGNORED with the stripped reason and no parent.
            assertThat(find.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.IGNORED);
            assertThat(find.getReviewNote()).isEqualTo("dev sandbox");
            assertThat(find.getPartOfId()).isNull();
        }

        @Test
        @DisplayName("Ignoring a find that still carries risks writes nothing")
        void ignoredWithRisks_writesNothing() {
            // Arrange: an in-scope find that a risk still links to.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.IN_SCOPE);
            List<ComplianceAsset> finds = List.of(find);
            Set<UUID> findsUnderReview = theFindsUnderReview(finds);
            ComplianceAssetReviewUpdateRequest review = aReviewOf(finds, ComplianceAssetDiscoveryStatus.IGNORED,
                    null, null, null, "dev sandbox");
            when(reviewValidator.ensureAllDiscovered(organizationId, findsUnderReview)).thenReturn(finds);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_REVIEW_HAS_RISKS))
                    .when(reviewValidator).ensureNoRisks(organizationId, findsUnderReview,
                            ComplianceAssetDiscoveryStatus.IGNORED);

            // Act: the admin ignores the find.
            // Assert: the review is refused.
            assertThatThrownBy(() -> service.reviewAssets(reviewer, organizationId, review))
                    .isInstanceOf(ConflictException.class);

            // Assert: nothing was saved and the find is still in scope.
            verify(assetRepository, never()).saveAllAndFlush(anyList());
            assertThat(find.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.IN_SCOPE);
        }

        @Test
        @DisplayName("Going back to NEW checks the risks, clears the review and keeps the key")
        void backToNew_checksTheRisksClearsTheReviewAndKeepsTheKey() {
            // Arrange: an ignored find that kept the key KAST-04 and its review.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.IGNORED);
            find.setNumber(4);
            find.setKey("KAST-04");
            find.setReviewNote("dev sandbox");
            find.setReviewedById(reviewer.getId());
            find.setReviewedAt(NOW.minusSeconds(60));
            List<ComplianceAsset> finds = List.of(find);
            Set<UUID> findsUnderReview = theFindsUnderReview(finds);
            ComplianceAssetReviewUpdateRequest review = aReviewOf(finds, ComplianceAssetDiscoveryStatus.NEW, null,
                    null, null, null);
            when(reviewValidator.ensureAllDiscovered(organizationId, findsUnderReview)).thenReturn(finds);
            when(assetRepository.saveAllAndFlush(finds)).thenReturn(finds);

            // Act: the admin sets the find back to NEW.
            service.reviewAssets(reviewer, organizationId, review);

            // Assert: only the risk rule ran.
            verify(reviewValidator).ensureNoRisks(organizationId, findsUnderReview,
                    ComplianceAssetDiscoveryStatus.NEW);
            verify(reviewValidator, never()).validateReviewNote(any(), any(), any());
            verify(reviewValidator, never()).ensureParent(any(), any(), any());
            // Assert: the find is NEW without note or reviewer, and keeps its key without a new number.
            assertThat(find.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
            assertThat(find.getReviewNote()).isNull();
            assertThat(find.getReviewedById()).isNull();
            assertThat(find.getReviewedAt()).isNull();
            assertThat(find.getKey()).isEqualTo("KAST-04");
            verify(settingService, never()).nextNumber(eq(organizationId), eq(KeySequenceKind.ASSET));
        }

        @Test
        @DisplayName("A find changed since the reviewer read it refuses the review with its stored version")
        void staleVersion_isRefusedWithTheStoredVersionAndWritesNothing() {
            // Arrange: a find stored at version 2, which the review sends as version 1.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.NEW);
            List<ComplianceAsset> finds = List.of(find);
            ComplianceAssetReviewUpdateRequest review = new ComplianceAssetReviewUpdateRequest(
                    List.of(new ComplianceAssetReviewEmbeddedUpdateRequest(find.getId(), 1)),
                    ComplianceAssetDiscoveryStatus.IGNORED, null, null, null, null, null, "dev sandbox");
            when(reviewValidator.ensureAllDiscovered(organizationId, theFindsUnderReview(finds))).thenReturn(finds);

            // Act: the admin ignores the find.
            // Assert: the review is refused as outdated, with the stored version.
            assertThatThrownBy(() -> service.reviewAssets(reviewer, organizationId, review))
                    .isInstanceOfSatisfying(ConflictException.class, conflict -> {
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_VERSION_OUTDATED.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("version", 2L);
                    });

            // Assert: no further rule ran, nothing was saved and the find is still NEW.
            verify(reviewValidator, never()).validateReviewNote(any(), any(), any());
            verify(assetRepository, never()).saveAllAndFlush(anyList());
            assertThat(find.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
        }

        @Test
        @DisplayName("An IN_SCOPE review without values keeps the owner and ratings the find already has")
        void inScopeWithoutValues_keepsTheFindsOwnRatings() {
            // Arrange: a keyed find with its own owner and confidentiality, and a review that names no owner.
            UUID earlierOwnerId = UUID.randomUUID();
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.NEW);
            find.setOwnerId(earlierOwnerId);
            find.setConfidentiality(ComplianceAssetLevel.LOW);
            find.setKey("KAST-02");
            List<ComplianceAsset> finds = List.of(find);
            ComplianceAssetReviewUpdateRequest review = aReviewOf(finds, ComplianceAssetDiscoveryStatus.IN_SCOPE,
                    null, null, null, null);
            when(reviewValidator.ensureAllDiscovered(organizationId, theFindsUnderReview(finds))).thenReturn(finds);
            when(assetRepository.saveAllAndFlush(finds)).thenReturn(finds);

            // Act: the admin puts the find in scope.
            service.reviewAssets(reviewer, organizationId, review);

            // Assert: the find is in scope with its own owner and confidentiality, and no membership was read.
            assertThat(find.getOwnerId()).isEqualTo(earlierOwnerId);
            assertThat(find.getConfidentiality()).isEqualTo(ComplianceAssetLevel.LOW);
            assertThat(find.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.IN_SCOPE);
            verify(organizationMemberQueryService, never()).findMember(any(), any());
        }

        /**
         * Purpose:
         * Checks that an IN_SCOPE review naming an owner who is no member is refused before any write.
         *
         * Bigger picture:
         * A refused review uses no key number and leaves every find as it was.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("An IN_SCOPE review naming an owner who is no member is refused, uses no key and writes nothing")
        void inScopeWithOwnerWhoIsNoMember_isRefusedAndWritesNothing() {
            // Arrange
            // A new find and a review that names a user without a membership in the organization.
            ComplianceAsset find = aFind(ComplianceAssetDiscoveryStatus.NEW);
            List<ComplianceAsset> finds = List.of(find);
            UUID outsiderId = UUID.randomUUID();
            ComplianceAssetReviewUpdateRequest review = aReviewOf(finds, ComplianceAssetDiscoveryStatus.IN_SCOPE,
                    outsiderId, ComplianceAssetLevel.HIGH, null, null);
            when(reviewValidator.ensureAllDiscovered(organizationId, theFindsUnderReview(finds))).thenReturn(finds);
            when(organizationMemberQueryService.findMember(organizationId, outsiderId)).thenReturn(Optional.empty());

            // Act: the admin puts the find in scope.
            // Assert: the review is refused with the owner error.
            assertThatThrownBy(() -> service.reviewAssets(reviewer, organizationId, review))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertThat(exception.getErrorCode()).isEqualTo(
                                    ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_OWNER_NOT_MEMBER.getCode()));

            // Assert: no number was taken, nothing was saved and the find is still NEW without an owner.
            verify(settingService, never()).nextNumber(any(), any());
            verify(assetRepository, never()).saveAllAndFlush(anyList());
            assertThat(find.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
            assertThat(find.getOwnerId()).isNull();
        }
    }
}
