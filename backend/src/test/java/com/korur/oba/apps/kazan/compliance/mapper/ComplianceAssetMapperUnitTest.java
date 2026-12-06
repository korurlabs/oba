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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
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
 * Pins what the asset mapper stores and builds: stripped required texts, blank optional texts as none, the fields only
 * the service may set left unset, the criticality the caller passes placed in the response, the linked risks and
 * controls, and the editor fields when no editor is known.
 *
 * Bigger picture:
 * The asset register shows these responses to members and auditors, so a padded name, an empty string where none was
 * meant or an organization id taken from the request would end up in the register.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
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
     * Builds an active software asset request with a padded owner role and the given texts.
     *
     * Bigger picture:
     * Tests vary only the name, location and description, the texts whose stripping and clearing they check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param name the asset name
     * @param location the location, possibly blank or null
     * @param description the description, possibly blank or null
     * @return the asset request
     */
    private static ComplianceAssetRequest assetRequest(String name, String location, String description) {
        return new ComplianceAssetRequest(name, ComplianceAssetCategory.SOFTWARE, "  CTO  ", location,
                ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH, ComplianceAssetLevel.LOW, description,
                ComplianceAssetStatus.ACTIVE, null);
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
     * Checks that required texts are stripped and blank optional texts are stored as none.
     *
     * Bigger picture:
     * A blank location or description would otherwise show as an empty value instead of no value.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toEntity_paddedTextsAndBlankOptionals_stripsAndClears() {
        ComplianceAsset asset = assetMapper.toEntity(assetRequest("  Oba backend  ", "   ", " "));

        assertThat(asset.getName()).isEqualTo("Oba backend");
        assertThat(asset.getOwnerRole()).isEqualTo("CTO");
        assertThat(asset.getLocation()).isNull();
        assertThat(asset.getDescription()).isNull();
        assertThat(asset.getRetirementReason()).isNull();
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
        assertThat(asset.getCreatedBy()).isNull();
        assertThat(asset.getUpdatedBy()).isNull();
    }

    /**
     * Purpose:
     * Checks that an update clears an optional text sent as null and keeps the key.
     *
     * Bigger picture:
     * An update replaces the whole asset, but the key identifies it for good and must not change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void updateEntity_nullOptional_clearsItAndKeepsTheKey() {
        ComplianceAsset asset = ComplianceAsset.builder().key("KAST-03").name("old").location("Azure").build();

        assetMapper.updateEntity(asset, assetRequest("new", null, null));

        assertThat(asset.getName()).isEqualTo("new");
        assertThat(asset.getLocation()).isNull();
        assertThat(asset.getKey()).isEqualTo("KAST-03");
    }

    /**
     * Purpose:
     * Checks that the response carries the given criticality, the linked risks with their level, the linked controls
     * with their outcome and the editor's name.
     *
     * Bigger picture:
     * The asset detail shows what threatens the asset and what protects it in one response.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toResponse_links_carriesCriticalityRisksControlsAndEditor() {
        UUID riskId = UUID.randomUUID();
        UUID controlId = UUID.randomUUID();
        ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).number(3).key("KAST-03").name("Oba")
                .category(ComplianceAssetCategory.SOFTWARE).ownerRole("CTO")
                .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.HIGH)
                .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE)
                .updatedBy(user("Ada", "Lovelace")).build();

        ComplianceAssetResponse response = assetMapper.toResponse(asset, ComplianceAssetLevel.HIGH,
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
        assertThat(response.updatedByFirstName()).isEqualTo("Ada");
        assertThat(response.updatedByLastName()).isEqualTo("Lovelace");
    }

    /**
     * Purpose:
     * Checks that an asset without an editor answers null editor fields instead of failing.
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
    void toResponse_noEditor_leavesTheEditorFieldsNull() {
        ComplianceAsset asset = ComplianceAsset.builder().confidentiality(ComplianceAssetLevel.LOW)
                .integrity(ComplianceAssetLevel.MEDIUM).availability(ComplianceAssetLevel.HIGH).build();

        ComplianceAssetResponse response = assetMapper.toResponse(asset, ComplianceAssetLevel.MEDIUM, List.of(),
                List.of());

        assertThat(response.criticality()).isEqualTo(ComplianceAssetLevel.MEDIUM);
        assertThat(response.updatedById()).isNull();
        assertThat(response.updatedByFirstName()).isNull();
        assertThat(response.updatedByLastName()).isNull();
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
    void toResponse_discoveredAndLinked_carriesProviderFieldsParentAndReviewer() {
        Instant seenAt = Instant.parse("2026-12-06T05:00:00Z");
        ComplianceAsset parent = ComplianceAsset.builder().id(UUID.randomUUID()).number(3).key("KAST-03")
                .name("Oba").build();
        ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).name("oba-docs")
                .category(ComplianceAssetCategory.SOFTWARE).status(ComplianceAssetStatus.ACTIVE)
                .source(ComplianceAssetSource.GITHUB).discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED)
                .resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY).externalId("102")
                .resourceName("korurlabs/oba-docs").tags(Map.of("docs", "")).detail("public")
                .firstSeenAt(seenAt).lastSeenAt(seenAt).partOf(parent).reviewedAt(seenAt)
                .reviewedBy(user("Grace", "Hopper")).build();

        ComplianceAssetResponse response = assetMapper.toResponse(asset, null, List.of(), List.of());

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
        assertThat(response.reviewedByFirstName()).isEqualTo("Grace");
        assertThat(response.reviewedAt()).isEqualTo(seenAt);
    }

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
