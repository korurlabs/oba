package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryExceptionLogConstant;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks the business rules of a manual discovery sync.
 *
 * Bigger picture:
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceDiscoverySyncServiceImpl} runs the sources and
 * asks this validator whether the outcome may be answered as a success, so the rule lives in one place and the
 * service only lists steps.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 */
@Component
@RequiredArgsConstructor
public class ComplianceDiscoveryValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDiscoveryValidator.class);

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures a manual sync ran at least one source, unless the organization has no source set up.
     *
     * Bigger picture:
     * A source that another run holds is skipped, so two runs never write the same finds. When every source set up
     * for the organization was skipped that way, the admin's sync did nothing, and a 409 tells the admin to wait
     * for the running sync instead of showing a success. An organization without any source set up gets the
     * empty list, since there is nothing to wait for.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId    organization of the request
     * @param sourcesSetUp      how many sources are set up for the organization
     * @param sourcesThatRan    how many of them this sync ran
     * @throws ConflictException with {@link ExceptionDomainKazanError#STA_COMPLIANCE_DISCOVERY_RUNNING} if every
     *         source set up was already running
     */
    public void ensureASourceRan(UUID organizationId, int sourcesSetUp, int sourcesThatRan) {
        // Some source was set up, yet none ran: each was held by another run, so this sync did nothing.
        if (sourcesSetUp > 0 && sourcesThatRan == 0) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceDiscoveryExceptionLogConstant.SYNC_NOW_ALL_RUNNING, organizationId);
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_DISCOVERY_RUNNING);
        }
    }
}
