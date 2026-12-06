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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;

/**
 * Purpose:
 * Maps control requests ({@link ComplianceControlCreateRequest},
 * {@link ComplianceControlUpdateRequest}) to {@link ComplianceControl} entities and
 * controls to their {@link ComplianceControlResponse}.
 *
 * Bigger picture:
 * Used by {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlServiceImpl},
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlQueryServiceImpl} and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlRequirementServiceImpl}.
 * Outcome and status are left to the service, which defaults the outcome and derives
 * the status from it; the organization comes from the checked request header, and
 * number and key from the organization's counter and prefix, never from a body. An
 * update leaves number and key as they are, and requirement and asset links are
 * written only through their own endpoints. The version is Hibernate's optimistic
 * lock: it is never copied from a request, which only names the version it read for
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
     * Maps a control to its {@link ComplianceControlResponse}, including its version.
     *
     * Bigger picture:
     * Shapes every control the controls API returns. The version in the response is the
     * one a client sends back on its next write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param control the control
     * @return the response
     */
    ComplianceControlResponse toResponse(ComplianceControl control);

    /**
     * Purpose:
     * Maps controls to their responses, keeping their order.
     *
     * Bigger picture:
     * Keeps the display order the query chose for the control list. MapStruct calls
     * {@link #toResponse} for each control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param controls the controls, in display order
     * @return the responses, in the same order
     */
    List<ComplianceControlResponse> toResponses(List<ComplianceControl> controls);
}
