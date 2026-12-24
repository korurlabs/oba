package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceWarpProfileConstant;
import com.korur.oba.shrine.device.constant.service.DeviceWarpProfileServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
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
 * the same identifier for every version.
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

    // Reads the version the Mac confirmed and whether an install is still open.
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
        // The team the organization's Macs join, empty when it never connected Cloudflare.
        Optional<String> teamName = cloudflareConnectionQueryService.findTeamName(organizationId);
        // Without a connection there is no team to enroll in; the validator logs that at warn.
        boolean cloudflareConnected = deviceWarpProfileValidator.isCloudflareConnected(teamName, deviceId);
        // The profile in its current version, saved from the team; an unchanged team keeps its version.
        Optional<DeviceProfile> warpProfile = saveWarpProfileWhenConnected(organizationId, teamName,
                cloudflareConnected);
        // The Mac needs the profile when it lacks it or never confirmed the current version.
        boolean installNeeded = isWarpInstallNeeded(organizationId, deviceId, enrollmentId, warpProfile,
                installedProfileIdentifiers);
        // Queue the install; the Mac fetches it in this command session.
        int queuedInstalls = queueWarpInstallWhenNeeded(organizationId, deviceId, warpProfile, installNeeded);
        // Record the outcome.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.WARP_PROFILE_DELIVERED,
                enrollmentId, queuedInstalls);
        return queuedInstalls;
    }

    /**
     * Purpose:
     * Builds the WARP profile from the team and stores it under the organization's WARP profile lock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId      the organization whose Macs receive the profile
     * @param teamName            the Zero Trust team name of the organization's Cloudflare connection
     * @param cloudflareConnected whether the organization has a Cloudflare connection
     * @return the stored profile with its current version; empty without a connection
     */
    private Optional<DeviceProfile> saveWarpProfileWhenConnected(UUID organizationId, Optional<String> teamName,
            boolean cloudflareConnected) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_STARTING,
                "saveWarpProfileWhenConnected");
        // Without a connection no profile is built, so a Mac never gets a WARP profile without a team.
        if (!cloudflareConnected) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_FINISHED,
                    "saveWarpProfileWhenConnected");
            return Optional.empty();
        }
        // Two Macs answering at once would otherwise both insert the first row or raise the same version.
        deviceProfileRepository.lockProfile(String.format(DeviceWarpProfileConstant.PROFILE_LOCK_KEY_FORMAT,
                organizationId, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER));
        // The profile content from the team; the same team builds the same bytes.
        String profilePlist = deviceBaselineProfileHelper.buildWarpProfile(organizationId, teamName.get());
        // Saving signs and raises the version only when the content changed.
        DeviceProfile storedProfile = deviceProfileService.saveProfile(organizationId,
                DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER, DeviceWarpProfileConstant.WARP_PROFILE_DISPLAY_NAME,
                profilePlist);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_FINISHED,
                "saveWarpProfileWhenConnected");
        return Optional.of(storedProfile);
    }

    /**
     * Purpose:
     * Tells whether the Mac needs the WARP profile: it does not list it or never confirmed its current version,
     * and no install of it is still open.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId              the organization that manages the Mac
     * @param deviceId                    the device ID
     * @param enrollmentId                the Mac's ACTIVE enrollment
     * @param warpProfile                 the stored profile, empty without a Cloudflare connection
     * @param installedProfileIdentifiers the PayloadIdentifiers the Mac reported as installed
     * @return true when an install must be queued
     */
    private boolean isWarpInstallNeeded(UUID organizationId, UUID deviceId, UUID enrollmentId,
            Optional<DeviceProfile> warpProfile, List<String> installedProfileIdentifiers) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_STARTING,
                "isWarpInstallNeeded");
        // Without a profile there is nothing to install.
        if (warpProfile.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_FINISHED,
                    "isWarpInstallNeeded");
            return false;
        }
        // The Mac lists the profile by identifier, and its install record names the version it confirmed.
        DeviceProfile currentProfile = warpProfile.get();
        boolean profileListed = installedProfileIdentifiers.contains(DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER);
        Optional<DeviceProfileInstall> install = deviceProfileInstallRepository
                .findByDeviceIdAndProfileIdAndOrganizationId(deviceId, currentProfile.getId(), organizationId);
        // The listed identifier is the same for every version; only the Mac's confirmation names the version.
        if (profileListed && install.isPresent()
                && Integer.valueOf(currentProfile.getVersion()).equals(install.get().getInstalledVersion())) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceWarpProfileServiceLogConstant.WARP_PROFILE_CURRENT, enrollmentId,
                    currentProfile.getVersion());
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_FINISHED,
                    "isWarpInstallNeeded");
            return false;
        }
        // An install queued earlier and not yet answered.
        boolean installOpen = deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(
                enrollmentId, DeviceCommandRequestType.INSTALL_PROFILE, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER,
                DeviceConstant.OPEN_COMMAND_STATUSES);
        // An install still open reaches the Mac anyway, so a second one would only pile up.
        if (installOpen) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceWarpProfileServiceLogConstant.WARP_INSTALL_STILL_OPEN, enrollmentId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_FINISHED,
                "isWarpInstallNeeded");
        return !installOpen;
    }

    /**
     * Purpose:
     * Queues InstallProfile of the WARP profile, without its own push, when the Mac needs it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param warpProfile    the stored profile, empty without a Cloudflare connection
     * @param installNeeded  whether the Mac needs the profile
     * @return 1 when an install was queued, 0 otherwise
     */
    private int queueWarpInstallWhenNeeded(UUID organizationId, UUID deviceId, Optional<DeviceProfile> warpProfile,
            boolean installNeeded) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_STARTING,
                "queueWarpInstallWhenNeeded");
        int queuedInstalls = 0;
        // A Mac that runs the current version, or has an install open, gets nothing.
        if (installNeeded) {
            deviceProfileService.installProfile(organizationId, deviceId, warpProfile.get().getId(), false);
            queuedInstalls = 1;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceWarpProfileServiceLogConstant.STEP_FINISHED,
                "queueWarpInstallWhenNeeded");
        return queuedInstalls;
    }
}
