package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDeviceRuleConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceObservationInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceSecurityReleaseInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.util.ComplianceDeviceVersionUtil;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;

/**
 * Purpose:
 * Checks one Mac that Ulak manages against the device rules: FileVault on with its recovery key escrowed in Ulak,
 * firewall on, macOS inside the update
 * window and not below the baseline's minimum, System Integrity Protection and Gatekeeper on, a recent check-in and
 * every baseline profile installed.
 *
 * Bigger picture:
 * Each result is evidence for the controls of the category its key names
 * ({@link ComplianceDeviceRuleKey#getControlCategory()}); the check writes no control outcome, which stays set by
 * hand. The rule is pure: the caller reads the Mac, the baseline (through
 * {@link com.korur.oba.shrine.device.service.DeviceBaselineQueryService}) and Apple's security releases and passes
 * today's business day and the current instant, so the same inputs always give the same results. An unreported value gives UNKNOWN.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
@Component
public class ComplianceDeviceRule {

    /**
     * Purpose:
     * Checks the Mac against every device rule except {@link ComplianceDeviceRuleKey#MACOS_VULNERABILITIES} and
     * {@link ComplianceDeviceRuleKey#APP_VULNERABILITIES}, which {@link ComplianceDeviceVulnerabilityRule} and
     * {@link ComplianceDeviceAppVulnerabilityRule} judge, and gives one result per rule it judges.
     *
     * Bigger picture:
     * FileVault and the firewall are checked whatever the baseline asks the Mac to enforce, so an OWNER who turns
     * enforcement off still sees the Mac fail. The update window comes from the baseline: a Mac behind on its major
     * version passes until the oldest release it misses is older than the window, and a Mac below the baseline's
     * minimum version fails whatever Apple still releases for its major version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-24
     * @param observation   what the Mac last reported
     * @param baseline      the organization's effective device baseline
     * @param baselineProfileIdentifiers the identifiers of the profiles the baseline installs on every Mac
     * @param securityReleases Apple's security releases of any major version, empty when unknown
     * @param today         the current business day
     * @param now           the current instant, taken by the caller from the injected clock
     * @return the results, one per rule but the two vulnerability rules, in the order of
     *         {@link ComplianceDeviceRuleKey}
     */
    public List<ComplianceDeviceRuleResultInternal> checkDevice(ComplianceDeviceObservationInternal observation,
                                                                DeviceBaselineEntry baseline,
                                                                Set<String> baselineProfileIdentifiers,
                                                                List<ComplianceDeviceSecurityReleaseInternal> securityReleases,
                                                                LocalDate today, Instant now) {
        // FileVault must be on, whatever the baseline asks the Mac to enforce.
        ComplianceDeviceRuleOutcome fileVault = judgeSwitchedOn(observation.fileVaultEnabled());

        // The recovery key of an encrypted disk must be escrowed in Ulak, so the organization can unlock the Mac.
        ComplianceDeviceRuleOutcome fileVaultKeyEscrow = judgeKeyEscrow(observation.fileVaultEnabled(),
                observation.fileVaultKeyEscrowed());

        // The application firewall must be on, whatever the baseline asks the Mac to enforce.
        ComplianceDeviceRuleOutcome firewall = judgeSwitchedOn(observation.firewallEnabled());

        // The major version of the Mac's macOS, the version Apple publishes security releases per.
        Integer installedMajor = ComplianceDeviceVersionUtil.findMajorVersion(observation.osVersion());

        // Whether Apple's release list knows the Mac's major version at all.
        boolean majorVersionReleased = isMajorVersionReleased(installedMajor, securityReleases);

        // The oldest release of the Mac's major version it has not installed yet.
        ComplianceDeviceSecurityReleaseInternal oldestMissedRelease = selectOldestMissedRelease(
                observation.osVersion(), installedMajor, securityReleases);

        // A Mac behind passes while that release is younger than the baseline's update window.
        ComplianceDeviceRuleOutcome osUpdate = judgeUpdate(majorVersionReleased, oldestMissedRelease,
                baseline.updateDeadlineDays(), today);

        // macOS must not be below the baseline's minimum version.
        ComplianceDeviceRuleOutcome osMinimum = judgeMinimumVersion(observation.osVersion(),
                baseline.minimumMacosVersion());

        // System Integrity Protection must be on.
        ComplianceDeviceRuleOutcome sip = judgeSwitchedOn(observation.systemIntegrityProtectionEnabled());

        // Gatekeeper must be on.
        ComplianceDeviceRuleOutcome gatekeeper = judgeSwitchedOn(observation.gatekeeperEnabled());

        // The Mac must have checked in recently enough for its report to be current.
        ComplianceDeviceRuleOutcome checkIn = judgeCheckIn(observation.lastCheckInAt(), now);

        // Every baseline profile must be installed on the Mac.
        ComplianceDeviceRuleOutcome baselineProfiles = judgeBaselineProfiles(baselineProfileIdentifiers,
                observation.installedProfileIdentifiers());

        // One result per rule judged here, in the order of the rule keys.
        return List.of(
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FILEVAULT, fileVault),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FILEVAULT_KEY_ESCROW,
                        fileVaultKeyEscrow),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FIREWALL, firewall),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.OS_UPDATE, osUpdate),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.OS_MINIMUM, osMinimum),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.SIP, sip),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.GATEKEEPER, gatekeeper),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.CHECK_IN, checkIn),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.BASELINE_PROFILES, baselineProfiles));
    }

    /**
     * Purpose:
     * Judges a protection that must be switched on.
     *
     * Bigger picture:
     * A protection the Mac did not report is UNKNOWN, so silence never passes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param switchedOn whether the protection is on, or null when not reported
     * @return PASS when on, FAIL when off, UNKNOWN when not reported
     */
    private ComplianceDeviceRuleOutcome judgeSwitchedOn(Boolean switchedOn) {
        // A protection the Mac never reported cannot be judged.
        if (switchedOn == null) {
            return ComplianceDeviceRuleOutcome.UNKNOWN;
        }
        if (switchedOn) {
            return ComplianceDeviceRuleOutcome.PASS;
        }
        return ComplianceDeviceRuleOutcome.FAIL;
    }

    /**
     * Purpose:
     * Judges whether Ulak holds the recovery key of an encrypted disk.
     *
     * Bigger picture:
     * Ulak escrows only a key FileVault creates after the escrow profile is installed, so a Mac encrypted before
     * enrollment fails until it is encrypted again or its user escrows a new key. A Mac with FileVault off has no
     * key to escrow yet; the FileVault rule already fails it, so this rule does not open a second ticket for it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param fileVaultEnabled whether FileVault is on, or null when not reported
     * @param keyEscrowed      whether Ulak holds the Mac's current recovery key
     * @return PASS when the key is escrowed, FAIL when FileVault is on without one, UNKNOWN when FileVault is off
     *         or not reported
     */
    private ComplianceDeviceRuleOutcome judgeKeyEscrow(Boolean fileVaultEnabled, boolean keyEscrowed) {
        // A Mac that never reported FileVault, or has it off, has no recovery key to judge.
        if (fileVaultEnabled == null || !fileVaultEnabled) {
            return ComplianceDeviceRuleOutcome.UNKNOWN;
        }
        if (keyEscrowed) {
            return ComplianceDeviceRuleOutcome.PASS;
        }
        return ComplianceDeviceRuleOutcome.FAIL;
    }

    /**
     * Purpose:
     * Tells whether Apple's release list knows the Mac's major version.
     *
     * Bigger picture:
     * Apple keeps patching older majors, so only a release of the Mac's own major version can judge it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param installedMajor   the major number of the Mac's macOS, or null when unreadable
     * @param securityReleases Apple's security releases of any major version
     * @return true when at least one release of the Mac's major version is known
     */
    private boolean isMajorVersionReleased(Integer installedMajor,
                                           List<ComplianceDeviceSecurityReleaseInternal> securityReleases) {
        // A Mac without a readable version cannot be placed.
        if (installedMajor == null) {
            return false;
        }
        for (ComplianceDeviceSecurityReleaseInternal securityRelease : securityReleases) {
            if (installedMajor.equals(ComplianceDeviceVersionUtil.findMajorVersion(securityRelease.productVersion()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Purpose:
     * Finds the oldest release of the Mac's major version that the Mac has not installed.
     *
     * Bigger picture:
     * Starting the window at the latest release would let a Mac that never updates pass again after every release.
     * The oldest is chosen by version, so a missed release without a release day leaves the window unplaced.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param osVersion        the Mac's macOS version, or null when not reported
     * @param installedMajor   the major number of the Mac's macOS, or null when unreadable
     * @param securityReleases Apple's security releases of any major version
     * @return the oldest missed release, or null when the Mac misses none
     */
    private ComplianceDeviceSecurityReleaseInternal selectOldestMissedRelease(
            String osVersion, Integer installedMajor, List<ComplianceDeviceSecurityReleaseInternal> securityReleases) {
        ComplianceDeviceSecurityReleaseInternal oldestMissedRelease = null;
        for (ComplianceDeviceSecurityReleaseInternal securityRelease : securityReleases) {
            // Only a newer release of the Mac's own major version is missed; an unreadable version compares as null.
            Integer comparison = ComplianceDeviceVersionUtil.compareVersions(securityRelease.productVersion(),
                    osVersion);
            if (comparison == null || comparison <= 0 || !installedMajor.equals(
                    ComplianceDeviceVersionUtil.findMajorVersion(securityRelease.productVersion()))) {
                continue;
            }
            if (oldestMissedRelease == null || ComplianceDeviceVersionUtil.compareVersions(
                    securityRelease.productVersion(), oldestMissedRelease.productVersion()) < 0) {
                oldestMissedRelease = securityRelease;
            }
        }
        return oldestMissedRelease;
    }

    /**
     * Purpose:
     * Judges whether the Mac's macOS is inside the update window of the baseline.
     *
     * Bigger picture:
     * The oldest missed release's day starts the window, so every Mac gets the same days after it falls behind.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     * @param majorVersionReleased whether Apple's release list knows the Mac's major version
     * @param oldestMissedRelease  the oldest release of that major version the Mac misses, or null when none
     * @param updateDeadlineDays   the days a Mac may stay behind a release
     * @param today                the current business day
     * @return PASS when up to date or inside the window, FAIL when past it, UNKNOWN when it cannot be told
     */
    private ComplianceDeviceRuleOutcome judgeUpdate(boolean majorVersionReleased,
                                                    ComplianceDeviceSecurityReleaseInternal oldestMissedRelease,
                                                    int updateDeadlineDays, LocalDate today) {
        // A Mac that cannot be placed against Apple's releases cannot be judged.
        if (!majorVersionReleased) {
            return ComplianceDeviceRuleOutcome.UNKNOWN;
        }
        // A Mac that misses no release is up to date.
        if (oldestMissedRelease == null) {
            return ComplianceDeviceRuleOutcome.PASS;
        }
        // Without the release day the window cannot be placed.
        if (oldestMissedRelease.releaseDate() == null) {
            return ComplianceDeviceRuleOutcome.UNKNOWN;
        }
        // The window ends the given number of days after Apple's release day.
        if (today.isBefore(oldestMissedRelease.releaseDate().plusDays(updateDeadlineDays))) {
            return ComplianceDeviceRuleOutcome.PASS;
        }
        return ComplianceDeviceRuleOutcome.FAIL;
    }

    /**
     * Purpose:
     * Judges whether the Mac's macOS version is at least the baseline's minimum version.
     *
     * Bigger picture:
     * Versions compare number by number, so 14.10 is above 14.9. A Mac on a major version Apple no longer patches
     * gets no release for its major version and is UNKNOWN on the update rule; this rule still fails it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     * @param osVersion      the Mac's macOS version, or null when not reported
     * @param minimumVersion the baseline's minimum macOS version
     * @return PASS when at or above the minimum, FAIL when below, UNKNOWN when the two cannot be compared
     */
    private ComplianceDeviceRuleOutcome judgeMinimumVersion(String osVersion, String minimumVersion) {
        // A missing version or one in another shape cannot be compared number by number.
        Integer comparison = ComplianceDeviceVersionUtil.compareVersions(osVersion, minimumVersion);
        if (comparison == null) {
            return ComplianceDeviceRuleOutcome.UNKNOWN;
        }
        if (comparison >= 0) {
            return ComplianceDeviceRuleOutcome.PASS;
        }
        return ComplianceDeviceRuleOutcome.FAIL;
    }

    /**
     * Purpose:
     * Judges whether the Mac checked in recently enough for its report to describe its current state.
     *
     * Bigger picture:
     * A Mac that stopped checking in may have turned a protection off since its last report, so its other results
     * cannot be trusted. A check-in exactly the maximum age ago still counts.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param lastCheckInAt when the Mac last checked in, or null when it never did
     * @param now           the current instant
     * @return PASS when recent, FAIL when older than the maximum age, UNKNOWN when the Mac never checked in
     */
    private ComplianceDeviceRuleOutcome judgeCheckIn(Instant lastCheckInAt, Instant now) {
        // A Mac that never checked in has no check-in to judge.
        if (lastCheckInAt == null) {
            return ComplianceDeviceRuleOutcome.UNKNOWN;
        }
        // The check-in counts while it is no older than the maximum age.
        if (lastCheckInAt.isBefore(now.minus(ComplianceDeviceRuleConstant.CHECK_IN_MAX_AGE))) {
            return ComplianceDeviceRuleOutcome.FAIL;
        }
        return ComplianceDeviceRuleOutcome.PASS;
    }

    /**
     * Purpose:
     * Judges whether every baseline profile is installed on the Mac.
     *
     * Bigger picture:
     * A baseline that names no profile gives nothing to check, so the rule cannot pass on an empty list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param baselineProfileIdentifiers  the identifiers the baseline requires
     * @param installedProfileIdentifiers the identifiers installed on the Mac, or null when not reported
     * @return PASS when all are installed, FAIL when one is missing, UNKNOWN when it cannot be told
     */
    private ComplianceDeviceRuleOutcome judgeBaselineProfiles(Set<String> baselineProfileIdentifiers,
                                                              Set<String> installedProfileIdentifiers) {
        // A baseline without profiles gives nothing to check.
        if (baselineProfileIdentifiers == null || baselineProfileIdentifiers.isEmpty()) {
            return ComplianceDeviceRuleOutcome.UNKNOWN;
        }
        // A Mac that never reported its profiles cannot be judged.
        if (installedProfileIdentifiers == null) {
            return ComplianceDeviceRuleOutcome.UNKNOWN;
        }
        // One missing baseline profile breaks the rule.
        for (String baselineProfileIdentifier : baselineProfileIdentifiers) {
            if (!installedProfileIdentifiers.contains(baselineProfileIdentifier)) {
                return ComplianceDeviceRuleOutcome.FAIL;
            }
        }
        return ComplianceDeviceRuleOutcome.PASS;
    }
}
