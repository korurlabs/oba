package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.validator.DevicePackageValidatorLogConstant;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;

/**
 * Purpose:
 * The rules of installing and no longer requiring a device package, each refusal logged before the throw.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DevicePackageValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DevicePackageValidator.class);

    private final DevicePackageRepository devicePackageRepository;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the package of the organization, or refuses with 404.
     *
     * Bigger picture:
     * Another organization's package reads as missing, so an id reveals nothing to another tenant.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the request
     * @param packageId      the device package ID
     * @return the package
     * @throws NotFoundException DEV_NOT_006 when the organization has no package with the ID
     */
    public DevicePackage ensurePackageExists(UUID organizationId, UUID packageId) {
        return devicePackageRepository.findByIdAndOrganizationId(packageId, organizationId).orElseThrow(() -> {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DevicePackageValidatorLogConstant.PACKAGE_NOT_FOUND,
                    packageId);
            return new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_PACKAGE_FOUND);
        });
    }

    /**
     * Purpose:
     * Returns the package of an app the organization requires, locked until the transaction ends, or refuses
     * with 404.
     *
     * Bigger picture:
     * An app no longer required and another organization's app read as missing, the same as in the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the request
     * @param packageId      the device package ID
     * @return the locked package
     * @throws NotFoundException DEV_NOT_006 when the organization requires no app with the ID
     */
    public DevicePackage ensureRequiredPackageExistsForUpdate(UUID organizationId, UUID packageId) {
        return devicePackageRepository.findRequiredForUpdate(packageId, organizationId).orElseThrow(() -> {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DevicePackageValidatorLogConstant.PACKAGE_NOT_FOUND,
                    packageId);
            return new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_PACKAGE_FOUND);
        });
    }
}
