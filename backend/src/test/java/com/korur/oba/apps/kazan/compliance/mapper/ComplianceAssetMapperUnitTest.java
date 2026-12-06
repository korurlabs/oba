package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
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
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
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

/**
 * Purpose:
 * Pins what the asset mapper stores and builds: texts copied as sent, the fields only the service may set left unset,
 * the criticality the caller passes placed in the response, the linked risks and controls, and the editor fields when
 * no editor is known.
 *
 * Bigger picture:
 * The asset register shows these responses to members and auditors, so a padded name, an empty string where none was
 * meant or an organization id taken from the request would end up in the register.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
class ComplianceAssetMapperUnitTest {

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
    private static User user(String firstName, String lastName) {
        User user = User.builder().id(UUID.randomUUID()).build();
        user.getProfile().setFirstName(firstName);
        user.getProfile().setLastName(lastName);
        return user;
    }

    /**
     * Purpose:
     * Builds an active software asset create request with a padded owner role and the given texts.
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
    private static ComplianceAssetCreateRequest assetRequest(String name, String location, String description) {
        return new ComplianceAssetCreateRequest(name, ComplianceAssetCategory.SOFTWARE, "  CTO  ", location,
                ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH, ComplianceAssetLevel.LOW, description,
                ComplianceAssetStatus.ACTIVE, null);
    }

    /**
     * Purpose:
     * Builds an active software asset update request with a padded owner role, the given texts and version.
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
    private static ComplianceAssetUpdateRequest assetUpdateRequest(String name, String location, String description,
                                                                   long version) {
        return new ComplianceAssetUpdateRequest(name, ComplianceAssetCategory.SOFTWARE, "  CTO  ", location,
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
    private static ComplianceRiskAssetLinkProjection riskLink(UUID riskId, UUID assetId) {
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
    private static ComplianceControlLinkProjection controlLink(UUID ownerId, UUID controlId) {
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getOwnerId()).thenReturn(ownerId);
        when(link.getControlId()).thenReturn(controlId);
        when(link.getControlKey()).thenReturn("KCTL-01");
        when(link.getControlName()).thenReturn("MFA");
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);
        return link;
    }

    /**
     * Purpose:
     * Checks that the texts of a request are copied exactly as sent, padding and blanks included.
     *
     * Bigger picture:
     * The mapper only copies fields; stripping texts and storing a blank optional text as none is input
     * normalisation the command service does after the mapping.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toEntity_paddedTextsAndBlankOptionals_copiesThemAsSent() {
        ComplianceAsset asset = assetMapper.toEntity(assetRequest("  Oba backend  ", "   ", " "));

        assertThat(asset.getName()).isEqualTo("  Oba backend  ");
        assertThat(asset.getLocation()).isEqualTo("   ");
        assertThat(asset.getDescription()).isEqualTo(" ");
        assertThat(asset.getCategory()).isEqualTo(ComplianceAssetCategory.SOFTWARE);
        assertThat(asset.getStatus()).isEqualTo(ComplianceAssetStatus.ACTIVE);
    }

    /**
     * Purpose:
     * Checks that id, organization, number, key and editors stay unset after mapping a request.
     *
     * Bigger picture:
     * Only the service may set them, from the organization header, the key counter and the caller, so a request can
     * never choose them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toEntity_fullRequest_leavesTheFieldsOfTheServiceUnset() {
        ComplianceAsset asset = assetMapper.toEntity(assetRequest("n", "Azure", "d"));

        assertThat(asset.getId()).isNull();
        assertThat(asset.getOrganizationId()).isNull();
        assertThat(asset.getNumber()).isNull();
        assertThat(asset.getKey()).isNull();
        assertThat(asset.getSource()).isEqualTo(ComplianceAssetSource.MANUAL);
        assertThat(asset.getDiscoveryStatus()).isNull();
        assertThat(asset.getCreatedById()).isNull();
        assertThat(asset.getUpdatedById()).isNull();
        assertThat(asset.getVersion()).isZero();
    }

    /**
     * Purpose:
     * Checks that an update clears an optional text sent as null and keeps the key and the stored version.
     *
     * Bigger picture:
     * An update replaces the whole asset, but the key identifies it for good and must not change. The version in the
     * request is only compared by the service; copying it would let a client reset the optimistic lock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void updateEntity_nullOptional_clearsItAndKeepsTheKeyAndTheVersion() {
        ComplianceAsset asset = ComplianceAsset.builder().key("KAST-03").name("old").location("Azure").version(2)
                .build();

        assetMapper.updateEntity(asset, assetUpdateRequest("new", null, null, 9));

        assertThat(asset.getName()).isEqualTo("new");
        assertThat(asset.getLocation()).isNull();
        assertThat(asset.getKey()).isEqualTo("KAST-03");
        assertThat(asset.getVersion()).isEqualTo(2);
    }

    /**
     * Purpose:
     * Checks that the detail response carries the given criticality, the linked risks with their level, the linked
     * controls with their outcome, the editor's name and the version.
     *
     * Bigger picture:
     * The asset detail shows what threatens the asset and what protects it in one response, and the client sends the
     * version back with its next edit.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toDetailResponse_links_carriesCriticalityRisksControlsEditorAndVersion() {
        UUID riskId = UUID.randomUUID();
        UUID controlId = UUID.randomUUID();
        User editor = user("Ada", "Lovelace");
        ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).number(3).key("KAST-03").name("Oba")
                .category(ComplianceAssetCategory.SOFTWARE).ownerRole("CTO")
                .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.HIGH)
                .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE)
                .updatedById(editor.getId()).version(4).build();

        ComplianceAssetDetailResponse response = assetMapper.toDetailResponse(asset, editor, null, null,
                ComplianceAssetLevel.HIGH,
                List.of(assetMapper.toRiskSummary(riskLink(riskId, asset.getId()), ComplianceRiskLevel.CRITICAL)),
                List.of(controlLink(asset.getId(), controlId)));

        assertThat(response.criticality()).isEqualTo(ComplianceAssetLevel.HIGH);
        assertThat(response.risks()).hasSize(1);
        assertThat(response.risks().get(0).id()).isEqualTo(riskId);
        assertThat(response.risks().get(0).key()).isEqualTo("KRSK-07");
        assertThat(response.risks().get(0).level()).isEqualTo(ComplianceRiskLevel.CRITICAL);
        assertThat(response.controls()).hasSize(1);
        assertThat(response.controls().get(0).id()).isEqualTo(controlId);
        assertThat(response.controls().get(0).outcome()).isEqualTo(ComplianceControlOutcome.PASS);
        assertThat(response.updatedById()).isEqualTo(editor.getId());
        assertThat(response.updatedByFirstName()).isEqualTo("Ada");
        assertThat(response.updatedByLastName()).isEqualTo("Lovelace");
        assertThat(response.version()).isEqualTo(4);
    }

    /**
     * Purpose:
     * Checks that an asset row without an editor answers null editor fields instead of failing.
     *
     * Bigger picture:
     * The editor is unknown when the user was removed, and the asset must still be readable.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toListResponse_noEditor_leavesTheEditorFieldsNull() {
        ComplianceAsset asset = ComplianceAsset.builder().confidentiality(ComplianceAssetLevel.LOW)
                .integrity(ComplianceAssetLevel.MEDIUM).availability(ComplianceAssetLevel.HIGH).build();

        ComplianceAssetListResponse response = assetMapper.toListResponse(asset, null, null, null,
                ComplianceAssetLevel.MEDIUM, List.of(), List.of());

        assertThat(response.criticality()).isEqualTo(ComplianceAssetLevel.MEDIUM);
        assertThat(response.updatedById()).isNull();
        assertThat(response.updatedByFirstName()).isNull();
        assertThat(response.updatedByLastName()).isNull();
    }

    /**
     * Purpose:
     * Checks that a LINKED find's row carries its provider fields, the key and name of the parent and the name of
     * the reviewer passed in, the version, and no key, number or criticality.
     *
     * Bigger picture:
     * The discovery review table shows where a find comes from, what it is part of and who reviewed it, and sends
     * the version of each selected row back with the next review.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Test
    void toListResponse_discoveredAndLinked_carriesProviderFieldsParentReviewerAndVersion() {
        Instant seenAt = Instant.parse("2026-12-06T05:00:00Z");
        User reviewer = user("Grace", "Hopper");
        ComplianceAsset parent = ComplianceAsset.builder().id(UUID.randomUUID()).number(3).key("KAST-03")
                .name("Oba").build();
        ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).name("oba-docs")
                .category(ComplianceAssetCategory.SOFTWARE).status(ComplianceAssetStatus.ACTIVE)
                .source(ComplianceAssetSource.GITHUB).discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED)
                .resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY).externalId("102")
                .resourceName("korurlabs/oba-docs").tags(Map.of("docs", "")).detail("public")
                .firstSeenAt(seenAt).lastSeenAt(seenAt).partOfId(parent.getId()).reviewedAt(seenAt)
                .reviewedById(reviewer.getId()).version(5).build();

        ComplianceAssetListResponse response = assetMapper.toListResponse(asset, null, reviewer, parent, null,
                List.of(), List.of());

        assertThat(response.key()).isNull();
        assertThat(response.number()).isNull();
        assertThat(response.criticality()).isNull();
        assertThat(response.source()).isEqualTo(ComplianceAssetSource.GITHUB);
        assertThat(response.discoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.LINKED);
        assertThat(response.resourceType()).isEqualTo(ComplianceAssetResourceType.GITHUB_REPOSITORY);
        assertThat(response.externalId()).isEqualTo("102");
        assertThat(response.resourceName()).isEqualTo("korurlabs/oba-docs");
        assertThat(response.tags()).isEqualTo(Map.of("docs", ""));
        assertThat(response.detail()).isEqualTo("public");
        assertThat(response.lastSeenAt()).isEqualTo(seenAt);
        assertThat(response.partOfAssetId()).isEqualTo(parent.getId());
        assertThat(response.partOfAssetKey()).isEqualTo("KAST-03");
        assertThat(response.partOfAssetName()).isEqualTo("Oba");
        assertThat(response.reviewedById()).isEqualTo(reviewer.getId());
        assertThat(response.reviewedByFirstName()).isEqualTo("Grace");
        assertThat(response.reviewedAt()).isEqualTo(seenAt);
        assertThat(response.version()).isEqualTo(5);
    }

    /**
     * Purpose:
     * Checks that an IN_SCOPE review copies the owner role and C/I/A it carries and keeps the asset's own value for
     * each one it leaves out, touching no other field.
     *
     * Bigger picture:
     * A find that was in scope before goes back in scope without retyping its ratings, and the review never changes
     * the provider fields of a sync.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Test
    void applyInScope_someValuesNull_copiesTheGivenAndKeepsTheRest() {
        ComplianceAsset asset = ComplianceAsset.builder().ownerRole("CTO").confidentiality(ComplianceAssetLevel.LOW)
                .integrity(ComplianceAssetLevel.LOW).availability(ComplianceAssetLevel.LOW).resourceName("sensey-aks")
                .build();

        assetMapper.applyInScope(asset, null, ComplianceAssetLevel.HIGH, null, ComplianceAssetLevel.MEDIUM);

        assertThat(asset.getOwnerRole()).isEqualTo("CTO");
        assertThat(asset.getConfidentiality()).isEqualTo(ComplianceAssetLevel.HIGH);
        assertThat(asset.getIntegrity()).isEqualTo(ComplianceAssetLevel.LOW);
        assertThat(asset.getAvailability()).isEqualTo(ComplianceAssetLevel.MEDIUM);
        assertThat(asset.getResourceName()).isEqualTo("sensey-aks");
    }

    /**
     * Purpose:
     * Checks that an IN_SCOPE review with every value copies them all onto a find without ratings.
     *
     * Bigger picture:
     * A new find has no owner or C/I/A, and the review is what gives it the ratings its risks are scored on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Test
    void applyInScope_allValues_copiesThemAll() {
        ComplianceAsset asset = ComplianceAsset.builder().build();

        assetMapper.applyInScope(asset, "Lead Engineer", ComplianceAssetLevel.HIGH, ComplianceAssetLevel.MEDIUM,
                ComplianceAssetLevel.LOW);

        assertThat(asset.getOwnerRole()).isEqualTo("Lead Engineer");
        assertThat(asset.getConfidentiality()).isEqualTo(ComplianceAssetLevel.HIGH);
        assertThat(asset.getIntegrity()).isEqualTo(ComplianceAssetLevel.MEDIUM);
        assertThat(asset.getAvailability()).isEqualTo(ComplianceAssetLevel.LOW);
    }

    /**
     * Purpose:
     * Checks that a risk link becomes a risk summary with the level passed in.
     *
     * Bigger picture:
     * The level is derived from the risk score outside the mapper, so the mapper only places it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toRiskSummary_link_carriesTheRiskAndItsLevel() {
        UUID riskId = UUID.randomUUID();

        ComplianceRiskSummaryResponse risk = assetMapper.toRiskSummary(riskLink(riskId, UUID.randomUUID()),
                ComplianceRiskLevel.MEDIUM);

        assertThat(risk.id()).isEqualTo(riskId);
        assertThat(risk.title()).isEqualTo("Token leak");
        assertThat(risk.level()).isEqualTo(ComplianceRiskLevel.MEDIUM);
    }

    /**
     * Purpose:
     * Checks that an asset link becomes an asset summary with the criticality passed in.
     *
     * Bigger picture:
     * Risks list the assets they threaten through these summaries.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toAssetSummary_ofALink_carriesTheAssetAndItsCriticality() {
        UUID assetId = UUID.randomUUID();

        ComplianceAssetSummaryResponse summary = assetMapper.toAssetSummary(riskLink(UUID.randomUUID(), assetId),
                ComplianceAssetLevel.HIGH);

        assertThat(summary.id()).isEqualTo(assetId);
        assertThat(summary.key()).isEqualTo("KAST-03");
        assertThat(summary.name()).isEqualTo("Oba");
        assertThat(summary.criticality()).isEqualTo(ComplianceAssetLevel.HIGH);
    }

    /**
     * Purpose:
     * Checks that an asset entity becomes an asset summary with the criticality passed in.
     *
     * Bigger picture:
     * Controls list the assets they protect through these summaries.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toAssetSummary_ofAnAsset_carriesItsCriticality() {
        ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).key("KAST-01").name("Laptop")
                .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                .availability(ComplianceAssetLevel.MEDIUM).build();

        ComplianceAssetSummaryResponse summary = assetMapper.toAssetSummary(asset, ComplianceAssetLevel.LOW);

        assertThat(summary.id()).isEqualTo(asset.getId());
        assertThat(summary.key()).isEqualTo("KAST-01");
        assertThat(summary.name()).isEqualTo("Laptop");
        assertThat(summary.criticality()).isEqualTo(ComplianceAssetLevel.LOW);
    }
}
