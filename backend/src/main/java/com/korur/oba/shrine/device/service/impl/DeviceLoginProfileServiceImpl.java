package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import com.dd.plist.NSData;
import com.dd.plist.NSDictionary;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.connect.keycloak.dto.MacRegistrationToken;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceLoginProfileConstant;
import com.korur.oba.shrine.device.constant.DeviceProfileConstant;
import com.korur.oba.shrine.device.constant.service.DeviceLoginProfileServiceLogConstant;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceLoginProfile;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.helper.DeviceLoginProfileHelper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceLoginProfileRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.service.DeviceLoginProfileService;
import com.korur.oba.shrine.device.validator.DeviceLoginProfileValidator;
import com.korur.oba.shrine.device.validator.DeviceLoginSettingsValidator;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Claims Macs and queues their login profiles; see {@link DeviceLoginProfileService}.
 *
 * Bigger picture:
 * The issuer and the team id come only from the organization's stored settings, which were validated when the
 * OWNER saved them, and the registration token only from the login server. The token goes into the signed
 * profile and nowhere else: not into a log line, not into the Mac's row. A new profile cancels the login profiles
 * still waiting for the Mac, so an offline Mac never installs a superseded profile or an expired token first.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@Service
@RequiredArgsConstructor
public class DeviceLoginProfileServiceImpl implements DeviceLoginProfileService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceLoginProfileServiceImpl.class);

    private final DeviceLoginProfileRepository deviceLoginProfileRepository;
    private final DeviceCommandRepository deviceCommandRepository;
    private final DeviceValidator deviceValidator;
    private final DeviceLoginProfileValidator deviceLoginProfileValidator;
    private final DeviceLoginProfileHelper deviceLoginProfileHelper;
    private final AppleConnectionQueryService appleConnectionQueryService;
    private final DeviceCommandService deviceCommandService;
    private final DeviceLoginSettingsValidator deviceLoginSettingsValidator;
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public Optional<DeviceLoginProfileTargetProjection> claimMac(UUID organizationId, UUID deviceId) {
        // Record which Mac is claimed.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.MAC_CLAIMING,
                deviceId);
        // Lock the device first, so two runs that listed the same Mac never both claim it.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // One time for the whole claim, so the rule and the stored claim agree.
        Instant now = Instant.now(clock);
        // Under the lock, a claim or a change since the Mac was listed is visible.
        Optional<DeviceLoginProfileTargetProjection> target = deviceLoginProfileRepository.findMacMissingLoginProfile(
                organizationId, deviceId, DeviceLoginProfileConstant.LOGIN_APP_IDENTIFIER,
                now.minus(DeviceLoginProfileConstant.REQUEST_INTERVAL),
                now.minus(DeviceLoginProfileConstant.RETRY_INTERVAL));
        // A Mac that still needs a profile keeps the time of the claim on its row; any other Mac is left as it is.
        recordClaimWhenNeeded(target, organizationId, deviceId, now);
        // Record whether the Mac was claimed.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.MAC_CLAIMED,
                deviceId, target.isPresent());
        return target;
    }

    @Override
    @Transactional
    public DeviceCommand queueLoginProfile(DeviceLoginProfileTargetProjection target,
            MacRegistrationToken registrationToken) {
        // Record which Mac gets a profile; the token is never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.PROFILE_QUEUEING,
                target.getDeviceId());
        // Only a Mac claimed within the request interval gets a profile, so no other run sends it a second token.
        DeviceLoginProfile loginProfile = deviceLoginProfileValidator.ensureMacClaimed(target.getOrganizationId(),
                target.getDeviceId(), Instant.now(clock));
        // The profile of this one Mac, built from the stored settings and the token issued for it.
        String profile = deviceLoginProfileHelper.buildLoginProfile(target.getDeviceId(), target.getIssuer(),
                target.getTeamId(), registrationToken.token());
        // Signed with the organization's Apple key, so macOS shows where the profile came from.
        byte[] signedProfile = appleConnectionQueryService.signProfile(target.getOrganizationId(),
                profile.getBytes(StandardCharsets.UTF_8));
        // The InstallProfile command that carries the signed profile.
        NSDictionary installCommand = buildInstallProfileCommand(target.getDeviceId(), signedProfile);
        // Commands go out oldest first, so a waiting older profile would reach an offline Mac before this one.
        cancelWaitingLoginProfiles(target.getOrganizationId(), target.getDeviceId());
        // The queue encrypts the payload and locks the device row until this transaction ends. The Mac gets this
        // one command, so it asks for its own push once the transaction commits.
        DeviceCommand queuedCommand = deviceCommandService.enqueueProfileCommand(target.getOrganizationId(),
                target.getDeviceId(), DeviceCommandRequestType.INSTALL_PROFILE, installCommand.toXMLPropertyList(),
                DeviceLoginProfileConstant.PROFILE_IDENTIFIER, true);
        // The Mac's row remembers what was sent and when the token expires, never the token.
        recordSentProfile(loginProfile, target, registrationToken, queuedCommand);
        // Record the queued profile; a change on the Mac is logged once at info.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.PROFILE_QUEUED,
                target.getDeviceId(), queuedCommand.getId(), target.getIssuer(), registrationToken.expiresAt());
        return queuedCommand;
    }

    /** Stores the time of the claim on the Mac's row when it still needs a profile; the first claim starts it. */
    private void recordClaimWhenNeeded(Optional<DeviceLoginProfileTargetProjection> target, UUID organizationId,
            UUID deviceId, Instant now) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_STARTING,
                "recordClaimWhenNeeded", deviceId);
        // A Mac that needs nothing any more, or that another run claimed, keeps its row as it is.
        if (target.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_FINISHED,
                    "recordClaimWhenNeeded", deviceId);
            return;
        }
        Optional<DeviceLoginProfile> storedProfile =
                deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(deviceId, organizationId);
        DeviceLoginProfile loginProfile;
        // A Mac that was claimed before keeps its row and what was sent to it; the first claim starts the row.
        if (storedProfile.isPresent()) {
            loginProfile = storedProfile.get();
        } else {
            loginProfile = DeviceLoginProfile.builder().organizationId(organizationId).deviceId(deviceId).build();
        }
        loginProfile.setRequestedAt(now);
        deviceLoginProfileRepository.save(loginProfile);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_FINISHED,
                "recordClaimWhenNeeded", deviceId);
    }

    /**
     * Cancels the login profiles still waiting for the Mac on its active enrollment, under the device lock, so the
     * Mac never installs a superseded profile or an expired token before the new one; a sent one stays.
     */
    private void cancelWaitingLoginProfiles(UUID organizationId, UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_STARTING,
                "cancelWaitingLoginProfiles", deviceId);
        // Lock the device first, so no parallel run queues a profile between the cancel and the new command.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // Commands wait on the Mac's current management identity; without one no command could be queued anyway.
        DeviceEnrollment activeEnrollment = deviceValidator.ensureActiveEnrollment(organizationId, deviceId);
        // Only a waiting login profile is replaced; a sent one or another profile's command stays.
        int canceled = deviceCommandRepository.cancelWaitingProfileCommands(activeEnrollment.getId(),
                DeviceCommandRequestType.INSTALL_PROFILE, DeviceLoginProfileConstant.PROFILE_IDENTIFIER,
                DeviceBaselineConstant.WAITING_COMMAND_STATUSES, DeviceCommandStatus.CANCELED, Instant.now(clock));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceLoginProfileServiceLogConstant.WAITING_PROFILES_CANCELED, deviceId, canceled);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_FINISHED,
                "cancelWaitingLoginProfiles", deviceId);
    }

    /** The InstallProfile command for the signed profile, as the Mac reads it. */
    private NSDictionary buildInstallProfileCommand(UUID deviceId, byte[] signedProfile) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_STARTING,
                "buildInstallProfileCommand", deviceId);
        NSDictionary installCommand = new NSDictionary();
        installCommand.put(DeviceProfileConstant.KEY_REQUEST_TYPE,
                DeviceProfileConstant.REQUEST_TYPE_INSTALL_PROFILE);
        installCommand.put(DeviceProfileConstant.KEY_PAYLOAD, new NSData(signedProfile));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_FINISHED,
                "buildInstallProfileCommand", deviceId);
        return installCommand;
    }

    /**
     * Stores on the Mac's row the settings the profile was built from, when its token expires and the command
     * that carries it, so changed settings or an expired token lead to a new profile.
     */
    private void recordSentProfile(DeviceLoginProfile loginProfile, DeviceLoginProfileTargetProjection target,
            MacRegistrationToken registrationToken, DeviceCommand queuedCommand) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_STARTING,
                "recordSentProfile", target.getDeviceId());
        loginProfile.setIssuer(target.getIssuer());
        loginProfile.setTeamId(target.getTeamId());
        loginProfile.setTokenExpiresAt(registrationToken.expiresAt());
        loginProfile.setLastCommandId(queuedCommand.getId());
        deviceLoginProfileRepository.save(loginProfile);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_FINISHED,
                "recordSentProfile", target.getDeviceId());
    }

    @Override
    @Transactional
    public void renewLoginProfile(User actor, UUID organizationId, UUID deviceId) {
        // Record which Mac the administrator asks a new profile for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.PROFILE_RENEWING,
                deviceId);
        // Lock the device first, so a run that is claiming the Mac is waited for.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // Without an enrollment no profile would ever follow, so the administrator is told now.
        deviceValidator.ensureActiveEnrollment(organizationId, deviceId);
        // Without login settings no profile would ever follow either.
        deviceLoginSettingsValidator.ensureSettingsExist(organizationId);
        // Forgetting what was sent makes the Mac due again at the next run.
        forgetSentProfile(organizationId, deviceId);
        // One audit row, committed with the change, because the new token lets the Mac register its keys again.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                DeviceLoginProfileConstant.AUDIT_ACTION_PROFILE_RENEWED, DeviceConstant.AUDIT_ENTITY_TYPE,
                deviceId, null, null));
        // Record the renewal; a change on the Mac is logged once at info.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.PROFILE_RENEWED,
                deviceId);
    }

    /**
     * Clears the claim and what was sent on the Mac's row, so the rollout lists it again; a Mac that was never
     * sent a profile has no row and is due already.
     */
    private void forgetSentProfile(UUID organizationId, UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_STARTING,
                "forgetSentProfile", deviceId);
        Optional<DeviceLoginProfile> sentProfile =
                deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(deviceId, organizationId);
        // Only a Mac that was claimed or sent a profile before has a row to clear; any other Mac is due already.
        if (sentProfile.isPresent()) {
            DeviceLoginProfile loginProfile = sentProfile.get();
            loginProfile.setRequestedAt(null);
            loginProfile.setIssuer(null);
            loginProfile.setTeamId(null);
            loginProfile.setTokenExpiresAt(null);
            loginProfile.setLastCommandId(null);
            deviceLoginProfileRepository.save(loginProfile);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_FINISHED,
                "forgetSentProfile", deviceId);
    }
}
