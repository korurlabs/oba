package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.util.ComplianceDeviceVersionUtil;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceUpdateDeclarationConstant;
import com.korur.oba.shrine.device.constant.service.DeviceUpdateDeclarationServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceDeclarationService;
import com.korur.oba.shrine.device.service.DeviceUpdateDeclarationService;

/**
 * Purpose:
 * Stores the macOS update declarations; see {@link DeviceUpdateDeclarationService}.
 *
 * Bigger picture:
 * Server tokens and the unchanged-content rule come from {@link DeviceDeclarationService}, which alone writes
 * declarations. Apple's security releases are read through {@link AppleSecurityReleaseQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DeviceUpdateDeclarationServiceImpl implements DeviceUpdateDeclarationService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceUpdateDeclarationServiceImpl.class);

    // Reads the organization's own baseline, or the defaults.
    private final DeviceBaselineQueryService deviceBaselineQueryService;

    // Reads Apple's security releases, from which the target version is chosen.
    private final AppleSecurityReleaseQueryService appleSecurityReleaseQueryService;

    // Reads the stored enforcement, whose deadline start day stays while its target version stays.
    private final DeviceDeclarationRepository deviceDeclarationRepository;

    // Stores each declaration with a new server token when it changed.
    private final DeviceDeclarationService deviceDeclarationService;

    // Gives the day a new target version's deadline counts from.
    private final Clock clock;

    // Records the start and the outcome.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public boolean saveUpdateDeclarations(UUID organizationId) {
        // Record what was asked; the payloads are never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceUpdateDeclarationServiceLogConstant.UPDATE_DECLARATIONS_SAVING);
        // The organization's own baseline, or the defaults when it never set one.
        DeviceBaselineEntry baseline = deviceBaselineQueryService.getEffectiveBaseline(organizationId);
        // Apple's latest security release of the baseline minimum's major version; empty while there is none.
        Optional<String> targetVersion = selectTargetVersion(baseline);
        // The enforcement the Macs hold now, if the organization has one.
        Optional<DeviceDeclaration> storedEnforcement = deviceDeclarationRepository.findByOrganizationIdAndIdentifier(
                organizationId, DeviceUpdateDeclarationConstant.ENFORCEMENT_IDENTIFIER);
        // Every Mac below the target version installs it by the deadline; no target saves no enforcement.
        boolean enforcementChanged = saveEnforcement(organizationId, baseline, targetVersion, storedEnforcement);
        // Store the subscriptions that make each Mac report its update state and macOS version.
        boolean subscriptionsChanged = deviceDeclarationService.saveDeclaration(organizationId,
                DeviceUpdateDeclarationConstant.STATUS_SUBSCRIPTIONS_IDENTIFIER,
                DeviceUpdateDeclarationConstant.STATUS_SUBSCRIPTIONS_TYPE,
                DeviceUpdateDeclarationConstant.STATUS_SUBSCRIPTIONS_PAYLOAD);
        // Store the activation, without which a Mac applies none of the configurations it names.
        boolean activationChanged = deviceDeclarationService.saveDeclaration(organizationId,
                DeviceUpdateDeclarationConstant.ACTIVATION_IDENTIFIER, DeviceUpdateDeclarationConstant.ACTIVATION_TYPE,
                buildActivationPayload(targetVersion));
        // Record which declarations changed.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceUpdateDeclarationServiceLogConstant.UPDATE_DECLARATIONS_SAVED, enforcementChanged,
                subscriptionsChanged, activationChanged);
        // The caller tells the Macs when any of the three changed.
        return enforcementChanged || subscriptionsChanged || activationChanged;
    }

    /**
     * The target version: Apple's latest security release within the major version of the baseline's minimum
     * macOS version (minimum 14.0 gives the latest 14.x). The minimum itself is never pushed, because it only
     * judges a Mac. Empty while no release of that major version is stored, so no version is guessed.
     */
    private Optional<String> selectTargetVersion(DeviceBaselineEntry baseline) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceUpdateDeclarationServiceLogConstant.STEP_STARTING,
                "selectTargetVersion");
        Integer majorVersion = ComplianceDeviceVersionUtil.findMajorVersion(baseline.minimumMacosVersion());
        List<AppleSecurityReleaseEntry> releases = new ArrayList<>();
        // A minimum that is not a macOS version names no major version, and so no release.
        if (majorVersion != null) {
            releases = appleSecurityReleaseQueryService.listReleasesOfMajorVersions(Set.of(majorVersion));
        }
        String latestVersion = null;
        // The highest version wins; the releases come in no particular order.
        for (AppleSecurityReleaseEntry release : releases) {
            Integer comparison = ComplianceDeviceVersionUtil.compareVersions(release.productVersion(), latestVersion);
            // The first release, or one above the latest so far, becomes the latest.
            if (latestVersion == null || (comparison != null && comparison > 0)) {
                latestVersion = release.productVersion();
            }
        }
        // Without a release of the major version Apple has nothing to install yet.
        if (latestVersion == null) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceUpdateDeclarationServiceLogConstant.TARGET_RELEASE_MISSING, majorVersion);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceUpdateDeclarationServiceLogConstant.STEP_FINISHED,
                "selectTargetVersion", latestVersion);
        return Optional.ofNullable(latestVersion);
    }

    /**
     * Saves the enforcement of the target version. Its deadline is the baseline's update deadline days from
     * the day the target version was first saved, at the end of that working day: the day stays while the
     * target version stays, so a repeated save keeps the token and a change of only the days moves the deadline.
     * Without a target version nothing is saved and nothing changed.
     */
    private boolean saveEnforcement(UUID organizationId, DeviceBaselineEntry baseline, Optional<String> targetVersion,
            Optional<DeviceDeclaration> storedEnforcement) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceUpdateDeclarationServiceLogConstant.STEP_STARTING,
                "saveEnforcement");
        boolean enforcementChanged = false;
        // No release to install yet: the Macs get no enforcement rather than a guessed one.
        if (targetVersion.isPresent()) {
            LocalDate deadlineStartDay = LocalDate.now(clock);
            // A stored enforcement of the same target version keeps the day its deadline counts from.
            if (storedEnforcement.isPresent() && storedEnforcement.get().getDeadlineStartDay() != null
                    && targetVersion.get().equals(storedEnforcement.get().getPayload().get(
                            DeviceUpdateDeclarationConstant.KEY_TARGET_OS_VERSION))) {
                deadlineStartDay = storedEnforcement.get().getDeadlineStartDay();
            }
            Map<String, Object> enforcementPayload = new HashMap<>();
            enforcementPayload.put(DeviceUpdateDeclarationConstant.KEY_TARGET_OS_VERSION, targetVersion.get());
            enforcementPayload.put(DeviceUpdateDeclarationConstant.KEY_TARGET_LOCAL_DATE_TIME,
                    deadlineStartDay.plusDays(baseline.updateDeadlineDays())
                            .atTime(DeviceUpdateDeclarationConstant.DEADLINE_TIME)
                            .format(DeviceUpdateDeclarationConstant.TARGET_LOCAL_DATE_TIME_FORMAT));
            // An unchanged payload keeps its server token.
            enforcementChanged = deviceDeclarationService.saveDeclaration(organizationId,
                    DeviceUpdateDeclarationConstant.ENFORCEMENT_IDENTIFIER,
                    DeviceUpdateDeclarationConstant.ENFORCEMENT_TYPE, enforcementPayload, deadlineStartDay);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceUpdateDeclarationServiceLogConstant.STEP_FINISHED,
                "saveEnforcement", enforcementChanged);
        return enforcementChanged;
    }

    /** The activation payload: the status subscriptions always, and the enforcement only when one is saved. */
    private Map<String, Object> buildActivationPayload(Optional<String> targetVersion) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceUpdateDeclarationServiceLogConstant.STEP_STARTING,
                "buildActivationPayload");
        List<String> configurations = new ArrayList<>();
        // An activation naming a declaration that was never saved would leave the Mac reporting it missing.
        if (targetVersion.isPresent()) {
            configurations.add(DeviceUpdateDeclarationConstant.ENFORCEMENT_IDENTIFIER);
        }
        configurations.add(DeviceUpdateDeclarationConstant.STATUS_SUBSCRIPTIONS_IDENTIFIER);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceUpdateDeclarationServiceLogConstant.STEP_FINISHED,
                "buildActivationPayload", configurations.size());
        return Map.of(DeviceUpdateDeclarationConstant.KEY_STANDARD_CONFIGURATIONS, configurations);
    }
}
