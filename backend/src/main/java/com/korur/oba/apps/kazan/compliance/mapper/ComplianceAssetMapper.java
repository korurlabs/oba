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

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetRiskResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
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
 * the calculators of the caller on every read, so they are never stored stale. The
 * version is never mapped from a request: Hibernate counts it, and the detail
 * response returns it for the client's next write.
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
     * Maps a create request to a new asset without organization, number, key, status
     * or users.
     *
     * Bigger picture:
     * Fills only the fields a client may set; the service adds the rest before the
     * insert, so a body can never choose another organization or a key. The version
     * starts at 0 and is Hibernate's to count.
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
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "name", source = "name", qualifiedByName = "assetStrip")
    @Mapping(target = "ownerRole", source = "ownerRole", qualifiedByName = "assetStrip")
    @Mapping(target = "location", source = "location", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "description", source = "description", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "retirementReason", source = "retirementReason", qualifiedByName = "assetBlankToNull")
    ComplianceAsset toEntity(ComplianceAssetCreateRequest request);

    /**
     * Purpose:
     * Replaces the fields of an asset; status and users are left to the service.
     *
     * Bigger picture:
     * An edit is a full replace of what the client owns, so an absent optional text
     * clears instead of keeping its old value. Number and key never change. The
     * version in the request is only compared with the stored one by the service and
     * never copied, since Hibernate alone bumps it on flush.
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
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "name", source = "name", qualifiedByName = "assetStrip")
    @Mapping(target = "ownerRole", source = "ownerRole", qualifiedByName = "assetStrip")
    @Mapping(target = "location", source = "location", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "description", source = "description", qualifiedByName = "assetBlankToNull")
    @Mapping(target = "retirementReason", source = "retirementReason", qualifiedByName = "assetBlankToNull")
    void updateEntity(@MappingTarget ComplianceAsset asset, ComplianceAssetUpdateRequest request);

    /**
     * Purpose:
     * Builds the {@link ComplianceAssetListResponse} of an asset, one row of the asset
     * inventory. A deleted editor leaves the editor fields null.
     *
     * Bigger picture:
     * Shapes the rows of GET /kazan/compliance/assets and the shared part of
     * {@link #toDetailResponse}. The derived values come from the caller, which holds the
     * calculators, so the mapper stays free of scoring rules and every read shows the
     * current levels. The editor's id is the asset's own {@link ComplianceAsset#getUpdatedById()};
     * the caller resolves the user behind it, for a whole page at once, through
     * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIds},
     * so a list never loads one user per row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param asset       the asset
     * @param updatedBy   the {@link User} behind the asset's updatedById, or null when there is none
     * @param criticality the asset's criticality, derived from its three levels
     * @param risks       the asset's risks with their levels, by risk number
     * @param controls    the organization's control links of the asset, by control number
     * @return the list row
     */
    default ComplianceAssetListResponse toListResponse(ComplianceAsset asset, User updatedBy,
                                                       ComplianceAssetLevel criticality,
                                                       List<ComplianceAssetRiskResponse> risks,
                                                       List<ComplianceControlLinkProjection> controls) {
        String updatedByFirstName = null;
        String updatedByLastName = null;

        // Fill the editor's name only when there is one to show.
        // Goal: the row shows who saved the asset last. A member without a profile, or one the caller did not find,
        // has no name to show, so only the stored ID is filled.
        if (updatedBy != null && updatedBy.getProfile() != null) {
            updatedByFirstName = updatedBy.getProfile().getFirstName();
            updatedByLastName = updatedBy.getProfile().getLastName();
        }

        return new ComplianceAssetListResponse(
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
                asset.getUpdatedById(),
                updatedByFirstName,
                updatedByLastName,
                asset.getCreatedAt(),
                asset.getUpdatedAt());
    }

    /**
     * Purpose:
     * Builds the {@link ComplianceAssetDetailResponse} of an asset: the fields of its list
     * row and its version.
     *
     * Bigger picture:
     * Shapes the single asset that POST /kazan/compliance/assets and
     * PUT /kazan/compliance/assets/{assetId} return. The row part comes from
     * {@link #toListResponse}, so a row and a detail always show the same values. The
     * version is the one a client sends back with its next write, so a write against an
     * asset that changed since is refused instead of overwriting it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param asset       the asset
     * @param updatedBy   the {@link User} behind the asset's updatedById, or null when there is none
     * @param criticality the asset's criticality, derived from its three levels
     * @param risks       the asset's risks with their levels, by risk number
     * @param controls    the organization's control links of the asset, by control number
     * @return the detail response
     */
    default ComplianceAssetDetailResponse toDetailResponse(ComplianceAsset asset, User updatedBy,
                                                           ComplianceAssetLevel criticality,
                                                           List<ComplianceAssetRiskResponse> risks,
                                                           List<ComplianceControlLinkProjection> controls) {
        ComplianceAssetListResponse row = toListResponse(asset, updatedBy, criticality, risks, controls);

        return new ComplianceAssetDetailResponse(
                row.id(),
                row.key(),
                row.number(),
                row.name(),
                row.category(),
                row.ownerRole(),
                row.location(),
                row.confidentiality(),
                row.integrity(),
                row.availability(),
                row.criticality(),
                row.description(),
                row.status(),
                row.retirementReason(),
                row.risks(),
                row.controls(),
                row.updatedById(),
                row.updatedByFirstName(),
                row.updatedByLastName(),
                row.createdAt(),
                asset.getVersion(),
                row.updatedAt());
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
    default ComplianceAssetRiskResponse toAssetRisk(ComplianceRiskAssetLinkProjection link, ComplianceRiskLevel level) {
        return new ComplianceAssetRiskResponse(link.getRiskId(), link.getRiskKey(), link.getRiskTitle(), level);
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
        return new ComplianceAssetSummaryResponse(link.getAssetId(), link.getAssetKey(), link.getAssetName(), criticality);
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

        // Goal: the asset detail lists the controls that protect the asset.
        // Each link becomes one control summary, in the order the query returned them, which is by control number.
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
        // A missing text stays missing; there is nothing to strip.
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
        // A missing or blank text is stored as null, so an optional field has one empty state.
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
