package com.korur.oba.connect.nvd.service;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.connect.nvd.dto.NvdApplicationCvesEntry;

/**
 * Purpose:
 * Read side of the NVD application CVE feed, the only way another domain reaches it.
 *
 * Bigger picture:
 * The feed is public data shared by every organization, so no read takes an organization. Kazan's device check
 * matches the apps installed on each Mac against it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @see com.korur.oba.connect.nvd.service.impl.NvdCveQueryServiceImpl
 */
public interface NvdCveQueryService {

    /**
     * Purpose:
     * Lists every application of the feed with the CVEs NVD lists for it and the versions each affects.
     *
     * Bigger picture:
     * Two queries for the whole feed, whatever its size, so a check of many Macs reads it once. An application
     * whose import has not reached the present is marked not imported, and its list, empty or partial, is not a
     * clean bill. Each entry carries the time its list reaches, because imports that fail later leave it as it was.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return one entry per application (one CPE), in import order
     */
    List<NvdApplicationCvesEntry> listApplicationCves();
}
