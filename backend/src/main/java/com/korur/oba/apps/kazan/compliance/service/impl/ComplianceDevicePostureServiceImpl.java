package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDevicePostureServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceObservationInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceSecurityReleaseInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceDeviceRule;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDevicePostureService;
import com.korur.oba.apps.kazan.compliance.util.ComplianceDeviceVersionUtil;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.DevicePostureEntry;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceQueryService;

/**
 * Purpose:
 * Implements {@link ComplianceDevicePostureService}: reads the inputs of the device rules once per organization and
 * checks each enrolled Mac with {@link ComplianceDeviceRule}.
 *
 * Bigger picture:
 * The device data, the baseline and Apple's releases belong to other domains and are read only through their query
 * services, each in its own read-only transaction; the service opens none, so it holds no connection while it
 * judges. The baseline does not name its profiles yet, so the baseline profile rule stays UNKNOWN.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
public class ComplianceDevicePostureServiceImpl implements ComplianceDevicePostureService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDevicePostureServiceImpl.class);

    // The baseline installs no profiles yet, so no profile can be required and the rule answers UNKNOWN.
    private static final Set<String> NO_BASELINE_PROFILES = Set.of();

    // Reads the enrolled Macs and what they last reported.
    private final DeviceQueryService deviceQueryService;

    // Reads the organization's effective device baseline.
    private final DeviceBaselineQueryService deviceBaselineQueryService;

    // Reads Apple's security releases of the Macs' major versions.
    private final AppleSecurityReleaseQueryService appleSecurityReleaseQueryService;

    // Judges one Mac against every device rule.
    private final ComplianceDeviceRule deviceRule;

    // Gives the business day of the check's instant.
    private final BusinessCalendar businessCalendar;

    // UTC clock that stamps the check, so check-in age and update window use the same moment.
    private final Clock clock;

    // Records each Mac's outcome counts and every unknown security release.
    private final LoggingService loggingService;

    /**
     * Checks every enrolled Mac of the organization against the device rules.
     *
     * Step 1 - Read the inputs once:
     * The enrolled Macs, the effective baseline and every stored release of the Macs' major versions.
     *
     * Step 2 - Stamp the check:
     * One instant and its business day serve every Mac, so two Macs in the same state get the same results.
     *
     * Step 3 - Judge each Mac:
     * Each Mac gets one result per rule; a Mac whose major version has no known release is logged.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization
     * @return one posture per enrolled Mac, ordered by serial number
     */
    @Override
    public List<ComplianceDevicePostureInternal> checkDevices(UUID organizationId) {
        // Record which organization's Macs are checked.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POSTURE_CHECKING, organizationId);
        // The Macs under management, with what each last reported.
        List<DevicePostureEntry> enrolledMacs = deviceQueryService.listPostureDevices(organizationId);
        // The baseline the organization set, or the defaults when it set none.
        DeviceBaselineEntry baseline = deviceBaselineQueryService.getEffectiveBaseline(organizationId);
        // Every release of the major versions the Macs run, so the oldest one a Mac misses can be found.
        List<ComplianceDeviceSecurityReleaseInternal> securityReleases = readSecurityReleases(enrolledMacs);
        // One moment and its business day for the whole check.
        Instant now = clock.instant();
        LocalDate today = businessCalendar.dayOf(now);
        List<ComplianceDevicePostureInternal> postures = new ArrayList<>();
        // Judge each Mac with the same inputs.
        for (DevicePostureEntry mac : enrolledMacs) {
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(toObservation(mac), baseline,
                    NO_BASELINE_PROFILES, securityReleases, today, now);
            logDeviceOutcome(organizationId, mac, results, securityReleases);
            postures.add(new ComplianceDevicePostureInternal(mac.serialNumber(), results));
        }
        // Record how many Macs were checked.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POSTURE_CHECKED, organizationId, postures.size());
        return postures;
    }

    /**
     * Purpose:
     * Reads every stored security release of the major versions the Macs run.
     *
     * Bigger picture:
     * One read for the whole organization; a Mac without a readable version adds no major version and its update
     * rule is UNKNOWN.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param enrolledMacs the Macs under management
     * @return the releases as the device rule reads them
     */
    private List<ComplianceDeviceSecurityReleaseInternal> readSecurityReleases(List<DevicePostureEntry> enrolledMacs) {
        Set<Integer> majorVersions = new HashSet<>();
        for (DevicePostureEntry mac : enrolledMacs) {
            Integer majorVersion = ComplianceDeviceVersionUtil.findMajorVersion(mac.osVersion());
            if (majorVersion != null) {
                majorVersions.add(majorVersion);
            }
        }
        List<AppleSecurityReleaseEntry> releases =
                appleSecurityReleaseQueryService.listReleasesOfMajorVersions(majorVersions);
        List<ComplianceDeviceSecurityReleaseInternal> securityReleases = new ArrayList<>();
        for (AppleSecurityReleaseEntry release : releases) {
            securityReleases.add(new ComplianceDeviceSecurityReleaseInternal(release.productVersion(),
                    release.releaseDate()));
        }
        return securityReleases;
    }

    /**
     * Purpose:
     * Describes what the Mac reported in the shape the device rule reads.
     *
     * Bigger picture:
     * A value the Mac did not report stays null, so its rule answers UNKNOWN.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param mac the Mac
     * @return its observation
     */
    private static ComplianceDeviceObservationInternal toObservation(DevicePostureEntry mac) {
        return new ComplianceDeviceObservationInternal(mac.fileVaultEnabled(), mac.firewallEnabled(),
                mac.osVersion(), mac.installedProfileIdentifiers(), mac.systemIntegrityProtectionEnabled(),
                mac.gatekeeperEnabled(), mac.lastCheckInAt());
    }

    /**
     * Purpose:
     * Logs how the Mac did, and warns when no security release of its major version is known.
     *
     * Bigger picture:
     * An unknown release leaves the update rule UNKNOWN for the Mac, which an admin should be able to explain from
     * the log, for example a release import that has not run yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId   the organization
     * @param mac              the Mac
     * @param results          its results
     * @param securityReleases the releases read for the organization
     */
    private void logDeviceOutcome(UUID organizationId, DevicePostureEntry mac,
                                  List<ComplianceDeviceRuleResultInternal> results,
                                  List<ComplianceDeviceSecurityReleaseInternal> securityReleases) {
        if (!hasReleaseOfMajorVersion(mac.osVersion(), securityReleases)) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SECURITY_RELEASE_UNKNOWN, organizationId,
                    mac.serialNumber(), mac.osVersion());
        }
        int failed = 0;
        int unknown = 0;
        for (ComplianceDeviceRuleResultInternal result : results) {
            if (result.outcome() == ComplianceDeviceRuleOutcome.FAIL) {
                failed++;
            } else if (result.outcome() == ComplianceDeviceRuleOutcome.UNKNOWN) {
                unknown++;
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DEVICE_CHECKED, organizationId, mac.serialNumber(), failed,
                unknown);
    }

    /**
     * Purpose:
     * Tells whether a release of the Mac's major version is known.
     *
     * Bigger picture:
     * Only a release of the Mac's own major version can judge its update state.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param osVersion        the Mac's macOS version, or null when not reported
     * @param securityReleases the releases read for the organization
     * @return true when at least one release of that major version is known
     */
    private static boolean hasReleaseOfMajorVersion(String osVersion,
                                                    List<ComplianceDeviceSecurityReleaseInternal> securityReleases) {
        Integer majorVersion = ComplianceDeviceVersionUtil.findMajorVersion(osVersion);
        if (majorVersion == null) {
            return false;
        }
        for (ComplianceDeviceSecurityReleaseInternal release : securityReleases) {
            if (majorVersion.equals(ComplianceDeviceVersionUtil.findMajorVersion(release.productVersion()))) {
                return true;
            }
        }
        return false;
    }
}
