package com.korur.oba.connect.nvd.service;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.nvd.dto.NvdCveEntry;

/**
 * Stores the CVEs read from NVD and how far each application is imported. Both writes can be
 * repeated with the same input without changing the stored data, so a re-run import or two pods
 * importing at once store every CVE and affected version once.
 */
public interface NvdCveService {

    /**
     * Stores new CVEs, updates the known ones with NVD's current values, and replaces the affected
     * versions of the application for each. A CVE NVD sent in an older state than the stored one is
     * left as it is.
     *
     * @param productId the application the CVEs were read for
     * @param cves      the CVEs NVD sent
     * @return how many CVEs were stored or updated
     */
    int storeCves(UUID productId, List<NvdCveEntry> cves);

    /**
     * Records that the application's CVEs are imported up to the given time, and whether that time is
     * the present of the run, so a reader knows the stored CVEs are complete. An earlier or equal time
     * than the stored one changes nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-24
     * @param productId        the application
     * @param modifiedThrough  the end of the NVD change window just imported
     * @param complete         whether the window ended at the time the run started, so no newer window
     *                         is left to read
     */
    void markProductImported(UUID productId, Instant modifiedThrough, boolean complete);
}
