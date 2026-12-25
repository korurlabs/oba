package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceInventoryConstant;
import com.korur.oba.shrine.device.constant.DeviceWarpProfileConstant;
import com.korur.oba.shrine.device.constant.helper.DeviceProfileStatusHelperLogConstant;
import com.korur.oba.shrine.device.dto.DeviceProfileStatusEntry;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceProfileInstallStatus;
import com.korur.oba.shrine.device.enums.DeviceProfileState;

/**
 * Purpose:
 * Compares the profiles a Mac listed in its latest ProfileList answer with the device profiles of its
 * organization, so the device page shows which are missing or outdated.
 *
 * Bigger picture:
 * The organization has one set of profiles for every Mac, so each of its profiles is expected on each
 * Mac, except one Ulak asked to remove from that Mac, and the WARP profile while the organization has no
 * Cloudflare connection, because nothing installs it then. The ProfileList tells whether the Mac has the
 * profile at all; only the Mac's acknowledgement of an install, kept on its install record, tells which
 * version it runs, because the listed identifier is the same for every version.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class DeviceProfileStatusHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceProfileStatusHelper.class);

    // An install record in one of these states means Ulak asked to take the profile off the Mac.
    private static final Set<DeviceProfileInstallStatus> REMOVAL_STATUSES = Set.of(
            DeviceProfileInstallStatus.REMOVE_PENDING, DeviceProfileInstallStatus.REMOVED,
            DeviceProfileInstallStatus.REMOVE_FAILED);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Builds where each profile expected on the Mac stands, in the order of the organization's profiles.
     *
     * Bigger picture:
     * Before the Mac's first ProfileList answer every expected profile is NOT_REPORTED, so silence never
     * reads as installed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationProfiles the device profiles of the Mac's organization
     * @param deviceInstalls       the Mac's install records
     * @param profileList          the Mac's PROFILE_LIST inventory; empty before its first answer
     * @param cloudflareConnected  whether the organization has a Cloudflare connection, so WARP is expected
     * @return one entry per expected profile
     */
    public List<DeviceProfileStatusEntry> buildProfileStatuses(List<DeviceProfile> organizationProfiles,
            List<DeviceProfileInstall> deviceInstalls, Optional<DeviceInventory> profileList,
            boolean cloudflareConnected) {
        // Record what is compared, by counts only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusHelperLogConstant.STATUSES_BUILDING,
                organizationProfiles.size(), deviceInstalls.size(), profileList.isPresent());
        // Each profile has at most one install record on the Mac.
        Map<UUID, DeviceProfileInstall> installOfEachProfile = selectInstallOfEachProfile(deviceInstalls);
        // The identifiers the Mac listed in its latest answer.
        Set<String> profilesTheMacLists = selectProfilesTheMacLists(profileList);
        // When that answer was read; none means the Mac never answered.
        Instant reportedAt = selectReportedAt(profileList);
        // Judge every profile expected on the Mac.
        List<DeviceProfileStatusEntry> statuses = buildStatusOfEachExpectedProfile(organizationProfiles,
                installOfEachProfile, profilesTheMacLists, reportedAt, cloudflareConnected);
        // Record how many profiles the Mac is expected to have.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusHelperLogConstant.STATUSES_BUILT,
                statuses.size());
        return statuses;
    }

    /** The Mac's install record of each profile, by profile id. */
    private Map<UUID, DeviceProfileInstall> selectInstallOfEachProfile(List<DeviceProfileInstall> deviceInstalls) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusHelperLogConstant.STEP_STARTING,
                "selectInstallOfEachProfile");
        Map<UUID, DeviceProfileInstall> installOfEachProfile = new HashMap<>();
        // File every record under the profile it tracks.
        for (DeviceProfileInstall install : deviceInstalls) {
            installOfEachProfile.put(install.getProfileId(), install);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusHelperLogConstant.STEP_FINISHED,
                "selectInstallOfEachProfile");
        return installOfEachProfile;
    }

    /** The identifiers of the stored answer; none before the first answer. */
    private Set<String> selectProfilesTheMacLists(Optional<DeviceInventory> profileList) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusHelperLogConstant.STEP_STARTING,
                "selectProfilesTheMacLists");
        Set<String> profilesTheMacLists = new HashSet<>();
        // Only a stored answer holding a list names profiles.
        if (profileList.isPresent() && profileList.get().getData()
                .get(DeviceInventoryConstant.FIELD_PROFILE_IDENTIFIERS) instanceof List<?> listedProfiles) {
            // Keep every listed identifier; the inventory stores nothing else under this name.
            for (Object listedProfile : listedProfiles) {
                // Only text can be an identifier.
                if (listedProfile instanceof String identifier) {
                    profilesTheMacLists.add(identifier);
                }
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusHelperLogConstant.STEP_FINISHED,
                "selectProfilesTheMacLists");
        return profilesTheMacLists;
    }

    /** When the stored answer was read; null before the first answer. */
    private Instant selectReportedAt(Optional<DeviceInventory> profileList) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusHelperLogConstant.STEP_STARTING,
                "selectReportedAt");
        Instant reportedAt = null;
        // A Mac that never answered has no read time.
        if (profileList.isPresent()) {
            reportedAt = profileList.get().getCollectedAt();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusHelperLogConstant.STEP_FINISHED,
                "selectReportedAt");
        return reportedAt;
    }

    /**
     * One entry per profile expected on the Mac, WARP only with a Cloudflare connection: NOT_REPORTED before any
     * answer, MISSING when the answer lacks it, OUTDATED when listed without a confirmed install of its current
     * version, else CURRENT.
     */
    private List<DeviceProfileStatusEntry> buildStatusOfEachExpectedProfile(List<DeviceProfile> organizationProfiles,
            Map<UUID, DeviceProfileInstall> installOfEachProfile, Set<String> profilesTheMacLists,
            Instant reportedAt, boolean cloudflareConnected) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusHelperLogConstant.STEP_STARTING,
                "buildStatusOfEachExpectedProfile");
        List<DeviceProfileStatusEntry> statuses = new ArrayList<>();
        // Judge every profile of the organization, in its order.
        for (DeviceProfile profile : organizationProfiles) {
            DeviceProfileInstall install = installOfEachProfile.get(profile.getId());
            // A profile Ulak asked to take off this Mac is not expected on it.
            if (install != null && REMOVAL_STATUSES.contains(install.getStatus())) {
                continue;
            }
            // Without a Cloudflare connection nothing installs the WARP profile, so no Mac is expected to run it.
            if (!cloudflareConnected
                    && DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER.equals(profile.getIdentifier())) {
                continue;
            }
            DeviceProfileState state;
            // Without an answer nothing is known; then presence on the Mac; then the confirmed version.
            if (reportedAt == null) {
                state = DeviceProfileState.NOT_REPORTED;
            } else if (!profilesTheMacLists.contains(profile.getIdentifier())) {
                state = DeviceProfileState.MISSING;
            } else if (install == null || install.getInstalledVersion() == null
                    || install.getInstalledVersion() != profile.getVersion()) {
                state = DeviceProfileState.OUTDATED;
            } else {
                state = DeviceProfileState.CURRENT;
            }
            statuses.add(DeviceProfileStatusEntry.builder()
                    .profile(profile)
                    .install(install)
                    .state(state)
                    .reportedAt(reportedAt)
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusHelperLogConstant.STEP_FINISHED,
                "buildStatusOfEachExpectedProfile");
        return statuses;
    }
}
