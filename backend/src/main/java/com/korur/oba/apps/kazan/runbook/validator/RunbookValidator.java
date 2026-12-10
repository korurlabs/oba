package com.korur.oba.apps.kazan.runbook.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.runbook.constant.RunbookConstant;
import com.korur.oba.apps.kazan.runbook.constant.RunbookExceptionLogConstant;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.repository.RunbookRepository;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Holds the checks of the runbook writes and reads: the runbook exists in the organization, an update is based on
 * the stored version, and a delete leaves no open drill ticket, vulnerability or playbook without its runbook.
 *
 * Bigger picture:
 * Called by the runbook command and query services as one step each. The delete check takes the keys of the open
 * drill tickets, vulnerabilities and playbooks that use the runbook from the command service, which reads them
 * through their own domains, so this validator reads only runbooks and never depends on another domain.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-09
 */
@Component
@RequiredArgsConstructor
public class RunbookValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RunbookValidator.class);

    // Reads live runbooks scoped by organization.
    private final RunbookRepository runbookRepository;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the live runbook of the organization with this ID, or refuses with 404.
     *
     * Bigger picture:
     * Another organization's or a deleted runbook reads as missing, so its existence does not leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param runbookId      the runbook ID
     * @return the runbook
     * @throws NotFoundException if the organization has no live runbook with this ID
     */
    public Runbook ensureRunbookExists(UUID organizationId, UUID runbookId) {
        Optional<Runbook> runbook = runbookRepository.findByIdAndOrganizationId(runbookId,
                organizationId);
        // Another organization's runbook reads as missing, so its existence does not leak.
        if (runbook.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    RunbookExceptionLogConstant.RUNBOOK_NOT_FOUND, runbookId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_RUNBOOK_FOUND,
                    Map.of(RunbookConstant.FIELD_RUNBOOK_ID, runbookId));
        }
        return runbook.get();
    }

    /**
     * Purpose:
     * Returns the live runbook of the organization with this ID, locked until the transaction ends, or refuses with
     * 404.
     *
     * Bigger picture:
     * An edit locks the row before {@link #ensureVersion}, so a second edit based on the same version waits, then
     * sees the raised version and is refused with 409. Another organization's or a deleted runbook reads as missing, so
     * its existence does not leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param runbookId      the runbook ID
     * @return the locked runbook
     * @throws NotFoundException if the organization has no live runbook with this ID
     */
    public Runbook ensureRunbookExistsForUpdate(UUID organizationId, UUID runbookId) {
        Optional<Runbook> runbook = runbookRepository.findByIdAndOrganizationIdForUpdate(runbookId, organizationId);
        // Another organization's runbook reads as missing, so its existence does not leak.
        if (runbook.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    RunbookExceptionLogConstant.RUNBOOK_NOT_FOUND, runbookId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_RUNBOOK_FOUND,
                    Map.of(RunbookConstant.FIELD_RUNBOOK_ID, runbookId));
        }
        return runbook.get();
    }

    /**
     * Purpose:
     * Refuses an update based on another version than the stored one, with 409 and the stored version.
     *
     * Bigger picture:
     * No admin silently overwrites another admin's edit of the same runbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param runbook        the stored runbook
     * @param version        the version the client read
     * @throws ConflictException if the versions differ
     */
    public void ensureVersion(UUID organizationId, Runbook runbook, long version) {
        // The client read the stored version, so its change may go through.
        if (version == runbook.getVersion()) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, RunbookExceptionLogConstant.VERSION_OUTDATED,
                runbook.getId(), organizationId, version, runbook.getVersion());
        Map<String, Object> errorValues = new HashMap<>();
        errorValues.put(RunbookConstant.FIELD_RUNBOOK_ID, runbook.getId().toString());
        errorValues.put(RunbookConstant.FIELD_VERSION, runbook.getVersion());
        throw new ConflictException(ExceptionDomainKazanError.STA_RUNBOOK_VERSION_OUTDATED, errorValues);
    }

    /**
     * Purpose:
     * Refuses the delete of a runbook that open drill tickets, vulnerabilities or playbooks still use, with 409
     * naming their keys.
     *
     * Bigger picture:
     * A drill ticket that is not DONE has its agent read the runbook's steps, a vulnerability names the runbook that
     * answers it, and a playbook lists it among the runbooks its agent may run; deleting the runbook would leave them
     * pointing at nothing. The keys tell the admin what to change first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-09
     * @param runbook           the runbook to delete
     * @param ticketKeys        the keys of the live drill tickets that are not DONE and use it, oldest first
     * @param vulnerabilityKeys the keys of the live vulnerabilities that name it, by vulnerability number
     * @param playbookKeys      the keys of the live playbooks that list it, by playbook number
     * @throws ConflictException if any open drill ticket, vulnerability or playbook uses the runbook
     */
    public void ensureDeletable(Runbook runbook, List<String> ticketKeys, List<String> vulnerabilityKeys,
                                List<String> playbookKeys) {
        // Nothing names the runbook any more, so it can go.
        if (ticketKeys.isEmpty() && vulnerabilityKeys.isEmpty() && playbookKeys.isEmpty()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, RunbookExceptionLogConstant.RUNBOOK_IN_USE,
                runbook.getId(), runbook.getOrganizationId(), ticketKeys, vulnerabilityKeys, playbookKeys);
        Map<String, Object> errorValues = new HashMap<>();
        errorValues.put(RunbookConstant.FIELD_TICKET_KEYS, ticketKeys);
        errorValues.put(RunbookConstant.FIELD_VULNERABILITY_KEYS, vulnerabilityKeys);
        errorValues.put(RunbookConstant.FIELD_PLAYBOOK_KEYS, playbookKeys);
        throw new ConflictException(ExceptionDomainKazanError.STA_RUNBOOK_IN_USE, errorValues);
    }
}
