package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;
import com.korur.oba.shrine.device.constant.service.DeviceBaselineServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.request.DeviceBaselineUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.entity.DeviceBaseline;
import com.korur.oba.shrine.device.mapper.DeviceBaselineMapper;
import com.korur.oba.shrine.device.repository.DeviceBaselineRepository;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceBaselineService;
import com.korur.oba.shrine.device.validator.DeviceBaselineValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Replaces an organization's device baseline for an OWNER; see {@link DeviceBaselineService}.
 *
 * Bigger picture:
 * The version the OWNER read is checked under the organization's baseline lock, so a change made from an older
 * copy never overwrites a newer one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DeviceBaselineServiceImpl implements DeviceBaselineService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceBaselineServiceImpl.class);

    // Takes the baseline lock and stores the organization's row.
    private final DeviceBaselineRepository deviceBaselineRepository;

    // Reads the baseline in force: the organization's row, or the defaults.
    private final DeviceBaselineQueryService deviceBaselineQueryService;

    // Builds the stored row.
    private final DeviceBaselineMapper deviceBaselineMapper;

    // Refuses a change made from an older copy.
    private final DeviceBaselineValidator deviceBaselineValidator;

    // Records the start, the change and the outcome.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DeviceBaselineResponse updateBaseline(User actor, UUID organizationId, DeviceBaselineUpdateRequest request) {
        // Record what was asked; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.BASELINE_UPDATING);
        // Serialise the organization's baseline changes, so parallel requests cannot both insert the first row or
        // both pass the version check.
        deviceBaselineRepository.lockBaseline(String.format(DeviceBaselineConstant.BASELINE_LOCK_KEY, organizationId));
        // The organization's row, read under the lock; empty while it follows the defaults.
        Optional<DeviceBaseline> storedBaseline = deviceBaselineRepository.findByOrganizationId(organizationId);
        // A change made from an older copy than the one stored now is refused before anything is written.
        deviceBaselineValidator.ensureVersion(organizationId, storedBaseline, request.version());
        // What the Macs follow now: the organization's own baseline, or the defaults.
        DeviceBaselineEntry baselineBefore = deviceBaselineQueryService.getEffectiveBaseline(organizationId);
        // A request equal to what the Macs follow changes nothing, so nothing is written.
        boolean baselineChanged = isBaselineChanged(baselineBefore, request);
        // Store the requested baseline in the organization's one row, starting the row on the first change.
        saveChangedBaseline(actor, organizationId, storedBaseline, request, baselineChanged);
        // The baseline in force after the request, with who changed it last and when, is what the Policy tab shows.
        DeviceBaselineResponse baselineAfter = deviceBaselineQueryService.getBaseline(organizationId);
        // Record whether the request changed the baseline.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.BASELINE_UPDATED,
                baselineChanged);
        return baselineAfter;
    }

    /** Whether the request differs from the baseline in force in any of its six settings. */
    private boolean isBaselineChanged(DeviceBaselineEntry baselineBefore, DeviceBaselineUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_STARTING,
                "isBaselineChanged");
        boolean baselineChanged = baselineBefore.fileVaultRequired() != request.fileVaultRequired()
                || baselineBefore.firewallEnabled() != request.firewallEnabled()
                || baselineBefore.screenLockSeconds() != request.screenLockSeconds()
                || baselineBefore.minimumPasswordLength() != request.minimumPasswordLength()
                || baselineBefore.updateDeadlineDays() != request.updateDeadlineDays()
                || !baselineBefore.minimumMacosVersion().equals(request.minimumMacosVersion());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_FINISHED,
                "isBaselineChanged");
        return baselineChanged;
    }

    /** Stores a changed baseline in the organization's one row; a request that changed nothing writes no row. */
    private void saveChangedBaseline(User actor, UUID organizationId,
            Optional<DeviceBaseline> storedBaseline, DeviceBaselineUpdateRequest request, boolean baselineChanged) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_STARTING,
                "saveChangedBaseline");
        // An unchanged request keeps the stored row, or keeps an organization on the defaults without a row.
        if (!baselineChanged) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.BASELINE_UNCHANGED);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_FINISHED,
                    "saveChangedBaseline");
            return;
        }
        DeviceBaseline baseline;
        // The stored row keeps its id; the organization's first change starts its row.
        if (storedBaseline.isPresent()) {
            baseline = storedBaseline.get();
            deviceBaselineMapper.updateEntity(baseline, request);
        } else {
            baseline = deviceBaselineMapper.toEntity(organizationId, request);
        }
        baseline.setUpdatedByUserId(actor.getId());
        DeviceBaseline savedBaseline = deviceBaselineRepository.save(baseline);
        // The change itself is the business event.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.BASELINE_CHANGED,
                savedBaseline.getId());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_FINISHED,
                "saveChangedBaseline");
    }
}
