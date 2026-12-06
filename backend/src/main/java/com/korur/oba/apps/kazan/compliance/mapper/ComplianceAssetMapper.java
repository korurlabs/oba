package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetRiskResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Maps asset requests to entities and assets to their response DTOs.
 *
 * Organization, number, key, status and the users are set by the service: the
 * organization comes from the checked request header, number and key from the
 * organization's counter and prefix, never from a body. Texts are stored stripped,
 * a blank optional text as null. The criticality and the risk levels are derived by
 * the calculators of the caller on every read.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceAssetMapper {

    /**
     * Maps a create request to a new asset without organization, number, key, status
     * or users.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "name", source = "name", qualifiedByName = "assetStrip")
    @Mapping(target = "ownerRole", source = "ownerRole", qualifiedByName = "assetStrip")
    @Mapping(target = "location", source = "location", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "description", source = "description", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "retirementReason", source = "retirementReason", qualifiedByName = "assetBlankToNull")
    ComplianceAsset toEntity(ComplianceAssetRequest request);

    /**
     * Replaces the fields of an asset; status and users are left to the service.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "name", source = "name", qualifiedByName = "assetStrip")
    @Mapping(target = "ownerRole", source = "ownerRole", qualifiedByName = "assetStrip")
    @Mapping(target = "location", source = "location", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "description", source = "description", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "retirementReason", source = "retirementReason", qualifiedByName = "assetBlankToNull")
    void updateEntity(@MappingTarget ComplianceAsset asset, ComplianceAssetRequest request);

    /**
     * Builds the response of an asset. The derived values come from the caller, which
     * holds the calculators. A deleted editor leaves the editor fields null.
     *
     * @param asset       the asset
     * @param criticality the asset's criticality, derived from its three levels
     * @param risks       the asset's risks with their levels, by risk number
     * @param controls    the organization's control links of the asset, by control number
     * @return the response
     */
    default ComplianceAssetResponse toResponse(ComplianceAsset asset, ComplianceAssetLevel criticality,
                                               List<ComplianceAssetRiskResponse> risks,
                                               List<ComplianceControlLinkProjection> controls) {
        User updatedBy = asset.getUpdatedBy();
        UUID updatedById = null;
        String updatedByFirstName = null;
        String updatedByLastName = null;
        if (updatedBy != null) {
            updatedById = updatedBy.getId();
            if (updatedBy.getProfile() != null) {
                updatedByFirstName = updatedBy.getProfile().getFirstName();
                updatedByLastName = updatedBy.getProfile().getLastName();
            }
        }

        return new ComplianceAssetResponse(
                asset.getId(),
                asset.getKey(),
                asset.getNumber(),
                asset.getName(),
                asset.getCategory(),
                asset.getOwnerRole(),
                asset.getLocation(),
                asset.getConfidentiality(),
                asset.getIntegrity(),
                asset.getAvailability(),
                criticality,
                asset.getDescription(),
                asset.getStatus(),
                asset.getRetirementReason(),
                risks,
                toControlResponses(controls),
                updatedById,
                updatedByFirstName,
                updatedByLastName,
                asset.getCreatedAt(),
                asset.getUpdatedAt());
    }

    /**
     * Maps a risk link to the linked risk as the asset shows it.
     *
     * @param link  the link
     * @param level the level of the risk's score
     * @return the risk summary
     */
    default ComplianceAssetRiskResponse toAssetRisk(ComplianceRiskAssetLinkProjection link, ComplianceRiskLevel level) {
        return new ComplianceAssetRiskResponse(link.getRiskId(), link.getRiskKey(), link.getRiskTitle(), level);
    }

    /**
     * Maps a risk link to the linked asset as the risk shows it.
     *
     * @param link        the link
     * @param criticality the asset's criticality, derived from its three levels
     * @return the asset summary
     */
    default ComplianceAssetSummaryResponse toAssetSummary(ComplianceRiskAssetLinkProjection link,
                                                          ComplianceAssetLevel criticality) {
        return new ComplianceAssetSummaryResponse(link.getAssetId(), link.getAssetKey(), link.getAssetName(), criticality);
    }

    /**
     * Maps an asset to the short form a linked control shows.
     *
     * @param asset       the asset
     * @param criticality the asset's criticality, derived from its three levels
     * @return the asset summary
     */
    default ComplianceAssetSummaryResponse toAssetSummary(ComplianceAsset asset, ComplianceAssetLevel criticality) {
        return new ComplianceAssetSummaryResponse(asset.getId(), asset.getKey(), asset.getName(), criticality);
    }

    /**
     * Maps control links to the linked controls, keeping their order.
     *
     * @param links the links
     * @return the controls
     */
    default List<ComplianceRequirementControlResponse> toControlResponses(List<ComplianceControlLinkProjection> links) {
        List<ComplianceRequirementControlResponse> controls = new ArrayList<>();
        for (ComplianceControlLinkProjection link : links) {
            controls.add(new ComplianceRequirementControlResponse(link.getControlId(), link.getControlKey(),
                    link.getControlName(), link.getOutcome()));
        }
        return controls;
    }

    /**
     * Strips a required text before it is stored; validation already refused a blank one.
     */
    @Named("assetStrip")
    default String strip(String value) {
        if (value == null) {
            return null;
        }
        return value.strip();
    }

    /**
     * Stores a blank optional text as null and strips any other.
     */
    @Named("assetBlankToNull")
    default String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
