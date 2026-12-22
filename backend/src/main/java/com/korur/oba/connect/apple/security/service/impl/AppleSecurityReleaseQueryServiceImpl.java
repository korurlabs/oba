package com.korur.oba.connect.apple.security.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.connect.apple.security.mapper.AppleSecurityReleaseMapper;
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
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AppleSecurityReleaseQueryServiceImpl implements AppleSecurityReleaseQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleSecurityReleaseQueryServiceImpl.class);

    private final AppleSecurityReleaseRepository releaseRepository;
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
}
