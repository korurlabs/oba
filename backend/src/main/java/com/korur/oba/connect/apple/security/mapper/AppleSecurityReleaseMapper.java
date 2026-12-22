package com.korur.oba.connect.apple.security.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.security.constant.service.AppleSecurityReleaseServiceLogConstant;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Turns stored security releases into the entries other domains read.
 *
 * Bigger picture:
 * Only the version, its major version, the release day and the notes address leave the domain; the build and the
 * state of the notes import stay inside it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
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
}
