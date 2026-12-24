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
import com.korur.oba.shrine.device.constant.DeviceUpdateDeclarationConstant;
import com.korur.oba.shrine.device.constant.service.DeviceBaselineDeliveryServiceLogConstant;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceBaselineRepository;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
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
 * Queues the device baseline on the managed Macs: a changed baseline on every Mac, every baseline profile on a
 * newly enrolled Mac and a missing one on a Mac that lacks it; see {@link DeviceBaselineDeliveryService}.
 *
 * Bigger picture:
 * A profile counts as changed when saving it raised its version. The minimum macOS version changes no profile,
 * only the update declaration, whose target is the latest release of its major version. The DeclarativeManagement
 * command carries no tokens: the Mac reads the current ones when it runs it, so a waiting command never points
 * at declarations that changed again. Each Mac is pushed once per change, however many commands it got.
 * A baseline change regenerates nothing while no Mac is ACTIVE, so a newly enrolled Mac without another
 * ACTIVE Mac gets the profiles and update declarations regenerated from the effective baseline; with one, it
 * gets the stored versions, so it never runs a version the other Macs were not sent. A Mac missing a profile
 * gets the stored versions too. Profiles and declarations never stored are saved first. Every save runs under
 * the baseline lock, taken before any device-row lock, and unchanged content keeps its version and token.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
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

    // Tells whether the update declarations were ever stored for a newly enrolled Mac to synchronise.
    private final DeviceDeclarationRepository deviceDeclarationRepository;

    // Cancels superseded baseline commands that are still waiting.
    private final DeviceCommandRepository deviceCommandRepository;

    // Regenerates the profiles and the declarations from the effective baseline.
    private final DeviceBaselineProfileService deviceBaselineProfileService;
    private final DeviceUpdateDeclarationService deviceUpdateDeclarationService;

    // Queues the commands without their own push, then wakes each Mac once.
    private final DeviceProfileService deviceProfileService;
    private final DeviceCommandService deviceCommandService;
    private final DeviceActionCommandBuilder deviceActionCommandBuilder;

    // Serialises the stores of the organization's baseline profiles, before any device-row lock.
    private final DeviceBaselineRepository deviceBaselineRepository;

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
        // Regenerate the profiles and keep the ones whose content changed, which the Macs must install.
        List<DeviceProfile> changedProfiles = findChangedProfiles(organizationId, activeEnrollments);
        // Regenerate the declarations; a changed one needs one synchronisation on each Mac.
        boolean declarationsChanged = isDeclarationChanged(organizationId, activeEnrollments);
        // Every Mac gets the same changed payloads and one push after its last command.
        int queuedCommands = queueOnEachMac(organizationId, activeEnrollments, changedProfiles, declarationsChanged);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.BASELINE_DELIVERED,
                activeEnrollments.size(), queuedCommands);
        return queuedCommands;
    }

    /**
     * The regenerated profiles whose version the save raised, a first save included; without a managed Mac
     * nothing is regenerated, so an organization that never set up Apple can still change its baseline.
     */
    private List<DeviceProfile> findChangedProfiles(UUID organizationId, List<DeviceEnrollment> activeEnrollments) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "findChangedProfiles");
        List<DeviceProfile> changedProfiles = new ArrayList<>();
        // No Mac would receive a regenerated profile now, and signing one needs an Apple connection; the next Mac
        // to enroll gets the profiles regenerated.
        if (activeEnrollments.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.NO_ACTIVE_ENROLLMENT);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED, "findChangedProfiles");
            return changedProfiles;
        }
        Map<String, Integer> versionsBefore = new HashMap<>();
        // Each baseline profile is looked up by its fixed identifier; a profile never stored has no entry.
        for (String identifier : DeviceConstant.BASELINE_PROFILE_IDENTIFIERS) {
            Optional<DeviceProfile> storedProfile =
                    deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, identifier);
            // The version is copied now, as saving the profile may change the same managed row.
            if (storedProfile.isPresent()) {
                versionsBefore.put(identifier, storedProfile.get().getVersion());
            }
        }
        List<DeviceProfile> savedProfiles = deviceBaselineProfileService.saveBaselineProfiles(organizationId);
        // Each saved profile is compared with the version it had before the change.
        for (DeviceProfile savedProfile : savedProfiles) {
            Integer versionBefore = versionsBefore.get(savedProfile.getIdentifier());
            // A first save or a raised version means the Macs run outdated content and must install it.
            if (versionBefore == null || !versionBefore.equals(savedProfile.getVersion())) {
                changedProfiles.add(savedProfile);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "findChangedProfiles");
        return changedProfiles;
    }

    /**
     * Regenerates the declarations and tells whether one changed; without a managed Mac nothing is regenerated
     * until the next Mac enrolls.
     */
    private boolean isDeclarationChanged(UUID organizationId, List<DeviceEnrollment> activeEnrollments) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "isDeclarationChanged");
        boolean declarationsChanged = false;
        // Only a managed Mac would synchronise a regenerated declaration.
        if (!activeEnrollments.isEmpty()) {
            declarationsChanged = deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "isDeclarationChanged");
        return declarationsChanged;
    }

    /**
     * Purpose:
     * Queues the changed payloads on each Mac under its device-row lock, after cancelling the commands they
     * supersede, and wakes each Mac with one push after its last command.
     *
     * Bigger picture:
     * A Mac retired or unenrolled since the list was read is skipped, so the change still commits for the
     * other Macs. A change that alters no payload locks no Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId      the organization that manages the Macs
     * @param activeEnrollments   the Macs Ulak manages, in device order
     * @param changedProfiles     the baseline profiles whose version the change raised
     * @param declarationsChanged whether the change altered a declaration
     * @return how many commands were queued across all Macs
     */
    private int queueOnEachMac(UUID organizationId, List<DeviceEnrollment> activeEnrollments,
            List<DeviceProfile> changedProfiles, boolean declarationsChanged) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "queueOnEachMac");
        int queuedCommands = 0;
        // Nothing changed for the Macs, so no device row is locked.
        if (changedProfiles.isEmpty() && !declarationsChanged) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED, "queueOnEachMac");
            return queuedCommands;
        }
        Instant now = Instant.now();
        // Every Mac, in the device order of the list, gets the same changed payloads.
        for (DeviceEnrollment listedEnrollment : activeEnrollments) {
            UUID deviceId = listedEnrollment.getDeviceId();
            // Lock the device row before its commands change; a Mac retired since the list was read is not found.
            Optional<Device> lockedDevice =
                    deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            // A retired Mac gets nothing, and the change still commits for the other Macs.
            if (lockedDevice.isEmpty()) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                        DeviceBaselineDeliveryServiceLogConstant.DEVICE_RETIRED, deviceId);
                continue;
            }
            // Re-read under the lock: its enrollment may have ended since the list was read.
            Optional<DeviceEnrollment> activeEnrollment = deviceEnrollmentRepository
                    .findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId, DeviceEnrollmentStatus.ACTIVE);
            // A Mac no longer managed gets nothing, and the change still commits for the other Macs.
            if (activeEnrollment.isEmpty()) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                        DeviceBaselineDeliveryServiceLogConstant.ENROLLMENT_ENDED, deviceId);
                continue;
            }
            UUID enrollmentId = activeEnrollment.get().getId();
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
                        DeviceCommandRequestType.DECLARATIVE_MANAGEMENT,
                        DeviceBaselineConstant.WAITING_COMMAND_STATUSES, DeviceCommandStatus.CANCELED, now);
                loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                        DeviceBaselineDeliveryServiceLogConstant.WAITING_COMMANDS_CANCELED, enrollmentId,
                        DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, canceled);
                deviceCommandService.enqueueProfileCommand(organizationId, deviceId,
                        DeviceCommandRequestType.DECLARATIVE_MANAGEMENT,
                        deviceActionCommandBuilder.buildDeclarativeManagement(), null, false);
                queuedCommands++;
            }
            // The Mac got at least one command; one push wakes it for all of them.
            deviceCommandService.requestPush(organizationId, enrollmentId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "queueOnEachMac");
        return queuedCommands;
    }

    @Override
    @Transactional
    public int deliverToNewMac(UUID organizationId, UUID deviceId, UUID enrollmentId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceBaselineDeliveryServiceLogConstant.NEW_MAC_DELIVERING, enrollmentId);
        // A baseline change regenerates the stored payloads only while some Mac is ACTIVE, so they are current
        // only when another Mac is.
        boolean otherMacActive = deviceEnrollmentRepository.existsByOrganizationIdAndStatusAndDeviceIdNot(
                organizationId, DeviceEnrollmentStatus.ACTIVE, deviceId);
        // The baseline profiles in install order, regenerated unless another Mac kept the stored ones current.
        List<DeviceProfile> baselineProfiles = findBaselineProfiles(organizationId, otherMacActive);
        // A new Mac has none of them yet; an install the enrollment already has open is not queued again.
        int queuedInstalls = queueMissingInstalls(organizationId, deviceId, enrollmentId, baselineProfiles,
                List.of());
        // The update declarations the synchronisation serves, stored unless another Mac kept them current.
        saveUpdateDeclarationsWhenOutdated(organizationId, otherMacActive);
        // One synchronisation gives the new Mac the stored update declarations.
        int queuedSyncs = queueDeclarationSync(organizationId, deviceId, enrollmentId);
        // One push wakes the Mac for all of its commands.
        deviceCommandService.requestPush(organizationId, enrollmentId);
        int queuedCommands = queuedInstalls + queuedSyncs;
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.NEW_MAC_DELIVERED,
                enrollmentId, queuedCommands);
        return queuedCommands;
    }

    @Override
    @Transactional
    public int deliverMissingProfiles(UUID organizationId, UUID deviceId, UUID enrollmentId,
            List<String> installedProfileIdentifiers) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceBaselineDeliveryServiceLogConstant.MISSING_PROFILES_DELIVERING, enrollmentId,
                installedProfileIdentifiers.size());
        // The Mac is ACTIVE, so every baseline change regenerated the stored profiles; saved only when one was
        // never stored.
        List<DeviceProfile> baselineProfiles = findBaselineProfiles(organizationId, true);
        // Each profile the Mac lacks is queued, unless an install of it is still open; the Mac is connected
        // now and fetches it in this session, so no push is needed.
        int queuedInstalls = queueMissingInstalls(organizationId, deviceId, enrollmentId, baselineProfiles,
                installedProfileIdentifiers);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                DeviceBaselineDeliveryServiceLogConstant.MISSING_PROFILES_DELIVERED, enrollmentId, queuedInstalls);
        return queuedInstalls;
    }

    @Override
    @Transactional
    public void lockBaseline(UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.BASELINE_LOCKING);
        // The same key as a baseline change, so a promotion and a change of one organization serialise.
        deviceBaselineRepository.lockBaseline(String.format(DeviceBaselineConstant.BASELINE_LOCK_KEY, organizationId));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.BASELINE_LOCKED);
    }

    @Override
    @Transactional
    public boolean lockBaselineWhileProfilesMissing(UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceBaselineDeliveryServiceLogConstant.MISSING_PROFILES_CHECKING);
        // Read without a lock: profiles are never deleted, so a complete set stays complete.
        boolean profileMissing = isBaselineProfileMissing(organizationId);
        // Only a missing profile is stored by the answer, so only then is the baseline lock needed.
        lockBaselineWhenMissing(profileMissing, organizationId);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceBaselineDeliveryServiceLogConstant.MISSING_PROFILES_CHECKED, profileMissing);
        return profileMissing;
    }

    /** Tells whether one of the organization's baseline profiles was never stored. */
    private boolean isBaselineProfileMissing(UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "isBaselineProfileMissing");
        long storedProfiles = deviceProfileRepository.countByOrganizationIdAndIdentifierIn(organizationId,
                DeviceConstant.BASELINE_PROFILE_INSTALL_ORDER);
        boolean profileMissing = storedProfiles < DeviceConstant.BASELINE_PROFILE_INSTALL_ORDER.size();
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "isBaselineProfileMissing");
        return profileMissing;
    }

    /** Takes the baseline lock when a profile is missing; a complete set takes none. */
    private void lockBaselineWhenMissing(boolean profileMissing, UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "lockBaselineWhenMissing");
        // A complete set is only read, which needs no lock.
        if (profileMissing) {
            deviceBaselineRepository.lockBaseline(
                    String.format(DeviceBaselineConstant.BASELINE_LOCK_KEY, organizationId));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "lockBaselineWhenMissing");
    }

    /**
     * The stored baseline profiles in install order while they are current. Profiles that may be outdated, or an
     * organization that never stored all of them, such as one that still follows the defaults, get them saved
     * from its effective baseline now; unchanged content keeps its version and is not signed again.
     */
    private List<DeviceProfile> findBaselineProfiles(UUID organizationId, boolean storedProfilesCurrent) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "findBaselineProfiles");
        List<DeviceProfile> storedProfiles = new ArrayList<>();
        // Each baseline profile is looked up by its fixed identifier, in the order a Mac installs them.
        for (String identifier : DeviceConstant.BASELINE_PROFILE_INSTALL_ORDER) {
            Optional<DeviceProfile> storedProfile =
                    deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, identifier);
            // A profile never stored has nothing to install yet.
            if (storedProfile.isPresent()) {
                storedProfiles.add(storedProfile.get());
            }
        }
        // Every profile is stored and current, so the Macs get the versions they all share.
        if (storedProfilesCurrent && storedProfiles.size() == DeviceConstant.BASELINE_PROFILE_INSTALL_ORDER.size()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED, "findBaselineProfiles");
            return storedProfiles;
        }
        // A profile was never stored or may be outdated: build and store all of them from the effective baseline.
        List<DeviceProfile> savedProfiles = deviceBaselineProfileService.saveBaselineProfiles(organizationId);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "findBaselineProfiles");
        return savedProfiles;
    }

    /**
     * Queues InstallProfile, without its own push, for each baseline profile the Mac did not report as installed
     * and has no open install of, in install order; returns how many were queued.
     */
    private int queueMissingInstalls(UUID organizationId, UUID deviceId, UUID enrollmentId,
            List<DeviceProfile> baselineProfiles, List<String> installedProfileIdentifiers) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "queueMissingInstalls");
        int queuedInstalls = 0;
        // Every baseline profile, in the order a Mac installs them.
        for (DeviceProfile baselineProfile : baselineProfiles) {
            String identifier = baselineProfile.getIdentifier();
            // A profile the Mac reported as installed needs nothing.
            if (installedProfileIdentifiers.contains(identifier)) {
                continue;
            }
            boolean installOpen = deviceCommandRepository
                    .existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(enrollmentId,
                            DeviceCommandRequestType.INSTALL_PROFILE, identifier, DeviceConstant.OPEN_COMMAND_STATUSES);
            // An install still open reaches the Mac anyway, so a second one would only pile up.
            if (installOpen) {
                loggingService.debug(LOG_PREFIX, LogLayer.SERVICE,
                        DeviceBaselineDeliveryServiceLogConstant.COMMAND_STILL_OPEN, enrollmentId,
                        DeviceCommandRequestType.INSTALL_PROFILE, identifier);
                continue;
            }
            deviceProfileService.installProfile(organizationId, deviceId, baselineProfile.getId(), false);
            queuedInstalls++;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "queueMissingInstalls");
        return queuedInstalls;
    }

    /**
     * Stores the update declarations from the effective baseline when no other Mac kept them current or they were
     * never stored, such as for an organization that still follows the defaults; unchanged ones keep their token.
     */
    private void saveUpdateDeclarationsWhenOutdated(UUID organizationId, boolean otherMacActive) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "saveUpdateDeclarationsWhenOutdated");
        // The activation is stored with every save, so it tells whether the declarations were ever stored.
        boolean declarationsStored = deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId,
                DeviceUpdateDeclarationConstant.ACTIVATION_IDENTIFIER).isPresent();
        // Another ACTIVE Mac had every baseline change stored for it, so a stored set is served as it is.
        if (!otherMacActive || !declarationsStored) {
            boolean declarationsChanged = deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.NEW_MAC_DECLARATIONS_SAVED, declarationsChanged);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "saveUpdateDeclarationsWhenOutdated");
    }

    /** Queues one DeclarativeManagement without its own push, unless one is still open; returns 1 when queued. */
    private int queueDeclarationSync(UUID organizationId, UUID deviceId, UUID enrollmentId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_STARTING,
                "queueDeclarationSync");
        boolean syncOpen = deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndStatusIn(enrollmentId,
                DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, DeviceConstant.OPEN_COMMAND_STATUSES);
        // An open synchronisation reads the current declarations when the Mac runs it, so it covers this one.
        if (syncOpen) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.COMMAND_STILL_OPEN, enrollmentId,
                    DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, null);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED, "queueDeclarationSync");
            return 0;
        }
        deviceCommandService.enqueueProfileCommand(organizationId, deviceId,
                DeviceCommandRequestType.DECLARATIVE_MANAGEMENT,
                deviceActionCommandBuilder.buildDeclarativeManagement(), null, false);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineDeliveryServiceLogConstant.STEP_FINISHED,
                "queueDeclarationSync");
        return 1;
    }
}
