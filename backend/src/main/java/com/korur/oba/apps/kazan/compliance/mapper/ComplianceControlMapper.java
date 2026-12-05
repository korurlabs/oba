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
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;

/**
 * Maps control requests to entities and controls to their response DTOs.
 *
 * Outcome and status are left to the service, which defaults the outcome and
 * derives the status from it; the organization comes from the checked request
 * header, and number and key from the organization's counter and prefix, never
 * from a body. An update leaves number and key as they are.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceControlMapper {

    /**
     * Maps a create request to a new control.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "outcome", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "sortOrder", defaultValue = ComplianceControlConstant.DEFAULT_SORT_ORDER)
    ComplianceControl toEntity(ComplianceControlRequest request);

    /**
     * Replaces the descriptive and scoring fields of a control. A null description
     * or category clears it, and a null sort order resets it to 0.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "outcome", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "sortOrder", defaultValue = ComplianceControlConstant.DEFAULT_SORT_ORDER)
    void updateEntity(@MappingTarget ComplianceControl control, ComplianceControlRequest request);

    /**
     * Maps a control to its response.
     */
    ComplianceControlResponse toResponse(ComplianceControl control);

    /**
     * Maps controls to their responses, keeping their order.
     */
    List<ComplianceControlResponse> toResponses(List<ComplianceControl> controls);
}
