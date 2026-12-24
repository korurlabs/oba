package com.korur.oba.connect.nvd.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.connect.nvd.constant.service.NvdCveQueryServiceLogConstant.*;

import com.korur.oba.connect.nvd.dto.NvdAffectedVersion;
import com.korur.oba.connect.nvd.dto.NvdApplicationCveEntry;
import com.korur.oba.connect.nvd.dto.NvdApplicationCvesEntry;
import com.korur.oba.connect.nvd.dto.projection.NvdApplicationCveProjection;
import com.korur.oba.connect.nvd.entity.NvdCpeProduct;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Maps the stored NVD applications and their affected versions to the entries other domains read.
 *
 * Bigger picture:
 * The import is the only writer of the feed; readers get records, never the entities, so the feed's tables can
 * change without touching them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class NvdCveMapper {

    // Tags every log line of this mapper with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(NvdCveMapper.class);

    // Records the start and end of each mapping, by count only.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Builds one entry per application with the CVEs that affect it.
     *
     * Bigger picture:
     * An application counts as imported once an import read every window up to the time its run started, even
     * when NVD lists none for it. Until then its list, empty or partial, says nothing. A later import that fails
     * records nothing, so each entry also carries the time its list reaches, and a reader judges its age.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param products        the applications of the feed, in the order to keep
     * @param applicationCves the affected versions of every application, in any order
     * @return one entry per application, in the same order
     */
    public List<NvdApplicationCvesEntry> toApplicationCvesEntries(List<NvdCpeProduct> products,
                                                                  List<NvdApplicationCveProjection> applicationCves) {
        // Record how many applications and affected versions are mapped.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, APPLICATION_CVES_MAPPING, products.size(),
                applicationCves.size());
        // Put each affected version under the application it belongs to.
        Map<UUID, List<NvdApplicationCveEntry>> cvesByProduct = groupCvesByProduct(applicationCves);
        // One entry per application, with its CVEs and whether its import reached the present.
        List<NvdApplicationCvesEntry> entries = buildApplicationCvesEntries(products, cvesByProduct);
        // Record how many entries were built.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, APPLICATION_CVES_MAPPED, entries.size());
        return entries;
    }

    /**
     * Purpose:
     * Groups the affected versions by the application they belong to, field by field.
     *
     * Bigger picture:
     * The rows come in no particular order, so each application collects its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param applicationCves the affected versions of every application
     * @return the CVE entries of each application that has any
     */
    private Map<UUID, List<NvdApplicationCveEntry>> groupCvesByProduct(
            List<NvdApplicationCveProjection> applicationCves) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, STEP_STARTING, "groupCvesByProduct");
        Map<UUID, List<NvdApplicationCveEntry>> cvesByProduct = new HashMap<>();
        // Each affected version joins the list of its application.
        for (NvdApplicationCveProjection applicationCve : applicationCves) {
            List<NvdApplicationCveEntry> productCves = cvesByProduct.get(applicationCve.getProductId());
            // The first affected version of an application starts its list.
            if (productCves == null) {
                productCves = new ArrayList<>();
                cvesByProduct.put(applicationCve.getProductId(), productCves);
            }
            NvdAffectedVersion affectedVersion = new NvdAffectedVersion(applicationCve.getExactVersion(),
                    applicationCve.getVersionStartIncluding(), applicationCve.getVersionStartExcluding(),
                    applicationCve.getVersionEndIncluding(), applicationCve.getVersionEndExcluding());
            productCves.add(new NvdApplicationCveEntry(applicationCve.getCveId(), affectedVersion));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, STEP_FINISHED, "groupCvesByProduct");
        return cvesByProduct;
    }

    /**
     * Purpose:
     * Builds one entry per application, field by field, in the given order.
     *
     * Bigger picture:
     * An application without stored affected versions gets an empty list; whether that means "no CVE" or "not read
     * yet" is told by its import state. A first import that stopped before its first window was marked already
     * stored some versions, so the list is kept as stored and only the flag tells it is incomplete. The import
     * time is passed on as stored, null before the first window.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param products      the applications of the feed
     * @param cvesByProduct the CVE entries of each application that has any
     * @return one entry per application
     */
    private List<NvdApplicationCvesEntry> buildApplicationCvesEntries(List<NvdCpeProduct> products,
            Map<UUID, List<NvdApplicationCveEntry>> cvesByProduct) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, STEP_STARTING, "buildApplicationCvesEntries");
        List<NvdApplicationCvesEntry> entries = new ArrayList<>();
        // Every application gives one entry, with or without CVEs.
        for (NvdCpeProduct product : products) {
            // An import that stopped before the present leaves a time but not a complete list.
            boolean imported = product.getCvesModifiedThrough() != null && product.isCvesImportComplete();
            List<NvdApplicationCveEntry> cves = new ArrayList<>();
            // An application with stored affected versions lists them.
            if (cvesByProduct.containsKey(product.getId())) {
                cves.addAll(cvesByProduct.get(product.getId()));
            }
            entries.add(new NvdApplicationCvesEntry(product.getBundleId(), imported,
                    product.getCvesModifiedThrough(), cves));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, STEP_FINISHED, "buildApplicationCvesEntries");
        return entries;
    }
}
