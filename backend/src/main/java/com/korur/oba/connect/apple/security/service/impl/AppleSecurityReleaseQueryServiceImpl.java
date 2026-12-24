package com.korur.oba.connect.apple.security.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseFixedCvesEntry;
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.connect.apple.security.entity.AppleSecurityReleaseCve;
import com.korur.oba.connect.apple.security.mapper.AppleSecurityReleaseMapper;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseCveRepository;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseRepository;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.apple.security.constant.service.AppleSecurityReleaseQueryServiceLogConstant.*;

/**
 * Purpose:
 * Reads Apple's macOS security releases; see {@link AppleSecurityReleaseQueryService}.
 *
 * Bigger picture:
 * The import is the only writer of the releases; this service reads them in a read-only transaction.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AppleSecurityReleaseQueryServiceImpl implements AppleSecurityReleaseQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleSecurityReleaseQueryServiceImpl.class);

    private final AppleSecurityReleaseRepository releaseRepository;
    private final AppleSecurityReleaseCveRepository cveRepository;
    private final AppleSecurityReleaseMapper releaseMapper;
    private final LoggingService loggingService;

    @Override
    public List<AppleSecurityReleaseEntry> listReleasesOfMajorVersions(Set<Integer> majorVersions) {
        // Record which major versions are asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RELEASES_LISTING, majorVersions);
        // No major version asks for no release, so the database is not queried.
        if (majorVersions.isEmpty()) {
            return List.of();
        }
        // Read every stored release of those major versions in one query.
        List<AppleSecurityRelease> releases = releaseRepository.findAllByMajorVersionIn(majorVersions);
        List<AppleSecurityReleaseEntry> entries = releaseMapper.toEntries(releases);
        // Record how many releases were found.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RELEASES_LISTED, majorVersions, entries.size());
        return entries;
    }

    /**
     * Lists every stored release of the major versions with the CVEs it fixes.
     *
     * Step 1 - Read the releases:
     * Every stored release of the major versions, in one query.
     *
     * Step 2 - Read their CVEs:
     * The CVEs of all those releases, in one more query.
     *
     * Step 3 - Map:
     * One entry per release, with its sorted CVEs and whether its notes were read.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param majorVersions the major versions, such as 15 and 26; empty gives no release
     * @return the releases of those major versions with their CVEs, in no particular order
     */
    @Override
    public List<AppleSecurityReleaseFixedCvesEntry> listFixedCvesOfMajorVersions(Set<Integer> majorVersions) {
        // Record which major versions are asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, FIXED_CVES_LISTING, majorVersions);
        // Read every stored release of those major versions in one query.
        List<AppleSecurityRelease> releases = releaseRepository.findAllByMajorVersionIn(majorVersions);
        // Name the releases whose CVEs are read.
        List<UUID> releaseIdentifiers = selectReleaseIdentifiers(releases);
        // Read the CVEs of all those releases in one query.
        List<AppleSecurityReleaseCve> cves = cveRepository.findAllByReleaseIdIn(releaseIdentifiers);
        // One entry per release with the CVEs it fixes.
        List<AppleSecurityReleaseFixedCvesEntry> entries = releaseMapper.toFixedCvesEntries(releases, cves);
        // Record how many releases and CVEs were found.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, FIXED_CVES_LISTED, majorVersions, entries.size(),
                cves.size());
        return entries;
    }

    /**
     * Purpose:
     * Selects the identifier of each release, the key its CVEs are stored under.
     *
     * Bigger picture:
     * The CVEs of every release are read in one query by these identifiers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param releases the stored releases
     * @return their identifiers, in the same order
     */
    private List<UUID> selectReleaseIdentifiers(List<AppleSecurityRelease> releases) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "selectReleaseIdentifiers");
        List<UUID> releaseIdentifiers = new ArrayList<>();
        // Every release adds its identifier.
        for (AppleSecurityRelease release : releases) {
            releaseIdentifiers.add(release.getId());
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "selectReleaseIdentifiers");
        return releaseIdentifiers;
    }
}
