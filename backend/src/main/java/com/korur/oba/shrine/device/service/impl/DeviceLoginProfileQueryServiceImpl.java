package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceLoginProfileConstant;
import com.korur.oba.shrine.device.constant.service.DeviceLoginProfileServiceLogConstant;
import com.korur.oba.shrine.device.dto.projection.DeviceAppListTargetProjection;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.repository.DeviceLoginProfileRepository;
import com.korur.oba.shrine.device.service.DeviceLoginProfileQueryService;

/**
 * Purpose:
 * Reads which Macs still need a login profile; see {@link DeviceLoginProfileQueryService}.
 *
 * Bigger picture:
 * The list spans every organization on purpose, because the scheduled delivery serves them all; each Mac is
 * checked again under its own organization when it is claimed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceLoginProfileQueryServiceImpl implements DeviceLoginProfileQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceLoginProfileQueryServiceImpl.class);

    private final DeviceLoginProfileRepository deviceLoginProfileRepository;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    public List<DeviceLoginProfileTargetProjection> listMacsMissingLoginProfile(int limit) {
        // Record how many Macs are asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.MISSING_LISTING,
                limit);
        // One time for the whole list, measured with the same intervals as the claim of a single Mac.
        Instant now = Instant.now(clock);
        // The Macs with the login app and no working profile, claimed by no run within the request interval.
        List<DeviceLoginProfileTargetProjection> macs = deviceLoginProfileRepository.findMacsMissingLoginProfile(
                DeviceLoginProfileConstant.LOGIN_APP_IDENTIFIER,
                now.minus(DeviceLoginProfileConstant.REQUEST_INTERVAL),
                now.minus(DeviceLoginProfileConstant.RETRY_INTERVAL), limit);
        // Record how many Macs need a profile.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.MISSING_LISTED,
                macs.size());
        return macs;
    }

    @Override
    public List<DeviceAppListTargetProjection> listMacsToAskForTheirApps(int limit) {
        // Record how many Macs are asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.APP_LISTS_LISTING,
                limit);
        // One time for the whole list: the app gets time to download, a Mac is asked at most once an interval,
        // and a Mac that still has no app after a day is left to its daily list.
        Instant now = Instant.now(clock);
        // The Macs that accepted the login app within that window and have not listed it since.
        List<DeviceAppListTargetProjection> macs = deviceLoginProfileRepository.findMacsToAskForTheirApps(
                DeviceLoginProfileConstant.LOGIN_APP_IDENTIFIER,
                now.minus(DeviceLoginProfileConstant.APP_LIST_PERIOD),
                now.minus(DeviceLoginProfileConstant.APP_DOWNLOAD_TIME),
                now.minus(DeviceLoginProfileConstant.APP_LIST_INTERVAL), limit);
        // Record how many Macs were found.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.APP_LISTS_LISTED,
                macs.size());
        return macs;
    }
}
