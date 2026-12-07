package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDiscoverySource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks the business rules of a manual discovery sync.
 *
 * Bigger picture:
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceDiscoverySyncServiceImpl} asks this validator
 * whether a manual sync may start and whether its outcome may be answered as a success, so the rules live in one
 * place and the service only lists steps.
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

    // Reads when each source of the organization last finished a run.
    private final ComplianceDiscoverySourceRepository sourceRepository;

    // UTC clock that decides whether the last run of a source is older than the cooldown.
    private final Clock clock;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures a manual sync has at least one source whose last run ended at least
     * {@link ComplianceDiscoveryConstant#MANUAL_SYNC_COOLDOWN} ago, or that never ran.
     *
     * Bigger picture:
     * Each run reads every subscription and repository of the organization within the provider quotas that the
     * scheduled sync and other features share, inside the request thread. Without a minimum interval an admin, or a
     * stolen admin session, could loop the sync and spend those quotas. When every source would be read again too
     * soon, the admin gets a 429 with the seconds until the first source may run, both as the retryAfter error
     * value and as the Retry-After header. A source that runs now still passes here and is refused by
     * {@link #ensureASourceRan} afterwards. The scheduled sync never calls this, so it always runs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId organization of the request
     * @param sourcesToRun   the sources set up for the organization, which the sync would run
     * @throws TooManyRequestsException with {@link ExceptionApiError#TOO_MANY_REQUESTS} if every source to run
     *         finished a run less than the cooldown ago
     */
    public void ensureCooldownPassed(UUID organizationId, List<ComplianceAssetSource> sourcesToRun) {
        // An organization without any source set up has nothing to read, so nothing is spent and nothing refused.
        if (sourcesToRun.isEmpty()) {
            return;
        }
        List<ComplianceDiscoverySource> storedStates = sourceRepository.findByOrganizationId(organizationId);
        Instant now = clock.instant();
        // The shortest wait until a source to run leaves its cooldown; null once one may run now.
        Duration shortestWait = null;
        for (ComplianceAssetSource source : sourcesToRun) {
            Duration wait = waitUntilCooledDown(findLastRunAt(storedStates, source), now);
            // One source that may run now lets the sync start.
            if (wait.isZero()) {
                return;
            }
            if (shortestWait == null || wait.compareTo(shortestWait) < 0) {
                shortestWait = wait;
            }
        }
        // Whole seconds, rounded up, so the body and the header agree and a client never retries too early.
        Duration retryAfter = roundUpToSeconds(shortestWait);
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceDiscoveryExceptionLogConstant.SYNC_NOW_COOLING_DOWN,
                organizationId, retryAfter.toSeconds());
        throw new TooManyRequestsException(ExceptionApiError.TOO_MANY_REQUESTS,
                Map.of(ComplianceDiscoveryConstant.FIELD_RETRY_AFTER, retryAfter.toSeconds()), retryAfter);
    }

    /**
     * Purpose:
     * The time a source still has to wait before a manual sync may read it again.
     *
     * Bigger picture:
     * The cooldown counts from the end of the last run, successful or not, since a failed run spent the quota too.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param lastRunAt when the last run of the source ended, or null when it never ran
     * @param now       the moment of the request
     * @return the wait, zero when the source may run now
     */
    private static Duration waitUntilCooledDown(Instant lastRunAt, Instant now) {
        // A source that never ran has spent nothing yet.
        if (lastRunAt == null) {
            return Duration.ZERO;
        }
        Duration wait = Duration.between(now, lastRunAt.plus(ComplianceDiscoveryConstant.MANUAL_SYNC_COOLDOWN));
        // The cooldown has passed exactly or long ago.
        if (wait.isNegative()) {
            return Duration.ZERO;
        }
        return wait;
    }

    /**
     * Purpose:
     * When the last run of a source ended, from the stored states of the organization.
     *
     * Bigger picture:
     * A source that never ran has no stored state, so it has no last run either.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param storedStates the stored states of the organization
     * @param source       the source
     * @return the end of its last run, or null when it never ran
     */
    private static Instant findLastRunAt(List<ComplianceDiscoverySource> storedStates, ComplianceAssetSource source) {
        // The row of this source holds its last run.
        for (ComplianceDiscoverySource storedState : storedStates) {
            if (storedState.getSource() == source) {
                return storedState.getLastRunAt();
            }
        }
        return null;
    }

    /**
     * Purpose:
     * Rounds a wait up to whole seconds.
     *
     * Bigger picture:
     * The retryAfter value and the Retry-After header count whole seconds; rounding down would send the client back
     * before the cooldown ends.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param wait a wait longer than zero
     * @return the wait in whole seconds, at least one
     */
    private static Duration roundUpToSeconds(Duration wait) {
        Duration wholeSeconds = wait.truncatedTo(ChronoUnit.SECONDS);
        // A part of a second left over counts as one more second.
        if (wholeSeconds.compareTo(wait) < 0) {
            return wholeSeconds.plusSeconds(1);
        }
        return wholeSeconds;
    }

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
