package com.korur.oba.connect.apple.security.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.security.constant.AppleSecurityReleaseConstant;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.connect.apple.security.entity.AppleSecurityReleaseCve;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseCveRepository;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseRepository;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.apple.security.constant.service.AppleSecurityReleaseServiceLogConstant.*;

/**
 * Stores Apple's macOS security releases and their CVEs. Each write first takes the import's advisory
 * lock and then reads what is stored, so of two pods importing at once the second sees the first's rows
 * and adds nothing twice. Apple keeps adding entries to the notes of a release for months, so the CVEs
 * of a release are read again later and only the ones not stored yet are added.
 */
@Service
@RequiredArgsConstructor
public class AppleSecurityReleaseServiceImpl implements AppleSecurityReleaseService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleSecurityReleaseServiceImpl.class);

    private final AppleSecurityReleaseRepository releaseRepository;
    private final AppleSecurityReleaseCveRepository cveRepository;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public int storeReleases(List<AppleSecurityReleaseEntry> releases, Map<String, String> builds) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, STORING_RELEASES, releases.size(), builds.size());
        // Wait for an import of another pod to finish its write.
        releaseRepository.lockImport(AppleSecurityReleaseConstant.IMPORT_LOCK_KEY);
        // Find the releases already stored.
        Map<String, AppleSecurityRelease> knownReleases = findKnownReleases(releases);
        // Fill the build and the notes address of known releases where Apple now gives them.
        updateKnownReleases(releases, builds, knownReleases);
        // Store the releases not known yet.
        List<AppleSecurityRelease> newReleases = buildNewReleases(releases, builds, knownReleases);
        releaseRepository.saveAll(newReleases);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RELEASES_STORED, newReleases.size());
        return newReleases.size();
    }

    @Override
    @Transactional
    public int storeCves(UUID releaseId, Set<String> cveIds) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, STORING_CVES, cveIds.size(), releaseId);
        // Wait for an import of another pod to finish its write.
        releaseRepository.lockImport(AppleSecurityReleaseConstant.IMPORT_LOCK_KEY);
        // Read the release again under the lock; it may have been deleted meanwhile.
        AppleSecurityRelease release = releaseRepository.findById(releaseId).orElse(null);
        if (release == null) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RELEASE_NOT_FOUND, releaseId);
            return 0;
        }
        // Store the CVEs not stored yet, and record when the notes were read.
        int stored = storeMissingCves(release, cveIds);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CVES_STORED, stored, releaseId);
        return stored;
    }

    private Map<String, AppleSecurityRelease> findKnownReleases(List<AppleSecurityReleaseEntry> releases) {
        List<String> productVersions = new ArrayList<>();
        for (AppleSecurityReleaseEntry release : releases) {
            productVersions.add(release.productVersion());
        }
        Map<String, AppleSecurityRelease> knownReleases = new HashMap<>();
        for (AppleSecurityRelease known : releaseRepository.findAllByProductVersionIn(productVersions)) {
            knownReleases.put(known.getProductVersion(), known);
        }
        return knownReleases;
    }

    private void updateKnownReleases(List<AppleSecurityReleaseEntry> releases, Map<String, String> builds,
                                     Map<String, AppleSecurityRelease> knownReleases) {
        for (AppleSecurityReleaseEntry release : releases) {
            AppleSecurityRelease known = knownReleases.get(release.productVersion());
            if (known == null) {
                continue;
            }
            String build = builds.get(release.productVersion());
            if (build != null && !build.equals(known.getBuildVersion())) {
                known.setBuildVersion(build);
            }
            // Apple links the notes of a release some days after it ships; the CVEs are read once it does.
            if (known.getCvesImportedAt() == null && !Objects.equals(release.advisoryUrl(), known.getAdvisoryUrl())) {
                known.setAdvisoryUrl(release.advisoryUrl());
            }
        }
    }

    private List<AppleSecurityRelease> buildNewReleases(List<AppleSecurityReleaseEntry> releases,
                                                        Map<String, String> builds,
                                                        Map<String, AppleSecurityRelease> knownReleases) {
        List<AppleSecurityRelease> newReleases = new ArrayList<>();
        for (AppleSecurityReleaseEntry release : releases) {
            if (knownReleases.containsKey(release.productVersion())) {
                continue;
            }
            newReleases.add(AppleSecurityRelease.builder()
                    .productVersion(release.productVersion())
                    .majorVersion(release.majorVersion())
                    .buildVersion(builds.get(release.productVersion()))
                    .releaseDate(release.releaseDate())
                    .advisoryUrl(release.advisoryUrl())
                    .build());
        }
        return newReleases;
    }

    private int storeMissingCves(AppleSecurityRelease release, Set<String> cveIds) {
        // Read under the lock, so the CVEs an earlier read or another pod stored are skipped.
        Set<String> storedCveIds = new HashSet<>();
        for (AppleSecurityReleaseCve stored : cveRepository.findAllByReleaseId(release.getId())) {
            storedCveIds.add(stored.getCveId());
        }
        List<AppleSecurityReleaseCve> missingCves = new ArrayList<>();
        for (String cveId : cveIds) {
            if (!storedCveIds.contains(cveId)) {
                missingCves.add(AppleSecurityReleaseCve.builder().releaseId(release.getId()).cveId(cveId).build());
            }
        }
        cveRepository.saveAll(missingCves);
        release.setCvesImportedAt(clock.instant());
        return missingCves.size();
    }
}
