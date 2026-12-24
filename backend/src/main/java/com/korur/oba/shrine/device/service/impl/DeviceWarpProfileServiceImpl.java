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
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceWarpProfileConstant;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceProfileInstallStatus;
import com.korur.oba.shrine.device.helper.DeviceBaselineProfileHelper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileInstallRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.service.DeviceProfileService;
import com.korur.oba.shrine.device.service.DeviceWarpProfileService;
import com.korur.oba.shrine.device.validator.DeviceWarpProfileValidator;

import static com.korur.oba.shrine.device.constant.service.DeviceWarpProfileServiceLogConstant.*;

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

    // A record in one of these states belongs to a removal, which a Mac that kept the profile survived.
    private static final Set<DeviceProfileInstallStatus> REMOVAL_STATUSES = Set.of(
            DeviceProfileInstallStatus.REMOVE_PENDING, DeviceProfileInstallStatus.REMOVE_FAILED);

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
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, WARP_PROFILE_DELIVERING, enrollmentId,
                installedProfileIdentifiers.size());
        // The team the organization's Macs join, empty when it has no Cloudflare connection.
        Optional<String> teamName = cloudflareConnectionQueryService.findTeamName(organizationId);
        // Without a connection there is no team to enroll in; the validator logs that at warn.
        boolean cloudflareConnected = deviceWarpProfileValidator.isCloudflareConnected(teamName, deviceId);
        // The Mac lists the profile by its identifier, which is the same for every version.
        boolean profileListed = installedProfileIdentifiers.contains(DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER);
        // With a connection the profile saved from the team; without one the stored profile the Mac must lose.
        Optional<DeviceProfile> warpProfile = saveOrFindWarpProfile(organizationId, teamName);
        // Read once: the restore and close steps change this same entity in place and save it, so every later step
        // sees the current state without a second read; the command cancels between them never touch the record.
        Optional<DeviceProfileInstall> warpInstall = findWarpInstall(organizationId, deviceId, warpProfile);
        // A removal not yet sent would take the profile off a Mac whose organization connected Cloudflare again.
        cancelWaitingWarpRemovals(enrollmentId, cloudflareConnected, warpProfile);
        // A Mac that kept the profile through a cancelled or failed removal runs it again as installed.
        restoreKeptWarpInstall(enrollmentId, cloudflareConnected, profileListed, warpProfile, warpInstall);
        // Only the Mac's install record names the version it confirmed; the listed identifier is the same for each.
        boolean currentVersionConfirmed = isCurrentVersionConfirmed(cloudflareConnected, profileListed, warpProfile,
                warpInstall);
        // A waiting install carries an older version or, without a connection, a team the organization left.
        cancelStaleWarpInstalls(enrollmentId, cloudflareConnected, currentVersionConfirmed);
        // Without a connection a Mac that lacks the profile keeps no record that expects it.
        closeUnlistedWarpInstall(enrollmentId, cloudflareConnected, profileListed, warpProfile, warpInstall);
        // With a connection the Mac gets the profile when it lacks it or never confirmed the current version.
        int queuedInstalls = queueWarpInstallWhenNeeded(organizationId, deviceId, enrollmentId, cloudflareConnected,
                currentVersionConfirmed, warpProfile);
        // Without one a profile left on the Mac would keep its WARP client in the team the organization left.
        int queuedRemovals = queueWarpRemovalWhenListed(organizationId, deviceId, enrollmentId, cloudflareConnected,
                profileListed, warpProfile);
        // Record the outcome; at most one of the two was queued.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, WARP_PROFILE_DELIVERED, enrollmentId,
                queuedInstalls + queuedRemovals);
        return queuedInstalls + queuedRemovals;
    }

    /** With a team, the profile saved under its lock in its current version; else the stored one, if any. */
    private Optional<DeviceProfile> saveOrFindWarpProfile(UUID organizationId, Optional<String> teamName) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "saveOrFindWarpProfile");
        // Without a team nothing is built; the stored profile is removed from a listing Mac or closes its install.
        if (teamName.isEmpty()) {
            Optional<DeviceProfile> storedProfile = deviceProfileRepository.findByOrganizationIdAndIdentifier(
                    organizationId, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "saveOrFindWarpProfile");
            return storedProfile;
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
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "saveOrFindWarpProfile");
        return Optional.of(storedProfile);
    }

    /** The Mac's install record of the WARP profile; empty when no profile is stored or the Mac has no record. */
    private Optional<DeviceProfileInstall> findWarpInstall(UUID organizationId, UUID deviceId,
            Optional<DeviceProfile> warpProfile) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "findWarpInstall");
        // Without a stored profile there is no record of it to read.
        if (warpProfile.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "findWarpInstall");
            return Optional.empty();
        }
        Optional<DeviceProfileInstall> install = deviceProfileInstallRepository
                .findByDeviceIdAndProfileIdAndOrganizationId(deviceId, warpProfile.get().getId(), organizationId);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "findWarpInstall");
        return install;
    }

    /** With a connection, cancels the unsent WARP removals; a sent removal stays and decides by its answer. */
    private void cancelWaitingWarpRemovals(UUID enrollmentId, boolean cloudflareConnected,
            Optional<DeviceProfile> warpProfile) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "cancelWaitingWarpRemovals");
        // Without a connection the removal is wanted, so it stays.
        if (!cloudflareConnected || warpProfile.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "cancelWaitingWarpRemovals");
            return;
        }
        int canceled = deviceCommandRepository.cancelWaitingProfileCommands(enrollmentId,
                DeviceCommandRequestType.REMOVE_PROFILE, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER,
                DeviceBaselineConstant.WAITING_COMMAND_STATUSES, DeviceCommandStatus.CANCELED, Instant.now());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, WARP_WAITING_COMMANDS_CANCELED, enrollmentId,
                DeviceCommandRequestType.REMOVE_PROFILE, canceled);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "cancelWaitingWarpRemovals");
    }

    /**
     * With a connection, sets a REMOVE_PENDING or REMOVE_FAILED record back to INSTALLED when the Mac lists the
     * profile, no removal of it is open, and the Mac confirmed the version the record targets, the only INSTALLED
     * state the database accepts; any other record is left to the install step.
     */
    private void restoreKeptWarpInstall(UUID enrollmentId, boolean cloudflareConnected, boolean profileListed,
            Optional<DeviceProfile> warpProfile, Optional<DeviceProfileInstall> install) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "restoreKeptWarpInstall");
        // Without a connection the profile goes, and a Mac that does not list it did not keep it.
        if (!cloudflareConnected || !profileListed || warpProfile.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "restoreKeptWarpInstall");
            return;
        }
        // Waiting removals are cancelled by now, so an open one was sent and its answer decides the record.
        if (deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(enrollmentId,
                DeviceCommandRequestType.REMOVE_PROFILE, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER,
                DeviceConstant.OPEN_COMMAND_STATUSES)) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, WARP_COMMAND_STILL_OPEN, enrollmentId,
                    DeviceCommandRequestType.REMOVE_PROFILE);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "restoreKeptWarpInstall");
            return;
        }
        // Only a removal state with the target version confirmed goes back to installed.
        if (install.isPresent() && REMOVAL_STATUSES.contains(install.get().getStatus())
                && install.get().getInstalledVersion() != null
                && install.get().getInstalledVersion().equals(install.get().getTargetVersion())) {
            install.get().setStatus(DeviceProfileInstallStatus.INSTALLED);
            deviceProfileInstallRepository.save(install.get());
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, WARP_INSTALL_RESTORED, enrollmentId,
                    install.get().getInstalledVersion());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "restoreKeptWarpInstall");
    }

    /** With a connection, whether the Mac lists the WARP profile and confirmed its current version. */
    private boolean isCurrentVersionConfirmed(boolean cloudflareConnected, boolean profileListed,
            Optional<DeviceProfile> warpProfile, Optional<DeviceProfileInstall> install) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "isCurrentVersionConfirmed");
        // Without a connection nothing counts as current, and a Mac that does not list the profile lacks it.
        if (!cloudflareConnected || !profileListed || warpProfile.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "isCurrentVersionConfirmed");
            return false;
        }
        boolean currentVersionConfirmed = install.isPresent()
                && Integer.valueOf(warpProfile.get().getVersion()).equals(install.get().getInstalledVersion());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "isCurrentVersionConfirmed");
        return currentVersionConfirmed;
    }

    /** Cancels the unsent WARP installs, unless the Mac runs the current version of a connected team's profile. */
    private void cancelStaleWarpInstalls(UUID enrollmentId, boolean cloudflareConnected,
            boolean currentVersionConfirmed) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "cancelStaleWarpInstalls");
        // A Mac of a connected organization that runs the current version has no stale install to replace.
        if (cloudflareConnected && currentVersionConfirmed) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "cancelStaleWarpInstalls");
            return;
        }
        int canceled = deviceCommandRepository.cancelWaitingProfileCommands(enrollmentId,
                DeviceCommandRequestType.INSTALL_PROFILE, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER,
                DeviceBaselineConstant.WAITING_COMMAND_STATUSES, DeviceCommandStatus.CANCELED, Instant.now());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, WARP_WAITING_COMMANDS_CANCELED, enrollmentId,
                DeviceCommandRequestType.INSTALL_PROFILE, canceled);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "cancelStaleWarpInstalls");
    }

    /**
     * Without a connection, sets the install record of a Mac that does not list the profile to REMOVED with no
     * installed version, unless an install of it is open; nothing would move the record again, and the device
     * page would keep showing the profile as expected.
     */
    private void closeUnlistedWarpInstall(UUID enrollmentId, boolean cloudflareConnected, boolean profileListed,
            Optional<DeviceProfile> warpProfile, Optional<DeviceProfileInstall> install) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "closeUnlistedWarpInstall");
        // A connected organization still wants the profile, and a listing Mac gets a removal that moves the record.
        if (cloudflareConnected || profileListed || warpProfile.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "closeUnlistedWarpInstall");
            return;
        }
        // Waiting installs are cancelled by now, so an open one was sent and its answer decides the record.
        if (deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(enrollmentId,
                DeviceCommandRequestType.INSTALL_PROFILE, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER,
                DeviceConstant.OPEN_COMMAND_STATUSES)) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, WARP_COMMAND_STILL_OPEN, enrollmentId,
                    DeviceCommandRequestType.INSTALL_PROFILE);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "closeUnlistedWarpInstall");
            return;
        }
        // The Mac runs no WARP profile, so the record ends with no installed version.
        if (install.isPresent() && install.get().getStatus() != DeviceProfileInstallStatus.REMOVED) {
            install.get().setStatus(DeviceProfileInstallStatus.REMOVED);
            install.get().setInstalledVersion(null);
            deviceProfileInstallRepository.save(install.get());
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, WARP_INSTALL_CLOSED, enrollmentId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "closeUnlistedWarpInstall");
    }

    /** With a connection, queues InstallProfile, no push, unless the Mac is current or one is open; 1 if queued. */
    private int queueWarpInstallWhenNeeded(UUID organizationId, UUID deviceId, UUID enrollmentId,
            boolean cloudflareConnected, boolean currentVersionConfirmed, Optional<DeviceProfile> warpProfile) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "queueWarpInstallWhenNeeded");
        // Without a connection nothing is installed, and a Mac on the current version needs nothing.
        if (!cloudflareConnected || currentVersionConfirmed || warpProfile.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "queueWarpInstallWhenNeeded");
            return 0;
        }
        // Waiting installs are cancelled by now, so an open one was sent and reaches the Mac; a second would pile up.
        if (deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(enrollmentId,
                DeviceCommandRequestType.INSTALL_PROFILE, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER,
                DeviceConstant.OPEN_COMMAND_STATUSES)) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, WARP_COMMAND_STILL_OPEN, enrollmentId,
                    DeviceCommandRequestType.INSTALL_PROFILE);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "queueWarpInstallWhenNeeded");
            return 0;
        }
        deviceProfileService.installProfile(organizationId, deviceId, warpProfile.get().getId(), false);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "queueWarpInstallWhenNeeded");
        return 1;
    }

    /** Without a connection, queues RemoveProfile, no push, when the Mac lists it and none is open; 1 if queued. */
    private int queueWarpRemovalWhenListed(UUID organizationId, UUID deviceId, UUID enrollmentId,
            boolean cloudflareConnected, boolean profileListed, Optional<DeviceProfile> warpProfile) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "queueWarpRemovalWhenListed");
        // A connected organization keeps the profile, and a Mac that does not list it has none to remove.
        if (cloudflareConnected || !profileListed || warpProfile.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "queueWarpRemovalWhenListed");
            return 0;
        }
        // A removal still open reaches the Mac anyway, so a second one would only pile up.
        if (deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(enrollmentId,
                DeviceCommandRequestType.REMOVE_PROFILE, DeviceWarpProfileConstant.WARP_PROFILE_IDENTIFIER,
                DeviceConstant.OPEN_COMMAND_STATUSES)) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, WARP_COMMAND_STILL_OPEN, enrollmentId,
                    DeviceCommandRequestType.REMOVE_PROFILE);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "queueWarpRemovalWhenListed");
            return 0;
        }
        deviceProfileService.removeProfile(organizationId, deviceId, warpProfile.get().getId(), false);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "queueWarpRemovalWhenListed");
        return 1;
    }
}
