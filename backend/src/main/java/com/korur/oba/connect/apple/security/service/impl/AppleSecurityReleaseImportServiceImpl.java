package com.korur.oba.connect.apple.security.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

// 4. Internal
import com.korur.oba.connect.apple.security.client.AppleSecurityReleaseClient;
import com.korur.oba.connect.apple.security.constant.AppleSecurityReleaseConstant;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseRepository;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseImportService;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.apple.security.constant.service.AppleSecurityReleaseServiceLogConstant.*;

/**
 * Imports Apple's macOS security releases. Calls to Apple run outside any transaction; each write is
 * its own short transaction in {@link AppleSecurityReleaseService}. Without the releases page the run
 * stops with its error. Without the update feed the releases are stored without new builds, and a
 * notes page that fails leaves its release waiting, so the next run tries it again. The notes of a
 * recent release are read again weekly, because Apple keeps adding entries to them.
 */
@Service
@RequiredArgsConstructor
public class AppleSecurityReleaseImportServiceImpl implements AppleSecurityReleaseImportService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleSecurityReleaseImportServiceImpl.class);

    private final AppleSecurityReleaseClient client;
    private final AppleSecurityReleaseService releaseService;
    private final AppleSecurityReleaseRepository releaseRepository;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void importReleases() {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, IMPORTING_RELEASES);
        // Read the macOS releases Apple published; without them there is nothing to import.
        List<AppleSecurityReleaseEntry> releases = client.fetchMacosReleases();
        // Read the build of each current release.
        Map<String, String> builds = findCurrentBuilds();
        // Store the new releases and the builds of known ones.
        int added = releaseService.storeReleases(releases, builds);
        // Pick the releases whose notes are to be read: never read first, then recent ones read longest ago.
        Instant now = clock.instant();
        LocalDate releasedSince = LocalDate.ofInstant(now, ZoneOffset.UTC)
                .minusDays(AppleSecurityReleaseConstant.NOTES_REREAD_WINDOW_DAYS);
        List<AppleSecurityRelease> awaitingCves = releaseRepository.findAllWithNotesToRead(releasedSince,
                now.minus(AppleSecurityReleaseConstant.NOTES_REREAD_INTERVAL),
                Limit.of(AppleSecurityReleaseConstant.MAX_ADVISORIES_PER_RUN));
        // Read and store the CVEs of each, one release at a time.
        int failed = importCves(awaitingCves);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RELEASES_IMPORTED, releases.size(), added,
                awaitingCves.size() - failed, failed);
    }

    private Map<String, String> findCurrentBuilds() {
        try {
            return client.fetchCurrentMacosBuilds();
        } catch (ApplicationException exception) {
            // The client logged the failure at error; the releases are still stored, and the builds
            // are filled by the next run that reaches the feed.
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, BUILDS_SKIPPED, exception.getErrorCode());
            return Map.of();
        }
    }

    private int importCves(List<AppleSecurityRelease> awaitingCves) {
        int failed = 0;
        for (AppleSecurityRelease release : awaitingCves) {
            try {
                Set<String> cveIds = client.fetchReleaseCves(release.getProductVersion(), release.getAdvisoryUrl());
                releaseService.storeCves(release.getId(), cveIds);
            } catch (ApplicationException exception) {
                // The client logged the failure at error; the release stays waiting for the next run.
                failed++;
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, CVES_SKIPPED, release.getProductVersion(),
                        exception.getErrorCode());
            } catch (RuntimeException exception) {
                // Unexpected, so logged with its stack trace; the other releases are still imported.
                failed++;
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, CVES_IMPORT_FAILED, exception,
                        release.getProductVersion());
            }
        }
        return failed;
    }
}
