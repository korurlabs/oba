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
 * What the asset mapper stores and builds: stripped required texts, blank optional
 * texts as none, the fields only the service may set left unset, the criticality of the
 * caller placed in the response, the linked risks and controls, and the editor fields
 * of a deleted editor.
 */
class ComplianceAssetMapperUnitTest {

    private final ComplianceAssetMapper assetMapper = new ComplianceAssetMapperImpl();

    private static User user(String firstName, String lastName) {
        User user = User.builder().id(UUID.randomUUID()).build();
        user.getProfile().setFirstName(firstName);
        user.getProfile().setLastName(lastName);
        return user;
    }

    private static ComplianceAssetRequest assetRequest(String name, String location, String description) {
        return new ComplianceAssetRequest(name, ComplianceAssetCategory.SOFTWARE, "  CTO  ", location,
                ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH, ComplianceAssetLevel.LOW, description,
                ComplianceAssetStatus.ACTIVE, null);
    }

    private static ComplianceRiskAssetLinkProjection riskLink(UUID riskId, UUID assetId) {
        ComplianceRiskAssetLinkProjection link = mock(ComplianceRiskAssetLinkProjection.class);
        when(link.getRiskId()).thenReturn(riskId);
        when(link.getRiskKey()).thenReturn("RSK-07");
        when(link.getRiskTitle()).thenReturn("Token leak");
        when(link.getAssetId()).thenReturn(assetId);
        when(link.getAssetKey()).thenReturn("BM-03");
        when(link.getAssetName()).thenReturn("Oba");
        return link;
    }

    private static ComplianceControlLinkProjection controlLink(UUID ownerId, UUID controlId) {
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getOwnerId()).thenReturn(ownerId);
        when(link.getControlId()).thenReturn(controlId);
        when(link.getControlKey()).thenReturn("KCTL-01");
        when(link.getControlName()).thenReturn("MFA");
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);
        return link;
    }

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

    @Test
    void updateEntity_nullOptional_clearsItAndKeepsTheKey() {
        ComplianceAsset asset = ComplianceAsset.builder().key("BM-03").name("old").location("Azure").build();

        assetMapper.updateEntity(asset, assetRequest("new", null, null));

        assertThat(asset.getName()).isEqualTo("new");
        assertThat(asset.getLocation()).isNull();
        assertThat(asset.getKey()).isEqualTo("BM-03");
    }

    @Test
    void toResponse_links_carriesCriticalityRisksControlsAndEditor() {
        UUID riskId = UUID.randomUUID();
        UUID controlId = UUID.randomUUID();
        ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).number(3).key("BM-03").name("Oba")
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
        assertThat(response.risks().get(0).key()).isEqualTo("RSK-07");
        assertThat(response.risks().get(0).level()).isEqualTo(ComplianceRiskLevel.CRITICAL);
        assertThat(response.controls()).hasSize(1);
        assertThat(response.controls().get(0).id()).isEqualTo(controlId);
        assertThat(response.controls().get(0).outcome()).isEqualTo(ComplianceControlOutcome.PASS);
        assertThat(response.updatedByFirstName()).isEqualTo("Ada");
        assertThat(response.updatedByLastName()).isEqualTo("Lovelace");
    }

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

    @Test
    void toResponse_discoveredAndLinked_carriesProviderFieldsParentAndReviewer() {
        Instant seenAt = Instant.parse("2026-12-06T05:00:00Z");
        ComplianceAsset parent = ComplianceAsset.builder().id(UUID.randomUUID()).number(3).key("BM-03")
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
        assertThat(response.partOfAssetKey()).isEqualTo("BM-03");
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

    @Test
    void toAssetSummary_ofALink_carriesTheAssetAndItsCriticality() {
        UUID assetId = UUID.randomUUID();

        ComplianceAssetSummaryResponse summary = assetMapper.toAssetSummary(riskLink(UUID.randomUUID(), assetId),
                ComplianceAssetLevel.HIGH);

        assertThat(summary.id()).isEqualTo(assetId);
        assertThat(summary.key()).isEqualTo("BM-03");
        assertThat(summary.name()).isEqualTo("Oba");
        assertThat(summary.criticality()).isEqualTo(ComplianceAssetLevel.HIGH);
    }

    @Test
    void toAssetSummary_ofAnAsset_carriesItsCriticality() {
        ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).key("BM-01").name("Laptop")
                .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                .availability(ComplianceAssetLevel.MEDIUM).build();

        ComplianceAssetSummaryResponse summary = assetMapper.toAssetSummary(asset, ComplianceAssetLevel.LOW);

        assertThat(summary.id()).isEqualTo(asset.getId());
        assertThat(summary.key()).isEqualTo("BM-01");
        assertThat(summary.name()).isEqualTo("Laptop");
        assertThat(summary.criticality()).isEqualTo(ComplianceAssetLevel.LOW);
    }
}
