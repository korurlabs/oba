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
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.repository.PlaybookRepository;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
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
 * the stored version, and the runbook IDs name each live runbook of the organization once.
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
     * Returns the live playbook of the organization with this ID, locked until the transaction ends, or refuses with
     * 404.
     *
     * Bigger picture:
     * An edit locks the row before {@link #ensureVersion}, so a second edit based on the same version waits, then
     * sees the raised version and is refused with 409. Another organization's or a deleted playbook reads as missing,
     * so its existence does not leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return the locked playbook
     * @throws NotFoundException if the organization has no live playbook with this ID
     */
    public Playbook ensurePlaybookExistsForUpdate(UUID organizationId, UUID playbookId) {
        Optional<Playbook> playbook = playbookRepository.findByIdAndOrganizationIdForUpdate(playbookId, organizationId);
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
     * Returns the runbooks the request names, after refusing a runbook named twice (422 GEN_VAL_001 with runbookIds)
     * or one that is no live runbook of the organization (422 KAZ_VAL_095 with runbookIds), naming the runbook IDs in
     * request order.
     *
     * Bigger picture:
     * The repeat check runs first and costs no query. Then one runbook read answers both the check and the entities
     * the mapper helper puts on the playbook's set. A foreign or deleted runbook would let the agent run a guide the
     * organization does not have; the database foreign key does not see organizations or soft deletes, so this check
     * does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param runbookIds     the runbook IDs of the request, already checked for nulls and size
     * @return the runbooks in request order
     * @throws ValidationException if a runbook is named twice or is no live runbook of the organization
     */
    public List<Runbook> ensureRunbooksUsable(UUID organizationId, List<UUID> runbookIds) {
        // A runbook named twice would be merged silently, so the request is refused instead.
        refuseRepeatedRunbooks(organizationId, runbookIds);
        // Read the named runbooks in one query; a foreign, deleted or unknown one is absent from the answer.
        Map<UUID, Runbook> liveRunbooks = runbookQueryService.getEntitiesByIds(organizationId, runbookIds);
        // Every runbook must be a live runbook of the organization.
        refuseUnknownRunbooks(organizationId, runbookIds, liveRunbooks);
        return collectInRequestOrder(runbookIds, liveRunbooks);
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

    private void refuseRepeatedRunbooks(UUID organizationId, List<UUID> runbookIds) {
        List<UUID> repeatedRunbooks = findRepeatedRunbooks(runbookIds);
        // Every runbook is named once, so the list may stand.
        if (repeatedRunbooks.isEmpty()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, PlaybookExceptionLogConstant.RUNBOOK_DUPLICATE,
                organizationId, repeatedRunbooks);
        throw new ValidationException(ExceptionValidationError.VALIDATION,
                Map.of(PlaybookConstant.FIELD_RUNBOOK_IDS, repeatedRunbooks));
    }

    private void refuseUnknownRunbooks(UUID organizationId, List<UUID> runbookIds, Map<UUID, Runbook> liveRunbooks) {
        List<UUID> unknownRunbooks = new ArrayList<>();
        // A runbook missing from the answer is foreign, deleted or never existed.
        for (UUID runbookId : runbookIds) {
            if (!liveRunbooks.containsKey(runbookId)) {
                unknownRunbooks.add(runbookId);
            }
        }
        // Every runbook is a live runbook of the organization, so the list may stand.
        if (unknownRunbooks.isEmpty()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, PlaybookExceptionLogConstant.RUNBOOK_NOT_FOUND,
                organizationId, unknownRunbooks);
        throw new ValidationException(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND,
                Map.of(PlaybookConstant.FIELD_RUNBOOK_IDS, unknownRunbooks));
    }

    private static List<UUID> findRepeatedRunbooks(List<UUID> runbookIds) {
        Set<UUID> seen = new LinkedHashSet<>();
        Set<UUID> repeated = new LinkedHashSet<>();
        for (UUID runbookId : runbookIds) {
            // A runbook seen before in this list is named twice; it is named once however often it repeats.
            if (!seen.add(runbookId)) {
                repeated.add(runbookId);
            }
        }
        return new ArrayList<>(repeated);
    }

    private static List<Runbook> collectInRequestOrder(List<UUID> runbookIds, Map<UUID, Runbook> liveRunbooks) {
        List<Runbook> runbooks = new ArrayList<>();
        for (UUID runbookId : runbookIds) {
            runbooks.add(liveRunbooks.get(runbookId));
        }
        return runbooks;
    }
}
