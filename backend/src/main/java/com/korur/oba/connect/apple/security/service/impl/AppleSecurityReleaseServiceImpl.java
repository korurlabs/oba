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
 * and adds nothing twice.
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
        // Read the release again under the lock; another pod may have stored its CVEs meanwhile.
        AppleSecurityRelease release = releaseRepository.findById(releaseId).orElse(null);
        // Store the CVEs and mark the release imported, unless that already happened.
        int stored = storeMissingCves(releaseId, release, cveIds);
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

    private int storeMissingCves(UUID releaseId, AppleSecurityRelease release, Set<String> cveIds) {
        if (release == null || release.getCvesImportedAt() != null) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CVES_ALREADY_STORED, releaseId);
            return 0;
        }
        List<AppleSecurityReleaseCve> cves = new ArrayList<>();
        for (String cveId : cveIds) {
            cves.add(AppleSecurityReleaseCve.builder().releaseId(release.getId()).cveId(cveId).build());
        }
        cveRepository.saveAll(cves);
        release.setCvesImportedAt(clock.instant());
        return cves.size();
    }
}
