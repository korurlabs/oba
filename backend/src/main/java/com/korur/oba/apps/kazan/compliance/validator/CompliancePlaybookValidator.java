package com.korur.oba.apps.kazan.compliance.validator;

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
import com.korur.oba.apps.kazan.compliance.constant.CompliancePlaybookConstant;
import com.korur.oba.apps.kazan.compliance.constant.CompliancePlaybookExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePlaybookRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Holds the checks of the playbook writes and reads: the playbook exists in the organization, an update is based on
 * the stored version, and a delete leaves no drill or vulnerability without its playbook.
 *
 * Bigger picture:
 * Called by the playbook command and query services as one step each. The delete check takes the keys of the drills
 * and vulnerabilities that use the playbook from the command service, which reads them through their own domains, so
 * this validator reads only playbooks and never depends on another domain.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
@RequiredArgsConstructor
public class CompliancePlaybookValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CompliancePlaybookValidator.class);

    // Reads live playbooks scoped by organization.
    private final CompliancePlaybookRepository playbookRepository;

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
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return the playbook
     * @throws NotFoundException if the organization has no live playbook with this ID
     */
    public CompliancePlaybook ensurePlaybookExists(UUID organizationId, UUID playbookId) {
        Optional<CompliancePlaybook> playbook = playbookRepository.findByIdAndOrganizationId(playbookId,
                organizationId);
        // Another organization's playbook reads as missing, so its existence does not leak.
        if (playbook.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    CompliancePlaybookExceptionLogConstant.PLAYBOOK_NOT_FOUND, playbookId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_PLAYBOOK_FOUND,
                    Map.of(CompliancePlaybookConstant.FIELD_PLAYBOOK_ID, playbookId));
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
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param playbook       the stored playbook
     * @param version        the version the client read
     * @throws ConflictException if the versions differ
     */
    public void ensureVersion(UUID organizationId, CompliancePlaybook playbook, long version) {
        // The client read the stored version, so its change may go through.
        if (version == playbook.getVersion()) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, CompliancePlaybookExceptionLogConstant.VERSION_OUTDATED,
                playbook.getId(), organizationId, version, playbook.getVersion());
        Map<String, Object> errorValues = new HashMap<>();
        errorValues.put(CompliancePlaybookConstant.FIELD_PLAYBOOK_ID, playbook.getId().toString());
        errorValues.put(CompliancePlaybookConstant.FIELD_VERSION, playbook.getVersion());
        throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_PLAYBOOK_VERSION_OUTDATED, errorValues);
    }

    /**
     * Purpose:
     * Refuses the delete of a playbook that drills or vulnerabilities still use, with 409 naming their keys.
     *
     * Bigger picture:
     * A drill rehearses its playbook and a vulnerability names the playbook that answers it; deleting the playbook
     * would leave them pointing at nothing. The keys tell the admin what to change first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param playbook          the playbook to delete
     * @param drillKeys         the keys of the live drills that use it, by drill number
     * @param vulnerabilityKeys the keys of the live vulnerabilities that name it, by vulnerability number
     * @throws ConflictException if any drill or vulnerability uses the playbook
     */
    public void ensureDeletable(CompliancePlaybook playbook, List<String> drillKeys, List<String> vulnerabilityKeys) {
        // Nothing names the playbook any more, so it can go.
        if (drillKeys.isEmpty() && vulnerabilityKeys.isEmpty()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, CompliancePlaybookExceptionLogConstant.PLAYBOOK_IN_USE,
                playbook.getId(), playbook.getOrganizationId(), drillKeys, vulnerabilityKeys);
        Map<String, Object> errorValues = new HashMap<>();
        errorValues.put(CompliancePlaybookConstant.FIELD_DRILL_KEYS, drillKeys);
        errorValues.put(CompliancePlaybookConstant.FIELD_VULNERABILITY_KEYS, vulnerabilityKeys);
        throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_PLAYBOOK_IN_USE, errorValues);
    }
}
