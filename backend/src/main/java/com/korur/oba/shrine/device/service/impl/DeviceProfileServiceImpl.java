package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import com.dd.plist.NSData;
import com.dd.plist.NSDictionary;
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceProfileConstant;
import com.korur.oba.shrine.device.constant.service.DeviceProfileServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceProfileInstallStatus;
import com.korur.oba.shrine.device.repository.DeviceProfileInstallRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.service.DeviceProfileService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Stores, versions and signs the organization's device profiles and installs and removes them on its
 * Macs; see {@link DeviceProfileService}.
 *
 * Bigger picture:
 * Signing goes through the Apple connection domain, which alone holds the signer key. Every command goes
 * through {@link DeviceCommandService}, which takes the device-row lock first, so the device's row for
 * a profile is written under that lock.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
public class DeviceProfileServiceImpl implements DeviceProfileService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceProfileServiceImpl.class);

    private final DeviceProfileRepository deviceProfileRepository;
    private final DeviceProfileInstallRepository deviceProfileInstallRepository;
    private final DeviceCommandService deviceCommandService;
    private final AppleConnectionQueryService appleConnectionQueryService;
    private final DeviceValidator deviceValidator;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DeviceProfile saveProfile(UUID organizationId, String identifier, String displayName,
            String payloadPlist) {
        // Record what was asked by its identifier; the profile content is never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_SAVING,
                identifier);
        // The hash of the payload tells whether the content changed since the last save.
        byte[] payloadBytes = payloadPlist.getBytes(StandardCharsets.UTF_8);
        String payloadSha256 = DigestUtils.sha256Hex(payloadBytes);
        // Read the profile already stored under the identifier, if any.
        Optional<DeviceProfile> storedProfile =
                deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, identifier);
        // Sign and store a new version only when the name or payload changed, so the Macs are not sent what
        // they already run.
        DeviceProfile savedProfile = storeNewVersionWhenChanged(storedProfile, organizationId, identifier,
                displayName, payloadPlist, payloadBytes, payloadSha256);
        // Record the version the organization now has.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_SAVE_FINISHED,
                savedProfile.getId(), savedProfile.getVersion());
        return savedProfile;
    }

    @Override
    @Transactional
    public DeviceCommand installProfile(UUID organizationId, UUID deviceId, UUID profileId) {
        // Record which profile is asked for on which Mac.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_INSTALLING,
                deviceId, profileId);
        // Only a profile of the organization can be installed.
        DeviceProfile profile = deviceValidator.ensureProfileExists(organizationId, profileId);
        // The Mac receives the signed profile as the command's Payload data.
        NSDictionary command = buildInstallProfileCommand(profile);
        // Queueing locks the device row, so the device's row for the profile is written under the same lock.
        DeviceCommand queuedCommand = deviceCommandService.enqueueProfileCommand(organizationId, deviceId,
                DeviceCommandRequestType.INSTALL_PROFILE, command.toXMLPropertyList(), profile.getIdentifier());
        // The device's row for the profile now waits for the install of the profile's current version.
        DeviceProfileInstall install = recordPendingInstall(organizationId, deviceId, profileId,
                DeviceProfileInstallStatus.INSTALL_PENDING, profile.getVersion(), queuedCommand.getId());
        // Record the queued command and the row it decides.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_COMMAND_QUEUED,
                deviceId, profileId, queuedCommand.getId(), install.getStatus(), install.getTargetVersion());
        return queuedCommand;
    }

    @Override
    @Transactional
    public DeviceCommand removeProfile(UUID organizationId, UUID deviceId, UUID profileId) {
        // Record which profile is to leave which Mac.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_REMOVING,
                deviceId, profileId);
        // Only a profile of the organization can be removed.
        DeviceProfile profile = deviceValidator.ensureProfileExists(organizationId, profileId);
        // The Mac finds the profile to remove by its PayloadIdentifier.
        NSDictionary command = buildRemoveProfileCommand(profile);
        // Queueing locks the device row, so the device's row for the profile is written under the same lock.
        DeviceCommand queuedCommand = deviceCommandService.enqueueProfileCommand(organizationId, deviceId,
                DeviceCommandRequestType.REMOVE_PROFILE, command.toXMLPropertyList(), profile.getIdentifier());
        // The device's row for the profile now waits for the removal and keeps the version it aimed at.
        DeviceProfileInstall install = recordPendingInstall(organizationId, deviceId, profileId,
                DeviceProfileInstallStatus.REMOVE_PENDING, null, queuedCommand.getId());
        // Record the queued command and the row it decides.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_COMMAND_QUEUED,
                deviceId, profileId, queuedCommand.getId(), install.getStatus(), install.getTargetVersion());
        return queuedCommand;
    }

    @Override
    @Transactional
    public void recordCommandResult(DeviceCommand command) {
        // Record which command's answer arrived, by its id, kind and status only.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_RESULT_RECORDING,
                command.getId(), command.getRequestType(), command.getStatus());
        // Only an ended profile command that is still the last one for its profile decides the device's row.
        Optional<DeviceProfileInstall> decidedInstall = findInstallDecidedBy(command);
        // Move that row by the Mac's answer; without one the answer only stays on the command.
        applyAnswer(decidedInstall, command);
        // Record whether the answer moved a row.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_RESULT_HANDLED,
                command.getId(), decidedInstall.isPresent());
    }

    private NSDictionary buildInstallProfileCommand(DeviceProfile profile) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_STARTING,
                "buildInstallProfileCommand");
        NSDictionary command = new NSDictionary();
        command.put(DeviceProfileConstant.KEY_REQUEST_TYPE, DeviceProfileConstant.REQUEST_TYPE_INSTALL_PROFILE);
        command.put(DeviceProfileConstant.KEY_PAYLOAD,
                new NSData(Base64.getDecoder().decode(profile.getSignedProfileBase64())));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_FINISHED,
                "buildInstallProfileCommand");
        return command;
    }

    private NSDictionary buildRemoveProfileCommand(DeviceProfile profile) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_STARTING,
                "buildRemoveProfileCommand");
        NSDictionary command = new NSDictionary();
        command.put(DeviceProfileConstant.KEY_REQUEST_TYPE, DeviceProfileConstant.REQUEST_TYPE_REMOVE_PROFILE);
        command.put(DeviceProfileConstant.KEY_IDENTIFIER, profile.getIdentifier());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_FINISHED,
                "buildRemoveProfileCommand");
        return command;
    }

    /**
     * Marks the device's one row for the profile pending for the queued command and stores it; the first
     * command for the profile starts the row. A null target version keeps the version the row aimed at.
     */
    private DeviceProfileInstall recordPendingInstall(UUID organizationId, UUID deviceId, UUID profileId,
            DeviceProfileInstallStatus pendingStatus, Integer targetVersion, UUID commandId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_STARTING,
                "recordPendingInstall");
        Optional<DeviceProfileInstall> storedInstall = deviceProfileInstallRepository
                .findByDeviceIdAndProfileIdAndOrganizationId(deviceId, profileId, organizationId);
        DeviceProfileInstall install;
        // A stored row moves to pending; a first command starts the row already pending.
        if (storedInstall.isPresent()) {
            install = storedInstall.get();
            install.setStatus(pendingStatus);
            install.setLastCommandId(commandId);
            // An install aims at a new version; a removal names none, so the row keeps the version it aimed at.
            if (targetVersion != null) {
                install.setTargetVersion(targetVersion);
            }
        } else {
            install = DeviceProfileInstall.builder().organizationId(organizationId).deviceId(deviceId)
                    .profileId(profileId).status(pendingStatus).targetVersion(targetVersion).lastCommandId(commandId)
                    .build();
        }
        deviceProfileInstallRepository.save(install);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_FINISHED,
                "recordPendingInstall");
        return install;
    }

    /**
     * Keeps a profile with the same name and payload as it is; otherwise signs the payload once, so queueing
     * to many Macs never touches the signer key again, and stores it as version 1 or one version higher.
     */
    private DeviceProfile storeNewVersionWhenChanged(Optional<DeviceProfile> storedProfile, UUID organizationId,
            String identifier, String displayName, String payloadPlist, byte[] payloadBytes, String payloadSha256) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_STARTING,
                "storeNewVersionWhenChanged");
        DeviceProfile savedProfile;
        // The same name and payload saved again keep their version and signature, and nothing is written.
        if (storedProfile.isPresent() && storedProfile.get().getPayloadSha256().equals(payloadSha256)
                && storedProfile.get().getDisplayName().equals(displayName)) {
            savedProfile = storedProfile.get();
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_UNCHANGED,
                    savedProfile.getId(), savedProfile.getVersion());
        } else {
            byte[] signedProfile = appleConnectionQueryService.signProfile(organizationId, payloadBytes);
            DeviceProfile profile;
            // A stored profile is raised by one version; a new identifier starts at version 1.
            if (storedProfile.isPresent()) {
                profile = storedProfile.get();
                profile.setVersion(profile.getVersion() + 1);
            } else {
                profile = DeviceProfile.builder().organizationId(organizationId).identifier(identifier).version(1)
                        .build();
            }
            profile.setDisplayName(displayName);
            profile.setPayloadPlist(payloadPlist);
            profile.setPayloadSha256(payloadSha256);
            profile.setSignedProfileBase64(Base64.getEncoder().encodeToString(signedProfile));
            savedProfile = deviceProfileRepository.save(profile);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_SAVED,
                    savedProfile.getId(), identifier, savedProfile.getVersion());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_FINISHED,
                "storeNewVersionWhenChanged");
        return savedProfile;
    }

    /** The device's row this answer decides; empty for other commands, open statuses and superseded answers. */
    private Optional<DeviceProfileInstall> findInstallDecidedBy(DeviceCommand command) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_STARTING,
                "findInstallDecidedBy");
        Optional<DeviceProfileInstall> decidedInstall = Optional.empty();
        DeviceCommandStatus status = command.getStatus();
        boolean profileCommand = command.getRequestType() == DeviceCommandRequestType.INSTALL_PROFILE
                || command.getRequestType() == DeviceCommandRequestType.REMOVE_PROFILE;
        boolean answered = status == DeviceCommandStatus.ACKNOWLEDGED || status == DeviceCommandStatus.ERROR
                || status == DeviceCommandStatus.COMMAND_FORMAT_ERROR;
        // Only an ended profile command has an answer that decides a profile's state.
        if (profileCommand && answered) {
            decidedInstall = deviceProfileInstallRepository
                    .findByLastCommandIdAndOrganizationId(command.getId(), command.getOrganizationId());
            // A newer command for the profile already decides its state; this late answer only stays on the command.
            if (decidedInstall.isEmpty()) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                        DeviceProfileServiceLogConstant.PROFILE_RESULT_SUPERSEDED, command.getId(), status);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_FINISHED,
                "findInstallDecidedBy");
        return decidedInstall;
    }

    /**
     * Moves the row by the Mac's answer and stores it: an acknowledged install sets the installed version,
     * an acknowledged removal clears it, and an error keeps what was installed and marks the row failed.
     */
    private void applyAnswer(Optional<DeviceProfileInstall> decidedInstall, DeviceCommand command) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_STARTING,
                "applyAnswer");
        // Without a row this answer decides, nothing moves.
        if (decidedInstall.isPresent()) {
            DeviceProfileInstall install = decidedInstall.get();
            boolean installCommand = command.getRequestType() == DeviceCommandRequestType.INSTALL_PROFILE;
            boolean acknowledged = command.getStatus() == DeviceCommandStatus.ACKNOWLEDGED;
            // Each pair of command kind and answer has its own outcome for the row.
            if (installCommand && acknowledged) {
                install.setStatus(DeviceProfileInstallStatus.INSTALLED);
                install.setInstalledVersion(install.getTargetVersion());
            } else if (installCommand) {
                install.setStatus(DeviceProfileInstallStatus.INSTALL_FAILED);
            } else if (acknowledged) {
                install.setStatus(DeviceProfileInstallStatus.REMOVED);
                install.setInstalledVersion(null);
            } else {
                install.setStatus(DeviceProfileInstallStatus.REMOVE_FAILED);
            }
            deviceProfileInstallRepository.save(install);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_RESULT_RECORDED,
                    command.getId(), install.getProfileId(), install.getStatus(), install.getInstalledVersion());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_FINISHED,
                "applyAnswer");
    }
}
