package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.collector.ComplianceDiscoveryCollector;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDiscoverySourceResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoveryRecordService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoverySyncService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDiscoveryServiceLogConstant.*;

/**
 * Runs one discovery sync: claim, read the provider with no transaction open, then write in one
 * short transaction. A provider that refuses or fails is stored as the source's last error, so the
 * sync never makes finds look gone because of an outage.
 */
@Service
@RequiredArgsConstructor
public class ComplianceDiscoverySyncServiceImpl implements ComplianceDiscoverySyncService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDiscoverySyncServiceImpl.class);

    private final List<ComplianceDiscoveryCollector> collectors;
    private final ComplianceDiscoveryRecordService recordService;
    private final ComplianceDiscoveryQueryService discoveryQueryService;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    public boolean sync(UUID organizationId, ComplianceAssetSource source) {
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

    @Override
    public List<ComplianceDiscoverySourceResponse> syncNow(UUID organizationId) {
        int available = 0;
        int ran = 0;
        for (ComplianceDiscoveryCollector collector : collectors) {
            if (!collector.isAvailable(organizationId)) {
                continue;
            }
            available++;
            if (sync(organizationId, collector.source())) {
                ran++;
            }
        }
        if (available > 0 && ran == 0) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_NOW_ALL_RUNNING, organizationId);
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_DISCOVERY_RUNNING);
        }
        return discoveryQueryService.listSources(organizationId);
    }

    /**
     * Takes the source for one run. A source that is not set up for the organization, or that another run holds,
     * is skipped, so two runs never write the same finds at once.
     *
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
     * Reads the provider with no transaction open and stores what it holds. Every way out of a taken run
     * releases the source, through {@link ComplianceDiscoveryRecordService#recordSucceeded} or
     * {@link ComplianceDiscoveryRecordService#recordFailed}, so no failure keeps the next run waiting.
     *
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
        ComplianceDiscoveryResult result = readProvider(collector, organizationId, source);
        // A provider that refused has its error stored already, and the finds stay as they were.
        if (result == null) {
            return;
        }
        storeFinds(organizationId, source, result, runStart);
    }

    /**
     * Reads everything the source holds for the organization.
     *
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
            String lastError = truncate(exception.getErrorCode());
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
     * Stores the finds of a successful read and ends the run.
     *
     * @param organizationId the organization
     * @param source         the source
     * @param result         what the provider holds
     * @param runStart       when this run started
     */
    private void storeFinds(UUID organizationId, ComplianceAssetSource source, ComplianceDiscoveryResult result,
                            Instant runStart) {
        try {
            recordService.recordSucceeded(organizationId, result, runStart);
        } catch (RuntimeException exception) {
            // Storing failed, for example because a reviewer saved a find at the same moment, and the write was
            // rolled back. The source is released with the failure stored, so the next run can start at once,
            // and the error is rethrown for the caller's log with its stack trace.
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_STORE_FAILED, source, organizationId);
            recordService.recordFailed(organizationId, source, ComplianceDiscoveryConstant.ERROR_UNEXPECTED);
            throw exception;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_SUCCEEDED, source, organizationId,
                result.resources().size());
    }

    private ComplianceDiscoveryCollector findCollector(ComplianceAssetSource source) {
        for (ComplianceDiscoveryCollector collector : collectors) {
            if (collector.source() == source) {
                return collector;
            }
        }
        return null;
    }

    private static String truncate(String errorCode) {
        if (errorCode == null) {
            return ComplianceDiscoveryConstant.ERROR_UNEXPECTED;
        }
        if (errorCode.length() > ComplianceDiscoveryConstant.LAST_ERROR_MAX_LENGTH) {
            return errorCode.substring(0, ComplianceDiscoveryConstant.LAST_ERROR_MAX_LENGTH);
        }
        return errorCode;
    }
}
