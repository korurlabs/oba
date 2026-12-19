package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetOwnerResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSupplierResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Pins what the asset mapper stores and builds: texts copied as sent, the fields only the service may set left unset,
 * the criticality the caller passes placed in the response, the linked risks and controls, the editor fields when
 * no editor is known, the provider, parent and reviewer fields of a discovered find, and the ratings an IN_SCOPE
 * review copies.
 *
 * Bigger picture:
 * The asset register shows these responses to members and auditors, so a padded name, an empty string where none was
 * meant or an organization id taken from the request would end up in the register.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-16
 */
class ComplianceAssetMapperUnitTest {

    // The member every request names as the owner of the asset.
    private static final UUID OWNER_ID = UUID.randomUUID();

    // The Otak supplier the requests name as the provider of the asset.
    private static final UUID SUPPLIER_ID = UUID.randomUUID();

    // The generated mapper needs no Spring context, so the test builds it directly.
    private final ComplianceAssetMapper assetMapper = new ComplianceAssetMapperImpl();

    /**
     * Purpose:
     * Builds a user with a name, as the last editor of an asset.
     *
     * Bigger picture:
     * The response shows the editor's name, which lives on the user's profile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param firstName the first name of the user
     * @param lastName the last name of the user
     * @return the user with a random id
     */
    private static User anEditor(String firstName, String lastName) {
        User user = User.builder().id(UUID.randomUUID()).build();
        user.getProfile().setFirstName(firstName);
        user.getProfile().setLastName(lastName);
        return user;
    }

    /**
     * Purpose:
     * Builds an active software asset create request with an owner and the given texts.
     *
     * Bigger picture:
     * Tests vary only the name, location and description, the texts whose copying they check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param name the asset name
     * @param location the location, possibly blank or null
     * @param description the description, possibly blank or null
     * @return the {@link ComplianceAssetCreateRequest}
     */
    private static ComplianceAssetCreateRequest anAssetCreateRequest(String name, String location, String description) {
        return new ComplianceAssetCreateRequest(name, ComplianceAssetCategory.SOFTWARE, OWNER_ID, SUPPLIER_ID, location,
                ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH, ComplianceAssetLevel.LOW, description,
                ComplianceAssetStatus.ACTIVE, null);
    }

    /**
     * Purpose:
     * Builds an active software asset update request with an owner, the given texts and version.
     *
     * Bigger picture:
     * An edit names the version the client read; tests pass one that differs from the asset's to show the mapper
     * never copies it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param name the asset name
     * @param location the location, possibly blank or null
     * @param description the description, possibly blank or null
     * @param version the version the client read
     * @return the {@link ComplianceAssetUpdateRequest}
     */
    private static ComplianceAssetUpdateRequest anAssetUpdateRequest(String name, String location,
                                                                     String description, long version) {
        return new ComplianceAssetUpdateRequest(name, ComplianceAssetCategory.SOFTWARE, OWNER_ID, SUPPLIER_ID, location,
                ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH, ComplianceAssetLevel.LOW, description,
                ComplianceAssetStatus.ACTIVE, null, version);
    }

    /**
     * Purpose:
     * Mocks one row of the risk to asset join with fixed keys and names.
     *
     * Bigger picture:
     * The mapper reads links as projections, so a mock stands in for the query row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param riskId the id of the linked risk
     * @param assetId the id of the linked asset
     * @return the mocked link row
     */
    private static ComplianceRiskAssetLinkProjection aRiskAssetLink(UUID riskId, UUID assetId) {
        ComplianceRiskAssetLinkProjection link = mock(ComplianceRiskAssetLinkProjection.class);
        when(link.getRiskId()).thenReturn(riskId);
        when(link.getRiskKey()).thenReturn("KRSK-07");
        when(link.getRiskTitle()).thenReturn("Token leak");
        when(link.getAssetId()).thenReturn(assetId);
        when(link.getAssetKey()).thenReturn("KAST-03");
        when(link.getAssetName()).thenReturn("Oba");
        return link;
    }

