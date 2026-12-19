package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.BeanMapping;
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;

// 3. Java SDK
import java.util.List;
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
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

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
 * @updated 2026-12-19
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
     * register only MANUAL assets; discovered ones come from a sync. The version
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
    @Mapping(target = "partOfId", ignore = true)
    @Mapping(target = "reviewNote", ignore = true)
    @Mapping(target = "reviewedAt", ignore = true)
    @Mapping(target = "reviewedById", ignore = true)
    ComplianceAsset toEntity(ComplianceAssetCreateRequest request);

    /**
     * Purpose:
     * Replaces the fields of an asset; status and users are left to the service, and the
     * discovery fields are never changed by an edit.
     *
     * Bigger picture:
     * An edit is a full replace of what the client owns, so an absent optional text
     * clears instead of keeping its old value. Number and key never change, and the
     * provider and review fields belong to the sync and the review. The version in
     * the request is only compared with the stored one by the service and never
     * copied, since Hibernate alone bumps it on flush.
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
    @Mapping(target = "partOfId", ignore = true)
    @Mapping(target = "reviewNote", ignore = true)
    @Mapping(target = "reviewedAt", ignore = true)
    @Mapping(target = "reviewedById", ignore = true)
    void updateEntity(@MappingTarget ComplianceAsset asset, ComplianceAssetUpdateRequest request);

    /**
     * Purpose:
     * Copies the owner and C/I/A of an IN_SCOPE review onto a find; a value that is
     * null keeps the asset's own.
     *
     * Bigger picture:
     * Lets a find that was IN_SCOPE before go back in scope without retyping its ratings.
     * The caller has checked that an owner it passes is an active member, so this
     * method only copies; the null check that keeps a value is MapStruct's
     * {@link NullValuePropertyMappingStrategy#IGNORE}. Every other field of the asset
     * belongs to the sync, the review service or an edit, so nothing else is touched.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-16
     * @param asset           the find being put in scope, changed in place
     * @param ownerId         the user id of the owner the review names, or null to keep the asset's
     * @param confidentiality the confidentiality of the review, or null to keep the asset's
     * @param integrity       the integrity of the review, or null to keep the asset's
     * @param availability    the availability of the review, or null to keep the asset's
     */
    @BeanMapping(ignoreByDefault = true, nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "ownerId", source = "ownerId")
    @Mapping(target = "confidentiality", source = "confidentiality")
    @Mapping(target = "integrity", source = "integrity")
    @Mapping(target = "availability", source = "availability")
    void applyInScope(@MappingTarget ComplianceAsset asset, UUID ownerId, ComplianceAssetLevel confidentiality,
                      ComplianceAssetLevel integrity, ComplianceAssetLevel availability);

    /**
     * Purpose:
     * Maps an asset and the values its caller derived to its {@link ComplianceAssetListResponse},
     * one row of the asset inventory. A missing editor, reviewer or profile leaves the names
     * null, and a missing parent leaves partOf null.
     *
     * Bigger picture:
     * Shapes the rows of GET /kazan/compliance/assets and of a discovery review's answer. The
     * row carries the version, so the review of the selected finds can send each one back
     * without reading every asset first. The derived values come from the
     * caller, which holds the calculators, so the mapper stays free of scoring rules and
     * every read shows the current levels. The editor's id is the asset's own
     * {@link ComplianceAsset#getUpdatedById()}; the caller resolves the user behind it, for a
     * whole page at once, through
     * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIds}, so a
     * list never loads one user per row; the reviewer and the parent of a LINKED find are
     * resolved the same way, and the missing flag and part counts are derived by the caller
     * for a whole page at once. The names are null-safe nested reads: MapStruct leaves them
     * null when the user or its profile is missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
     * @param asset       the asset
     * @param updatedBy   the {@link User} behind the asset's updatedById, or null when there is none
     * @param reviewedBy  the {@link User} behind the asset's reviewedById, or null when there is none
     * @param owner       the owner of the asset, built by {@link #toOwnerResponse}, or null when it has none
     * @param ownerPositions the positions the owner holds in the organization, in the order of the position
     *                    list; empty when none is set or the asset has no owner
     * @param supplier    the Otak supplier of the asset, built by {@link #toSupplierResponse}, or null when it
     *                    names none
     * @param partOf      the summary of the keyed asset behind the asset's partOfId, or null when it is not LINKED
     * @param criticality the asset's criticality, derived from its three levels
     * @param risks       the asset's risks with their levels, by risk number
     * @param controls    the organization's control links of the asset, by control number
     * @param missing     whether the last complete sync of its source no longer returned the asset
     * @param partCount   how many LINKED finds are part of the asset
     * @param missingPartCount how many of those parts are missing
     * @return the list row
     */
    @Mapping(target = "id", source = "asset.id")
    @Mapping(target = "key", source = "asset.key")
    @Mapping(target = "number", source = "asset.number")
    @Mapping(target = "name", source = "asset.name")
    @Mapping(target = "category", source = "asset.category")
    @Mapping(target = "owner", source = "owner")
    @Mapping(target = "ownerPositions", source = "ownerPositions")
    @Mapping(target = "supplier", source = "supplier")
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
    @Mapping(target = "source", source = "asset.source")
    @Mapping(target = "discoveryStatus", source = "asset.discoveryStatus")
    @Mapping(target = "resourceType", source = "asset.resourceType")
    @Mapping(target = "externalId", source = "asset.externalId")
    @Mapping(target = "resourceName", source = "asset.resourceName")
    @Mapping(target = "subscriptionId", source = "asset.subscriptionId")
    @Mapping(target = "resourceGroup", source = "asset.resourceGroup")
    @Mapping(target = "region", source = "asset.region")
    @Mapping(target = "tags", source = "asset.tags")
    @Mapping(target = "detail", source = "asset.detail")
    @Mapping(target = "firstSeenAt", source = "asset.firstSeenAt")
    @Mapping(target = "lastSeenAt", source = "asset.lastSeenAt")
    @Mapping(target = "missing", source = "missing")
    @Mapping(target = "partOf", source = "partOf")
    @Mapping(target = "partCount", source = "partCount")
    @Mapping(target = "missingPartCount", source = "missingPartCount")
    @Mapping(target = "reviewNote", source = "asset.reviewNote")
    @Mapping(target = "reviewedAt", source = "asset.reviewedAt")
    @Mapping(target = "reviewedById", source = "asset.reviewedById")
    @Mapping(target = "reviewedByFirstName", source = "reviewedBy.profile.firstName")
    @Mapping(target = "reviewedByLastName", source = "reviewedBy.profile.lastName")
    @Mapping(target = "updatedById", source = "asset.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "asset.createdAt")
    @Mapping(target = "version", source = "asset.version")
    @Mapping(target = "updatedAt", source = "asset.updatedAt")
    ComplianceAssetListResponse toListResponse(ComplianceAsset asset, User updatedBy, User reviewedBy,
                                               ComplianceAssetOwnerResponse owner,
                                               List<OrganizationMemberPosition> ownerPositions,
                                               ComplianceAssetSupplierResponse supplier,
                                               ComplianceAssetSummaryResponse partOf, ComplianceAssetLevel criticality,
                                               List<ComplianceRiskSummaryResponse> risks,
                                               List<ComplianceControlLinkProjection> controls, boolean missing,
                                               int partCount, int missingPartCount);

    /**
     * Purpose:
     * Maps an asset and the values its caller derived to its {@link ComplianceAssetDetailResponse}:
     * the same fields as its list row, version included.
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
     * @updated 2026-12-16
     * @param asset       the asset
     * @param updatedBy   the {@link User} behind the asset's updatedById, or null when there is none
     * @param reviewedBy  the {@link User} behind the asset's reviewedById, or null when there is none
     * @param owner       the owner of the asset, built by {@link #toOwnerResponse}, or null when it has none
     * @param ownerPositions the positions the owner holds in the organization, in the order of the position
     *                    list; empty when none is set or the asset has no owner
     * @param supplier    the Otak supplier of the asset, built by {@link #toSupplierResponse}, or null when it
     *                    names none
     * @param partOf      the summary of the keyed asset behind the asset's partOfId, or null when it is not LINKED
     * @param criticality the asset's criticality, derived from its three levels
     * @param risks       the asset's risks with their levels, by risk number
     * @param controls    the organization's control links of the asset, by control number
     * @param missing     whether the last complete sync of its source no longer returned the asset
     * @param partCount   how many LINKED finds are part of the asset
     * @param missingPartCount how many of those parts are missing
     * @return the detail response
     */
    @Mapping(target = "id", source = "asset.id")
    @Mapping(target = "key", source = "asset.key")
    @Mapping(target = "number", source = "asset.number")
    @Mapping(target = "name", source = "asset.name")
    @Mapping(target = "category", source = "asset.category")
    @Mapping(target = "owner", source = "owner")
    @Mapping(target = "ownerPositions", source = "ownerPositions")
    @Mapping(target = "supplier", source = "supplier")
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
    @Mapping(target = "source", source = "asset.source")
    @Mapping(target = "discoveryStatus", source = "asset.discoveryStatus")
    @Mapping(target = "resourceType", source = "asset.resourceType")
    @Mapping(target = "externalId", source = "asset.externalId")
    @Mapping(target = "resourceName", source = "asset.resourceName")
    @Mapping(target = "subscriptionId", source = "asset.subscriptionId")
    @Mapping(target = "resourceGroup", source = "asset.resourceGroup")
    @Mapping(target = "region", source = "asset.region")
    @Mapping(target = "tags", source = "asset.tags")
    @Mapping(target = "detail", source = "asset.detail")
    @Mapping(target = "firstSeenAt", source = "asset.firstSeenAt")
    @Mapping(target = "lastSeenAt", source = "asset.lastSeenAt")
    @Mapping(target = "missing", source = "missing")
    @Mapping(target = "partOf", source = "partOf")
    @Mapping(target = "partCount", source = "partCount")
    @Mapping(target = "missingPartCount", source = "missingPartCount")
    @Mapping(target = "reviewNote", source = "asset.reviewNote")
    @Mapping(target = "reviewedAt", source = "asset.reviewedAt")
    @Mapping(target = "reviewedById", source = "asset.reviewedById")
    @Mapping(target = "reviewedByFirstName", source = "reviewedBy.profile.firstName")
    @Mapping(target = "reviewedByLastName", source = "reviewedBy.profile.lastName")
    @Mapping(target = "updatedById", source = "asset.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "asset.createdAt")
    @Mapping(target = "version", source = "asset.version")
    @Mapping(target = "updatedAt", source = "asset.updatedAt")
    ComplianceAssetDetailResponse toDetailResponse(ComplianceAsset asset, User updatedBy, User reviewedBy,
                                                   ComplianceAssetOwnerResponse owner,
                                                   List<OrganizationMemberPosition> ownerPositions,
                                                   ComplianceAssetSupplierResponse supplier,
                                                   ComplianceAssetSummaryResponse partOf,
                                                   ComplianceAssetLevel criticality,
                                                   List<ComplianceRiskSummaryResponse> risks,
                                                   List<ComplianceControlLinkProjection> controls, boolean missing,
                                                   int partCount, int missingPartCount);

    /**
     * Purpose:
     * Maps the owner id of an asset and the user behind it to a {@link ComplianceAssetOwnerResponse}. A missing user or
     * profile leaves the names null; an asset without an owner gets no owner at all.
     *
     * Bigger picture:
     * An asset keeps its owner id after the user leaves, so the id comes from the asset and the names from the user
     * the caller found, if any. A discovered asset not yet in scope has no owner id and no user, and MapStruct then
     * returns null, so the response shows no owner instead of an owner without an id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param ownerId the owner id stored on the asset, or null when it has none
     * @param owner the {@link User} behind the id, or null when it is gone or there is no id
     * @return the owner response, or null when both are null
     */
    @Mapping(target = "id", source = "ownerId")
    @Mapping(target = "firstName", source = "owner.profile.firstName")
    @Mapping(target = "lastName", source = "owner.profile.lastName")
    ComplianceAssetOwnerResponse toOwnerResponse(UUID ownerId, User owner);

    /**
     * Purpose:
     * Builds the supplier an asset names from its supplier id and the name Otak holds for it, or null when either is
     * missing.
     *
     * Bigger picture:
     * The id is the asset's own supplier id and the name is read from Otak for a whole page at once. An asset that
     * names no supplier has no id, and a supplier deleted in Otak clears the id through the foreign key, so a
     * missing name only shows a read that raced a delete; either way the response shows no supplier rather than a
     * supplier without a name. Written by hand because MapStruct returns an object as soon as one source is set.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param supplierId the supplier id stored on the asset, or null when it names none
     * @param supplierName the name of that supplier in Otak, or null when Otak has none
     * @return the supplier response, or null when the id or the name is missing
     */
    default ComplianceAssetSupplierResponse toSupplierResponse(UUID supplierId, String supplierName) {
        // Without both an id and a name there is no supplier to show.
        if (supplierId == null || supplierName == null) {
            return null;
        }
        return new ComplianceAssetSupplierResponse(supplierId, supplierName);
    }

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
