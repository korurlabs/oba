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
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Maps asset requests to entities and assets to their response DTOs.
 *
 * Bigger picture:
 * Organization, number, key, status and the users are set by the service: the
 * organization comes from the checked request header, number and key from the
 * organization's counter and prefix, never from a body. Texts are stored stripped,
 * a blank optional text as null. The criticality and the risk levels are derived by
 * the calculators of the caller on every read, so they are never stored stale.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceAssetMapper {

    /**
     * Purpose:
     * Maps a create request to a new MANUAL asset without organization, number, key,
     * status, users or discovery fields.
     *
     * Bigger picture:
     * Fills only the fields a client may set; the service adds the rest before the
     * insert, so a body can never choose another organization or a key. Members
     * register only MANUAL assets; discovered ones come from a sync.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param request the create request
     * @return the new, unsaved asset
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "source", ignore = true)
    @Mapping(target = "discoveryStatus", ignore = true)
    @Mapping(target = "resourceType", ignore = true)
    @Mapping(target = "externalId", ignore = true)
    @Mapping(target = "resourceName", ignore = true)
    @Mapping(target = "subscriptionId", ignore = true)
    @Mapping(target = "resourceGroup", ignore = true)
    @Mapping(target = "region", ignore = true)
    @Mapping(target = "tags", ignore = true)
    @Mapping(target = "detail", ignore = true)
    @Mapping(target = "firstSeenAt", ignore = true)
    @Mapping(target = "lastSeenAt", ignore = true)
    @Mapping(target = "partOf", ignore = true)
    @Mapping(target = "reviewNote", ignore = true)
    @Mapping(target = "reviewedAt", ignore = true)
    @Mapping(target = "reviewedBy", ignore = true)
    @Mapping(target = "name", source = "name", qualifiedByName = "assetStrip")
    @Mapping(target = "ownerRole", source = "ownerRole", qualifiedByName = "assetStrip")
    @Mapping(target = "location", source = "location", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "description", source = "description", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "retirementReason", source = "retirementReason", qualifiedByName = "assetBlankToNull")
    ComplianceAsset toEntity(ComplianceAssetRequest request);

    /**
     * Purpose:
     * Replaces the fields of an asset; status and users are left to the service, and the
     * discovery fields are never changed by an edit.
     *
     * Bigger picture:
     * An edit is a full replace of what the client owns, so an absent optional text
     * clears instead of keeping its old value. Number and key never change, and the
     * provider and review fields belong to the sync and the review.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param asset   the asset to change in place
     * @param request the update request
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "source", ignore = true)
    @Mapping(target = "discoveryStatus", ignore = true)
    @Mapping(target = "resourceType", ignore = true)
    @Mapping(target = "externalId", ignore = true)
    @Mapping(target = "resourceName", ignore = true)
    @Mapping(target = "subscriptionId", ignore = true)
    @Mapping(target = "resourceGroup", ignore = true)
    @Mapping(target = "region", ignore = true)
    @Mapping(target = "tags", ignore = true)
    @Mapping(target = "detail", ignore = true)
    @Mapping(target = "firstSeenAt", ignore = true)
    @Mapping(target = "lastSeenAt", ignore = true)
    @Mapping(target = "partOf", ignore = true)
    @Mapping(target = "reviewNote", ignore = true)
    @Mapping(target = "reviewedAt", ignore = true)
    @Mapping(target = "reviewedBy", ignore = true)
    @Mapping(target = "name", source = "name", qualifiedByName = "assetStrip")
    @Mapping(target = "ownerRole", source = "ownerRole", qualifiedByName = "assetStrip")
    @Mapping(target = "location", source = "location", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "description", source = "description", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "retirementReason", source = "retirementReason", qualifiedByName = "assetBlankToNull")
    void updateEntity(@MappingTarget ComplianceAsset asset, ComplianceAssetRequest request);

    /**
     * Purpose:
     * Builds the response of an asset. A deleted editor leaves the editor fields null.
     *
     * Bigger picture:
     * The derived values come from the caller, which holds the calculators, so the
     * mapper stays free of scoring rules and every read shows the current levels.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param asset       the asset
     * @param criticality the asset's criticality, derived from its three levels
     * @param risks       the asset's risks with their levels, by risk number
     * @param controls    the organization's control links of the asset, by control number
     * @return the response
     */
    default ComplianceAssetResponse toResponse(ComplianceAsset asset, ComplianceAssetLevel criticality,
                                               List<ComplianceRiskSummaryResponse> risks,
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
        User reviewedBy = asset.getReviewedBy();
        UUID reviewedById = null;
        String reviewedByFirstName = null;
        String reviewedByLastName = null;
        if (reviewedBy != null) {
            reviewedById = reviewedBy.getId();
            if (reviewedBy.getProfile() != null) {
                reviewedByFirstName = reviewedBy.getProfile().getFirstName();
                reviewedByLastName = reviewedBy.getProfile().getLastName();
            }
        }
        ComplianceAsset partOf = asset.getPartOf();
        UUID partOfAssetId = null;
        String partOfAssetKey = null;
        String partOfAssetName = null;
        if (partOf != null) {
            partOfAssetId = partOf.getId();
            partOfAssetKey = partOf.getKey();
            partOfAssetName = partOf.getName();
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
                asset.getSource(),
                asset.getDiscoveryStatus(),
                asset.getResourceType(),
                asset.getExternalId(),
                asset.getResourceName(),
                asset.getSubscriptionId(),
                asset.getResourceGroup(),
                asset.getRegion(),
                asset.getTags(),
                asset.getDetail(),
                asset.getFirstSeenAt(),
                asset.getLastSeenAt(),
                partOfAssetId,
                partOfAssetKey,
                partOfAssetName,
                asset.getReviewNote(),
                asset.getReviewedAt(),
                reviewedById,
                reviewedByFirstName,
                reviewedByLastName,
                updatedById,
                updatedByFirstName,
                updatedByLastName,
                asset.getCreatedAt(),
                asset.getUpdatedAt());
    }

    /**
     * Purpose:
     * Maps a risk link to the linked risk as the asset shows it.
     *
     * Bigger picture:
     * Lets the asset register show which risks threaten an asset without loading the
     * risk entities.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param link  the link
     * @param level the level of the risk's score
     * @return the risk summary
     */
    default ComplianceRiskSummaryResponse toRiskSummary(ComplianceRiskAssetLinkProjection link,
                                                        ComplianceRiskLevel level) {
        return new ComplianceRiskSummaryResponse(link.getRiskId(), link.getRiskKey(), link.getRiskTitle(), level);
    }

    /**
     * Purpose:
     * Maps a risk link to the linked asset as the risk shows it.
     *
     * Bigger picture:
     * Lets the risk register show the assets a risk concerns without loading the
     * asset entities.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param link        the link
     * @param criticality the asset's criticality, derived from its three levels
     * @return the asset summary
     */
    default ComplianceAssetSummaryResponse toAssetSummary(ComplianceRiskAssetLinkProjection link,
                                                          ComplianceAssetLevel criticality) {
        return new ComplianceAssetSummaryResponse(link.getAssetId(), link.getAssetKey(), link.getAssetName(),
                criticality);
    }

    /**
     * Purpose:
     * Maps an asset to the short form a linked control shows.
     *
     * Bigger picture:
     * Used for the assets a control protects, where the full asset is more than the
     * control view needs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param asset       the asset
     * @param criticality the asset's criticality, derived from its three levels
     * @return the asset summary
     */
    default ComplianceAssetSummaryResponse toAssetSummary(ComplianceAsset asset, ComplianceAssetLevel criticality) {
        return new ComplianceAssetSummaryResponse(asset.getId(), asset.getKey(), asset.getName(), criticality);
    }

    /**
     * Purpose:
     * Maps control links to the linked controls, keeping their order.
     *
     * Bigger picture:
     * Shows on an asset the controls that protect it, in the control number order the
     * query returned.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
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
     * Purpose:
     * Strips a required text before it is stored; validation already refused a blank one.
     *
     * Bigger picture:
     * Keeps stray spaces out of names and owner roles, so search and display match
     * what the user meant.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param value the text from the request
     * @return the stripped text, or null when none was given
     */
    @Named("assetStrip")
    default String strip(String value) {
        if (value == null) {
            return null;
        }
        return value.strip();
    }

    /**
     * Purpose:
     * Stores a blank optional text as null and strips any other.
     *
     * Bigger picture:
     * One empty state per optional field, so a cleared text and a missing text read
     * the same everywhere.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param value the optional text from the request
     * @return the stripped text, or null when it is blank
     */
    @Named("assetBlankToNull")
    default String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
