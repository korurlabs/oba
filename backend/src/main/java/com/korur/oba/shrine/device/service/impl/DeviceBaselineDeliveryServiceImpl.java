package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.mdm.helper.DeviceActionCommandBuilder;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.service.DeviceBaselineDeliveryServiceLogConstant;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceBaselineDeliveryService;
import com.korur.oba.shrine.device.service.DeviceBaselineProfileService;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.service.DeviceProfileService;
import com.korur.oba.shrine.device.service.DeviceUpdateDeclarationService;

/**
 * Purpose:
 * Queues a changed device baseline on every managed Mac; see {@link DeviceBaselineDeliveryService}.
 *
 * Bigger picture:
 * A profile counts as changed when saving it raised its version, so a change that leaves the profile content
 * alone (such as the minimum macOS version, which is never pushed) installs nothing. The DeclarativeManagement
 * command carries no tokens: the Mac reads the current ones when it runs it, so a waiting command never points
 * at declarations that changed again. Each Mac is pushed once per change, however many commands it got.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DeviceBaselineDeliveryServiceImpl implements DeviceBaselineDeliveryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceBaselineDeliveryServiceImpl.class);

    // Finds the Macs Ulak manages and re-reads each one's enrollment under its device lock.
    private final DeviceEnrollmentRepository deviceEnrollmentRepository;

    // Reads the profile versions the Macs were given before the change.
    private final DeviceProfileRepository deviceProfileRepository;

    // Cancels superseded baseline commands that are still waiting.
    private final DeviceCommandRepository deviceCommandRepository;

    // Regenerates the profiles and the declarations from the effective baseline.
    private final DeviceBaselineProfileService deviceBaselineProfileService;
    private final DeviceUpdateDeclarationService deviceUpdateDeclarationService;

    // Queues the commands without their own push, then wakes each Mac once.
    private final DeviceProfileService deviceProfileService;
    private final DeviceCommandService deviceCommandService;
    private final DeviceActionCommandBuilder deviceActionCommandBuilder;

    // Locks each Mac's device row; a Mac retired meanwhile is no longer found.
    private final DeviceRepository deviceRepository;

    // Records the start, the cancellations and the outcome.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public int deliverBaseline(UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceBaselineDeliveryServiceLogConstant.BASELINE_DELIVERING);
        // The Macs to reach, in device order, so the device-row locks below are always taken in one order.
        List<DeviceEnrollment> activeEnrollments = deviceEnrollmentRepository
                .findByOrganizationIdAndStatusOrderByDeviceIdAsc(organizationId, DeviceEnrollmentStatus.ACTIVE);
        // Without a managed Mac nothing is regenerated, so an organization that never set up Apple can still
        // change its baseline.
        if (activeEnrollments.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.NO_ACTIVE_ENROLLMENT);
            return 0;
        }
        // The versions before the change tell a regenerated profile from an unchanged one.
        Map<String, Integer> versionsBefore = readProfileVersions(organizationId);
        List<DeviceProfile> savedProfiles = deviceBaselineProfileService.saveBaselineProfiles(organizationId);
        List<DeviceProfile> changedProfiles = selectChangedProfiles(savedProfiles, versionsBefore);
        boolean declarationsChanged = deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId);
        int queuedCommands = 0;
        // Every Mac gets the same changed payloads.
        for (DeviceEnrollment activeEnrollment : activeEnrollments) {
            queuedCommands += queueOnDevice(organizationId, activeEnrollment.getDeviceId(), changedProfiles,
                    declarationsChanged);
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.BASELINE_DELIVERED,
                activeEnrollments.size(), queuedCommands);
        return queuedCommands;
    }

    /** The stored version of each baseline profile by its identifier; a profile never stored has no entry. */
    private Map<String, Integer> readProfileVersions(UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "readProfileVersions");
        Map<String, Integer> versions = new HashMap<>();
        // Each baseline profile is looked up by its fixed identifier.
        for (String identifier : DeviceConstant.BASELINE_PROFILE_IDENTIFIERS) {
            Optional<DeviceProfile> storedProfile =
                    deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, identifier);
            // The version is copied now, as saving the profile may change the same managed row.
            if (storedProfile.isPresent()) {
                versions.put(identifier, storedProfile.get().getVersion());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "readProfileVersions");
        return versions;
    }

    /** The saved profiles whose version differs from the one before; a profile stored for the first time counts. */
    private List<DeviceProfile> selectChangedProfiles(List<DeviceProfile> savedProfiles,
            Map<String, Integer> versionsBefore) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "selectChangedProfiles");
        List<DeviceProfile> changedProfiles = new ArrayList<>();
        // Each saved profile is compared with the version it had before the change.
        for (DeviceProfile savedProfile : savedProfiles) {
            Integer versionBefore = versionsBefore.get(savedProfile.getIdentifier());
            // A first save or a raised version means the Macs run outdated content and must install it.
            if (versionBefore == null || !versionBefore.equals(savedProfile.getVersion())) {
                changedProfiles.add(savedProfile);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "selectChangedProfiles");
        return changedProfiles;
    }

    /**
     * Purpose:
     * Queues the changed payloads on one Mac under its device-row lock, after cancelling the commands they
     * supersede, and wakes the Mac with one push for all of them.
     *
     * Bigger picture:
     * A Mac retired or unenrolled since the list was read is skipped, so the change still commits for the
     * other Macs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId      the organization that manages the Mac
     * @param deviceId            the device ID
     * @param changedProfiles     the baseline profiles whose version the change raised
     * @param declarationsChanged whether the change altered a declaration
     * @return how many commands were queued on the Mac
     */
    private int queueOnDevice(UUID organizationId, UUID deviceId, List<DeviceProfile> changedProfiles,
            boolean declarationsChanged) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "queueOnDevice");
        int queuedCommands = 0;
        // Nothing changed for the Macs, so no device row is locked.
        if (changedProfiles.isEmpty() && !declarationsChanged) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED, "queueOnDevice");
            return queuedCommands;
        }
        // Lock the device row, in the device order of the list, before its commands change.
        Optional<Device> lockedDevice = deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
        // A Mac retired since the list was read gets nothing, and the change still commits for the other Macs.
        if (lockedDevice.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.DEVICE_RETIRED,
                    deviceId);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED, "queueOnDevice");
            return queuedCommands;
        }
        // Re-read under the lock: its enrollment may have ended since the list was read.
        Optional<DeviceEnrollment> activeEnrollment = deviceEnrollmentRepository
                .findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId, DeviceEnrollmentStatus.ACTIVE);
        // A Mac no longer managed gets nothing, and the change still commits for the other Macs.
        if (activeEnrollment.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.ENROLLMENT_ENDED,
                    deviceId);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED, "queueOnDevice");
            return queuedCommands;
        }
        UUID enrollmentId = activeEnrollment.get().getId();
        Instant now = Instant.now();
        // Each changed profile replaces the waiting install it supersedes.
        for (DeviceProfile changedProfile : changedProfiles) {
            // Only a waiting command for this baseline profile is replaced; a sent one or another profile's stays.
            int canceled = deviceCommandRepository.cancelWaitingProfileCommands(enrollmentId,
                    DeviceCommandRequestType.INSTALL_PROFILE, changedProfile.getIdentifier(),
                    DeviceBaselineConstant.WAITING_COMMAND_STATUSES, DeviceCommandStatus.CANCELED, now);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.WAITING_COMMANDS_CANCELED, enrollmentId,
                    DeviceCommandRequestType.INSTALL_PROFILE, canceled);
            deviceProfileService.installProfile(organizationId, deviceId, changedProfile.getId(), false);
            queuedCommands++;
        }
        // A changed declaration needs one synchronisation; unchanged ones need none.
        if (declarationsChanged) {
            // One synchronisation covers every changed declaration, so an older waiting one is redundant.
            int canceled = deviceCommandRepository.cancelWaitingCommands(enrollmentId,
                    DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, DeviceBaselineConstant.WAITING_COMMAND_STATUSES,
                    DeviceCommandStatus.CANCELED, now);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.WAITING_COMMANDS_CANCELED, enrollmentId,
                    DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, canceled);
            deviceCommandService.enqueueProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.DECLARATIVE_MANAGEMENT,
                    deviceActionCommandBuilder.buildDeclarativeManagement(), null, false);
            queuedCommands++;
        }
        // Something changed, so the Mac got at least one command; one push wakes it for all of them.
        deviceCommandService.requestPush(organizationId, enrollmentId);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "queueOnDevice");
        return queuedCommands;
    }
}
