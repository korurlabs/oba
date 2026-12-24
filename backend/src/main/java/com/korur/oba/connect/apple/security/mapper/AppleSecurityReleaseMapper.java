package com.korur.oba.connect.apple.security.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.security.constant.service.AppleSecurityReleaseQueryServiceLogConstant;
import com.korur.oba.connect.apple.security.constant.service.AppleSecurityReleaseServiceLogConstant;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseFixedCvesEntry;
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.connect.apple.security.entity.AppleSecurityReleaseCve;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Turns stored security releases into the entries other domains read.
 *
 * Bigger picture:
 * Only the version, its major version, the release day, the notes address and the CVEs a release fixes leave the
 * domain; the build stays inside it, and the state of the notes import leaves only as whether the notes were read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class AppleSecurityReleaseMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleSecurityReleaseMapper.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Builds one entry per stored release, field by field.
     *
     * Bigger picture:
     * The entry is the same record the import reads from Apple's page, so readers see one shape of a release.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param releases the stored releases, in the order to keep
     * @return one entry per release, in the same order
     */
    public List<AppleSecurityReleaseEntry> toEntries(List<AppleSecurityRelease> releases) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleSecurityReleaseServiceLogConstant.MAPPING_ENTRIES,
                releases.size());

        // One entry per stored release, in the order given
        List<AppleSecurityReleaseEntry> entries = buildEntries(releases);

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleSecurityReleaseServiceLogConstant.ENTRIES_MAPPED,
                entries.size());
        return entries;
    }

    /** Builds one entry per release, field by field, in the given order. */
    private List<AppleSecurityReleaseEntry> buildEntries(List<AppleSecurityRelease> releases) {
        List<AppleSecurityReleaseEntry> entries = new ArrayList<>();
        for (AppleSecurityRelease release : releases) {
            entries.add(new AppleSecurityReleaseEntry(release.getProductVersion(), release.getMajorVersion(),
                    release.getReleaseDate(), release.getAdvisoryUrl()));
        }
        return entries;
    }

    /**
     * Purpose:
     * Builds one entry per stored release with the CVEs it fixes.
     *
     * Bigger picture:
     * A release whose security notes are not read yet, because Apple has not linked them or the import has not read
     * them, gives an empty list marked unread, so a Mac below it is not judged by CVEs nobody has read yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param releases the stored releases, in the order to keep
     * @param cves     the stored CVEs of those releases, in any order
     * @return one entry per release, in the same order, each with its CVEs sorted
     */
    public List<AppleSecurityReleaseFixedCvesEntry> toFixedCvesEntries(List<AppleSecurityRelease> releases,
                                                                       List<AppleSecurityReleaseCve> cves) {
        // Record how many releases are mapped.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                AppleSecurityReleaseQueryServiceLogConstant.FIXED_CVES_MAPPING,
                releases.size());
        // Put each CVE under the release that fixes it, sorted and without repeats.
        Map<UUID, Set<String>> cvesByRelease = groupCvesByRelease(cves);
        // One entry per release, in the order given, with its CVEs and whether its notes were read.
        List<AppleSecurityReleaseFixedCvesEntry> entries = buildFixedCvesEntries(releases, cvesByRelease);
        // Record how many entries were built.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                AppleSecurityReleaseQueryServiceLogConstant.FIXED_CVES_MAPPED,
                entries.size());
        return entries;
    }

    /**
     * Purpose:
     * Groups the CVEs by the release that fixes them.
     *
     * Bigger picture:
     * A sorted set per release, so the same notes always list the same CVEs in the same order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param cves the stored CVEs, in any order
     * @return the sorted CVE ids of each release that has any
     */
    private Map<UUID, Set<String>> groupCvesByRelease(List<AppleSecurityReleaseCve> cves) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleSecurityReleaseQueryServiceLogConstant.STEP_STARTING,
                "groupCvesByRelease");
        Map<UUID, Set<String>> cvesByRelease = new HashMap<>();
        // Each CVE joins the set of its release; the first CVE of a release starts the set.
        for (AppleSecurityReleaseCve cve : cves) {
            Set<String> releaseCves = cvesByRelease.get(cve.getReleaseId());
            // The first CVE of a release starts its set.
            if (releaseCves == null) {
                releaseCves = new TreeSet<>();
                cvesByRelease.put(cve.getReleaseId(), releaseCves);
            }
            releaseCves.add(cve.getCveId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleSecurityReleaseQueryServiceLogConstant.STEP_FINISHED,
                "groupCvesByRelease");
        return cvesByRelease;
    }

    /**
     * Purpose:
     * Builds one fixed-CVEs entry per release, field by field, in the given order.
     *
     * Bigger picture:
     * The notes count as read once the import stored the release's CVEs, even when the notes list none; a release
     * without a notes link is not read, since Apple links the notes some days after a release ships.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param releases      the stored releases, in the order to keep
     * @param cvesByRelease the sorted CVE ids of each release that has any
     * @return one entry per release
     */
    private List<AppleSecurityReleaseFixedCvesEntry> buildFixedCvesEntries(List<AppleSecurityRelease> releases,
                                                                          Map<UUID, Set<String>> cvesByRelease) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleSecurityReleaseQueryServiceLogConstant.STEP_STARTING,
                "buildFixedCvesEntries");
        List<AppleSecurityReleaseFixedCvesEntry> entries = new ArrayList<>();
        // Every release gives one entry, with or without CVEs.
        for (AppleSecurityRelease release : releases) {
            boolean notesRead = release.getCvesImportedAt() != null;
            List<String> cveIds = new ArrayList<>();
            // A release with stored CVEs lists them in their sorted order.
            if (cvesByRelease.containsKey(release.getId())) {
                cveIds.addAll(cvesByRelease.get(release.getId()));
            }
            entries.add(new AppleSecurityReleaseFixedCvesEntry(release.getProductVersion(), notesRead, cveIds));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleSecurityReleaseQueryServiceLogConstant.STEP_FINISHED,
                "buildFixedCvesEntries");
        return entries;
    }
}
