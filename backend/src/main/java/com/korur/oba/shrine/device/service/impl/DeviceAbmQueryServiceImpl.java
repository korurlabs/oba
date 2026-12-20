package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceAbmConstant;
import com.korur.oba.shrine.device.constant.service.DeviceAbmServiceLogConstant;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceAbmQueryService;

/**
 * Purpose:
 * Reads the Macs waiting for the enrollment profile; see {@link DeviceAbmQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceAbmQueryServiceImpl implements DeviceAbmQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceAbmQueryServiceImpl.class);

    private final DeviceRepository deviceRepository;
    private final LoggingService loggingService;

    @Override
    public List<String> listSerialNumbersAwaitingProfile(UUID organizationId, String profileUuid, int limit) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmServiceLogConstant.AWAITING_PROFILE_LISTING,
                organizationId);
        // Before a profile is defined every listed Mac waits; the query compares with an empty text then.
        String comparedProfile = Objects.requireNonNullElse(profileUuid, DeviceAbmConstant.NO_PROFILE);
        // The listed Macs without the profile, one batch.
        List<String> serialNumbers = deviceRepository.findSerialNumbersAwaitingProfile(organizationId,
                comparedProfile, PageRequest.of(0, limit));
        // Record how many wait.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmServiceLogConstant.AWAITING_PROFILE_LISTED,
                organizationId, serialNumbers.size());
        return serialNumbers;
    }

    @Override
    public List<String> listSerialNumbersNotListedSince(UUID organizationId, Instant listedSince) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmServiceLogConstant.NOT_LISTED_LISTING,
                organizationId, listedSince);
        // The assigned, not removed Macs the full read did not name.
        List<String> serialNumbers = deviceRepository.findSerialNumbersNotListedSince(organizationId, listedSince);
        // Record how many were not named.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmServiceLogConstant.NOT_LISTED_LISTED,
                organizationId, serialNumbers.size());
        return serialNumbers;
    }
}
