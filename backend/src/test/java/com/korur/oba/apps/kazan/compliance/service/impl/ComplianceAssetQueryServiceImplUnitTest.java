package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceAssetPartCountProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetOwnerResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSupplierResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDiscoverySource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetInventoryRule;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetMissingRule;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.otak.relation.service.RelationQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins the asset reads: a list reads the risks and the controls of all its assets in one query each, gives every asset
 * its own links in their order with the level of each risk, and derives the criticality, which is none while a rating
 * is unset.
 *
 * Bigger picture:
 * The asset register is read on every visit to the compliance screens, so it must not query once per asset, and the
 * levels are derived on read so a changed rating shows at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-19
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Compliance asset reads")
class ComplianceAssetQueryServiceImplUnitTest {

    // The organization whose assets every test lists.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the filtered and sorted assets.
    @Mock
    private ComplianceAssetRepository assetRepository;

    // Answers the risk links of the listed assets.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // Answers the control links of the listed assets.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Answers the last editors of the listed assets.
    @Mock
    private UserQueryService userQueryService;

    // Loads one asset of the organization, or refuses an unknown ID.
    @Mock
    private ComplianceAssetValidator assetValidator;

    // Answers the sync state of the organization's discovery sources.
    @Mock
    private ComplianceDiscoverySourceRepository sourceRepository;

    // Answers the positions the owners of the listed assets hold in the organization.
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    // Answers the names of the Otak suppliers the assets name, and the organization's suppliers.
    @Mock
    private RelationQueryService relationQueryService;

