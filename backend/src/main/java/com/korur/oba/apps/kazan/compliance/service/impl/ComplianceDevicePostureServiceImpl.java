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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDevicePostureServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceDeviceRuleConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceAppCveInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceAppCvesInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFixedCvesInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceInstalledAppInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceObservationInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceSecurityReleaseInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceDeviceAppVulnerabilityRule;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceDeviceRule;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceDeviceVulnerabilityRule;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDevicePostureEvidenceService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDevicePostureService;
import com.korur.oba.apps.kazan.compliance.util.ComplianceDeviceVersionUtil;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseFixedCvesEntry;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseQueryService;
import com.korur.oba.connect.nvd.dto.NvdApplicationCveEntry;
import com.korur.oba.connect.nvd.dto.NvdApplicationCvesEntry;
import com.korur.oba.connect.nvd.service.NvdCveQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppEntry;
import com.korur.oba.shrine.device.dto.DevicePostureEntry;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceInstalledAppQueryService;
import com.korur.oba.shrine.device.service.DeviceQueryService;

/**
 * Purpose:
 * Implements {@link ComplianceDevicePostureService}: reads the inputs of the device rules once per organization and
 * checks each enrolled Mac with {@link ComplianceDeviceRule}, {@link ComplianceDeviceVulnerabilityRule} and
 * {@link ComplianceDeviceAppVulnerabilityRule}.
 *
 * Bigger picture:
 * The device data, the installed apps, the baseline, Apple's releases and the NVD app CVE feed belong to other
 * domains and are read only through their query services, each in its own read-only transaction; the service opens
 * none, so it holds no connection while it judges. The baseline does not name its profiles yet, so the baseline
 * profile rule stays UNKNOWN. Each check is recorded as evidence on the DEVICES controls before the failed rules are
 * reported. The failed rules are reported last, through a service that runs each report in a transaction of its own,
 * so a refused report never undoes what the check stored.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class ComplianceDevicePostureServiceImpl implements ComplianceDevicePostureService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDevicePostureServiceImpl.class);

    // Reads the enrolled Macs and what they last reported.
    private final DeviceQueryService deviceQueryService;

    // Reads the organization's effective device baseline.
    private final DeviceBaselineQueryService deviceBaselineQueryService;

    // Reads Apple's security releases of the Macs' major versions.
    private final AppleSecurityReleaseQueryService appleSecurityReleaseQueryService;

    // Reads the versions of the apps the CVE feed covers on every Mac.
    private final DeviceInstalledAppQueryService deviceInstalledAppQueryService;

    // Reads the CVEs NVD lists for the apps of the feed.
    private final NvdCveQueryService nvdCveQueryService;

    // Judges one Mac against every device rule but the two vulnerability rules.
    private final ComplianceDeviceRule deviceRule;

    // Judges one Mac's macOS against the CVEs Apple's releases of its major version fix.
    private final ComplianceDeviceVulnerabilityRule deviceVulnerabilityRule;

    // Judges one Mac's installed apps against the CVEs the feed lists for them.
    private final ComplianceDeviceAppVulnerabilityRule deviceAppVulnerabilityRule;

    // Records each Mac's check as a snapshot and its evidence on the DEVICES controls.
    private final ComplianceDevicePostureEvidenceService devicePostureEvidenceService;

    // Opens an incident ticket for every rule a Mac fails.
    private final ComplianceDeviceFindingService deviceFindingService;

    // Gives the business day of the check's instant.
    private final BusinessCalendar businessCalendar;

    // UTC clock that stamps the check, so check-in age and update window use the same moment.
    private final Clock clock;

    // Records each Mac's outcome counts and every unknown security release.
    private final LoggingService loggingService;

    /**
     * Checks every enrolled Mac of the organization against the device rules.
     *
     * Step 1 - Stamp the check:
     * One instant and its business day serve every Mac, so two Macs in the same state get the same results, and
     * the age of every app's CVE list is measured from it.
     *
     * Step 2 - Read the inputs once:
     * The enrolled Macs, the effective baseline, every stored release of the Macs' major versions with the CVEs
     * each fixes, the CVEs of every app of the feed, and the versions of those apps on every Mac.
     *
     * Step 3 - Judge each Mac:
     * Each Mac gets one result per rule, the two vulnerability rules last; a Mac whose major version was read but
     * has no known release is logged.
     *
     * Step 4 - Record the evidence:
     * Each Mac's check is stored as a snapshot and cited by DEVICE_POSTURE evidence on every DEVICES control, before
     * any ticket is opened, so a refused report never costs the evidence.
     *
     * Step 5 - Report the findings:
     * Each failed rule opens a P1 ticket, one open ticket per rule and Mac, and each rule a Mac passes again closes its
     * open ticket; a refused report or a failed close is logged and changes no result.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-24
     * @param organizationId the organization
     * @return one posture per enrolled Mac, ordered by serial number
     */
    @Override
    public List<ComplianceDevicePostureInternal> checkDevices(UUID organizationId) {
        // Record which organization's Macs are checked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, POSTURE_CHECKING, organizationId);
        // One moment and its business day for the whole check.
        Instant now = clock.instant();
        LocalDate today = businessCalendar.dayOf(now);
        // The Macs under management, with what each last reported.
        List<DevicePostureEntry> enrolledMacs = deviceQueryService.listPostureDevices(organizationId);
        // The baseline the organization set, or the defaults when it set none.
        DeviceBaselineEntry baseline = deviceBaselineQueryService.getEffectiveBaseline(organizationId);
        // The major versions the Macs run, the versions Apple publishes security releases per.
        Set<Integer> macMajorVersions = selectMacMajorVersions(enrolledMacs);
        // Every release of the major versions the Macs run, so the oldest one a Mac misses can be found.
        List<ComplianceDeviceSecurityReleaseInternal> securityReleases = findSecurityReleases(macMajorVersions);
        // The CVEs each of those releases fixes, so a Mac below a release is told which ones it still carries.
        List<ComplianceDeviceFixedCvesInternal> fixedCves = findFixedCves(macMajorVersions);
        // The major versions with a known release; a Mac on any other version cannot have its update state judged.
        Set<Integer> majorVersionsWithKnownReleases = selectMajorVersionsWithKnownReleases(securityReleases);
        // The CVEs of every app of the feed, by bundle id, so each Mac's apps are matched without another read.
        Map<String, ComplianceDeviceAppCvesInternal> appCves = findAppCves(now);
        // The Macs that ever listed their apps; any other Mac has told nothing about its versions.
        Set<UUID> macsWithAppList = deviceInstalledAppQueryService.listDevicesWithInstalledApps(organizationId);
        // The versions of the feed's apps on every Mac, in one read for the organization.
        List<DeviceInstalledAppEntry> appVersions =
                deviceInstalledAppQueryService.listInstalledAppVersions(organizationId, appCves.keySet());
        // Each Mac's feed apps, an empty list for a Mac that listed none of them and no entry for one never listed.
        Map<UUID, List<ComplianceDeviceInstalledAppInternal>> installedAppsPerMac =
                buildInstalledAppsPerMac(macsWithAppList, appVersions);
        // Judge each Mac with the same inputs and record how it did.
        List<ComplianceDevicePostureInternal> postures = buildPostureForEachMac(organizationId, enrolledMacs, baseline,
                securityReleases, fixedCves, majorVersionsWithKnownReleases, appCves, installedAppsPerMac, today, now);
        // Keep each check as evidence on the controls that state the device policy.
        devicePostureEvidenceService.recordPostures(organizationId, postures);
        // Open a ticket for every rule a Mac fails, so someone fixes the Mac.
        deviceFindingService.reportFailedRules(organizationId, postures);
        // Close the ticket of every rule a Mac passes again, since the Mac was fixed.
        deviceFindingService.closePassedRules(organizationId, postures);
        // Record how many Macs were checked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, POSTURE_CHECKED, organizationId, postures.size());
        return postures;
    }

    /**
     * Purpose:
     * Selects the major versions the Macs run.
     *
     * Bigger picture:
     * A Mac without a readable version adds no major version, so its update and vulnerability rules are UNKNOWN.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param enrolledMacs the Macs under management
     * @return the major versions, each once
     */
    private Set<Integer> selectMacMajorVersions(List<DevicePostureEntry> enrolledMacs) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "selectMacMajorVersions");
        Set<Integer> majorVersions = new HashSet<>();
        // Each Mac that reported a readable version adds its major version once.
        for (DevicePostureEntry mac : enrolledMacs) {
            Integer majorVersion = ComplianceDeviceVersionUtil.findMajorVersion(mac.osVersion());
            // An unreadable version names no major version.
            if (majorVersion != null) {
                majorVersions.add(majorVersion);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "selectMacMajorVersions");
        return majorVersions;
    }

    /**
     * Purpose:
     * Finds every stored security release of the major versions the Macs run.
     *
     * Bigger picture:
     * One read for the whole organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-24
     * @param majorVersions the major versions the Macs run
     * @return the releases as the device rule reads them
     */
    private List<ComplianceDeviceSecurityReleaseInternal> findSecurityReleases(Set<Integer> majorVersions) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "findSecurityReleases");
        // Every stored release of those major versions, read once for the whole organization.
        List<AppleSecurityReleaseEntry> releases =
                appleSecurityReleaseQueryService.listReleasesOfMajorVersions(majorVersions);
        List<ComplianceDeviceSecurityReleaseInternal> securityReleases = new ArrayList<>();
        // Keep only the version and the release day, which is all the update rule reads.
        for (AppleSecurityReleaseEntry release : releases) {
            securityReleases.add(new ComplianceDeviceSecurityReleaseInternal(release.productVersion(),
                    release.releaseDate()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "findSecurityReleases");
        return securityReleases;
    }

    /**
     * Purpose:
     * Finds the CVEs each stored security release of the Macs' major versions fixes.
     *
     * Bigger picture:
     * One read for the whole organization; a release whose notes are still to be read keeps that fact, so the
     * vulnerability rule does not count it as fixing nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param majorVersions the major versions the Macs run
     * @return the releases with their CVEs as the vulnerability rule reads them
     */
    private List<ComplianceDeviceFixedCvesInternal> findFixedCves(Set<Integer> majorVersions) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "findFixedCves");
        // The CVEs of every stored release of those major versions, read once for the whole organization.
        List<AppleSecurityReleaseFixedCvesEntry> releases =
                appleSecurityReleaseQueryService.listFixedCvesOfMajorVersions(majorVersions);
        List<ComplianceDeviceFixedCvesInternal> fixedCves = new ArrayList<>();
        // Keep the version, whether its notes were read and the CVEs, which is all the vulnerability rule reads.
        for (AppleSecurityReleaseFixedCvesEntry release : releases) {
            fixedCves.add(new ComplianceDeviceFixedCvesInternal(release.productVersion(), release.notesRead(),
                    release.cveIds()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "findFixedCves");
        return fixedCves;
    }

    /**
     * Purpose:
     * Finds the CVEs of every app of the feed, grouped by bundle id.
     *
     * Bigger picture:
     * One read for the whole organization. An app the feed files under several names gets the CVEs of all of them
     * and counts as current only when the import of every name reached the present and its newest stored window
     * ended at most {@link ComplianceDeviceRuleConstant#APP_CVES_MAX_AGE} before the check. An import that fails
     * records nothing, so without the age an old list would keep passing Macs; a partial or old list never does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param now the instant of the check
     * @return the CVEs of each app, by bundle id
     */
    private Map<String, ComplianceDeviceAppCvesInternal> findAppCves(Instant now) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "findAppCves");
        // A list whose newest window ended before this instant is too old to clear a Mac.
        Instant currentFrom = now.minus(ComplianceDeviceRuleConstant.APP_CVES_MAX_AGE);
        // Every app of the feed with its CVEs, read once for the whole organization.
        List<NvdApplicationCvesEntry> applications = nvdCveQueryService.listApplicationCves();
        Map<String, ComplianceDeviceAppCvesInternal> appCves = new HashMap<>();
        // Each name of an app adds its CVEs to the app's bundle id.
        for (NvdApplicationCvesEntry application : applications) {
            ComplianceDeviceAppCvesInternal known = appCves.get(application.bundleId());
            List<ComplianceDeviceAppCveInternal> cves = new ArrayList<>();
            // A name is current once its import reached the present and its newest window is recent enough.
            boolean current = application.imported() && application.importedThrough() != null
                    && !application.importedThrough().isBefore(currentFrom);
            // A second name of the same app keeps the first name's CVEs and counts only if both are current.
            if (known != null) {
                cves.addAll(known.cves());
                current = current && known.current();
            }
            // Keep the CVE id and the bounds, which is all the app vulnerability rule reads.
            for (NvdApplicationCveEntry cve : application.cves()) {
                cves.add(new ComplianceDeviceAppCveInternal(cve.cveId(), cve.affectedVersion().exactVersion(),
                        cve.affectedVersion().versionStartIncluding(), cve.affectedVersion().versionStartExcluding(),
                        cve.affectedVersion().versionEndIncluding(), cve.affectedVersion().versionEndExcluding()));
            }
            appCves.put(application.bundleId(), new ComplianceDeviceAppCvesInternal(current, cves));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "findAppCves");
        return appCves;
    }

    /**
     * Purpose:
     * Builds the list of feed apps of each Mac.
     *
     * Bigger picture:
     * A Mac that listed its apps but none the feed covers gets an empty list and can pass; a Mac that never listed
     * its apps gets no entry, so the app vulnerability rule leaves it UNKNOWN.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param macsWithAppList the Macs that ever listed their apps
     * @param appVersions     the feed's apps on the organization's Macs
     * @return the feed apps of each Mac that ever listed its apps
     */
    private Map<UUID, List<ComplianceDeviceInstalledAppInternal>> buildInstalledAppsPerMac(
            Set<UUID> macsWithAppList, List<DeviceInstalledAppEntry> appVersions) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "buildInstalledAppsPerMac");
        Map<UUID, List<ComplianceDeviceInstalledAppInternal>> installedAppsPerMac = new HashMap<>();
        // Every Mac that listed its apps starts with no feed app.
        for (UUID macWithAppList : macsWithAppList) {
            installedAppsPerMac.put(macWithAppList, new ArrayList<>());
        }
        // Each feed app joins the list of the Mac that listed it.
        for (DeviceInstalledAppEntry appVersion : appVersions) {
            List<ComplianceDeviceInstalledAppInternal> macApps = installedAppsPerMac.get(appVersion.deviceId());
            // An app read for a Mac outside the listing Macs still means that Mac listed its apps.
            if (macApps == null) {
                macApps = new ArrayList<>();
                installedAppsPerMac.put(appVersion.deviceId(), macApps);
            }
            macApps.add(new ComplianceDeviceInstalledAppInternal(appVersion.bundleId(), appVersion.version()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "buildInstalledAppsPerMac");
        return installedAppsPerMac;
    }

    /**
     * Purpose:
     * Selects the major versions that have at least one known security release.
     *
     * Bigger picture:
     * Only a release of the Mac's own major version can judge its update state, so a Mac whose major version was
     * read but lies outside this set is warned about.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param securityReleases the releases read for the organization
     * @return the major versions with a known release
     */
    private static Set<Integer> selectMajorVersionsWithKnownReleases(
            List<ComplianceDeviceSecurityReleaseInternal> securityReleases) {
        Set<Integer> majorVersions = new HashSet<>();
        // A release whose version cannot be read names no major version.
        for (ComplianceDeviceSecurityReleaseInternal release : securityReleases) {
            Integer majorVersion = ComplianceDeviceVersionUtil.findMajorVersion(release.productVersion());
            if (majorVersion != null) {
                majorVersions.add(majorVersion);
            }
        }
        return majorVersions;
    }

    /**
     * Purpose:
     * Checks each Mac against every device rule and logs how it did.
     *
     * Bigger picture:
     * A value the Mac did not report stays null, so its rule answers UNKNOWN. A Mac whose major version was read
     * but has no known release is warned about, so an admin can explain its UNKNOWN update rule from the log, for
     * example a release import that has not run yet. A Mac without a readable version has not sent its inventory;
     * no release is missing, so it gets no warning and its UNKNOWN shows in its per-Mac line.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-24
     * @param organizationId                 the organization
     * @param enrolledMacs                   the Macs under management
     * @param baseline                       the effective baseline
     * @param securityReleases               the releases read for the organization
     * @param fixedCves                      the CVEs each of those releases fixes
     * @param majorVersionsWithKnownReleases the major versions with at least one known release
     * @param appCves                        the CVEs of each app of the feed, by bundle id
     * @param installedAppsPerMac            the feed apps of each Mac that ever listed its apps
     * @param today                          the business day of the check
     * @param now                            the instant of the check
     * @return one posture per Mac, in the order of the Macs
     */
    private List<ComplianceDevicePostureInternal> buildPostureForEachMac(
            UUID organizationId, List<DevicePostureEntry> enrolledMacs, DeviceBaselineEntry baseline,
            List<ComplianceDeviceSecurityReleaseInternal> securityReleases,
            List<ComplianceDeviceFixedCvesInternal> fixedCves, Set<Integer> majorVersionsWithKnownReleases,
            Map<String, ComplianceDeviceAppCvesInternal> appCves,
            Map<UUID, List<ComplianceDeviceInstalledAppInternal>> installedAppsPerMac, LocalDate today, Instant now) {
        List<ComplianceDevicePostureInternal> postures = new ArrayList<>();
        // Every Mac is judged with the same inputs.
        for (DevicePostureEntry mac : enrolledMacs) {
            Integer majorVersion = ComplianceDeviceVersionUtil.findMajorVersion(mac.osVersion());
            // A read major version without a known release means the release data is missing, not the Mac's.
            if (majorVersion != null && !majorVersionsWithKnownReleases.contains(majorVersion)) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SECURITY_RELEASE_UNKNOWN, organizationId,
                        mac.deviceId(), mac.osVersion());
            }
            ComplianceDeviceObservationInternal observation = new ComplianceDeviceObservationInternal(
                    mac.fileVaultEnabled(), mac.firewallEnabled(), mac.osVersion(), mac.installedProfileIdentifiers(),
                    mac.systemIntegrityProtectionEnabled(), mac.gatekeeperEnabled(), mac.lastCheckInAt(),
                    mac.fileVaultKeyEscrowed());
            List<ComplianceDeviceRuleResultInternal> results = new ArrayList<>(deviceRule.checkDevice(observation,
                    baseline, DeviceConstant.BASELINE_PROFILE_IDENTIFIERS, securityReleases, today, now));
            // The two vulnerability rules come last, in the order of the rule keys.
            results.add(deviceVulnerabilityRule.checkVulnerabilities(mac.osVersion(), fixedCves));
            results.add(deviceAppVulnerabilityRule.checkAppVulnerabilities(installedAppsPerMac.get(mac.deviceId()),
                    appCves));
            int failed = 0;
            int unknown = 0;
            // Count the rules the Mac failed and the ones that could not be judged.
            for (ComplianceDeviceRuleResultInternal result : results) {
                if (result.outcome() == ComplianceDeviceRuleOutcome.FAIL) {
                    failed++;
                } else if (result.outcome() == ComplianceDeviceRuleOutcome.UNKNOWN) {
                    unknown++;
                }
            }
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DEVICE_CHECKED, organizationId, mac.deviceId(), failed,
                    unknown);
            postures.add(ComplianceDevicePostureInternal.builder()
                    .deviceId(mac.deviceId())
                    .serialNumber(mac.serialNumber())
                    .results(results)
                    .observation(observation)
                    .baseline(baseline)
                    .checkedAt(now)
                    .build());
        }
        return postures;
    }
}
