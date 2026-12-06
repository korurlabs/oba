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
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;

/**
 * Purpose:
 * Maps control requests ({@link ComplianceControlCreateRequest},
 * {@link ComplianceControlUpdateRequest}) to {@link ComplianceControl} entities and
 * controls to their {@link ComplianceControlListResponse} rows and
 * {@link ComplianceControlDetailResponse}.
 *
 * Bigger picture:
 * Used by {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlServiceImpl} and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlQueryServiceImpl}.
 * Outcome and status are left to the service, which defaults the outcome and derives
 * the status from it; the organization comes from the checked request header, and
 * number and key from the organization's counter and prefix, never from a body. An
 * update leaves number and key as they are. Requirement and asset links are ignored
 * here, because their IDs must be resolved to managed entities; {@link ComplianceControlMapperHelper}
 * applies the requirement links after {@link #updateEntity}. The version is Hibernate's optimistic lock: it is
 * never copied from a request, which only names the version it read for
 * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator#ensureVersion}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceControlMapper {

    /**
     * Purpose:
     * Maps a {@link ComplianceControlCreateRequest} to a new control.
     *
     * Bigger picture:
     * Fills only the fields a client may set; {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlServiceImpl}
     * adds organization, number, key, outcome and status before the insert.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param request the create request
     * @return the new, unsaved control
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "assets", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "outcome", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "requirements", ignore = true)
    @Mapping(target = "version", ignore = true)
    ComplianceControl toEntity(ComplianceControlCreateRequest request);

    /**
     * Purpose:
     * Replaces the descriptive and scoring fields of a control. A null description or category clears it.
     *
     * Bigger picture:
     * An edit is a full replace of what the client owns, so absent optional fields
     * clear instead of keeping their old value. The version of the
     * {@link ComplianceControlUpdateRequest} is left out: Hibernate bumps the stored
     * one on the write. Its asset IDs are not read here either: the asset links are
     * replaced by the service, never by this mapper.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param control the control to change in place
     * @param request the update request
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "assets", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "outcome", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "requirements", ignore = true)
    @Mapping(target = "version", ignore = true)
    void updateEntity(@MappingTarget ComplianceControl control, ComplianceControlUpdateRequest request);

    /**
     * Purpose:
     * Maps a control to its {@link ComplianceControlListResponse}, a row of the control register.
     *
     * Bigger picture:
     * Shapes each control of GET /kazan/compliance/controls. The row has no version and no
     * requirement IDs, so mapping it never touches the lazy requirement set and the list
     * issues no query per control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control
     * @return the row
     */
    ComplianceControlListResponse toListResponse(ComplianceControl control);

    /**
     * Purpose:
     * Maps controls to their list rows, keeping their order.
     *
     * Bigger picture:
     * Keeps the display order the query chose for the control list. MapStruct calls
     * {@link #toListResponse} for each control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param controls the controls, in display order
     * @return the rows, in the same order
     */
    List<ComplianceControlListResponse> toListResponses(List<ComplianceControl> controls);

    /**
     * Purpose:
     * Maps a control to its {@link ComplianceControlDetailResponse}, with its version, the
     * sorted IDs of every requirement it serves and the sorted IDs of every asset it protects.
     *
     * Bigger picture:
     * Shapes the single control that the get, create, update, outcome and status
     * endpoints return. The IDs come from the control's own link sets through
     * {@link #toRequirementIds} and {@link #toAssetIds}, so the caller must still be inside the transaction
     * that loaded the control. The version is the one a client sends back on its next
     * write, together with the IDs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control, with its requirement and asset sets still loadable
     * @return the detail response
     */
    @Mapping(target = "requirementIds", source = "requirements", qualifiedByName = "toRequirementIds")
    @Mapping(target = "assetIds", source = "assets", qualifiedByName = "toAssetIds")
    ComplianceControlDetailResponse toDetailResponse(ComplianceControl control);

    /**
     * Purpose:
     * Turns a control's linked requirements into their IDs, sorted by their text form.
     *
     * Bigger picture:
     * Fills {@link ComplianceControlDetailResponse#requirementIds()}. The text order is the
     * order PostgreSQL gives UUIDs, so a client that sorts the same way sees an unchanged
     * set as an unchanged list. A missing set reads as no links, so the answer is never
     * null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param requirements the control's linked requirements, of every framework; may be null
     * @return the requirement IDs, sorted; empty when there are none
     */
    @Named("toRequirementIds")
    default List<UUID> toRequirementIds(Set<ComplianceRequirement> requirements) {
        // 1. Answer an empty list when there is no link set
        // Goal: clients always get a list they can send back. A control built without its set has no links, so we
        // answer an empty list instead of null.
        if (requirements == null) {
            return new ArrayList<>();
        }

        // 2. Sort the IDs by their text form
        Map<String, UUID> sorted = new TreeMap<>();
        // Goal: a stable order the edit screen can compare. We file each linked requirement's ID under its text,
        // and the tree map keeps the texts sorted.
        for (ComplianceRequirement requirement : requirements) {
            sorted.put(requirement.getId().toString(), requirement.getId());
        }
        return new ArrayList<>(sorted.values());
    }

    /**
     * Purpose:
     * Turns a control's linked assets into their IDs, sorted by their text form.
     *
     * Bigger picture:
     * Fills {@link ComplianceControlDetailResponse#assetIds()}, the list an edit screen
     * sends back as {@link ComplianceControlUpdateRequest#assetIds()}. The text order is
     * the order PostgreSQL gives UUIDs, the same order {@link #toRequirementIds} uses. A
     * missing set reads as no links, so the answer is never null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param assets the assets the control protects; may be null
     * @return the asset IDs, sorted; empty when there are none
     */
    @Named("toAssetIds")
    default List<UUID> toAssetIds(Set<ComplianceAsset> assets) {
        // 1. Answer an empty list when there is no link set
        // Goal: clients always get a list they can send back. A control built without its asset set protects no
        // asset, so we answer an empty list instead of null.
        if (assets == null) {
            return new ArrayList<>();
        }

        // 2. Sort the IDs by their text form
        Map<String, UUID> sorted = new TreeMap<>();
        // Goal: a stable order the edit screen can compare. We file each linked asset's ID under its text, and the
        // tree map keeps the texts sorted.
        for (ComplianceAsset asset : assets) {
            sorted.put(asset.getId().toString(), asset.getId());
        }
        return new ArrayList<>(sorted.values());
    }
}
