package com.korur.oba.apps.kazan.runbook.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookCreateRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookStepRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookUpdateRequest;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookDetailResponse;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookListResponse;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookStepResponse;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.entity.RunbookStep;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Converts between runbook requests, the runbook and step entities and their list and detail responses.
 *
 * Bigger picture:
 * Copies only the fields a client may write; organization, number, key, editors and version are set by the service.
 * The steps are child rows, so {@link RunbookMapperHelper} builds them with the step methods here and puts them on
 * the runbook's managed list. Texts are stored stripped and a blank description as null, so a field has one empty
 * state. An update is full: a null description clears it and the steps replace the stored list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-17
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface RunbookMapper {

    /**
     * Purpose:
     * Builds a new runbook from a create request.
     *
     * Bigger picture:
     * Called by the runbook create before the number and key are taken; the steps are added by the mapper helper.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param request the create request
     * @return the new, unsaved runbook
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "title", source = "title", qualifiedByName = "strip")
    @Mapping(target = "description", source = "description", qualifiedByName = "blankToNull")
    @Mapping(target = "steps", ignore = true)
    @Mapping(target = "controls", ignore = true)
    @Mapping(target = "assets", ignore = true)
    Runbook toEntity(RunbookCreateRequest request);

    /**
     * Purpose:
     * Copies an update request onto a stored runbook.
     *
     * Bigger picture:
     * A full update; the version of the request is checked by the validator, never copied, and the steps are
     * replaced by the mapper helper.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param runbook  the stored runbook
     * @param request  the update request
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "number", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "updatedById", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "title", source = "title", qualifiedByName = "strip")
    @Mapping(target = "description", source = "description", qualifiedByName = "blankToNull")
    @Mapping(target = "steps", ignore = true)
    @Mapping(target = "controls", ignore = true)
    @Mapping(target = "assets", ignore = true)
    void updateEntity(@MappingTarget Runbook runbook, RunbookUpdateRequest request);

    /**
     * Purpose:
     * Builds one row of the runbook list.
     *
     * Bigger picture:
     * The step count is passed in, so the list shows how long a runbook is without its steps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param runbook   the runbook
     * @param stepCount how many steps it has
     * @return the list row
     */
    @Mapping(target = "id", source = "runbook.id")
    @Mapping(target = "key", source = "runbook.key")
    @Mapping(target = "number", source = "runbook.number")
    @Mapping(target = "title", source = "runbook.title")
    @Mapping(target = "stepCount", source = "stepCount")
    @Mapping(target = "updatedAt", source = "runbook.updatedAt")
    RunbookListResponse toListResponse(Runbook runbook, int stepCount);

    /**
     * Purpose:
     * Builds the detail of one runbook with its linked controls and assets and its last editor's name.
     *
     * Bigger picture:
     * The editor and the control and asset summaries are loaded by the query service; the editor is null when the
     * user is deleted or unknown.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-17
     * @param runbook   the runbook
     * @param updatedBy the member who last saved it, or null
     * @param controls  the controls the runbook implements, by control number
     * @param assets    the inventory assets the runbook acts on, by asset number
     * @return the detail
     */
    @Mapping(target = "id", source = "runbook.id")
    @Mapping(target = "key", source = "runbook.key")
    @Mapping(target = "number", source = "runbook.number")
    @Mapping(target = "title", source = "runbook.title")
    @Mapping(target = "description", source = "runbook.description")
    @Mapping(target = "steps", source = "runbook.steps")
    @Mapping(target = "controls", source = "controls")
    @Mapping(target = "assets", source = "assets")
    @Mapping(target = "updatedById", source = "runbook.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "runbook.createdAt")
    @Mapping(target = "updatedAt", source = "runbook.updatedAt")
    @Mapping(target = "version", source = "runbook.version")
    RunbookDetailResponse toDetailResponse(Runbook runbook, User updatedBy,
                                           List<ComplianceRequirementControlResponse> controls,
                                           List<ComplianceAssetSummaryResponse> assets);

    /**
     * Purpose:
     * Builds a new step at a position from a step of a request, with its texts stripped.
     *
     * Bigger picture:
     * The request already refuses a blank text, so stripping never empties a required one. The mapper helper sets the
     * runbook the step joins.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param request  the step of the request
     * @param position the zero-based place of the step in the list
     * @return the new, unattached step
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "runbook", ignore = true)
    @Mapping(target = "position", source = "position")
    @Mapping(target = "title", source = "request.title", qualifiedByName = "strip")
    @Mapping(target = "instructions", source = "request.instructions", qualifiedByName = "strip")
    @Mapping(target = "command", source = "request.command", qualifiedByName = "strip")
    @Mapping(target = "expectedOutcome", source = "request.expectedOutcome", qualifiedByName = "strip")
    RunbookStep toStepEntity(RunbookStepRequest request, int position);

    /**
     * Purpose:
     * Builds the response of one stored step.
     *
     * Bigger picture:
     * Used for every step of the detail, in the order of the runbook's list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param step the stored step
     * @return the step response with its ID
     */
    RunbookStepResponse toStepResponse(RunbookStep step);

    /**
     * Purpose:
     * Strips the surrounding whitespace of a text.
     *
     * Bigger picture:
     * Required texts are stored stripped; null stays null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param value the text
     * @return the stripped text, or null
     */
    @Named("strip")
    default String strip(String value) {
        return TextUtil.strip(value);
    }

    /**
     * Purpose:
     * Stores a blank optional text as null.
     *
     * Bigger picture:
     * An optional field has one empty state, null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param value the text
     * @return the text, or null when it is blank
     */
    @Named("blankToNull")
    default String blankToNull(String value) {
        return TextUtil.blankToNull(value);
    }
}
