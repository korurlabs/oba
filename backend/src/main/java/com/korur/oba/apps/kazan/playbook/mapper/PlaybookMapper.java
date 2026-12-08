package com.korur.oba.apps.kazan.playbook.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookStepRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookListResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookStepResponse;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.entity.PlaybookStep;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Converts between playbook requests, the playbook and step entities and their list and detail responses.
 *
 * Bigger picture:
 * Copies only the fields a client may write; organization, number, key, editors and version are set by the service.
 * The steps are child rows, so {@link PlaybookMapperHelper} builds them with the step methods here and puts them on
 * the playbook's managed list. Texts are stored stripped and a blank description as null, so a field has one empty
 * state. An update is full: a null description clears it and the steps replace the stored list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface PlaybookMapper {

    /**
     * Purpose:
     * Builds a new playbook from a create request.
     *
     * Bigger picture:
     * Called by the playbook create before the number and key are taken; the steps are added by the mapper helper.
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
    @Mapping(target = "steps", ignore = true)
    Playbook toEntity(PlaybookCreateRequest request);

    /**
     * Purpose:
     * Copies an update request onto a stored playbook.
     *
     * Bigger picture:
     * A full update; the version of the request is checked by the validator, never copied, and the steps are
     * replaced by the mapper helper.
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
    @Mapping(target = "steps", ignore = true)
    void updateEntity(@MappingTarget Playbook playbook, PlaybookUpdateRequest request);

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
    PlaybookListResponse toListResponse(Playbook playbook, int stepCount);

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
    PlaybookDetailResponse toDetailResponse(Playbook playbook, User updatedBy);

    /**
     * Purpose:
     * Builds a new step at a position from a step of a request, with its texts stripped.
     *
     * Bigger picture:
     * The request already refuses a blank text, so stripping never empties a required one. The mapper helper sets the
     * playbook the step joins.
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
    @Mapping(target = "playbook", ignore = true)
    @Mapping(target = "position", source = "position")
    @Mapping(target = "title", source = "request.title", qualifiedByName = "strip")
    @Mapping(target = "instructions", source = "request.instructions", qualifiedByName = "strip")
    @Mapping(target = "command", source = "request.command", qualifiedByName = "strip")
    @Mapping(target = "expectedOutcome", source = "request.expectedOutcome", qualifiedByName = "strip")
    PlaybookStep toStepEntity(PlaybookStepRequest request, int position);

    /**
     * Purpose:
     * Builds the response of one stored step.
     *
     * Bigger picture:
     * Used for every step of the detail, in the order of the playbook's list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param step the stored step
     * @return the step response with its ID
     */
    PlaybookStepResponse toStepResponse(PlaybookStep step);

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
