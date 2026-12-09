package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;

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
     * Maps a control and the sorted IDs of every requirement it serves and every asset it
     * protects to its {@link ComplianceControlDetailResponse}, with its version.
     *
     * Bigger picture:
     * Shapes the single control that the get, create, update, outcome and status
     * endpoints return.
     * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlQueryServiceImpl#toDetailResponse},
     * which every write answers through, reads the IDs from the control's own link sets and
     * sorts them, since the order is a promise of the API and not a field copy. The version
     * is the one a client sends back on its next write, together with the IDs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control
     * @param requirementIds the IDs of the control's linked requirements, sorted, never null
     * @param assetIds the IDs of the assets the control protects, sorted, never null
     * @return the detail response
     */
    @Mapping(target = "id", source = "control.id")
    @Mapping(target = "key", source = "control.key")
    @Mapping(target = "number", source = "control.number")
    @Mapping(target = "name", source = "control.name")
    @Mapping(target = "description", source = "control.description")
    @Mapping(target = "expected", source = "control.expected")
    @Mapping(target = "weight", source = "control.weight")
    @Mapping(target = "category", source = "control.category")
    @Mapping(target = "outcome", source = "control.outcome")
    @Mapping(target = "status", source = "control.status")
    @Mapping(target = "requirementIds", source = "requirementIds")
    @Mapping(target = "assetIds", source = "assetIds")
    @Mapping(target = "version", source = "control.version")
    @Mapping(target = "updatedAt", source = "control.updatedAt")
    ComplianceControlDetailResponse toDetailResponse(ComplianceControl control, List<UUID> requirementIds,
                                                     List<UUID> assetIds);

    /**
     * Purpose:
     * Maps a control to the summary another record that links to it shows.
     *
     * Bigger picture:
     * A ticket that implements a control shows its key, name and outcome, the same
     * summary requirements, risks, evidence and policies use, so every screen shows a
     * linked control the same way.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param control the linked control
     * @return the control summary
     */
    @Mapping(target = "id", source = "id")
    @Mapping(target = "key", source = "key")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "outcome", source = "outcome")
    ComplianceRequirementControlResponse toControlResponse(ComplianceControl control);
}
