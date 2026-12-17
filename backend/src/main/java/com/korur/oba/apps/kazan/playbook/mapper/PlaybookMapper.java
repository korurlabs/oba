package com.korur.oba.apps.kazan.playbook.mapper;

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
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookListResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookRunbookResponse;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Converts between playbook requests, the playbook entity and its list and detail responses.
 *
 * Bigger picture:
 * Copies only the fields a client may write; organization, number, key, editors and version are set by the service.
 * The runbooks are a set of runbook entities the validator loaded, so {@link PlaybookMapperHelper} puts them on the
 * playbook's managed set and this mapper ignores them. Texts are stored stripped and a blank description as null, so
 * a field has one empty state. An update is full: a null description clears it and the runbook IDs become the whole
 * new set.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface PlaybookMapper {

    /**
     * Purpose:
     * Builds a new playbook from a create request.
     *
     * Bigger picture:
     * Called by the playbook create before the number and key are taken; the runbooks are added by the mapper helper.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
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
    @Mapping(target = "runbooks", ignore = true)
    @Mapping(target = "controls", ignore = true)
    Playbook toEntity(PlaybookCreateRequest request);

    /**
     * Purpose:
     * Copies an update request onto a stored playbook.
     *
     * Bigger picture:
     * A full update; the version of the request is checked by the validator, never copied, and the runbook set is
     * changed by the mapper helper.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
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
    @Mapping(target = "runbooks", ignore = true)
    @Mapping(target = "controls", ignore = true)
    void updateEntity(@MappingTarget Playbook playbook, PlaybookUpdateRequest request);

    /**
     * Purpose:
     * Builds one row of the playbook list.
     *
     * Bigger picture:
     * The runbook count is passed in, so the list shows how many runbooks a playbook combines without reading them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param playbook     the playbook
     * @param runbookCount how many runbooks it has
     * @return the list row
     */
    @Mapping(target = "id", source = "playbook.id")
    @Mapping(target = "key", source = "playbook.key")
    @Mapping(target = "number", source = "playbook.number")
    @Mapping(target = "title", source = "playbook.title")
    @Mapping(target = "runbookCount", source = "runbookCount")
    @Mapping(target = "updatedAt", source = "playbook.updatedAt")
    PlaybookListResponse toListResponse(Playbook playbook, int runbookCount);

    /**
     * Purpose:
     * Builds the detail of one playbook with its runbooks, controls, derived assets and its last editor's name.
     *
     * Bigger picture:
     * The runbook responses are built by the query service in runbook number order, and the editor and the control
     * and asset summaries are loaded by it; the editor is null when the user is deleted or unknown.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-17
     * @param playbook  the playbook
     * @param updatedBy the member who last saved it, or null
     * @param runbooks  the runbook responses by runbook number
     * @param controls  the controls the playbook implements, by control number
     * @param assets    the distinct assets its runbooks act on, by asset number
     * @return the detail
     */
    @Mapping(target = "id", source = "playbook.id")
    @Mapping(target = "key", source = "playbook.key")
    @Mapping(target = "number", source = "playbook.number")
    @Mapping(target = "title", source = "playbook.title")
    @Mapping(target = "description", source = "playbook.description")
    @Mapping(target = "runbooks", source = "runbooks")
    @Mapping(target = "controls", source = "controls")
    @Mapping(target = "assets", source = "assets")
    @Mapping(target = "updatedById", source = "playbook.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "playbook.createdAt")
    @Mapping(target = "updatedAt", source = "playbook.updatedAt")
    @Mapping(target = "version", source = "playbook.version")
    PlaybookDetailResponse toDetailResponse(Playbook playbook, User updatedBy, List<PlaybookRunbookResponse> runbooks,
                                            List<ComplianceRequirementControlResponse> controls,
                                            List<ComplianceAssetSummaryResponse> assets);

    /**
     * Purpose:
     * Builds the response of one runbook of a playbook with its key and title.
     *
     * Bigger picture:
     * Used for every runbook of the detail, in runbook number order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param runbook the live runbook in the playbook's set
     * @return the runbook response
     */
    @Mapping(target = "runbookId", source = "id")
    @Mapping(target = "runbookKey", source = "key")
    @Mapping(target = "runbookTitle", source = "title")
    PlaybookRunbookResponse toRunbookResponse(Runbook runbook);

    /**
     * Purpose:
     * Strips the surrounding whitespace of a text.
     *
     * Bigger picture:
     * Required texts are stored stripped; null stays null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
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
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param value the text
     * @return the text, or null when it is blank
     */
    @Named("blankToNull")
    default String blankToNull(String value) {
        return TextUtil.blankToNull(value);
    }
}
