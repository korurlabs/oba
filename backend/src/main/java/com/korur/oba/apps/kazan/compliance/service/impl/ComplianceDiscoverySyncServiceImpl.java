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
        ComplianceDiscoveryCollector collector = findCollector(source);
        if (collector == null || !collector.isAvailable(organizationId)) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_SKIPPED_UNAVAILABLE, source, organizationId);
            return false;
        }
        Instant runStart = clock.instant();
        if (!recordService.claim(organizationId, source, runStart)) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_SKIPPED_RUNNING, source, organizationId);
            return false;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_STARTED, source, organizationId);

        ComplianceDiscoveryResult result;
        try {
            result = collector.collect(organizationId);
        } catch (ApplicationException exception) {
            String lastError = truncate(exception.getErrorCode());
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_FAILED, source, organizationId, lastError);
            recordService.recordFailed(organizationId, source, lastError);
            return true;
        } catch (RuntimeException exception) {
            // An unexpected failure still releases the claim, so the next run is not blocked
            // for 15 minutes; it is rethrown for the caller's log with its stack trace.
            recordService.recordFailed(organizationId, source, ComplianceDiscoveryConstant.ERROR_UNEXPECTED);
            throw exception;
        }

        recordService.recordSucceeded(organizationId, result, runStart);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_SUCCEEDED, source, organizationId,
                result.resources().size());
        return true;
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
