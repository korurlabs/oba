package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDiscoveryServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.collector.ComplianceDiscoveryCollector;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDiscoverySourceResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDevicePostureService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryRecordService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoverySyncService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceDiscoveryValidator;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Implements {@link ComplianceDiscoverySyncService}: one discovery sync of a source, and the manual sync of every
 * source of an organization.
 *
 * Bigger picture:
 * A sync takes the source, reads the provider with no transaction open, then writes the finds in one short
 * transaction through {@link ComplianceDiscoveryRecordService}. A provider that refuses or fails is stored as the
 * source's last error, so an outage never makes finds look gone, and every way out of a taken run releases the
 * source, so no failure keeps the next run waiting. After a Ulak run has stored its finds, the Macs are checked
 * against the device rules; a failure of that check reaches the caller's log like any unexpected failure, with the
 * finds already stored and the source released. The service carries no transaction of its own on purpose.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
public class ComplianceDiscoverySyncServiceImpl implements ComplianceDiscoverySyncService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDiscoverySyncServiceImpl.class);

    // One collector per source the application can read: Azure and GitHub.
    private final List<ComplianceDiscoveryCollector> collectors;

    // Takes and releases the source and writes the finds, each in a short transaction of its own.
    private final ComplianceDiscoveryRecordService recordService;

    // Reads the state of each source after a manual sync, for the answer.
    private final ComplianceDiscoveryQueryService discoveryQueryService;

    // Refuses a manual sync that comes too soon after the last runs, or that ran no source because each was running.
    private final ComplianceDiscoveryValidator discoveryValidator;

    // Checks the organization's Macs against the device rules after each successful Ulak sync.
    private final ComplianceDevicePostureService devicePostureService;

    // UTC clock that stamps the start of each run.
    private final Clock clock;

    // Records the start, the skips, the failures and the outcome of each run.
    private final LoggingService loggingService;

    /**
     * Syncs the finds of one source of the organization with what the provider holds now.
     *
     * Step 1 - Find the collector and stamp the run:
     * The collector of the source is looked up, and the run start is taken once, so every find of this run carries
     * the same moment and a find the run missed looks gone afterwards.
     *
     * Step 2 - Take the source:
     * A source that is not set up for the organization, or that another run holds, is skipped.
     *
     * Step 3 - Read the provider and store:
     * A taken source is read with no transaction open, and its finds or its failure are stored, which releases it.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param source         AZURE or GITHUB
     * @return true when this run took the source; false when it was not set up or already running
     */
    @Override
    public boolean sync(UUID organizationId, ComplianceAssetSource source) {
        // Record which source of which organization is asked to sync, before anything is decided.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_STARTING, source, organizationId);
        // The collector that reads this source, or null when the application has none for it.
        ComplianceDiscoveryCollector collector = findCollector(source);
        // Every find of this run is stamped with the moment it started, so a find it missed looks gone afterwards.
        Instant runStart = clock.instant();
        // Take the source for this run, unless it is not set up for the organization or another run holds it.
        boolean sourceTaken = takeSourceForThisRun(collector, organizationId, source, runStart);
        // Read the provider and store its finds or its failure; a source this run did not take is left alone.
        readProviderAndStore(sourceTaken, collector, organizationId, source, runStart);
        return sourceTaken;
    }

    /**
     * Syncs every source set up for the organization now, one after the other, and answers their states.
     *
     * Step 1 - Select the sources set up:
     * Only a source with a collector that the organization has connected can be read.
     *
     * Step 2 - Refuse a sync that comes too soon:
     * When every source set up finished a run less than five minutes ago, the admin gets a 429 with the seconds to
     * wait, so a loop of requests cannot spend the provider quotas. The scheduled sync does not pass this check.
     *
     * Step 3 - Run each source:
     * Each source is synced; one that another run holds is skipped and reported as running.
     *
     * Step 4 - Refuse a sync that ran nothing:
     * When every source set up was already running, the admin gets a 409 instead of a success.
     *
     * Step 5 - Answer the states:
     * The state of every source is read after the runs, so the answer shows the new counts.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the state of each source set up after the run
     */
    @Override
    public List<ComplianceDiscoverySourceResponse> syncNow(UUID organizationId) {
        // Record which organization asks for a manual sync of all its sources.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_NOW_STARTING, organizationId);
        // Only the sources the organization has connected can be read.
        List<ComplianceDiscoveryCollector> sourcesSetUp = selectSourcesSetUp(organizationId);
        // A sync right after the last runs of every source is refused before any provider is read.
        discoveryValidator.ensureCooldownPassed(organizationId, sourcesOf(sourcesSetUp));
        // Run each of them; a source another run holds is skipped.
        int sourcesThatRan = runEachSource(organizationId, sourcesSetUp);
        // A sync that ran nothing because every source was already running is refused, so the admin waits for it.
        discoveryValidator.ensureASourceRan(organizationId, sourcesSetUp.size(), sourcesThatRan);
        // Read the state of every source after the runs, so the answer shows the new counts.
        List<ComplianceDiscoverySourceResponse> sourceStates = discoveryQueryService.listSources(organizationId);
        // Record how many sources were set up and how many ran.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_NOW_FINISHED, organizationId, sourcesSetUp.size(),
                sourcesThatRan);
        return sourceStates;
    }

    /**
     * Purpose:
     * The collectors of the sources the organization has set up, in the order the application lists them.
     *
     * Bigger picture:
     * A manual sync reads only what the organization has connected, and the count of these sources decides whether a
     * sync that ran nothing is refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @return the collectors that can read a source of the organization
     */
    private List<ComplianceDiscoveryCollector> selectSourcesSetUp(UUID organizationId) {
        List<ComplianceDiscoveryCollector> sourcesSetUp = new ArrayList<>();
        // Look at every source the application can read.
        for (ComplianceDiscoveryCollector collector : collectors) {
            // Keep a source the organization has connected; one without a connection has nothing to read.
            if (collector.isAvailable(organizationId)) {
                sourcesSetUp.add(collector);
            }
        }
        return sourcesSetUp;
    }

    /**
     * Purpose:
     * The sources the collectors read, in their order.
     *
     * Bigger picture:
     * The cooldown check works on sources, not on collectors.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param collectors the collectors of the sources set up
     * @return their sources
     */
    private static List<ComplianceAssetSource> sourcesOf(List<ComplianceDiscoveryCollector> collectors) {
        List<ComplianceAssetSource> sources = new ArrayList<>();
        // Each collector reads exactly one source.
        for (ComplianceDiscoveryCollector collector : collectors) {
            sources.add(collector.source());
        }
        return sources;
    }

    /**
     * Purpose:
     * Syncs each source in turn and counts the runs that took their source.
     *
     * Bigger picture:
     * The sources run one after the other through the same path as the scheduled sync, so a manual sync takes, reads
     * and releases each source the same way.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param sourcesSetUp   the collectors of the sources set up
     * @return how many sources this sync ran
     */
    private int runEachSource(UUID organizationId, List<ComplianceDiscoveryCollector> sourcesSetUp) {
        int sourcesThatRan = 0;
        // Sync the sources one after the other, so two providers are never read at once for one organization.
        for (ComplianceDiscoveryCollector collector : sourcesSetUp) {
            // Count a source this sync took; one that another run held is left to that run.
            if (sync(organizationId, collector.source())) {
                sourcesThatRan++;
            }
        }
        return sourcesThatRan;
    }

    /**
     * Purpose:
     * Takes the source for one run. A source that is not set up for the organization, or that another run holds,
     * is skipped, so two runs never write the same finds at once.
     *
     * Bigger picture:
     * The claim is the lock between the scheduler and a manual sync: whoever holds it writes the finds, and everyone
     * else skips the source.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param collector      the collector of the source, or null
     * @param organizationId the organization
     * @param source         the source
     * @param runStart       when this run started
     * @return true when this run holds the source now
     */
    private boolean takeSourceForThisRun(ComplianceDiscoveryCollector collector, UUID organizationId,
                                         ComplianceAssetSource source, Instant runStart) {
        // A source without a collector or without a connection for the organization has nothing to read.
        if (collector == null || !collector.isAvailable(organizationId)) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_SKIPPED_UNAVAILABLE, source, organizationId);
            return false;
        }
        // Another run holds the source, so this one leaves it to that run.
        if (!recordService.claim(organizationId, source, runStart)) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_SKIPPED_RUNNING, source, organizationId);
            return false;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_STARTED, source, organizationId);
        return true;
    }

    /**
     * Purpose:
     * Reads the provider with no transaction open and stores what it holds. Every way out of a taken run
     * releases the source, through {@link ComplianceDiscoveryRecordService#recordSucceeded} or
     * {@link ComplianceDiscoveryRecordService#recordFailed}, so no failure keeps the next run waiting.
     *
     * Bigger picture:
     * Keeps the provider read outside any transaction, so a slow provider never holds a database connection or a row
     * lock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param sourceTaken    whether this run holds the source
     * @param collector      the collector of the source
     * @param organizationId the organization
     * @param source         the source
     * @param runStart       when this run started
     */
    private void readProviderAndStore(boolean sourceTaken, ComplianceDiscoveryCollector collector,
                                      UUID organizationId, ComplianceAssetSource source, Instant runStart) {
        // A source this run did not take belongs to another run or to no one, so nothing is read.
        if (!sourceTaken) {
            return;
        }
        ComplianceDiscoveryResult whatTheProviderHolds = readProvider(collector, organizationId, source);
        // A provider that refused has its error stored already, and the finds stay as they were.
        if (whatTheProviderHolds == null) {
            return;
        }
        storeFinds(organizationId, source, whatTheProviderHolds, runStart);
        // The Macs a Ulak sync just stored are checked against the device rules with what they last reported.
        if (source == ComplianceAssetSource.ULAK) {
            devicePostureService.checkDevices(organizationId);
        }
    }

    /**
     * Purpose:
     * Reads everything the source holds for the organization.
     *
     * Bigger picture:
     * A refusal of the provider is an expected outcome with an error code for the sources list; any other failure is
     * unexpected and goes to the caller's log.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param collector      the collector of the source
     * @param organizationId the organization
     * @param source         the source
     * @return what the provider holds, or null when it refused and the refusal was stored
     */
    private ComplianceDiscoveryResult readProvider(ComplianceDiscoveryCollector collector, UUID organizationId,
                                                   ComplianceAssetSource source) {
        try {
            return collector.collect(organizationId);
        } catch (ApplicationException exception) {
            // A provider refusal carries an error code; it is stored as the source's last error and the run ends,
            // so an outage never makes finds look gone.
            String lastError = shortenTheErrorCode(exception.getErrorCode());
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_FAILED, source, organizationId, lastError);
            recordService.recordFailed(organizationId, source, lastError);
            return null;
        } catch (RuntimeException exception) {
            // An unexpected failure still releases the source, so the next run is not blocked for 15 minutes;
            // it is rethrown for the caller's log with its stack trace.
            recordService.recordFailed(organizationId, source, ComplianceDiscoveryConstant.ERROR_UNEXPECTED);
            throw exception;
        }
    }

    /**
     * Purpose:
     * Stores the finds of a successful read and ends the run.
     *
     * Bigger picture:
     * The write runs in its own short transaction; when it fails, the source is still released, so the sources list
     * never shows a run that is not running.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId       the organization
     * @param source               the source
     * @param whatTheProviderHolds what the provider holds
     * @param runStart             when this run started
     */
    private void storeFinds(UUID organizationId, ComplianceAssetSource source,
                            ComplianceDiscoveryResult whatTheProviderHolds, Instant runStart) {
        try {
            recordService.recordSucceeded(organizationId, whatTheProviderHolds, runStart);
        } catch (RuntimeException exception) {
            // Storing failed, for example because a reviewer saved a find at the same moment, and the write was
            // rolled back. The source is released with the failure stored, so the next run can start at once,
            // and the error is rethrown for the caller's log with its stack trace.
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_STORE_FAILED, source, organizationId);
            recordService.recordFailed(organizationId, source, ComplianceDiscoveryConstant.ERROR_UNEXPECTED);
            throw exception;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_SUCCEEDED, source, organizationId,
                whatTheProviderHolds.resources().size());
    }

    /**
     * Purpose:
     * The collector that reads a source.
     *
     * Bigger picture:
     * The application has at most one collector per source; a source without one is treated as not set up.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param source the source
     * @return its collector, or null when the application has none for it
     */
    private ComplianceDiscoveryCollector findCollector(ComplianceAssetSource source) {
        // Look at every collector the application has.
        for (ComplianceDiscoveryCollector collector : collectors) {
            // The first collector of the source is the one that reads it.
            if (collector.source() == source) {
                return collector;
            }
        }
        return null;
    }

    /**
     * Purpose:
     * The error code as the source's last error, cut to the length of its column.
     *
     * Bigger picture:
     * The last error is shown to the admin in the sources list and stored in a column of fixed length.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param errorCode the error code of the refusal, or null
     * @return the error code to store
     */
    private static String shortenTheErrorCode(String errorCode) {
        // A refusal without a code is stored as unexpected, so the sources list still shows an error.
        if (errorCode == null) {
            return ComplianceDiscoveryConstant.ERROR_UNEXPECTED;
        }
        // A code longer than the column is cut, so storing the failure never fails itself.
        if (errorCode.length() > ComplianceDiscoveryConstant.LAST_ERROR_MAX_LENGTH) {
            return errorCode.substring(0, ComplianceDiscoveryConstant.LAST_ERROR_MAX_LENGTH);
        }
        return errorCode;
    }
}
