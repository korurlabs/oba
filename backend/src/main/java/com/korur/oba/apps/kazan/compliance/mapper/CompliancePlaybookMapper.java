package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.IterableMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.embedded.CompliancePlaybookStep;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookListResponse;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Converts between playbook requests, the playbook entity and its list and detail responses.
 *
 * Bigger picture:
 * Copies only the fields a client may write; organization, number, key, editors and version are set by the service.
 * Texts are stored stripped and a blank description as null, so a field has one empty state. An update is full: a
 * null description clears it and the steps replace the stored list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface CompliancePlaybookMapper {

    /**
     * Purpose:
     * Builds a new playbook from a create request.
     *
     * Bigger picture:
     * Called by the playbook create before the number and key are taken.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param request the create request
     * @return the new, unsaved playbook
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
    @Mapping(target = "steps", source = "steps", qualifiedByName = "toStoredSteps")
    CompliancePlaybook toEntity(CompliancePlaybookCreateRequest request);

    /**
     * Purpose:
     * Copies an update request onto a stored playbook.
     *
     * Bigger picture:
     * A full update; the version of the request is checked by the validator, never copied.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param playbook the stored playbook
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
    @Mapping(target = "steps", source = "steps", qualifiedByName = "toStoredSteps")
    void updateEntity(@MappingTarget CompliancePlaybook playbook, CompliancePlaybookUpdateRequest request);

    /**
     * Purpose:
     * Builds one row of the playbook list.
     *
     * Bigger picture:
     * The step count is passed in, so the list shows how long a playbook is without its steps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param playbook  the playbook
     * @param stepCount how many steps it has
     * @return the list row
     */
    @Mapping(target = "id", source = "playbook.id")
    @Mapping(target = "key", source = "playbook.key")
    @Mapping(target = "number", source = "playbook.number")
    @Mapping(target = "title", source = "playbook.title")
    @Mapping(target = "stepCount", source = "stepCount")
    @Mapping(target = "updatedAt", source = "playbook.updatedAt")
    CompliancePlaybookListResponse toListResponse(CompliancePlaybook playbook, int stepCount);

    /**
     * Purpose:
     * Builds the detail of one playbook with its last editor's name.
     *
     * Bigger picture:
     * The editor is loaded by the query service; null when the user is deleted or unknown.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param playbook  the playbook
     * @param updatedBy the member who last saved it, or null
     * @return the detail
     */
    @Mapping(target = "id", source = "playbook.id")
    @Mapping(target = "key", source = "playbook.key")
    @Mapping(target = "number", source = "playbook.number")
    @Mapping(target = "title", source = "playbook.title")
    @Mapping(target = "description", source = "playbook.description")
    @Mapping(target = "steps", source = "playbook.steps")
    @Mapping(target = "updatedById", source = "playbook.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "playbook.createdAt")
    @Mapping(target = "updatedAt", source = "playbook.updatedAt")
    @Mapping(target = "version", source = "playbook.version")
    CompliancePlaybookDetailResponse toDetailResponse(CompliancePlaybook playbook, User updatedBy);

    /**
     * Purpose:
     * Copies the steps of a request in their order, each with stripped texts.
     *
     * Bigger picture:
     * Used only for writes, by name, so a response returns the stored steps unchanged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param steps the steps of the request
     * @return the steps to store
     */
    @Named("toStoredSteps")
    @IterableMapping(qualifiedByName = "toStoredStep")
    List<CompliancePlaybookStep> toStoredSteps(List<CompliancePlaybookStep> steps);

    /**
     * Purpose:
     * Copies one step with its texts stripped.
     *
     * Bigger picture:
     * The request already refuses a blank text, so stripping never empties a required one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param step the step of the request
     * @return the step to store
     */
    @Named("toStoredStep")
    @Mapping(target = "title", source = "title", qualifiedByName = "strip")
    @Mapping(target = "instructions", source = "instructions", qualifiedByName = "strip")
    @Mapping(target = "command", source = "command", qualifiedByName = "strip")
    @Mapping(target = "expectedOutcome", source = "expectedOutcome", qualifiedByName = "strip")
    CompliancePlaybookStep toStoredStep(CompliancePlaybookStep step);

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
