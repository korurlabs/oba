package com.korur.oba.connect.nvd.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.nvd.constant.NvdConstant;
import com.korur.oba.connect.nvd.dto.NvdAffectedVersion;
import com.korur.oba.connect.nvd.dto.NvdCveEntry;
import com.korur.oba.connect.nvd.entity.NvdCpeProduct;
import com.korur.oba.connect.nvd.entity.NvdCve;
import com.korur.oba.connect.nvd.entity.NvdCveAffectedVersion;
import com.korur.oba.connect.nvd.repository.NvdCpeProductRepository;
import com.korur.oba.connect.nvd.repository.NvdCveAffectedVersionRepository;
import com.korur.oba.connect.nvd.repository.NvdCveRepository;
import com.korur.oba.connect.nvd.service.NvdCveService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.nvd.constant.service.NvdCveServiceLogConstant.*;

/**
 * Stores the CVEs read from NVD. Each write first takes the import's advisory lock and then reads
 * what is stored, so of two pods importing at once the second sees the first's rows and adds
 * nothing twice.
 */
@Service
@RequiredArgsConstructor
public class NvdCveServiceImpl implements NvdCveService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(NvdCveServiceImpl.class);

    private final NvdCveRepository cveRepository;
    private final NvdCveAffectedVersionRepository affectedVersionRepository;
    private final NvdCpeProductRepository productRepository;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public int storeCves(UUID productId, List<NvdCveEntry> cves) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, STORING_CVES, cves.size(), productId);
        // Wait for an import of another pod to finish its write.
        cveRepository.lockImport(NvdConstant.IMPORT_LOCK_KEY);
        // Find the CVEs already stored.
        Map<String, NvdCve> knownCves = findKnownCves(cves);
        // Leave out a CVE NVD sent in an older state than the stored one, and a CVE sent twice.
        List<NvdCveEntry> currentCves = selectCurrentCves(cves, knownCves);
        // Store the new CVEs and bring the known ones up to NVD's values.
        Map<String, NvdCve> savedCves = saveCves(currentCves, knownCves);
        // Replace the application's affected versions of those CVEs with NVD's current ones.
        List<NvdCveAffectedVersion> affectedVersions = buildAffectedVersions(productId, currentCves, savedCves);
        replaceAffectedVersions(productId, savedCves, affectedVersions);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CVES_STORED, productId, currentCves.size(),
                cves.size() - currentCves.size(), affectedVersions.size());
        return currentCves.size();
    }

    @Override
    @Transactional
    public void markProductImported(UUID productId, Instant modifiedThrough, boolean complete) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MARKING_PRODUCT, productId, modifiedThrough, complete);
        // Wait for an import of another pod to finish its write.
        cveRepository.lockImport(NvdConstant.IMPORT_LOCK_KEY);
        // Read the application again under the lock; another pod may have moved it further.
        NvdCpeProduct product = productRepository.findById(productId).orElse(null);
        // Move the application's import time forward, never back, with whether it reached the present.
        moveImportTimeForward(product, modifiedThrough, complete);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, PRODUCT_MARKED, productId, modifiedThrough, complete);
    }

    private Map<String, NvdCve> findKnownCves(List<NvdCveEntry> cves) {
        Map<String, NvdCve> knownCves = new HashMap<>();
        if (cves.isEmpty()) {
            return knownCves;
        }
        List<String> cveIds = new ArrayList<>();
        for (NvdCveEntry cve : cves) {
            cveIds.add(cve.cveId());
        }
        for (NvdCve known : cveRepository.findAllByCveIdIn(cveIds)) {
            knownCves.put(known.getCveId(), known);
        }
        return knownCves;
    }

    private List<NvdCveEntry> selectCurrentCves(List<NvdCveEntry> cves, Map<String, NvdCve> knownCves) {
        List<NvdCveEntry> currentCves = new ArrayList<>();
        Set<String> selectedCveIds = new HashSet<>();
        for (NvdCveEntry cve : cves) {
            NvdCve known = knownCves.get(cve.cveId());
            boolean current = known == null || !cve.lastModifiedAt().isBefore(known.getLastModifiedAt());
            if (current && selectedCveIds.add(cve.cveId())) {
                currentCves.add(cve);
            }
        }
        return currentCves;
    }

    private Map<String, NvdCve> saveCves(List<NvdCveEntry> currentCves, Map<String, NvdCve> knownCves) {
        List<NvdCve> rows = new ArrayList<>();
        for (NvdCveEntry cve : currentCves) {
            NvdCve row = knownCves.get(cve.cveId());
            if (row == null) {
                row = NvdCve.builder().cveId(cve.cveId()).build();
            }
            row.setPublishedAt(cve.publishedAt());
            row.setLastModifiedAt(cve.lastModifiedAt());
            row.setVulnStatus(cve.vulnStatus());
            if (cve.cvss() == null) {
                row.setCvssVersion(null);
                row.setCvssBaseScore(null);
                row.setCvssSeverity(null);
            } else {
                row.setCvssVersion(cve.cvss().version());
                row.setCvssBaseScore(cve.cvss().baseScore());
                row.setCvssSeverity(cve.cvss().severity());
            }
            row.setDescription(cve.description());
            rows.add(row);
        }
        Map<String, NvdCve> savedCves = new HashMap<>();
        for (NvdCve saved : cveRepository.saveAll(rows)) {
            savedCves.put(saved.getCveId(), saved);
        }
        return savedCves;
    }

    private List<NvdCveAffectedVersion> buildAffectedVersions(UUID productId, List<NvdCveEntry> currentCves,
                                                              Map<String, NvdCve> savedCves) {
        List<NvdCveAffectedVersion> affectedVersions = new ArrayList<>();
        for (NvdCveEntry cve : currentCves) {
            UUID nvdCveId = savedCves.get(cve.cveId()).getId();
            for (NvdAffectedVersion version : cve.affectedVersions()) {
                affectedVersions.add(NvdCveAffectedVersion.builder()
                        .nvdCveId(nvdCveId)
                        .productId(productId)
                        .exactVersion(version.exactVersion())
                        .versionStartIncluding(version.versionStartIncluding())
                        .versionStartExcluding(version.versionStartExcluding())
                        .versionEndIncluding(version.versionEndIncluding())
                        .versionEndExcluding(version.versionEndExcluding())
                        .build());
            }
        }
        return affectedVersions;
    }

    private void replaceAffectedVersions(UUID productId, Map<String, NvdCve> savedCves,
                                         List<NvdCveAffectedVersion> affectedVersions) {
        if (savedCves.isEmpty()) {
            return;
        }
        List<UUID> nvdCveIds = new ArrayList<>();
        for (NvdCve saved : savedCves.values()) {
            nvdCveIds.add(saved.getId());
        }
        affectedVersionRepository.deleteAllByProductIdAndNvdCveIdIn(productId, nvdCveIds);
        affectedVersionRepository.saveAll(affectedVersions);
    }

    private void moveImportTimeForward(NvdCpeProduct product, Instant modifiedThrough, boolean complete) {
        if (product == null) {
            return;
        }
        Instant importedThrough = product.getCvesModifiedThrough();
        if (importedThrough == null || modifiedThrough.isAfter(importedThrough)) {
            product.setCvesModifiedThrough(modifiedThrough);
            product.setCvesImportComplete(complete);
        }
    }
}