    // The service under test, with the real mapper, calculators, grouper and sort resolver.
    private ComplianceAssetQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with mocked repositories and the real mapper, calculators, link grouper and sort resolver.
     *
     * Bigger picture:
     * Only the database is mocked, so the test pins the grouping and the derived levels the client actually gets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-08
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceAssetQueryServiceImpl(assetRepository, riskRepository, controlRepository,
                sourceRepository, new ComplianceAssetMissingRule(), Mappers.getMapper(ComplianceAssetMapper.class), new ComplianceAssetCriticalityCalculator(),
                new ComplianceRiskLevelCalculator(new LoggingService()), new ComplianceLinkGrouper(),
                new ComplianceUserLookup(userQueryService), new SortResolver(new LoggingService()), new LoggingService(),
                assetValidator, new ComplianceAssetInventoryRule(), organizationMemberQueryService,
                relationQueryService);
    }

    /**
     * Purpose:
     * Mocks one row of the risk to asset join with the risk key and score.
     *
     * Bigger picture:
     * The service reads links as projections, so a mock stands in for the query row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param assetId ID of the asset the risk names
     * @param riskKey key of the risk
     * @param score risk score, likelihood times impact
     * @return the mocked link row
     */
    private static ComplianceRiskAssetLinkProjection aRiskLink(UUID assetId, String riskKey, int score) {
        ComplianceRiskAssetLinkProjection link = mock(ComplianceRiskAssetLinkProjection.class);
        when(link.getAssetId()).thenReturn(assetId);
        when(link.getRiskKey()).thenReturn(riskKey);
        when(link.getRiskScore()).thenReturn(score);
        return link;
    }

    /**
     * Purpose:
     * Mocks one row of the control to asset join with a passing control.
     *
     * Bigger picture:
     * The service reads links as projections, so a mock stands in for the query row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param assetId ID of the asset the control protects
     * @param controlKey key of the control
     * @return the mocked link row
     */
    private static ComplianceControlLinkProjection aPassingControlLink(UUID assetId, String controlKey) {
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getOwnerId()).thenReturn(assetId);
        when(link.getControlKey()).thenReturn(controlKey);
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);
        return link;
    }

    @Nested
    @DisplayName("Answering one asset after a write")
    class ToDetailResponse {

        @Test
        @DisplayName("An asset answers with its ID, key, links and the version the next save must send")
        void oneAsset_buildsItsDetailWithTheVersion() {
            // Arrange: a saved asset at version 4 with no links.
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-03").version(4).build();

            // Act: the write answers with the asset detail.
            ComplianceAssetDetailResponse assetDetail = service.toDetailResponse(organizationId, asset);

            // Assert: the detail carries the ID, key, no risk and the version.
            assertThat(assetDetail.id()).isEqualTo(asset.getId());
            assertThat(assetDetail.key()).isEqualTo("AST-03");
            assertThat(assetDetail.risks()).isEmpty();
            assertThat(assetDetail.version()).isEqualTo(4);
        }

        /**
         * Purpose:
         * Pins that the detail names the asset's owner and the positions the owner holds.
         *
         * Bigger picture:
         * The edit screen shows who is accountable for the asset, so the owner's names and positions must come with
         * the detail a write answers with.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("An owned asset answers with its owner's names and the positions the owner holds")
        void ownedAsset_carriesOwnerAndPositions() {
            // Arrange: an asset owned by Ada, who is the CISO.
            User ada = aUser("Ada", "Lovelace");
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).ownerId(ada.getId()).build();
            when(userQueryService.getUserEntitiesByIds(List.of(ada.getId()))).thenReturn(List.of(ada));
            when(organizationMemberQueryService.findPositionsByUserIds(organizationId, List.of(ada.getId())))
                    .thenReturn(Map.of(ada.getId(), List.of(OrganizationMemberPosition.CISO)));

            // Act: the write answers with the asset detail.
            ComplianceAssetDetailResponse assetDetail = service.toDetailResponse(organizationId, asset);

            // Assert: the detail names Ada and her position.
            assertThat(assetDetail.owner()).isEqualTo(new ComplianceAssetOwnerResponse(ada.getId(), "Ada",
                    "Lovelace"));
            assertThat(assetDetail.ownerPositions()).containsExactly(OrganizationMemberPosition.CISO);
        }

        /**
         * Purpose:
         * Pins that an asset that names a supplier answers with the supplier's name from Otak.
         *
         * Bigger picture:
         * Otak owns the supplier, so the detail reads its name from Otak and never stores a copy.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An asset that names a supplier answers with the supplier's name read from Otak")
        void suppliedAsset_carriesSupplierNameFromOtak() {
            // Arrange: a SaaS asset provided by Microsoft.
            UUID supplierId = UUID.randomUUID();
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID())
                    .category(ComplianceAssetCategory.THIRD_PARTY_SERVICE).supplierId(supplierId).build();
            when(relationQueryService.getNames(organizationId, new LinkedHashSet<>(List.of(supplierId))))
                    .thenReturn(Map.of(supplierId, "Microsoft"));

            // Act: the write answers with the asset detail.
            ComplianceAssetDetailResponse assetDetail = service.toDetailResponse(organizationId, asset);

            // Assert: the detail names Microsoft as the supplier.
            assertThat(assetDetail.supplier()).isEqualTo(new ComplianceAssetSupplierResponse(supplierId,
                    "Microsoft"));
        }
    }

    @Nested
    @DisplayName("Opening one asset")
    class GetAsset {

        @Test
        @DisplayName("An asset of the organization opens with its risks and the version its save sends back")
        void assetExists_returnsItsDetail() {
            // Arrange
            // The organization has an asset at version 2 named by one risk.
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-04").version(2).build();
            when(assetValidator.ensureAssetExists(organizationId, asset.getId())).thenReturn(asset);
            List<ComplianceRiskAssetLinkProjection> riskLinks = List.of(aRiskLink(asset.getId(), "KRSK-07", 6));
            when(riskRepository.findAssetLinksByAssetIds(organizationId, List.of(asset.getId()))).thenReturn(riskLinks);

            // Act: a member opens the edit dialog of the asset.
            ComplianceAssetDetailResponse assetDetail = service.getAsset(organizationId, asset.getId());

            // Assert: the detail shows the asset, its risk and its version.
            assertThat(assetDetail.id()).isEqualTo(asset.getId());
            assertThat(assetDetail.risks()).extracting(ComplianceRiskSummaryResponse::key).containsExactly("KRSK-07");
            assertThat(assetDetail.version()).isEqualTo(2);
        }

        @Test
        @DisplayName("An asset the organization does not have is not found, and no link is read")
        void assetNotFound_throwsNotFoundException() {
            // Arrange: the organization has no asset with this ID.
            UUID unknownAssetId = UUID.randomUUID();
            when(assetValidator.ensureAssetExists(organizationId, unknownAssetId)).thenThrow(new NotFoundException(
                    ExceptionDomainKazanError.NOT_COMPLIANCE_ASSET_FOUND, Map.of("assetId", unknownAssetId)));

            // Act: a member opens the unknown asset.
            // Assert: the read is refused as not found, and no risk link was read for it.
            assertThatThrownBy(() -> service.getAsset(organizationId, unknownAssetId))
                    .isInstanceOf(NotFoundException.class);
            verify(riskRepository, never()).findAssetLinksByAssetIds(any(), anyCollection());
        }
    }

    /**
     * Purpose:
     * Pins the rules of {@link ComplianceAssetQueryServiceImpl#listAssets}.
     *
     * Bigger picture:
     * The inventory screen reads one page at a time, so each rule is checked on the page the repository answers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Listing a page of the asset inventory")
    class ListAssets {

        /**
         * Purpose:
         * Pins that each asset on the page carries only its own risks and controls, with the risk level from the
         * score and the criticality from the ratings.
         *
         * Bigger picture:
         * A link shown under the wrong asset would make a review treat the wrong system.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Each asset shows only its own risks and controls, with derived risk levels and criticality")
        void eachAsset_showsItsOwnLinksAndDerivedLevels() {
            // Arrange
            // The page holds a rated asset with two risks and an unrated asset with one control.
            ComplianceAsset rated = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-01")
                    .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.HIGH)
                    .availability(ComplianceAssetLevel.LOW).build();
            ComplianceAsset unrated = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-02").build();
            anInventoryPageHolding(rated, unrated);
            List<ComplianceRiskAssetLinkProjection> riskLinks = List.of(aRiskLink(rated.getId(), "KRSK-01", 20),
                    aRiskLink(rated.getId(), "KRSK-02", 3));
            when(riskRepository.findAssetLinksByAssetIds(organizationId, List.of(rated.getId(), unrated.getId())))
                    .thenReturn(riskLinks);
            List<ComplianceControlLinkProjection> controlLinks =
                    List.of(aPassingControlLink(unrated.getId(), "KCTL-05"));
            when(controlRepository.findAssetLinksByAssetIds(organizationId, List.of(rated.getId(), unrated.getId())))
                    .thenReturn(controlLinks);

            // Act: a member opens the inventory.
            Page<ComplianceAssetListResponse> inventoryPage = service.listAssets(organizationId,
                    new ComplianceAssetQueryRequest());

            // Assert: the rated asset is HIGH with a CRITICAL and a LOW risk and no control.
            List<ComplianceAssetListResponse> inventoryRows = inventoryPage.getContent();
            assertThat(inventoryRows).hasSize(2);
            assertThat(inventoryRows.get(0).criticality()).isEqualTo(ComplianceAssetLevel.HIGH);
            assertThat(inventoryRows.get(0).risks())
                    .extracting(ComplianceRiskSummaryResponse::key, ComplianceRiskSummaryResponse::level)
                    .containsExactly(tuple("KRSK-01", ComplianceRiskLevel.CRITICAL),
                            tuple("KRSK-02", ComplianceRiskLevel.LOW));
            assertThat(inventoryRows.get(0).controls()).isEmpty();
            // Assert: the unrated asset has no criticality, no risk and its one control.
            assertThat(inventoryRows.get(1).criticality()).isNull();
            assertThat(inventoryRows.get(1).risks()).isEmpty();
            assertThat(inventoryRows.get(1).controls()).extracting(ComplianceRequirementControlResponse::key)
                    .containsExactly("KCTL-05");
        }

        /**
         * Purpose:
         * Pins that the answer keeps the requested page and the total that matched.
         *
         * Bigger picture:
         * The screen offers the other pages from the total, so it must count every match, not only the page.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("The page keeps its number and size and the total of every matching asset")
        void secondPage_keepsItsPositionAndTheTotal() {
            // Arrange
            // The member asks for the second page of two; the organization has three matching assets.
            ComplianceAssetQueryRequest secondPageOfTwo = new ComplianceAssetQueryRequest();
            secondPageOfTwo.setPage(2);
            secondPageOfTwo.setAmount(2);
            ComplianceAsset third = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-03").build();
            when(assetRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenAnswer(invocation -> new PageImpl<>(List.of(third), invocation.getArgument(1), 3));

            // Act: the member opens the second page.
            Page<ComplianceAssetListResponse> inventoryPage = service.listAssets(organizationId, secondPageOfTwo);

            // Assert: the page holds the third asset, is page index 1 of size 2, and counts three matches.
            assertThat(inventoryPage.getContent()).extracting(ComplianceAssetListResponse::key)
                    .containsExactly("AST-03");
            assertThat(inventoryPage.getNumber()).isEqualTo(1);
            assertThat(inventoryPage.getSize()).isEqualTo(2);
            assertThat(inventoryPage.getTotalElements()).isEqualTo(3);
        }

        /**
         * Purpose:
         * Pins that an empty page reads no links.
         *
         * Bigger picture:
         * An IN query with no IDs is wasted work, and on some databases invalid SQL.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An empty page answers empty without reading any risk or control link")
        void emptyPage_readsNoLinks() {
            // Arrange
            // No asset matches the request.
            anInventoryPageHolding();

            // Act: a member opens the inventory.
            Page<ComplianceAssetListResponse> inventoryPage = service.listAssets(organizationId,
                    new ComplianceAssetQueryRequest());

            // Assert: the page is empty, and no link was read.
            assertThat(inventoryPage.getContent()).isEmpty();
            verify(riskRepository, never()).findAssetLinksByAssetIds(any(), anyCollection());
            verify(controlRepository, never()).findAssetLinksByAssetIds(any(), anyCollection());
            verify(assetRepository, never()).countPartsByAssetIds(any(), anyCollection());
        }

        /**
         * Purpose:
         * Pins that one editor of two assets on the page is loaded once and named on both rows.
         *
         * Bigger picture:
         * Assets keep their last editor as a plain user ID, so the names come from one user query per page.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An editor of several assets on the page is loaded once and named on each of them")
        void sameEditorOnTwoAssets_isLoadedOnce() {
            // Arrange
            // The same member saved both assets of the page last.
            User editor = User.builder().id(UUID.randomUUID()).build();
            ComplianceAsset first = ComplianceAsset.builder().id(UUID.randomUUID()).updatedById(editor.getId())
                    .build();
            ComplianceAsset second = ComplianceAsset.builder().id(UUID.randomUUID()).updatedById(editor.getId())
                    .build();
            anInventoryPageHolding(first, second);
            when(userQueryService.getUserEntitiesByIds(List.of(editor.getId()))).thenReturn(List.of(editor));

            // Act: a member opens the inventory.
            Page<ComplianceAssetListResponse> inventoryPage = service.listAssets(organizationId,
                    new ComplianceAssetQueryRequest());

            // Assert: both rows name the editor, who was loaded in one call.
            assertThat(inventoryPage.getContent()).extracting(ComplianceAssetListResponse::updatedById)
                    .containsExactly(editor.getId(), editor.getId());
            verify(userQueryService).getUserEntitiesByIds(List.of(editor.getId()));
        }

        /**
         * Purpose:
         * Pins that the owners of a page and their positions are read in one call each, that every row names its
         * owner with the owner's positions, and that a find without an owner shows none.
         *
         * Bigger picture:
         * The register shows who is accountable for each asset; one query per row would make a page of fifty assets
         * cost fifty more queries, and a find not yet in scope has no owner to look up.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("The owners of a page and their positions are loaded once each; every row names its owner and positions, a find without an owner shows none")
        void ownersOnThePage_areLoadedInOneBatchWithTheirPositions() {
            // Arrange
            // Ada, the CISO, owns two assets; Grace, without a position, owns one; a NEW find has no owner.
            User ada = aUser("Ada", "Lovelace");
            User grace = aUser("Grace", "Hopper");
            ComplianceAsset firstOfAda = ComplianceAsset.builder().id(UUID.randomUUID()).ownerId(ada.getId()).build();
            ComplianceAsset secondOfAda = ComplianceAsset.builder().id(UUID.randomUUID()).ownerId(ada.getId()).build();
            ComplianceAsset ofGrace = ComplianceAsset.builder().id(UUID.randomUUID()).ownerId(grace.getId()).build();
            ComplianceAsset find = ComplianceAsset.builder().id(UUID.randomUUID())
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.NEW).build();
            anInventoryPageHolding(firstOfAda, secondOfAda, ofGrace, find);
            when(userQueryService.getUserEntitiesByIds(List.of(ada.getId(), grace.getId())))
                    .thenReturn(List.of(ada, grace));
            when(organizationMemberQueryService.findPositionsByUserIds(organizationId,
                    List.of(ada.getId(), ada.getId(), grace.getId())))
                    .thenReturn(Map.of(ada.getId(), List.of(OrganizationMemberPosition.CISO)));

            // Act: a member opens the inventory.
            Page<ComplianceAssetListResponse> inventoryPage = service.listAssets(organizationId,
                    new ComplianceAssetQueryRequest());

            // Assert
            // Each row names its owner and the owner's positions; the find shows no owner and no position.
            ComplianceAssetOwnerResponse adaAsOwner = new ComplianceAssetOwnerResponse(ada.getId(), "Ada", "Lovelace");
            ComplianceAssetOwnerResponse graceAsOwner = new ComplianceAssetOwnerResponse(grace.getId(), "Grace",
                    "Hopper");
            assertThat(inventoryPage.getContent()).extracting(ComplianceAssetListResponse::owner,
                            ComplianceAssetListResponse::ownerPositions)
                    .containsExactly(tuple(adaAsOwner, List.of(OrganizationMemberPosition.CISO)),
                            tuple(adaAsOwner, List.of(OrganizationMemberPosition.CISO)), tuple(graceAsOwner, List.of()),
                            tuple(null, List.of()));
            // The users and the positions were each read in one call, the find's missing owner left out of both.
            verify(userQueryService).getUserEntitiesByIds(List.of(ada.getId(), grace.getId()));
            verify(organizationMemberQueryService).findPositionsByUserIds(organizationId,
                    List.of(ada.getId(), ada.getId(), grace.getId()));
        }

        /**
         * Purpose:
         * Pins that the supplier names of a page are read from Otak in one call, each supplier once, and that a row
         * without a supplier, or whose supplier Otak no longer holds, shows none.
         *
         * Bigger picture:
         * Reading Otak once per row would make a page of twenty assets cost twenty extra queries.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("The suppliers of a page are read from Otak in one call, each once; an asset without a supplier, or whose supplier is gone, shows none")
        void suppliersOnThePage_areReadInOneCall() {
            // Arrange
            // Microsoft provides two assets, a third names a supplier Otak no longer holds, a fourth names none.
            UUID microsoftId = UUID.randomUUID();
            UUID goneSupplierId = UUID.randomUUID();
            ComplianceAsset firstOfMicrosoft = ComplianceAsset.builder().id(UUID.randomUUID()).supplierId(microsoftId)
                    .build();
            ComplianceAsset secondOfMicrosoft = ComplianceAsset.builder().id(UUID.randomUUID())
                    .supplierId(microsoftId).build();
            ComplianceAsset ofGoneSupplier = ComplianceAsset.builder().id(UUID.randomUUID())
                    .supplierId(goneSupplierId).build();
            ComplianceAsset withoutSupplier = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            anInventoryPageHolding(firstOfMicrosoft, secondOfMicrosoft, ofGoneSupplier, withoutSupplier);
            when(relationQueryService.getNames(organizationId,
                    new LinkedHashSet<>(List.of(microsoftId, goneSupplierId))))
                    .thenReturn(Map.of(microsoftId, "Microsoft"));

            // Act: a member opens the inventory.
            Page<ComplianceAssetListResponse> inventoryPage = service.listAssets(organizationId,
                    new ComplianceAssetQueryRequest());

            // Assert
            // The two Microsoft assets name it; the other two show no supplier.
            ComplianceAssetSupplierResponse microsoft = new ComplianceAssetSupplierResponse(microsoftId, "Microsoft");
            assertThat(inventoryPage.getContent()).extracting(ComplianceAssetListResponse::supplier)
                    .containsExactly(microsoft, microsoft, null, null);
            // Otak was asked once, for each distinct supplier.
            verify(relationQueryService).getNames(organizationId,
                    new LinkedHashSet<>(List.of(microsoftId, goneSupplierId)));
        }

        /**
         * Purpose:
         * Pins which rows are flagged missing: only a find last seen before the last successful sync of its own
         * source.
         *
         * Bigger picture:
         * A wrong flag sends a reviewer hunting for a resource that still exists, or hides one that is gone.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("Only a find last seen before the last successful sync of its source is missing; a hand-made asset, a find seen by that sync and a find of a source that never succeeded are not")
        void findsAndManualAssets_onlyTheFindNotSeenByTheLastCompleteSyncIsMissing() {
            // Arrange
            // Azure last read everything at 05:00 on 8 December; GitHub never read everything.
            Instant lastAzureSuccess = Instant.parse("2026-12-08T05:00:00Z");
            ComplianceAsset gone = aFind(ComplianceAssetSource.AZURE, Instant.parse("2026-12-07T05:00:00Z"));
            ComplianceAsset seen = aFind(ComplianceAssetSource.AZURE, lastAzureSuccess);
            ComplianceAsset neverComplete = aFind(ComplianceAssetSource.GITHUB, Instant.parse("2026-12-01T05:00:00Z"));
            ComplianceAsset handMade = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            anInventoryPageHolding(gone, seen, neverComplete, handMade);
            when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(
                    ComplianceDiscoverySource.builder().source(ComplianceAssetSource.AZURE)
                            .lastSucceededAt(lastAzureSuccess).build(),
                    ComplianceDiscoverySource.builder().source(ComplianceAssetSource.GITHUB).build()));

            // Act: a member opens the inventory.
            Page<ComplianceAssetListResponse> inventoryPage = service.listAssets(organizationId,
                    new ComplianceAssetQueryRequest());

            // Assert: only the Azure find the last sync did not see is missing.
            assertThat(inventoryPage.getContent()).extracting(ComplianceAssetListResponse::missing)
                    .containsExactly(true, false, false, false);
        }

        /**
         * Purpose:
         * Pins that the part counts of a page come from one grouped query and that an asset without parts counts
         * zero.
         *
         * Bigger picture:
         * One count query per row would make a page of 50 assets cost 50 extra queries.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("Each asset shows how many finds are part of it and how many of them are missing, counted for the whole page in one query")
        void assetsWithAndWithoutParts_showTheirCountsFromOneQuery() {
            // Arrange
            // The source code asset has 15 parts, 2 of them missing; the cluster has none.
            ComplianceAsset sourceCode = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-01").build();
            ComplianceAsset cluster = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-02").build();
            anInventoryPageHolding(sourceCode, cluster);
            ComplianceAssetPartCountProjection sourceCodeParts = mock(ComplianceAssetPartCountProjection.class);
            when(sourceCodeParts.getAssetId()).thenReturn(sourceCode.getId());
            when(sourceCodeParts.getPartCount()).thenReturn(15L);
            when(sourceCodeParts.getMissingPartCount()).thenReturn(2L);
            when(assetRepository.countPartsByAssetIds(organizationId, List.of(sourceCode.getId(), cluster.getId())))
                    .thenReturn(List.of(sourceCodeParts));

            // Act: a member opens the inventory.
            Page<ComplianceAssetListResponse> inventoryPage = service.listAssets(organizationId,
                    new ComplianceAssetQueryRequest());

            // Assert: the source code asset counts 15 parts and 2 missing, the cluster none; one count query ran.
            assertThat(inventoryPage.getContent())
                    .extracting(ComplianceAssetListResponse::partCount, ComplianceAssetListResponse::missingPartCount)
                    .containsExactly(tuple(15, 2), tuple(0, 0));
            verify(assetRepository).countPartsByAssetIds(organizationId, List.of(sourceCode.getId(), cluster.getId()));
        }
    }

    /**
     * Purpose:
     * Builds a find of a source, last seen at the given time.
     *
     * Bigger picture:
     * Whether a find is missing depends only on its source and when it was last seen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source     the source that found it
     * @param lastSeenAt when a sync last saw it
     * @return the find
     */
    private static ComplianceAsset aFind(ComplianceAssetSource source, Instant lastSeenAt) {
        return ComplianceAsset.builder().id(UUID.randomUUID()).source(source).lastSeenAt(lastSeenAt).build();
    }

    /**
     * Purpose:
     * Builds a user with a name, as the owner of an asset.
     *
     * Bigger picture:
     * The response shows the owner's name, which lives on the user's profile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param firstName the first name of the user
     * @param lastName the last name of the user
     * @return the user with a random id
     */
    private static User aUser(String firstName, String lastName) {
        User user = User.builder().id(UUID.randomUUID()).build();
        user.getProfile().setFirstName(firstName);
        user.getProfile().setLastName(lastName);
        return user;
    }

    /**
     * Purpose:
     * Makes the repository answer one page holding these assets, as the only matches.
     *
     * Bigger picture:
     * Most list rules are about the rows of one page, not about the paging itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param assets the assets of the page, in order
     */
    @SuppressWarnings("unchecked")
    private void anInventoryPageHolding(ComplianceAsset... assets) {
        when(assetRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(assets)));
    }

    /**
     * Purpose:
     * Groups the rows a bulk write such as a discovery review answers with.
     *
     * Bigger picture:
     * The review table shows what a find is part of and who reviewed it, and sends each row's version back with the
     * next review, so a bulk answer must carry them without one query per row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Listing the suppliers an asset may name")
    class ListSupplierCandidates {

        /**
         * Purpose:
         * Pins that the picker offers every supplier Otak holds for the organization, in the order Otak read them.
         *
         * Bigger picture:
         * The picker must offer exactly the suppliers the write accepts, in a stable name order.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("Every supplier of the organization is offered with its id and name, in name order")
        void suppliersInOtak_areOfferedInNameOrder() {
            // Arrange: Otak holds Atlassian and Microsoft as suppliers, in name order.
            UUID atlassianId = UUID.randomUUID();
            UUID microsoftId = UUID.randomUUID();
            Map<UUID, String> supplierNames = new LinkedHashMap<>();
            supplierNames.put(atlassianId, "Atlassian");
            supplierNames.put(microsoftId, "Microsoft");
            when(relationQueryService.getSupplierNames(organizationId)).thenReturn(supplierNames);

            // Act: the picker asks for the candidates.
            List<ComplianceAssetSupplierResponse> candidates = service.listSupplierCandidates(organizationId);

            // Assert: both suppliers are offered in the same order.
            assertThat(candidates).containsExactly(new ComplianceAssetSupplierResponse(atlassianId, "Atlassian"),
                    new ComplianceAssetSupplierResponse(microsoftId, "Microsoft"));
        }

        /**
         * Purpose:
         * Pins that an organization without suppliers gets an empty list, not an error.
         *
         * Bigger picture:
         * The picker then shows its empty state with a link to Otak.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An organization without suppliers in Otak gets an empty list")
        void noSuppliersInOtak_returnsEmptyList() {
            // Arrange: Otak holds no supplier for the organization.
            when(relationQueryService.getSupplierNames(organizationId)).thenReturn(new LinkedHashMap<>());

            // Act: the picker asks for the candidates.
            List<ComplianceAssetSupplierResponse> candidates = service.listSupplierCandidates(organizationId);

            // Assert: nothing is offered.
            assertThat(candidates).isEmpty();
        }
    }

    @Nested
    @DisplayName("Answering a bulk write with list rows")
    class ToListResponses {

        @Test
        @DisplayName("LINKED finds carry their parent with its key, name and criticality, their reviewer loaded once, and their version")
        void linkedFinds_carryParentReviewerAndVersion() {
            // Arrange: two finds reviewed by Grace as part of KAST-03, at versions 4 and 1.
            User reviewer = User.builder().id(UUID.randomUUID()).build();
            reviewer.getProfile().setFirstName("Grace");
            ComplianceAsset parent = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-03").name("Oba")
                    .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.HIGH)
                    .availability(ComplianceAssetLevel.LOW).build();
            ComplianceAsset docs = ComplianceAsset.builder().id(UUID.randomUUID()).partOfId(parent.getId())
                    .reviewedById(reviewer.getId()).version(4).build();
            ComplianceAsset site = ComplianceAsset.builder().id(UUID.randomUUID()).partOfId(parent.getId())
                    .reviewedById(reviewer.getId()).version(1).build();
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                    new LinkedHashSet<>(List.of(parent.getId())))).thenReturn(List.of(parent));
            when(userQueryService.getUserEntitiesByIds(List.of(reviewer.getId()))).thenReturn(List.of(reviewer));

            // Act: the review answers with the rows of both finds.
            List<ComplianceAssetListResponse> responses = service.toListResponses(organizationId,
                    List.of(docs, site));

            // Assert: each row names the parent and the reviewer and keeps its version; the reviewer was read once.
            ComplianceAssetSummaryResponse parentSummary = new ComplianceAssetSummaryResponse(parent.getId(),
                    "KAST-03", "Oba", ComplianceAssetLevel.HIGH);
            assertThat(responses).extracting(ComplianceAssetListResponse::partOf,
                            ComplianceAssetListResponse::reviewedByFirstName, ComplianceAssetListResponse::version)
                    .containsExactly(tuple(parentSummary, "Grace", 4L), tuple(parentSummary, "Grace", 1L));
            verify(userQueryService).getUserEntitiesByIds(List.of(reviewer.getId()));
        }

        @Test
        @DisplayName("Rows without a LINKED find read no parents")
        void noLinkedFind_readsNoParents() {
            // Arrange: a hand-made asset that is part of nothing.
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-01").build();

            // Act: a bulk write answers with its row.
            List<ComplianceAssetListResponse> responses = service.toListResponses(organizationId, List.of(asset));

            // Assert: the row has no parent, and the parent query did not run.
            assertThat(responses).hasSize(1);
            assertThat(responses.get(0).partOf()).isNull();
            verify(assetRepository, never()).findByOrganizationIdAndIdInOrderByNumberAsc(any(), anyCollection());
        }
    }

    @Nested
    @DisplayName("Reading asset summaries for another domain")
    class GetAssetSummariesByIds {

        @Test
        @DisplayName("Each asset of the organization is summarized with its criticality, keyed by ID in number order")
        void assetsOfTheOrganization_areSummarizedByIdInNumberOrder() {
            // Arrange: two assets the query returns in number order, the first one rated HIGH, the second unrated.
            ComplianceAsset first = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-01").name("Cluster")
                    .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.HIGH)
                    .availability(ComplianceAssetLevel.HIGH).build();
            ComplianceAsset second = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-02").name("Wiki")
                    .build();
            List<UUID> wanted = List.of(second.getId(), first.getId());
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted))
                    .thenReturn(List.of(first, second));

            // Act: another domain asks for the summaries.
            Map<UUID, ComplianceAssetSummaryResponse> summaries = service.getAssetSummariesByIds(organizationId,
                    wanted);

            // Assert: the keys follow the asset number, and each summary carries key, name and criticality.
            assertThat(summaries.keySet()).containsExactly(first.getId(), second.getId());
            assertThat(summaries.get(first.getId())).isEqualTo(new ComplianceAssetSummaryResponse(first.getId(),
                    "KAST-01", "Cluster", ComplianceAssetLevel.HIGH));
            assertThat(summaries.get(second.getId()).criticality()).isNull();
        }

        @Test
        @DisplayName("A retired asset is still summarized, so a link made earlier keeps showing")
        void retiredAsset_isStillSummarized() {
            // Arrange: a retired asset of the organization.
            ComplianceAsset retired = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-05").name("Old")
                    .status(ComplianceAssetStatus.RETIRED).build();
            List<UUID> wanted = List.of(retired.getId());
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted))
                    .thenReturn(List.of(retired));

            // Act: another domain asks for its summary.
            Map<UUID, ComplianceAssetSummaryResponse> summaries = service.getAssetSummariesByIds(organizationId,
                    wanted);

            // Assert: the retired asset is in the answer.
            assertThat(summaries).containsOnlyKeys(retired.getId());
        }

        @Test
        @DisplayName("An ID of another organization reads as absent")
        void foreignAsset_isAbsentFromTheAnswer() {
            // Arrange: the organization-scoped query finds nothing for the ID.
            List<UUID> wanted = List.of(UUID.randomUUID());
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted))
                    .thenReturn(new ArrayList<>());

            // Act: another domain asks for the summary.
            Map<UUID, ComplianceAssetSummaryResponse> summaries = service.getAssetSummariesByIds(organizationId,
                    wanted);

            // Assert: nothing is returned for it.
            assertThat(summaries).isEmpty();
        }

        @Test
        @DisplayName("No IDs answer empty without a query")
        void noIds_answerEmptyWithoutAQuery() {
            // Arrange: an empty ID list.
            // Act: another domain asks for no summaries.
            Map<UUID, ComplianceAssetSummaryResponse> summaries = service.getAssetSummariesByIds(organizationId,
                    List.of());

            // Assert: the answer is empty and the database was not asked.
            assertThat(summaries).isEmpty();
            verify(assetRepository, never()).findByOrganizationIdAndIdInOrderByNumberAsc(any(), anyCollection());
        }
    }

    @Nested
    @DisplayName("Finding the assets another domain may link")
    class GetLinkableEntitiesByIds {

        @Test
        @DisplayName("A hand-made active asset and an IN_SCOPE active find are linkable, in number order")
        void manualAndInScopeActiveAssets_areLinkable() {
            // Arrange: a manual asset and an in-scope Azure find, both active.
            ComplianceAsset manual = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-01").build();
            ComplianceAsset inScopeFind = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-02")
                    .source(ComplianceAssetSource.AZURE).discoveryStatus(ComplianceAssetDiscoveryStatus.IN_SCOPE)
                    .build();
            List<UUID> wanted = List.of(manual.getId(), inScopeFind.getId());
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted))
                    .thenReturn(List.of(manual, inScopeFind));

            // Act: another domain asks which may be linked.
            List<ComplianceAsset> linkable = service.getLinkableEntitiesByIds(organizationId, wanted);

            // Assert: both come back in the order of the query.
            assertThat(linkable).containsExactly(manual, inScopeFind);
        }

        @Test
        @DisplayName("A find that is not IN_SCOPE is left out because it is outside the inventory")
        void findNotInScope_isLeftOut() {
            // Arrange: a find still waiting for its review.
            ComplianceAsset unreviewed = ComplianceAsset.builder().id(UUID.randomUUID())
                    .source(ComplianceAssetSource.AZURE).discoveryStatus(ComplianceAssetDiscoveryStatus.NEW)
                    .build();
            List<UUID> wanted = List.of(unreviewed.getId());
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted))
                    .thenReturn(List.of(unreviewed));

            // Act: another domain asks which may be linked.
            List<ComplianceAsset> linkable = service.getLinkableEntitiesByIds(organizationId, wanted);

            // Assert: nothing is linkable.
            assertThat(linkable).isEmpty();
        }

        @Test
        @DisplayName("A retired asset is left out because a new link cannot expose an unused asset")
        void retiredAsset_isLeftOut() {
            // Arrange: a retired hand-made asset.
            ComplianceAsset retired = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-09")
                    .status(ComplianceAssetStatus.RETIRED).build();
            List<UUID> wanted = List.of(retired.getId());
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted))
                    .thenReturn(List.of(retired));

            // Act: another domain asks which may be linked.
            List<ComplianceAsset> linkable = service.getLinkableEntitiesByIds(organizationId, wanted);

            // Assert: nothing is linkable.
            assertThat(linkable).isEmpty();
        }

        @Test
        @DisplayName("An ID of another organization is not linkable")
        void foreignAsset_isNotLinkable() {
            // Arrange: the organization-scoped query finds nothing for the ID.
            List<UUID> wanted = List.of(UUID.randomUUID());
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted))
                    .thenReturn(new ArrayList<>());

            // Act: another domain asks which may be linked.
            List<ComplianceAsset> linkable = service.getLinkableEntitiesByIds(organizationId, wanted);

            // Assert: nothing is linkable.
            assertThat(linkable).isEmpty();
        }

        @Test
        @DisplayName("No IDs answer empty without a query")
        void noIds_answerEmptyWithoutAQuery() {
            // Arrange: an empty ID list.
            // Act: another domain asks which may be linked.
            List<ComplianceAsset> linkable = service.getLinkableEntitiesByIds(organizationId, List.of());

            // Assert: the answer is empty and the database was not asked.
            assertThat(linkable).isEmpty();
            verify(assetRepository, never()).findByOrganizationIdAndIdInOrderByNumberAsc(any(), anyCollection());
        }
    }
}
