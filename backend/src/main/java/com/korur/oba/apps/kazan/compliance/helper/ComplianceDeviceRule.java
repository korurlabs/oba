package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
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
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;

/**
 * Purpose:
 * Checks one Mac that Ulak manages against the device rules: FileVault on, firewall on, macOS inside the update
 * window and every baseline profile installed.
 *
 * Bigger picture:
 * The rules state what the device controls of the organization expect of each Mac, and each result is evidence for
 * the controls of the category its key names ({@link ComplianceDeviceRuleKey#getControlCategory()}). The check
 * writes no control outcome: control outcomes stay set by hand, and the results only back them with evidence. The
 * rule is pure, like the other rules of this package: the caller reads the Mac, the baseline and the latest
 * security release, and passes today's business day, so the same inputs always give the same results. The rule
 * parameters come from the organization's effective device baseline, read through
 * {@link com.korur.oba.shrine.device.service.DeviceBaselineQueryService}. A value the Mac never reported gives
 * UNKNOWN, never PASS.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class ComplianceDeviceRule {

    /**
     * Purpose:
     * Checks the Mac against every device rule and gives one result per rule.
     *
     * Bigger picture:
     * FileVault and the firewall are checked whatever the baseline asks the Mac to enforce, so an OWNER who turns
     * enforcement off still sees the Mac fail. The update window comes from the baseline: a Mac behind the latest
     * release of its major version passes until that release is older than the window.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param observation   what the Mac last reported
     * @param baseline      the organization's effective device baseline
     * @param baselineProfileIdentifiers the identifiers of the profiles the baseline installs on every Mac
     * @param latestRelease the latest security release of the Mac's major version, or null when unknown
     * @param today         the current business day
     * @return the results, one per rule in the order of {@link ComplianceDeviceRuleKey}
     */
    public List<ComplianceDeviceRuleResultInternal> checkDevice(ComplianceDeviceObservationInternal observation,
                                                                DeviceBaselineEntry baseline,
                                                                Set<String> baselineProfileIdentifiers,
                                                                ComplianceDeviceSecurityReleaseInternal latestRelease,
                                                                LocalDate today) {
        // FileVault must be on, whatever the baseline asks the Mac to enforce.
        ComplianceDeviceRuleOutcome fileVault = judgeSwitchedOn(observation.fileVaultEnabled());

        // The application firewall must be on, whatever the baseline asks the Mac to enforce.
        ComplianceDeviceRuleOutcome firewall = judgeSwitchedOn(observation.firewallEnabled());

        // Whether the Mac already runs the latest security release of its major version.
        Boolean onLatestRelease = isOnLatestRelease(observation.osVersion(), latestRelease);

        // A Mac behind that release passes while the release is younger than the baseline's update window.
        ComplianceDeviceRuleOutcome osUpdate = judgeUpdate(onLatestRelease, latestRelease,
                baseline.updateDeadlineDays(), today);

        // Every baseline profile must be installed on the Mac.
        ComplianceDeviceRuleOutcome baselineProfiles = judgeBaselineProfiles(baselineProfileIdentifiers,
                observation.installedProfileIdentifiers());

        // One result per rule, in the order of the rule keys.
        return List.of(
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FILEVAULT, fileVault),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FIREWALL, firewall),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.OS_UPDATE, osUpdate),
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
     * Tells whether the Mac's macOS version is at least the latest security release of its major version.
     *
     * Bigger picture:
     * Versions compare number by number, a missing number counting as zero, so 15.2 equals 15.2.0. A release of
     * another major version says nothing about the Mac, and a version in an unknown shape cannot be compared;
     * both give null, which the update rule turns into UNKNOWN.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param osVersion     the Mac's macOS version, or null when not reported
     * @param latestRelease the latest security release of the Mac's major version, or null when unknown
     * @return true when up to date, false when behind, null when the two cannot be compared
     */
    private Boolean isOnLatestRelease(String osVersion, ComplianceDeviceSecurityReleaseInternal latestRelease) {
        // Without the Mac's version or a release there is nothing to compare.
        if (osVersion == null || latestRelease == null || latestRelease.productVersion() == null) {
            return null;
        }
        // A version in another shape cannot be compared number by number.
        if (!ComplianceDeviceRuleConstant.MACOS_VERSION.matcher(osVersion).matches()
                || !ComplianceDeviceRuleConstant.MACOS_VERSION.matcher(latestRelease.productVersion()).matches()) {
            return null;
        }
        String[] installedNumbers = osVersion.split(ComplianceDeviceRuleConstant.MACOS_VERSION_SEPARATOR);
        String[] releaseNumbers = latestRelease.productVersion()
                .split(ComplianceDeviceRuleConstant.MACOS_VERSION_SEPARATOR);
        // A release of another major version says nothing about this Mac.
        if (Integer.parseInt(installedNumbers[0]) != Integer.parseInt(releaseNumbers[0])) {
            return null;
        }
        // The first number that differs decides; a missing number counts as zero.
        for (int position = 1; position < ComplianceDeviceRuleConstant.MACOS_VERSION_PARTS; position++) {
            int installedNumber = 0;
            if (position < installedNumbers.length) {
                installedNumber = Integer.parseInt(installedNumbers[position]);
            }
            int releaseNumber = 0;
            if (position < releaseNumbers.length) {
                releaseNumber = Integer.parseInt(releaseNumbers[position]);
            }
            if (installedNumber != releaseNumber) {
                return installedNumber > releaseNumber;
            }
        }
        return true;
    }

    /**
     * Purpose:
     * Judges whether the Mac's macOS is inside the update window of the baseline.
     *
     * Bigger picture:
     * Apple's release day starts the window, so every Mac gets the same days to update after a release, whenever
     * it last checked in.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param onLatestRelease    whether the Mac runs the latest release, or null when that cannot be told
     * @param latestRelease      the latest security release of the Mac's major version
     * @param updateDeadlineDays the days a Mac may stay behind a release
     * @param today              the current business day
     * @return PASS when up to date or inside the window, FAIL when past it, UNKNOWN when it cannot be told
     */
    private ComplianceDeviceRuleOutcome judgeUpdate(Boolean onLatestRelease,
                                                    ComplianceDeviceSecurityReleaseInternal latestRelease,
                                                    int updateDeadlineDays, LocalDate today) {
        // A version that cannot be compared with the release cannot be judged.
        if (onLatestRelease == null) {
            return ComplianceDeviceRuleOutcome.UNKNOWN;
        }
        if (onLatestRelease) {
            return ComplianceDeviceRuleOutcome.PASS;
        }
        // Without the release day the window cannot be placed.
        if (latestRelease.releaseDate() == null) {
            return ComplianceDeviceRuleOutcome.UNKNOWN;
        }
        // The window ends the given number of days after Apple's release day.
        if (today.isBefore(latestRelease.releaseDate().plusDays(updateDeadlineDays))) {
            return ComplianceDeviceRuleOutcome.PASS;
        }
        return ComplianceDeviceRuleOutcome.FAIL;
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
