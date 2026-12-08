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
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDrillObjective;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillObjectiveResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDrill;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Converts between drill requests, the drill entity and its list and detail responses.
 *
 * Bigger picture:
 * Copies only the fields a client may write; organization, number, key, editors and version are set by the service.
 * Texts are stored stripped, so a field has one empty state. An update is full: a null interval or due date clears
 * it and the objectives replace the stored list. The keys of the risk, playbook and controls, the people's names and
 * the overdue state are read or worked out by the query service and passed in.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceDrillMapper {

    /**
     * Purpose:
     * Builds a new drill from a create request.
     *
     * Bigger picture:
     * Called by the drill create before the number and key are taken.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param request the create request
     * @return the new, unsaved drill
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
    @Mapping(target = "scenario", source = "scenario", qualifiedByName = "strip")
    @Mapping(target = "objectives", source = "objectives", qualifiedByName = "toStoredObjectives")
    ComplianceDrill toEntity(ComplianceDrillCreateRequest request);

    /**
     * Purpose:
     * Copies an update request onto a stored drill.
     *
     * Bigger picture:
     * A full update; the version of the request is checked by the validator, never copied.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param drill   the stored drill
     * @param request the update request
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
    @Mapping(target = "scenario", source = "scenario", qualifiedByName = "strip")
    @Mapping(target = "objectives", source = "objectives", qualifiedByName = "toStoredObjectives")
    void updateEntity(@MappingTarget ComplianceDrill drill, ComplianceDrillUpdateRequest request);

    /**
     * Purpose:
     * Builds one row of the drill register.
     *
     * Bigger picture:
     * The keys and the overdue state are passed in, so the list shows them without a read per row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param drill       the drill
     * @param riskKey     the key of its risk, or null
     * @param playbookKey the key of its playbook, or null
     * @param overdue     whether the next due day is before today in UTC
     * @return the list row
     */
    @Mapping(target = "id", source = "drill.id")
    @Mapping(target = "key", source = "drill.key")
    @Mapping(target = "number", source = "drill.number")
    @Mapping(target = "title", source = "drill.title")
    @Mapping(target = "type", source = "drill.type")
    @Mapping(target = "riskId", source = "drill.riskId")
    @Mapping(target = "riskKey", source = "riskKey")
    @Mapping(target = "playbookId", source = "drill.playbookId")
    @Mapping(target = "playbookKey", source = "playbookKey")
    @Mapping(target = "intervalMonths", source = "drill.intervalMonths")
    @Mapping(target = "nextDueOn", source = "drill.nextDueOn")
    @Mapping(target = "overdue", source = "overdue")
    @Mapping(target = "updatedAt", source = "drill.updatedAt")
    ComplianceDrillListResponse toListResponse(ComplianceDrill drill, String riskKey, String playbookKey,
                                               boolean overdue);

    /**
     * Purpose:
     * Builds the detail of one drill with the keys, the objectives and the names of the people involved.
     *
     * Bigger picture:
     * The query service loads the users and keys; a user that is not found leaves the name null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param drill       the drill
     * @param riskKey     the key of its risk, or null
     * @param playbookKey the key of its playbook, or null
     * @param objectives  the objectives with their control keys, in order
     * @param assignee    the agent that executes a run, or null
     * @param reviewer    the person who follows a run, or null
     * @param updatedBy   the member who last saved it, or null
     * @param overdue     whether the next due day is before today in UTC
     * @return the detail
     */
    @Mapping(target = "id", source = "drill.id")
    @Mapping(target = "key", source = "drill.key")
    @Mapping(target = "number", source = "drill.number")
    @Mapping(target = "title", source = "drill.title")
    @Mapping(target = "type", source = "drill.type")
    @Mapping(target = "scenario", source = "drill.scenario")
    @Mapping(target = "riskId", source = "drill.riskId")
    @Mapping(target = "riskKey", source = "riskKey")
    @Mapping(target = "playbookId", source = "drill.playbookId")
    @Mapping(target = "playbookKey", source = "playbookKey")
    @Mapping(target = "objectives", source = "objectives")
    @Mapping(target = "assigneeId", source = "drill.assigneeId")
    @Mapping(target = "assigneeFirstName", source = "assignee.profile.firstName")
    @Mapping(target = "assigneeLastName", source = "assignee.profile.lastName")
    @Mapping(target = "reviewerId", source = "drill.reviewerId")
    @Mapping(target = "reviewerFirstName", source = "reviewer.profile.firstName")
    @Mapping(target = "reviewerLastName", source = "reviewer.profile.lastName")
    @Mapping(target = "intervalMonths", source = "drill.intervalMonths")
    @Mapping(target = "nextDueOn", source = "drill.nextDueOn")
    @Mapping(target = "overdue", source = "overdue")
    @Mapping(target = "updatedById", source = "drill.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "drill.createdAt")
    @Mapping(target = "updatedAt", source = "drill.updatedAt")
    @Mapping(target = "version", source = "drill.version")
    ComplianceDrillDetailResponse toDetailResponse(ComplianceDrill drill, String riskKey, String playbookKey,
                                                   List<ComplianceDrillObjectiveResponse> objectives, User assignee,
                                                   User reviewer, User updatedBy, boolean overdue);

    /**
     * Purpose:
     * Builds one objective of the drill detail with the key of its control.
     *
     * Bigger picture:
     * The key is null once the control is deleted, so the screen still shows the stored control ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param objective  the stored objective
     * @param controlKey the key of its control, or null
     * @return the objective of the detail
     */
    @Mapping(target = "description", source = "objective.description")
    @Mapping(target = "controlId", source = "objective.controlId")
    @Mapping(target = "controlKey", source = "controlKey")
    ComplianceDrillObjectiveResponse toObjectiveResponse(ComplianceDrillObjective objective, String controlKey);

    /**
     * Purpose:
     * Copies the objectives of a request in their order, each with a stripped description.
     *
     * Bigger picture:
     * Used only for writes, by name, so a response returns the stored objectives unchanged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param objectives the objectives of the request
     * @return the objectives to store
     */
    @Named("toStoredObjectives")
    @IterableMapping(qualifiedByName = "toStoredObjective")
    List<ComplianceDrillObjective> toStoredObjectives(List<ComplianceDrillObjective> objectives);

    /**
     * Purpose:
     * Copies one objective with its description stripped.
     *
     * Bigger picture:
     * The request already refuses a blank description, so stripping never empties it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param objective the objective of the request
     * @return the objective to store
     */
    @Named("toStoredObjective")
    @Mapping(target = "description", source = "description", qualifiedByName = "strip")
    @Mapping(target = "controlId", source = "controlId")
    ComplianceDrillObjective toStoredObjective(ComplianceDrillObjective objective);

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
}
