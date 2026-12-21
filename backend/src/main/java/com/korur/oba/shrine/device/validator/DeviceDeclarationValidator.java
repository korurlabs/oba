package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceDeclarationConstant;
import com.korur.oba.shrine.device.constant.validator.DeviceDeclarationValidatorLogConstant;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * Purpose:
 * The rules of storing a declaration, each refusal logged before the throw. A Mac sorts declarations into
 * Apple's four classes by the start of their type, so a declaration of another type would reach no Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class DeviceDeclarationValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceDeclarationValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures the declaration type starts with one of Apple's four declaration classes: activation, asset,
     * configuration or management.
     *
     * @param type the declaration type, such as com.apple.configuration.softwareupdate.enforcement.specific
     * @throws ValidationException DEV_VAL_001 when the type starts with no known class
     */
    public void ensureKnownDeclarationClass(String type) {
        if (type.startsWith(DeviceDeclarationConstant.TYPE_PREFIX_ACTIVATION)
                || type.startsWith(DeviceDeclarationConstant.TYPE_PREFIX_ASSET)
                || type.startsWith(DeviceDeclarationConstant.TYPE_PREFIX_CONFIGURATION)
                || type.startsWith(DeviceDeclarationConstant.TYPE_PREFIX_MANAGEMENT)) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                DeviceDeclarationValidatorLogConstant.DECLARATION_CLASS_UNKNOWN, type);
        throw new ValidationException(ExceptionDomainDeviceError.VAL_DECLARATION_CLASS_UNKNOWN);
    }
}
