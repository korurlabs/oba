package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceWarpProfileConstant;
import com.korur.oba.shrine.device.constant.service.DeviceWarpProfileServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.helper.DeviceBaselineProfileHelper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileInstallRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.service.DeviceProfileService;
import com.korur.oba.shrine.device.service.DeviceWarpProfileService;
import com.korur.oba.shrine.device.validator.DeviceWarpProfileValidator;

/**
 * Purpose:
 * Delivers the Cloudflare WARP profile to a Mac; see {@link DeviceWarpProfileService}.
 *
 * Bigger picture:
 * The team name comes from {@link CloudflareConnectionQueryService}, the content from
 * {@link DeviceBaselineProfileHelper}, and versioning, signing and the install from {@link DeviceProfileService}.
 * Whether the Mac runs the current version is read from its install record, because the profile list names
 * the same identifier for every version. Without a Cloudflare connection the profile is removed again.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class DeviceWarpProfileServiceImpl implements DeviceWarpProfileService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceWarpProfileServiceImpl.class);

    // Reads the team the organization's Macs join.
    private final CloudflareConnectionQueryService cloudflareConnectionQueryService;

    // Tells whether the organization connected Cloudflare, and logs when it did not.
    private final DeviceWarpProfileValidator deviceWarpProfileValidator;

    // Builds the profile content from the team.
    private final DeviceBaselineProfileHelper deviceBaselineProfileHelper;

    // Serialises the saves of the profile and versions, signs, stores and installs it.
    private final DeviceProfileRepository deviceProfileRepository;
    private final DeviceProfileService deviceProfileService;

    // Reads the version the Mac confirmed, and finds and cancels the open WARP commands.
    private final DeviceProfileInstallRepository deviceProfileInstallRepository;
    private final DeviceCommandRepository deviceCommandRepository;

    // Records the start, the decisions and the outcome.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public int deliverWarpProfile(UUID organizationId, UUID deviceId, UUID enrollmentId,
            List<String> installedProfileIdentifiers) {
        // Record what was asked; the team is never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceWarpProfileServiceLogConstant.WARP_PROFILE_DELIVERING, enrollmentId,
                installedProfileIdentifiers.size());
        // The team the organization's Macs join, empty when it has no Cloudflare connection.
        Optional<String> teamName = cloudflareConnectionQueryService.findTeamName(organizationId);
        // Without a connection there is no team to enroll in; the validator logs that at warn.
        boolean cloudflareConnected = deviceWarpProfileValidator.isCloudflareConnected(teamName, deviceId);
        int queuedCommands;
        if (cloudflareConnected) {
            // The profile in its current version, saved from the team; an unchanged team keeps its version.
            DeviceProfile warpProfile = saveWarpProfile(organizationId, teamName.get());
            // The Mac gets it when it lacks it or never confirmed the current version.
            queuedCommands = queueWarpInstallWhenNeeded(organizationId, deviceId, enrollmentId, warpProfile,
                    installedProfileIdentifiers);
        } else {
            // A profile left on the Mac would keep its WARP client in the team the organization disconnected.
            queuedCommands = queueWarpRemovalWhenListed(organizationId, deviceId, enrollmentId,
                    installedProfileIdentifiers);
        }
        // Record the outcome.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.WARP_PROFILE_DELIVERED,
                enrollmentId, queuedCommands);
        return queuedCommands;
    }

    /**
     * Purpose:
     * Builds the WARP profile from the team and stores it under the organization's WARP profile lock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization whose Macs receive the profile
     * @param teamName       the Zero Trust team name of the organization's Cloudflare connection
     * @return the stored profile with its current version
     */
    private DeviceProfile saveWarpProfile(UUID organizationId, String teamName) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_STARTING,
                "saveWarpProfile");
        // Two Macs answering at once would otherwise both insert the first row or raise the same version.
        deviceProfileRepository.lockProfile(String.format(DeviceWarpProfileConstant.PROFILE_LOCK_KEY_FORMAT,
                organizationId, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER));
        // The profile content from the team; the same team builds the same bytes.
        String profilePlist = deviceBaselineProfileHelper.buildWarpProfile(organizationId, teamName);
        // Saving signs and raises the version only when the content changed.
        DeviceProfile storedProfile = deviceProfileService.saveProfile(organizationId,
                DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER, DeviceWarpProfileConstant.WARP_PROFILE_DISPLAY_NAME,
                profilePlist);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_FINISHED,
                "saveWarpProfile");
        return storedProfile;
    }

    /**
     * Purpose:
     * Queues InstallProfile of the WARP profile, without its own push, when the Mac does not list it or never
     * confirmed its current version, and no install of it was sent and is still unanswered.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId              the organization that manages the Mac
     * @param deviceId                    the device ID
     * @param enrollmentId                the Mac's ACTIVE enrollment
     * @param warpProfile                 the stored profile with its current version
     * @param installedProfileIdentifiers the PayloadIdentifiers the Mac reported as installed
     * @return 1 when an install was queued, 0 otherwise
     */
    private int queueWarpInstallWhenNeeded(UUID organizationId, UUID deviceId, UUID enrollmentId,
            DeviceProfile warpProfile, List<String> installedProfileIdentifiers) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_STARTING,
                "queueWarpInstallWhenNeeded");
        // The Mac lists the profile by identifier, and its install record names the version it confirmed.
        boolean profileListed = installedProfileIdentifiers.contains(DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER);
        Optional<DeviceProfileInstall> install = deviceProfileInstallRepository
                .findByDeviceIdAndProfileIdAndOrganizationId(deviceId, warpProfile.getId(), organizationId);
        // The listed identifier is the same for every version; only the Mac's confirmation names the version.
        boolean currentVersionConfirmed = profileListed && install.isPresent()
                && Integer.valueOf(warpProfile.getVersion()).equals(install.get().getInstalledVersion());
        int queuedInstalls = 0;
        if (currentVersionConfirmed) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceWarpProfileServiceLogConstant.WARP_PROFILE_CURRENT, enrollmentId, warpProfile.getVersion());
        } else {
            // A waiting install may carry an older version after a team change, so it is replaced; a sent one stays.
            cancelWaitingWarpInstalls(enrollmentId);
            // A sent install still unanswered reaches the Mac anyway, so a second one would only pile up.
            if (!isWarpCommandOpen(enrollmentId, DeviceCommandRequestType.INSTALL_PROFILE)) {
                deviceProfileService.installProfile(organizationId, deviceId, warpProfile.getId(), false);
                queuedInstalls = 1;
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_FINISHED,
                "queueWarpInstallWhenNeeded");
        return queuedInstalls;
    }

    /**
     * Purpose:
     * Queues RemoveProfile of the WARP profile, without its own push, when the Mac still lists it and no removal
     * of it is open; a waiting install of it is cancelled first, so it cannot bring the profile back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId              the organization that manages the Mac
     * @param deviceId                    the device ID
     * @param enrollmentId                the Mac's ACTIVE enrollment
     * @param installedProfileIdentifiers the PayloadIdentifiers the Mac reported as installed
     * @return 1 when a removal was queued, 0 otherwise
     */
    private int queueWarpRemovalWhenListed(UUID organizationId, UUID deviceId, UUID enrollmentId,
            List<String> installedProfileIdentifiers) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_STARTING,
                "queueWarpRemovalWhenListed");
        // Only a Mac that lists the profile has one to remove, and only a stored profile can be named.
        Optional<DeviceProfile> warpProfile = Optional.empty();
        if (installedProfileIdentifiers.contains(DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER)) {
            warpProfile = deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId,
                    DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER);
        }
        int queuedRemovals = 0;
        // A removal still open reaches the Mac anyway, so a second one would only pile up.
        if (warpProfile.isPresent() && !isWarpCommandOpen(enrollmentId, DeviceCommandRequestType.REMOVE_PROFILE)) {
            cancelWaitingWarpInstalls(enrollmentId);
            deviceProfileService.removeProfile(organizationId, deviceId, warpProfile.get().getId(), false);
            queuedRemovals = 1;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_FINISHED,
                "queueWarpRemovalWhenListed");
        return queuedRemovals;
    }

    // Cancels the WARP installs of the enrollment that are not yet sent.
    private void cancelWaitingWarpInstalls(UUID enrollmentId) {
        int canceled = deviceCommandRepository.cancelWaitingProfileCommands(enrollmentId,
                DeviceCommandRequestType.INSTALL_PROFILE, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER,
                DeviceBaselineConstant.WAITING_COMMAND_STATUSES, DeviceCommandStatus.CANCELED, Instant.now());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceWarpProfileServiceLogConstant.WARP_WAITING_INSTALLS_CANCELED, enrollmentId, canceled);
    }

    // Whether a WARP command of the kind is open on the enrollment, which is logged.
    private boolean isWarpCommandOpen(UUID enrollmentId, DeviceCommandRequestType requestType) {
        boolean commandOpen = deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(
                enrollmentId, requestType, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER,
                DeviceConstant.OPEN_COMMAND_STATUSES);
        if (commandOpen) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceWarpProfileServiceLogConstant.WARP_COMMAND_STILL_OPEN, enrollmentId, requestType);
        }
        return commandOpen;
    }
}
