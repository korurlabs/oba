package com.korur.oba.connect.nvd.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;

// 4. Internal
import static com.korur.oba.connect.nvd.constant.service.NvdCveQueryServiceLogConstant.*;

import com.korur.oba.connect.nvd.dto.NvdApplicationCvesEntry;
import com.korur.oba.connect.nvd.dto.projection.NvdApplicationCveProjection;
import com.korur.oba.connect.nvd.entity.NvdCpeProduct;
import com.korur.oba.connect.nvd.mapper.NvdCveMapper;
import com.korur.oba.connect.nvd.repository.NvdCpeProductRepository;
import com.korur.oba.connect.nvd.repository.NvdCveAffectedVersionRepository;
import com.korur.oba.connect.nvd.service.NvdCveQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Reads the NVD application CVE feed; see {@link NvdCveQueryService}.
 *
 * Bigger picture:
 * The import is the only writer of the feed. The two queries can see different commits of a running import, so
 * the applications and their import state are read first: each page an import stores commits whole, so the
 * affected versions read after them are never older than the import state they are marked with.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NvdCveQueryServiceImpl implements NvdCveQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(NvdCveQueryServiceImpl.class);

    // Reads the applications of the feed and how far each is imported.
    private final NvdCpeProductRepository productRepository;

    // Reads the versions of each application every CVE affects.
    private final NvdCveAffectedVersionRepository affectedVersionRepository;

    // Puts the applications and their CVEs together.
    private final NvdCveMapper cveMapper;

    // Records each read by count.
    private final LoggingService loggingService;

    /**
     * Lists every application of the feed with its CVEs.
     *
     * Step 1 - Read the applications:
     * Every application with its bundle id and import state, in one query, before its affected versions.
     *
     * Step 2 - Read the affected versions:
     * Every affected version of every application with its CVE id, in one more query.
     *
     * Step 3 - Map:
     * One entry per application, with its CVEs, whether its import reached the present and the time it reaches.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return one entry per application, in import order
     */
    @Override
    public List<NvdApplicationCvesEntry> listApplicationCves() {
        // Record that the feed is asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, APPLICATION_CVES_LISTING);
        // Every application of the feed with its import state, read before the versions so none is newer.
        List<NvdCpeProduct> products = productRepository.findAllInImportOrder();
        // Every affected version of those applications with the CVE that affects it.
        List<NvdApplicationCveProjection> applicationCves = affectedVersionRepository.findAllApplicationCves();
        // One entry per application with its CVEs.
        List<NvdApplicationCvesEntry> entries = cveMapper.toApplicationCvesEntries(products, applicationCves);
        // Record how many applications and affected versions were read.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, APPLICATION_CVES_LISTED, entries.size(),
                applicationCves.size());
        return entries;
    }
}