    /**
     * Purpose:
     * Mocks one row of the control link join of an asset, with a passing control.
     *
     * Bigger picture:
     * The mapper reads control links as projections, so a mock stands in for the query row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param ownerId the id of the asset that owns the link
     * @param controlId the id of the linked control
     * @return the mocked link row
     */
    private static ComplianceControlLinkProjection aPassingControlLink(UUID ownerId, UUID controlId) {
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getOwnerId()).thenReturn(ownerId);
        when(link.getControlId()).thenReturn(controlId);
        when(link.getControlKey()).thenReturn("KCTL-01");
        when(link.getControlName()).thenReturn("MFA");
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);
        return link;
    }

    @Nested
    @DisplayName("Turning a create request into a new asset")
    class ToEntity {

        @Test
        @DisplayName("The texts are copied exactly as sent, because stripping and clearing blanks is the service's job after the mapping")
        void paddedTextsAndBlankOptionals_areCopiedAsSent() {
            // Arrange: a request with a padded name and a blank location and description.
            ComplianceAssetCreateRequest createRequest = anAssetCreateRequest("  Oba backend  ", "   ", " ");

            // Act: the request is mapped to a new asset.
            ComplianceAsset newAsset = assetMapper.toEntity(createRequest);

            // Assert: every text, the owner, the category and the status are copied unchanged.
            assertThat(newAsset.getName()).isEqualTo("  Oba backend  ");
            assertThat(newAsset.getOwnerId()).isEqualTo(OWNER_ID);
            assertThat(newAsset.getSupplierId()).isEqualTo(SUPPLIER_ID);
            assertThat(newAsset.getLocation()).isEqualTo("   ");
            assertThat(newAsset.getDescription()).isEqualTo(" ");
            assertThat(newAsset.getCategory()).isEqualTo(ComplianceAssetCategory.SOFTWARE);
            assertThat(newAsset.getStatus()).isEqualTo(ComplianceAssetStatus.ACTIVE);
        }

        @Test
        @DisplayName("The id, organization, number, key, editors and version stay unset and the source is MANUAL, because only the service or a sync may choose them")
        void fullRequest_leavesTheFieldsOfTheServiceUnset() {
            // Arrange: a request with every text filled.
            ComplianceAssetCreateRequest createRequest = anAssetCreateRequest("n", "Azure", "d");

            // Act: the request is mapped to a new asset.
            ComplianceAsset newAsset = assetMapper.toEntity(createRequest);

            // Assert: none of the fields the service sets were filled from the request.
            assertThat(newAsset.getId()).isNull();
            assertThat(newAsset.getOrganizationId()).isNull();
            assertThat(newAsset.getNumber()).isNull();
            assertThat(newAsset.getKey()).isNull();
            assertThat(newAsset.getSource()).isEqualTo(ComplianceAssetSource.MANUAL);
            assertThat(newAsset.getDiscoveryStatus()).isNull();
            assertThat(newAsset.getCreatedById()).isNull();
            assertThat(newAsset.getUpdatedById()).isNull();
            assertThat(newAsset.getVersion()).isZero();
        }
    }

    @Nested
    @DisplayName("Applying an edit to a stored asset")
    class UpdateEntity {

        @Test
        @DisplayName("An optional text sent as null is cleared, while the key and the stored version are kept, so a client can neither rename the key nor reset the lock")
        void nullOptional_isClearedAndTheKeyAndVersionAreKept() {
            // Arrange: a stored asset at version 2 with a key and a location, and an edit read at version 9
            // that sends no location.
            ComplianceAsset storedAsset = ComplianceAsset.builder().key("KAST-03").name("old").location("Azure")
                    .version(2).build();
            ComplianceAssetUpdateRequest updateRequest = anAssetUpdateRequest("new", null, null, 9);

            // Act: the edit is applied to the stored asset.
            assetMapper.updateEntity(storedAsset, updateRequest);

            // Assert: the name and the owner change, the location is cleared, the key and the version stay.
            assertThat(storedAsset.getName()).isEqualTo("new");
            assertThat(storedAsset.getOwnerId()).isEqualTo(OWNER_ID);
            assertThat(storedAsset.getSupplierId()).isEqualTo(SUPPLIER_ID);
            assertThat(storedAsset.getLocation()).isNull();
            assertThat(storedAsset.getKey()).isEqualTo("KAST-03");
            assertThat(storedAsset.getVersion()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("Building the detail of an asset")
    class ToDetailResponse {

        @Test
        @DisplayName("The detail shows the criticality, what threatens and what protects the asset, who edited it last and the version the next edit sends back")
        void linkedAsset_carriesCriticalityRisksControlsEditorAndVersion() {
            // Arrange: an asset edited by Ada, linked to one critical risk and one passing control.
            UUID riskId = UUID.randomUUID();
            UUID controlId = UUID.randomUUID();
            User editor = anEditor("Ada", "Lovelace");
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).number(3).key("KAST-03").name("Oba")
                    .category(ComplianceAssetCategory.SOFTWARE).ownerId(OWNER_ID)
                    .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.HIGH)
                    .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE)
                    .updatedById(editor.getId()).version(4).build();
            ComplianceRiskSummaryResponse criticalRisk = assetMapper.toRiskSummary(aRiskAssetLink(riskId, asset.getId()),
                    ComplianceRiskLevel.CRITICAL);

            // Act: the detail of the asset is built.
            ComplianceAssetDetailResponse assetDetail = assetMapper.toDetailResponse(asset, editor, null,
                    null, List.of(), null, null, ComplianceAssetLevel.HIGH, List.of(criticalRisk),
                    List.of(aPassingControlLink(asset.getId(), controlId)), false, 2, 1);

            // Assert: the criticality, the risk, the control, the editor and the version are all shown.
            assertThat(assetDetail.criticality()).isEqualTo(ComplianceAssetLevel.HIGH);
            assertThat(assetDetail.risks()).hasSize(1);
            assertThat(assetDetail.risks().get(0).id()).isEqualTo(riskId);
            assertThat(assetDetail.risks().get(0).key()).isEqualTo("KRSK-07");
            assertThat(assetDetail.risks().get(0).level()).isEqualTo(ComplianceRiskLevel.CRITICAL);
            assertThat(assetDetail.controls()).hasSize(1);
            assertThat(assetDetail.controls().get(0).id()).isEqualTo(controlId);
            assertThat(assetDetail.controls().get(0).outcome()).isEqualTo(ComplianceControlOutcome.PASS);
            assertThat(assetDetail.updatedById()).isEqualTo(editor.getId());
            assertThat(assetDetail.updatedByFirstName()).isEqualTo("Ada");
            assertThat(assetDetail.updatedByLastName()).isEqualTo("Lovelace");
            assertThat(assetDetail.version()).isEqualTo(4);
            assertThat(assetDetail.missing()).isFalse();
            assertThat(assetDetail.partCount()).isEqualTo(2);
            assertThat(assetDetail.missingPartCount()).isEqualTo(1);
        }

        /**
         * Purpose:
         * Pins that the detail places the owner and the owner's positions the caller built.
         *
         * Bigger picture:
         * ISO/IEC 27001 asks for an accountable owner per asset, so the detail must name that member and the
         * positions they hold, not only an id.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("The detail shows the asset's owner with the positions the owner holds")
        void ownedAsset_carriesOwnerAndPositions() {
            // Arrange: an asset owned by Ada, who is the CISO.
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).ownerId(OWNER_ID).build();
            ComplianceAssetOwnerResponse owner = new ComplianceAssetOwnerResponse(OWNER_ID, "Ada", "Lovelace");

            // Act: the detail of the asset is built with its owner and positions.
            ComplianceAssetDetailResponse assetDetail = assetMapper.toDetailResponse(asset, null, null, owner,
                    List.of(OrganizationMemberPosition.CISO), null, null, null, List.of(), List.of(), false, 0, 0);

            // Assert: the owner and the positions are shown as given.
            assertThat(assetDetail.owner()).isEqualTo(owner);
            assertThat(assetDetail.ownerPositions()).containsExactly(OrganizationMemberPosition.CISO);
        }

        /**
         * Purpose:
         * Pins that the detail places the Otak supplier the caller built.
         *
         * Bigger picture:
         * ISO/IEC 27001 asks which supplier provides each service, so the detail must name it, not only its id.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("The detail shows the Otak supplier that provides the asset")
        void suppliedAsset_carriesSupplier() {
            // Arrange: a SaaS asset provided by Microsoft.
            UUID supplierId = UUID.randomUUID();
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID())
                    .category(ComplianceAssetCategory.THIRD_PARTY_SERVICE).supplierId(supplierId).build();
            ComplianceAssetSupplierResponse supplier = assetMapper.toSupplierResponse(supplierId, "Microsoft");

            // Act: the detail of the asset is built with its supplier.
            ComplianceAssetDetailResponse assetDetail = assetMapper.toDetailResponse(asset, null, null, null,
                    List.of(), supplier, null, null, List.of(), List.of(), false, 0, 0);

            // Assert: the supplier is shown with its id and name.
            assertThat(assetDetail.supplier()).isEqualTo(new ComplianceAssetSupplierResponse(supplierId, "Microsoft"));
        }
    }

    @Nested
    @DisplayName("Building a row of the asset register")
    class ToListResponse {

        @Test
        @DisplayName("An asset whose editor is unknown, for example a removed user, is still listed with empty editor fields")
        void assetWithoutEditor_isListedWithEmptyEditorFields() {
            // Arrange: an asset with no known editor.
            ComplianceAsset asset = ComplianceAsset.builder().confidentiality(ComplianceAssetLevel.LOW)
                    .integrity(ComplianceAssetLevel.MEDIUM).availability(ComplianceAssetLevel.HIGH).build();

            // Act: the register row of the asset is built.
            ComplianceAssetListResponse assetRow = assetMapper.toListResponse(asset, null, null, null, List.of(), null,
                    null, ComplianceAssetLevel.MEDIUM, List.of(), List.of(), false, 0, 0);

            // Assert: the criticality is shown and the editor fields are empty.
            assertThat(assetRow.criticality()).isEqualTo(ComplianceAssetLevel.MEDIUM);
            assertThat(assetRow.updatedById()).isNull();
            assertThat(assetRow.updatedByFirstName()).isNull();
            assertThat(assetRow.updatedByLastName()).isNull();
        }

        @Test
        @DisplayName("A LINKED find shows where it comes from, its parent, whether it is missing, its reviewer and version, and no key, number or criticality")
        void discoveredLinkedFind_carriesProviderFieldsParentMissingReviewerAndVersion() {
            // Arrange: a GitHub find reviewed by Grace as part of KAST-03, at version 5.
            Instant seenAt = Instant.parse("2026-12-06T05:00:00Z");
            User reviewer = anEditor("Grace", "Hopper");
            ComplianceAssetSummaryResponse parent = new ComplianceAssetSummaryResponse(UUID.randomUUID(), "KAST-03",
                    "Oba", ComplianceAssetLevel.HIGH);
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).name("oba-docs")
                    .category(ComplianceAssetCategory.SOFTWARE).status(ComplianceAssetStatus.ACTIVE)
                    .source(ComplianceAssetSource.GITHUB).discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED)
                    .resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY).externalId("102")
                    .resourceName("example-org/oba-docs").tags(Map.of("docs", "")).detail("public")
                    .firstSeenAt(seenAt).lastSeenAt(seenAt).partOfId(parent.id()).reviewedAt(seenAt)
                    .reviewedById(reviewer.getId()).version(5).build();

            // Act: the register row of the missing find is built without editor or criticality.
            ComplianceAssetListResponse findRow = assetMapper.toListResponse(asset, null, reviewer, null, List.of(),
                    null, parent, null, List.of(), List.of(), true, 0, 0);

            // Assert: the provider fields, the parent, the reviewer and the version are shown, the inventory fields
            // stay empty.
            assertThat(findRow.key()).isNull();
            assertThat(findRow.number()).isNull();
            assertThat(findRow.criticality()).isNull();
            assertThat(findRow.source()).isEqualTo(ComplianceAssetSource.GITHUB);
            assertThat(findRow.discoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.LINKED);
            assertThat(findRow.resourceType()).isEqualTo(ComplianceAssetResourceType.GITHUB_REPOSITORY);
            assertThat(findRow.externalId()).isEqualTo("102");
            assertThat(findRow.resourceName()).isEqualTo("example-org/oba-docs");
            assertThat(findRow.tags()).isEqualTo(Map.of("docs", ""));
            assertThat(findRow.detail()).isEqualTo("public");
            assertThat(findRow.lastSeenAt()).isEqualTo(seenAt);
            assertThat(findRow.partOf()).isEqualTo(parent);
            assertThat(findRow.missing()).isTrue();
            assertThat(findRow.partCount()).isZero();
            assertThat(findRow.reviewedById()).isEqualTo(reviewer.getId());
            assertThat(findRow.reviewedByFirstName()).isEqualTo("Grace");
            assertThat(findRow.reviewedAt()).isEqualTo(seenAt);
            assertThat(findRow.version()).isEqualTo(5);
        }

        /**
         * Purpose:
         * Pins that a row places the owner and the owner's positions the caller built.
         *
         * Bigger picture:
         * The register shows who owns each asset and in which position, so a reader can tell who is accountable
         * without opening the asset.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A row shows the asset's owner with the positions the owner holds")
        void ownedAsset_isListedWithOwnerAndPositions() {
            // Arrange: an asset owned by Ada, who is the CTO and the CISO.
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).ownerId(OWNER_ID).build();
            ComplianceAssetOwnerResponse owner = new ComplianceAssetOwnerResponse(OWNER_ID, "Ada", "Lovelace");

            // Act: the register row of the asset is built with its owner and positions.
            ComplianceAssetListResponse assetRow = assetMapper.toListResponse(asset, null, null, owner,
                    List.of(OrganizationMemberPosition.CTO, OrganizationMemberPosition.CISO), null, null, null,
                    List.of(), List.of(), false, 0, 0);

            // Assert: the owner and the positions are shown as given.
            assertThat(assetRow.owner()).isEqualTo(owner);
            assertThat(assetRow.ownerPositions()).containsExactly(OrganizationMemberPosition.CTO,
                    OrganizationMemberPosition.CISO);
        }

        /**
         * Purpose:
         * Pins that a find without an owner shows no owner and no positions.
         *
         * Bigger picture:
         * A discovered asset has no owner until a review takes it in scope; the register then shows nobody rather
         * than an owner without an id.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A find without an owner is listed with no owner and no positions")
        void findWithoutOwner_isListedWithoutOwner() {
            // Arrange: a NEW find, which has no owner yet.
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID())
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.NEW).build();

            // Act: the register row of the find is built with no owner and no positions.
            ComplianceAssetListResponse findRow = assetMapper.toListResponse(asset, null, null,
                    assetMapper.toOwnerResponse(null, null), List.of(), null, null, null, List.of(), List.of(), false,
                    0, 0);

            // Assert: neither an owner nor a position is shown.
            assertThat(findRow.owner()).isNull();
            assertThat(findRow.ownerPositions()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Describing the owner of an asset")
    class ToOwnerResponse {

        /**
         * Purpose:
         * Pins that a found owner is shown with the stored id and the user's names.
         *
         * Bigger picture:
         * The id comes from the asset and the names from the identity domain, so both sources must reach the
         * response.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("The owner is shown with the id stored on the asset and the names of the user behind it")
        void foundOwner_isShownWithNames() {
            // Arrange: Ada owns the asset.
            User owner = anEditor("Ada", "Lovelace");

            // Act: the owner is described.
            ComplianceAssetOwnerResponse assetOwner = assetMapper.toOwnerResponse(owner.getId(), owner);

            // Assert: the id and names are shown.
            assertThat(assetOwner.id()).isEqualTo(owner.getId());
            assertThat(assetOwner.firstName()).isEqualTo("Ada");
            assertThat(assetOwner.lastName()).isEqualTo("Lovelace");
        }

        /**
         * Purpose:
         * Pins that an owner whose user is gone keeps the stored id without names.
         *
         * Bigger picture:
         * The id stays on the asset until an administrator names another owner, so the register still shows whom
         * to replace.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("An owner whose user is gone keeps the stored id and shows no name")
        void missingOwnerUser_keepsTheIdWithoutNames() {
            // Act: the owner is described without a user.
            ComplianceAssetOwnerResponse assetOwner = assetMapper.toOwnerResponse(OWNER_ID, null);

            // Assert: the id stays and the names are empty.
            assertThat(assetOwner.id()).isEqualTo(OWNER_ID);
            assertThat(assetOwner.firstName()).isNull();
            assertThat(assetOwner.lastName()).isNull();
        }

        /**
         * Purpose:
         * Pins that an asset without an owner id gets no owner at all.
         *
         * Bigger picture:
         * A discovered asset not yet in scope has no owner; an owner object without an id would read as a broken
         * owner on the client.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("An asset without an owner gets no owner")
        void noOwnerId_returnsNoOwner() {
            // Act: the owner of an asset without one is described.
            ComplianceAssetOwnerResponse assetOwner = assetMapper.toOwnerResponse(null, null);

            // Assert: there is no owner.
            assertThat(assetOwner).isNull();
        }
    }

    @Nested
    @DisplayName("Describing the supplier of an asset")
    class ToSupplierResponse {

        /**
         * Purpose:
         * Pins that a supplier with an id and a name is shown with both.
         *
         * Bigger picture:
         * The id comes from the asset and the name from Otak, so both sources must reach the response.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A supplier is shown with the id stored on the asset and the name Otak holds")
        void idAndName_isShownWithBoth() {
            // Arrange: the asset names a supplier that Otak calls Microsoft.
            UUID supplierId = UUID.randomUUID();

            // Act: the supplier is described.
            ComplianceAssetSupplierResponse supplier = assetMapper.toSupplierResponse(supplierId, "Microsoft");

            // Assert: the id and the name are shown.
            assertThat(supplier.id()).isEqualTo(supplierId);
            assertThat(supplier.name()).isEqualTo("Microsoft");
        }

        /**
         * Purpose:
         * Pins that an asset without a supplier id gets no supplier.
         *
         * Bigger picture:
         * Most assets name no supplier; a supplier object without an id would read as a broken link on the client.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An asset that names no supplier gets no supplier")
        void noSupplierId_returnsNoSupplier() {
            // Act: the supplier of an asset without one is described.
            ComplianceAssetSupplierResponse supplier = assetMapper.toSupplierResponse(null, "Microsoft");

            // Assert: there is no supplier.
            assertThat(supplier).isNull();
        }

        /**
         * Purpose:
         * Pins that a supplier id whose name Otak no longer holds gets no supplier.
         *
         * Bigger picture:
         * A supplier deleted in Otak loses its name before the foreign key clears the id; the response then shows
         * no supplier rather than one without a name.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A supplier whose name Otak no longer holds is not shown")
        void noSupplierName_returnsNoSupplier() {
            // Act: the supplier is described without a name.
            ComplianceAssetSupplierResponse supplier = assetMapper.toSupplierResponse(UUID.randomUUID(), null);

            // Assert: there is no supplier.
            assertThat(supplier).isNull();
        }
    }

    @Nested
    @DisplayName("Copying the ratings of an IN_SCOPE review onto a find")
    class ApplyInScope {

        @Test
        @DisplayName("Only the values the review sends are copied, so a find that was in scope before keeps its ratings and the review never touches the provider fields")
        void someValuesNull_copiesTheGivenAndKeepsTheRest() {
            // Arrange: a find with an owner, low ratings and a resource name from the sync.
            ComplianceAsset asset = ComplianceAsset.builder().ownerId(OWNER_ID)
                    .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                    .availability(ComplianceAssetLevel.LOW).resourceName("example-aks").build();

            // Act: a review sends only the confidentiality and the availability.
            assetMapper.applyInScope(asset, null, ComplianceAssetLevel.HIGH, null, ComplianceAssetLevel.MEDIUM);

            // Assert: the sent values replace the old ones, the others and the resource name stay.
            assertThat(asset.getOwnerId()).isEqualTo(OWNER_ID);
            assertThat(asset.getConfidentiality()).isEqualTo(ComplianceAssetLevel.HIGH);
            assertThat(asset.getIntegrity()).isEqualTo(ComplianceAssetLevel.LOW);
            assertThat(asset.getAvailability()).isEqualTo(ComplianceAssetLevel.MEDIUM);
            assertThat(asset.getResourceName()).isEqualTo("example-aks");
        }

        @Test
        @DisplayName("A review with every value gives a new find its owner and ratings, on which its risks are scored")
        void allValues_copiesThemAll() {
            // Arrange: a new find without owner or ratings.
            ComplianceAsset asset = ComplianceAsset.builder().build();

            // Act: a review sends the owner and all three ratings.
            assetMapper.applyInScope(asset, OWNER_ID, ComplianceAssetLevel.HIGH, ComplianceAssetLevel.MEDIUM,
                    ComplianceAssetLevel.LOW);

            // Assert: every value is copied.
            assertThat(asset.getOwnerId()).isEqualTo(OWNER_ID);
            assertThat(asset.getConfidentiality()).isEqualTo(ComplianceAssetLevel.HIGH);
            assertThat(asset.getIntegrity()).isEqualTo(ComplianceAssetLevel.MEDIUM);
            assertThat(asset.getAvailability()).isEqualTo(ComplianceAssetLevel.LOW);
        }
    }

    @Nested
    @DisplayName("Describing a risk that threatens an asset")
    class ToRiskSummary {

        @Test
        @DisplayName("The risk is shown with the level derived from its score, which the mapper only places")
        void riskLink_carriesTheRiskAndItsLevel() {
            // Arrange: a link to a risk.
            UUID riskId = UUID.randomUUID();
            ComplianceRiskAssetLinkProjection riskLink = aRiskAssetLink(riskId, UUID.randomUUID());

            // Act: the risk is described with a medium level.
            ComplianceRiskSummaryResponse threateningRisk = assetMapper.toRiskSummary(riskLink, ComplianceRiskLevel.MEDIUM);

            // Assert: the risk and the given level are shown.
            assertThat(threateningRisk.id()).isEqualTo(riskId);
            assertThat(threateningRisk.title()).isEqualTo("Token leak");
            assertThat(threateningRisk.level()).isEqualTo(ComplianceRiskLevel.MEDIUM);
        }
    }

    @Nested
    @DisplayName("Summarising an asset for a risk or a control")
    class ToAssetSummary {

        @Test
        @DisplayName("A risk lists the asset it threatens with the asset's criticality")
        void assetOfARiskLink_carriesTheAssetAndItsCriticality() {
            // Arrange: a link from a risk to an asset.
            UUID assetId = UUID.randomUUID();
            ComplianceRiskAssetLinkProjection riskLink = aRiskAssetLink(UUID.randomUUID(), assetId);

            // Act: the linked asset is summarised with a high criticality.
            ComplianceAssetSummaryResponse assetSummary = assetMapper.toAssetSummary(riskLink,
                    ComplianceAssetLevel.HIGH);

            // Assert: the asset and the given criticality are shown.
            assertThat(assetSummary.id()).isEqualTo(assetId);
            assertThat(assetSummary.key()).isEqualTo("KAST-03");
            assertThat(assetSummary.name()).isEqualTo("Oba");
            assertThat(assetSummary.criticality()).isEqualTo(ComplianceAssetLevel.HIGH);
        }

        @Test
        @DisplayName("A control lists the asset it protects with the asset's criticality")
        void storedAsset_carriesItsCriticality() {
            // Arrange: a stored laptop asset.
            ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-01").name("Laptop")
                    .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                    .availability(ComplianceAssetLevel.MEDIUM).build();

            // Act: the asset is summarised with a low criticality.
            ComplianceAssetSummaryResponse assetSummary = assetMapper.toAssetSummary(asset, ComplianceAssetLevel.LOW);

            // Assert: the asset and the given criticality are shown.
            assertThat(assetSummary.id()).isEqualTo(asset.getId());
            assertThat(assetSummary.key()).isEqualTo("KAST-01");
            assertThat(assetSummary.name()).isEqualTo("Laptop");
            assertThat(assetSummary.criticality()).isEqualTo(ComplianceAssetLevel.LOW);
        }
    }
}
