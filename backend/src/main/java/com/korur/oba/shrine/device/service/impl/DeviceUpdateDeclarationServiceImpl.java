package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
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
 * declarations.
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

    // Reads the stored enforcement, whose deadline stays while its target version stays.
    private final DeviceDeclarationRepository deviceDeclarationRepository;

    // Stores each declaration with a new server token when it changed.
    private final DeviceDeclarationService deviceDeclarationService;

    // Gives the day a new deadline counts from.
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
        // The enforcement the Macs hold now, if the organization has one.
        Optional<DeviceDeclaration> storedEnforcement = deviceDeclarationRepository.findByOrganizationIdAndIdentifier(
                organizationId, DeviceUpdateDeclarationConstant.ENFORCEMENT_IDENTIFIER);
        // The deadline stays while the target version stays; a new target version gets the full number of days.
        String deadline = selectDeadline(storedEnforcement, baseline);
        // Every Mac below the baseline's minimum version installs it by the deadline.
        Map<String, Object> enforcementPayload = buildEnforcementPayload(baseline, deadline);
        // Store the enforcement; an unchanged payload keeps its server token.
        boolean enforcementChanged = deviceDeclarationService.saveDeclaration(organizationId,
                DeviceUpdateDeclarationConstant.ENFORCEMENT_IDENTIFIER,
                DeviceUpdateDeclarationConstant.ENFORCEMENT_TYPE, enforcementPayload);
        // Store the subscriptions that make each Mac report its update state and macOS version.
        boolean subscriptionsChanged = deviceDeclarationService.saveDeclaration(organizationId,
                DeviceUpdateDeclarationConstant.STATUS_SUBSCRIPTIONS_IDENTIFIER,
                DeviceUpdateDeclarationConstant.STATUS_SUBSCRIPTIONS_TYPE,
                DeviceUpdateDeclarationConstant.STATUS_SUBSCRIPTIONS_PAYLOAD);
        // Store the activation, without which a Mac applies neither of the two.
        boolean activationChanged = deviceDeclarationService.saveDeclaration(organizationId,
                DeviceUpdateDeclarationConstant.ACTIVATION_IDENTIFIER, DeviceUpdateDeclarationConstant.ACTIVATION_TYPE,
                DeviceUpdateDeclarationConstant.ACTIVATION_PAYLOAD);
        // Record which declarations changed.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceUpdateDeclarationServiceLogConstant.UPDATE_DECLARATIONS_SAVED, enforcementChanged,
                subscriptionsChanged, activationChanged);
        // The caller tells the Macs when any of the three changed.
        return enforcementChanged || subscriptionsChanged || activationChanged;
    }

    /**
     * The stored deadline when the stored enforcement targets the same version, so a repeated save keeps the
     * token and a Mac's deadline never moves away; otherwise the baseline's days from today, at the end of the
     * working day.
     */
    private String selectDeadline(Optional<DeviceDeclaration> storedEnforcement, DeviceBaselineEntry baseline) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceUpdateDeclarationServiceLogConstant.STEP_STARTING,
                "selectDeadline");
        String deadline = LocalDate.now(clock).plusDays(baseline.updateDeadlineDays())
                .atTime(DeviceUpdateDeclarationConstant.DEADLINE_TIME)
                .format(DeviceUpdateDeclarationConstant.TARGET_LOCAL_DATE_TIME_FORMAT);
        // A stored enforcement of the same target version keeps its deadline.
        if (storedEnforcement.isPresent()) {
            Map<String, Object> storedPayload = storedEnforcement.get().getPayload();
            Object storedTarget = storedPayload.get(DeviceUpdateDeclarationConstant.KEY_TARGET_OS_VERSION);
            Object storedDeadline = storedPayload.get(DeviceUpdateDeclarationConstant.KEY_TARGET_LOCAL_DATE_TIME);
            // Only a deadline stored as text is kept; any other shape is replaced by a new one.
            if (baseline.minimumMacosVersion().equals(storedTarget) && storedDeadline instanceof String storedText) {
                deadline = storedText;
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceUpdateDeclarationServiceLogConstant.STEP_FINISHED,
                "selectDeadline", deadline);
        return deadline;
    }

    /** The enforcement payload: the baseline's minimum macOS version and the deadline to install it by. */
    private Map<String, Object> buildEnforcementPayload(DeviceBaselineEntry baseline, String deadline) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceUpdateDeclarationServiceLogConstant.STEP_STARTING,
                "buildEnforcementPayload");
        Map<String, Object> enforcementPayload = new HashMap<>();
        enforcementPayload.put(DeviceUpdateDeclarationConstant.KEY_TARGET_OS_VERSION, baseline.minimumMacosVersion());
        enforcementPayload.put(DeviceUpdateDeclarationConstant.KEY_TARGET_LOCAL_DATE_TIME, deadline);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceUpdateDeclarationServiceLogConstant.STEP_FINISHED,
                "buildEnforcementPayload", enforcementPayload.size());
        return enforcementPayload;
    }
}
