package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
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
 * organization's counter and prefix, never from a body. Texts are copied as sent:
 * stripping them, and storing a blank optional text as null, is input normalisation
 * the command service does, not a field copy. The criticality and the risk levels are derived by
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
    void updateEntity(@MappingTarget ComplianceAsset asset, ComplianceAssetUpdateRequest request);

    /**
     * Purpose:
     * Maps an asset and the values its caller derived to its {@link ComplianceAssetListResponse},
     * one row of the asset inventory. A missing editor or profile leaves the editor names null.
     *
     * Bigger picture:
     * Shapes the rows of GET /kazan/compliance/assets. The derived values come from the
     * caller, which holds the calculators, so the mapper stays free of scoring rules and
     * every read shows the current levels. The editor's id is the asset's own
     * {@link ComplianceAsset#getUpdatedById()}; the caller resolves the user behind it, for a
     * whole page at once, through
     * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIds}, so a
     * list never loads one user per row. The names are null-safe nested reads: MapStruct
     * leaves them null when the user or its profile is missing.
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
    @Mapping(target = "id", source = "asset.id")
    @Mapping(target = "key", source = "asset.key")
    @Mapping(target = "number", source = "asset.number")
    @Mapping(target = "name", source = "asset.name")
    @Mapping(target = "category", source = "asset.category")
    @Mapping(target = "ownerRole", source = "asset.ownerRole")
    @Mapping(target = "location", source = "asset.location")
    @Mapping(target = "confidentiality", source = "asset.confidentiality")
    @Mapping(target = "integrity", source = "asset.integrity")
    @Mapping(target = "availability", source = "asset.availability")
    @Mapping(target = "criticality", source = "criticality")
    @Mapping(target = "description", source = "asset.description")
    @Mapping(target = "status", source = "asset.status")
    @Mapping(target = "retirementReason", source = "asset.retirementReason")
    @Mapping(target = "risks", source = "risks")
    @Mapping(target = "controls", source = "controls")
    @Mapping(target = "updatedById", source = "asset.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "asset.createdAt")
    @Mapping(target = "updatedAt", source = "asset.updatedAt")
    ComplianceAssetListResponse toListResponse(ComplianceAsset asset, User updatedBy,
                                               ComplianceAssetLevel criticality,
                                               List<ComplianceRiskSummaryResponse> risks,
                                               List<ComplianceControlLinkProjection> controls);

    /**
     * Purpose:
     * Maps an asset and the values its caller derived to its {@link ComplianceAssetDetailResponse}:
     * the fields of its list row and its version.
     *
     * Bigger picture:
     * Shapes the single asset that GET and PUT /kazan/compliance/assets/{assetId} and
     * POST /kazan/compliance/assets return. It copies the same sources as
     * {@link #toListResponse}, so a row and a detail always show the same values. The
     * version is the one a client sends back with its next write, so a write against an
     * asset that changed since is refused instead of overwriting it. An asset update
     * carries no link list, so the detail adds no ID list.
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
    @Mapping(target = "id", source = "asset.id")
    @Mapping(target = "key", source = "asset.key")
    @Mapping(target = "number", source = "asset.number")
    @Mapping(target = "name", source = "asset.name")
    @Mapping(target = "category", source = "asset.category")
    @Mapping(target = "ownerRole", source = "asset.ownerRole")
    @Mapping(target = "location", source = "asset.location")
    @Mapping(target = "confidentiality", source = "asset.confidentiality")
    @Mapping(target = "integrity", source = "asset.integrity")
    @Mapping(target = "availability", source = "asset.availability")
    @Mapping(target = "criticality", source = "criticality")
    @Mapping(target = "description", source = "asset.description")
    @Mapping(target = "status", source = "asset.status")
    @Mapping(target = "retirementReason", source = "asset.retirementReason")
    @Mapping(target = "risks", source = "risks")
    @Mapping(target = "controls", source = "controls")
    @Mapping(target = "updatedById", source = "asset.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "asset.createdAt")
    @Mapping(target = "version", source = "asset.version")
    @Mapping(target = "updatedAt", source = "asset.updatedAt")
    ComplianceAssetDetailResponse toDetailResponse(ComplianceAsset asset, User updatedBy,
                                                   ComplianceAssetLevel criticality,
                                                   List<ComplianceRiskSummaryResponse> risks,
                                                   List<ComplianceControlLinkProjection> controls);

    /**
     * Purpose:
     * Maps a risk link and the level its caller derived to the linked risk as the asset shows it.
     *
     * Bigger picture:
     * Lets the asset register show which risks threaten an asset without loading the
     * risk entities. The level comes from the caller's risk level calculator.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param link  the link
     * @param level the level of the risk's score
     * @return the risk summary
     */
    @Mapping(target = "id", source = "link.riskId")
    @Mapping(target = "key", source = "link.riskKey")
    @Mapping(target = "title", source = "link.riskTitle")
    @Mapping(target = "level", source = "level")
    ComplianceRiskSummaryResponse toRiskSummary(ComplianceRiskAssetLinkProjection link, ComplianceRiskLevel level);

    /**
     * Purpose:
     * Maps a risk link and the criticality its caller derived to the linked asset as the risk shows it.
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
    @Mapping(target = "id", source = "link.assetId")
    @Mapping(target = "key", source = "link.assetKey")
    @Mapping(target = "name", source = "link.assetName")
    @Mapping(target = "criticality", source = "criticality")
    ComplianceAssetSummaryResponse toAssetSummary(ComplianceRiskAssetLinkProjection link,
                                                  ComplianceAssetLevel criticality);

    /**
     * Purpose:
     * Maps an asset and the criticality its caller derived to the short form a linked control shows.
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
    @Mapping(target = "id", source = "asset.id")
    @Mapping(target = "key", source = "asset.key")
    @Mapping(target = "name", source = "asset.name")
    @Mapping(target = "criticality", source = "criticality")
    ComplianceAssetSummaryResponse toAssetSummary(ComplianceAsset asset, ComplianceAssetLevel criticality);

    /**
     * Purpose:
     * Maps a control link to the linked control as the asset shows it.
     *
     * Bigger picture:
     * Shows on an asset a control that protects it, without loading the control entity.
     * {@link #toControlResponses} calls it for each link.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param link the link
     * @return the control summary
     */
    @Mapping(target = "id", source = "controlId")
    @Mapping(target = "key", source = "controlKey")
    @Mapping(target = "name", source = "controlName")
    @Mapping(target = "outcome", source = "outcome")
    ComplianceRequirementControlResponse toControlResponse(ComplianceControlLinkProjection link);

    /**
     * Purpose:
     * Maps control links to the linked controls, keeping their order.
     *
     * Bigger picture:
     * Shows on an asset the controls that protect it, in the control number order the
     * query returned. MapStruct calls {@link #toControlResponse} for each link, and
     * {@link #toListResponse} and {@link #toDetailResponse} use it for their controls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param links the links, by control number
     * @return the controls, in the same order
     */
    List<ComplianceRequirementControlResponse> toControlResponses(List<ComplianceControlLinkProjection> links);
}
