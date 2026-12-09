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
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookRunbookRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookListResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookRunbookResponse;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.entity.PlaybookRunbook;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Converts between playbook requests, the playbook and entry entities and their list and detail responses.
 *
 * Bigger picture:
 * Copies only the fields a client may write; organization, number, key, editors and version are set by the service.
 * The entries are child rows, so {@link PlaybookMapperHelper} builds them with the entry method here and puts them on
 * the playbook's managed list. The runbook of an entry is a plain id: its key and title come from the runbook the
 * query service loads, passed in here. Texts are stored stripped and a blank description as null, so a field has one
 * empty state. An update is full: a null description clears it and the entries replace the stored list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface PlaybookMapper {

    /**
     * Purpose:
     * Builds a new playbook from a create request.
     *
     * Bigger picture:
     * Called by the playbook create before the number and key are taken; the entries are added by the mapper helper.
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
    Playbook toEntity(PlaybookCreateRequest request);

    /**
     * Purpose:
     * Copies an update request onto a stored playbook.
     *
     * Bigger picture:
     * A full update; the version of the request is checked by the validator, never copied, and the entries are
     * replaced by the mapper helper.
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
     * @param runbookCount how many entries it has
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
     * Builds the detail of one playbook with its entries and its last editor's name.
     *
     * Bigger picture:
     * The entries are built by the query service with their runbook's key and title, and the editor is loaded by
     * it; the editor is null when the user is deleted or unknown.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param playbook  the playbook
     * @param updatedBy the member who last saved it, or null
     * @param runbooks  the entry responses in position order
     * @return the detail
     */
    @Mapping(target = "id", source = "playbook.id")
    @Mapping(target = "key", source = "playbook.key")
    @Mapping(target = "number", source = "playbook.number")
    @Mapping(target = "title", source = "playbook.title")
    @Mapping(target = "description", source = "playbook.description")
    @Mapping(target = "runbooks", source = "runbooks")
    @Mapping(target = "updatedById", source = "playbook.updatedById")
    @Mapping(target = "updatedByFirstName", source = "updatedBy.profile.firstName")
    @Mapping(target = "updatedByLastName", source = "updatedBy.profile.lastName")
    @Mapping(target = "createdAt", source = "playbook.createdAt")
    @Mapping(target = "updatedAt", source = "playbook.updatedAt")
    @Mapping(target = "version", source = "playbook.version")
    PlaybookDetailResponse toDetailResponse(Playbook playbook, User updatedBy, List<PlaybookRunbookResponse> runbooks);

    /**
     * Purpose:
     * Builds a new entry at a position from an entry of a request, with its condition stripped.
     *
     * Bigger picture:
     * The request already refuses a blank condition, so stripping never empties it. The mapper helper sets the
     * playbook the entry joins.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param request  the entry of the request
     * @param position the zero-based place of the entry in the list
     * @return the new, unattached entry
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "playbook", ignore = true)
    @Mapping(target = "position", source = "position")
    @Mapping(target = "runbookId", source = "request.runbookId")
    @Mapping(target = "condition", source = "request.condition", qualifiedByName = "strip")
    PlaybookRunbook toRunbookEntity(PlaybookRunbookRequest request, int position);

    /**
     * Purpose:
     * Copies the place and condition of an entry of an update request onto the stored entry of the same runbook.
     *
     * Bigger picture:
     * A runbook that stays in a playbook keeps its row, since the database allows each runbook once per playbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param entry    the stored entry of the runbook
     * @param request  the entry of the request
     * @param position the zero-based place of the entry in the new list
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "playbook", ignore = true)
    @Mapping(target = "runbookId", ignore = true)
    @Mapping(target = "position", source = "position")
    @Mapping(target = "condition", source = "request.condition", qualifiedByName = "strip")
    void updateRunbookEntity(@MappingTarget PlaybookRunbook entry, PlaybookRunbookRequest request, int position);

    /**
     * Purpose:
     * Builds the response of one stored entry with the key and title of its runbook.
     *
     * Bigger picture:
     * Used for every entry of the detail, in the order of the playbook's list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param entry   the stored entry
     * @param runbook the live runbook the entry names
     * @return the entry response with its ID
     */
    @Mapping(target = "id", source = "entry.id")
    @Mapping(target = "runbookId", source = "entry.runbookId")
    @Mapping(target = "runbookKey", source = "runbook.key")
    @Mapping(target = "runbookTitle", source = "runbook.title")
    @Mapping(target = "condition", source = "entry.condition")
    PlaybookRunbookResponse toRunbookResponse(PlaybookRunbook entry, Runbook runbook);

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
