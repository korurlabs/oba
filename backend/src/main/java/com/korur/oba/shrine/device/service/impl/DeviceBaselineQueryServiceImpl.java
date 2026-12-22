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
import com.korur.oba.shrine.device.constant.service.DeviceBaselineQueryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.entity.DeviceBaseline;
import com.korur.oba.shrine.device.mapper.DeviceBaselineMapper;
import com.korur.oba.shrine.device.repository.DeviceBaselineRepository;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;

/**
 * Purpose:
 * Reads an organization's device baseline; see {@link DeviceBaselineQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceBaselineQueryServiceImpl implements DeviceBaselineQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceBaselineQueryServiceImpl.class);

    private final DeviceBaselineRepository deviceBaselineRepository;
    private final DeviceBaselineMapper deviceBaselineMapper;
    private final LoggingService loggingService;

    @Override
    public DeviceBaselineEntry getEffectiveBaseline(UUID organizationId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceBaselineQueryServiceLogConstant.EFFECTIVE_BASELINE_READING);
        // The baseline the organization set, if any.
        Optional<DeviceBaseline> baseline = deviceBaselineRepository.findByOrganizationId(organizationId);
        // The row when there is one, the defaults otherwise.
        DeviceBaselineEntry effectiveBaseline = buildEffectiveBaseline(baseline);
        // Record whether the defaults apply.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceBaselineQueryServiceLogConstant.EFFECTIVE_BASELINE_READ, effectiveBaseline.defaults());
        return effectiveBaseline;
    }

    @Override
    public DeviceBaselineResponse getBaseline(UUID organizationId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineQueryServiceLogConstant.BASELINE_GETTING);
        // The baseline the organization set, if any; nothing is written.
        Optional<DeviceBaseline> baseline = deviceBaselineRepository.findByOrganizationId(organizationId);
        // The row with its editor and change time when there is one, the defaults otherwise.
        DeviceBaselineResponse response = buildBaselineResponse(baseline);
        // Record whether the defaults apply.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineQueryServiceLogConstant.BASELINE_GOT,
                baseline.isEmpty());
        return response;
    }

    // The organization's own baseline wins; an organization that never set one follows the defaults.
    private DeviceBaselineEntry buildEffectiveBaseline(Optional<DeviceBaseline> baseline) {
        if (baseline.isPresent()) {
            return deviceBaselineMapper.toEntry(baseline.get());
        }
        return deviceBaselineMapper.toDefaultEntry();
    }

    // The Policy tab shows who changed the organization's own baseline and when; the defaults have no editor.
    private DeviceBaselineResponse buildBaselineResponse(Optional<DeviceBaseline> baseline) {
        if (baseline.isPresent()) {
            return deviceBaselineMapper.toResponse(baseline.get());
        }
        return deviceBaselineMapper.toDefaultResponse();
    }
}
