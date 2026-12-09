package com.korur.oba.apps.kazan.playbook.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.playbook.constant.PlaybookConstant;
import com.korur.oba.apps.kazan.playbook.constant.PlaybookExceptionLogConstant;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookRunbookRequest;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.repository.PlaybookRepository;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Holds the checks of the playbook writes and reads: the playbook exists in the organization, an update is based on
 * the stored version, and the entries name each live runbook of the organization once.
 *
 * Bigger picture:
 * Called by the playbook command and query services as one step each. Runbooks are read only through
 * {@link RunbookQueryService}, never the runbook repository or command service, so the runbook domain can ask the
 * playbook query service which playbooks use a runbook without a cycle.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@Component
@RequiredArgsConstructor
public class PlaybookValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PlaybookValidator.class);

    // Reads live playbooks scoped by organization.
    private final PlaybookRepository playbookRepository;

    // Tells which runbooks are live runbooks of the organization.
    private final RunbookQueryService runbookQueryService;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the live playbook of the organization with this ID, or refuses with 404.
     *
     * Bigger picture:
     * Another organization's or a deleted playbook reads as missing, so its existence does not leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return the playbook
     * @throws NotFoundException if the organization has no live playbook with this ID
     */
    public Playbook ensurePlaybookExists(UUID organizationId, UUID playbookId) {
        Optional<Playbook> playbook = playbookRepository.findByIdAndOrganizationId(playbookId, organizationId);
        // Another organization's playbook reads as missing, so its existence does not leak.
        if (playbook.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    PlaybookExceptionLogConstant.PLAYBOOK_NOT_FOUND, playbookId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_PLAYBOOK_FOUND,
                    Map.of(PlaybookConstant.FIELD_PLAYBOOK_ID, playbookId));
        }
        return playbook.get();
    }

    /**
     * Purpose:
     * Refuses an update based on another version than the stored one, with 409 and the stored version.
     *
     * Bigger picture:
     * No admin silently overwrites another admin's edit of the same playbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param playbook       the stored playbook
     * @param version        the version the client read
     * @throws ConflictException if the versions differ
     */
    public void ensureVersion(UUID organizationId, Playbook playbook, long version) {
        // The client read the stored version, so its change may go through.
        if (version == playbook.getVersion()) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlaybookExceptionLogConstant.VERSION_OUTDATED,
                playbook.getId(), organizationId, version, playbook.getVersion());
        Map<String, Object> errorValues = new HashMap<>();
        errorValues.put(PlaybookConstant.FIELD_PLAYBOOK_ID, playbook.getId().toString());
        errorValues.put(PlaybookConstant.FIELD_VERSION, playbook.getVersion());
        throw new ConflictException(ExceptionDomainKazanError.STA_PLAYBOOK_VERSION_OUTDATED, errorValues);
    }

    /**
     * Purpose:
     * Refuses an entry list that names a runbook twice (422 GEN_VAL_001 on runbooks) or a runbook that is no live
     * runbook of the organization (422 KAZ_VAL_095 with runbookIds), naming the runbook IDs in request order.
     *
     * Bigger picture:
     * Each runbook appears once per playbook with one condition, which the database also enforces; checking it here
     * answers with a clear refusal instead of a constraint error. A foreign or deleted runbook would let the agent
     * run a guide the organization does not have; the database foreign key does not see organizations or soft
     * deletes, so this check does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param entries        the entries of the request, already checked for null runbook IDs
     * @throws ValidationException if a runbook is listed twice or is no live runbook of the organization
     */
    public void ensureRunbooksUsable(UUID organizationId, List<PlaybookRunbookRequest> entries) {
        // A runbook listed twice would give the agent two conditions for one guide.
        refuseDuplicateRunbooks(organizationId, entries);
        // Every runbook must be a live runbook of the organization.
        refuseUnknownRunbooks(organizationId, entries);
    }

    /**
     * Purpose:
     * Refuses to delete a playbook while open tickets are worked by it or alert routes name it, with 409 naming
     * the tickets' keys and the routes' systems.
     *
     * Bigger picture:
     * An open incident or drill whose playbook disappears leaves its agent without the scenario it works from, and
     * a route that names a deleted playbook would attach it to every incident it opens. A DONE ticket is history
     * and is not passed in, so it does not hold the playbook back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param playbook             the playbook about to be deleted
     * @param ticketKeys           the keys of the open incident and drill tickets that name it, oldest first
     * @param alertRouteSystemKeys the system keys of the alert routes that name it, in alphabetical order
     * @throws ConflictException if any open ticket or alert route uses the playbook
     */
    public void ensureDeletable(Playbook playbook, List<String> ticketKeys, List<String> alertRouteSystemKeys) {
        // Nothing names the playbook any more, so it can go.
        if (ticketKeys.isEmpty() && alertRouteSystemKeys.isEmpty()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, PlaybookExceptionLogConstant.PLAYBOOK_IN_USE,
                playbook.getId(), playbook.getOrganizationId(), ticketKeys, alertRouteSystemKeys);
        Map<String, Object> errorValues = new HashMap<>();
        errorValues.put(PlaybookConstant.FIELD_TICKET_KEYS, ticketKeys);
        errorValues.put(PlaybookConstant.FIELD_ALERT_ROUTE_SYSTEM_KEYS, alertRouteSystemKeys);
        throw new ConflictException(ExceptionDomainKazanError.STA_PLAYBOOK_IN_USE, errorValues);
    }

    private void refuseDuplicateRunbooks(UUID organizationId, List<PlaybookRunbookRequest> entries) {
        List<UUID> duplicateRunbooks = findDuplicateRunbooks(entries);
        // Every runbook is listed once, so the list may stand.
        if (duplicateRunbooks.isEmpty()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, PlaybookExceptionLogConstant.RUNBOOK_DUPLICATE,
                organizationId, duplicateRunbooks);
        throw new ValidationException(ExceptionValidationError.VALIDATION,
                Map.of(PlaybookConstant.FIELD_RUNBOOKS, duplicateRunbooks));
    }

    private void refuseUnknownRunbooks(UUID organizationId, List<PlaybookRunbookRequest> entries) {
        List<UUID> unknownRunbooks = findUnknownRunbooks(organizationId, entries);
        // Every runbook is a live runbook of the organization, so the list may stand.
        if (unknownRunbooks.isEmpty()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, PlaybookExceptionLogConstant.RUNBOOK_NOT_FOUND,
                organizationId, unknownRunbooks);
        throw new ValidationException(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND,
                Map.of(PlaybookConstant.FIELD_RUNBOOK_IDS, unknownRunbooks));
    }

    private static List<UUID> findDuplicateRunbooks(List<PlaybookRunbookRequest> entries) {
        Set<UUID> seen = new LinkedHashSet<>();
        Set<UUID> duplicates = new LinkedHashSet<>();
        for (PlaybookRunbookRequest entry : entries) {
            // A runbook seen before in this list is listed twice; it is named once however often it repeats.
            if (!seen.add(entry.runbookId())) {
                duplicates.add(entry.runbookId());
            }
        }
        return new ArrayList<>(duplicates);
    }

    private List<UUID> findUnknownRunbooks(UUID organizationId, List<PlaybookRunbookRequest> entries) {
        List<UUID> named = new ArrayList<>();
        for (PlaybookRunbookRequest entry : entries) {
            named.add(entry.runbookId());
        }
        Map<UUID, String> liveRunbooks = runbookQueryService.getKeysByIds(organizationId, named);
        List<UUID> unknown = new ArrayList<>();
        // A runbook missing from the answer is foreign, deleted or never existed.
        for (UUID runbookId : named) {
            if (!liveRunbooks.containsKey(runbookId)) {
                unknown.add(runbookId);
            }
        }
        return unknown;
    }
}
