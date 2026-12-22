package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DevicePackageServiceLogConstant;
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;
import com.korur.oba.shrine.device.repository.DevicePackageInstallRepository;
import com.korur.oba.shrine.device.service.DevicePackageQueryService;

/**
 * Purpose:
 * Reads which Macs still need a package; see {@link DevicePackageQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DevicePackageQueryServiceImpl implements DevicePackageQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DevicePackageQueryServiceImpl.class);

    private final DevicePackageInstallRepository devicePackageInstallRepository;
    private final LoggingService loggingService;

    @Override
    public List<DevicePackageTargetProjection> listMacsMissingPackage(String identifier, int limit) {
        // Record which app is asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.MISSING_LISTING,
                identifier, limit);
        // Only a Mac under management now receives commands, so the query reads ACTIVE enrollments only.
        List<DevicePackageTargetProjection> macsMissingPackage = devicePackageInstallRepository
                .findMacsMissingPackage(identifier, limit);
        // Record how many Macs still need it.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.MISSING_LISTED,
                identifier, macsMissingPackage.size());
        return macsMissingPackage;
    }
}
