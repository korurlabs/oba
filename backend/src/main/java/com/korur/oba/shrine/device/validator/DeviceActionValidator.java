package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Locale;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceActionConstant;
import com.korur.oba.shrine.device.constant.validator.DeviceActionValidatorLogConstant;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * Purpose:
 * The rules of locking or erasing a Mac: the OWNER typed back the Mac's serial, and the organization has
 * lock and erase budget left. Each refusal is logged before the throw and queues nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class DeviceActionValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceActionValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures the serial the OWNER typed is the device's own. Case and surrounding spaces are ignored,
     * because a serial is read off a label and typed by hand.
     *
     * @param device              the device the path names
     * @param typedSerialNumber   the serial from the request body
     * @throws BadRequestException DEV_API_001 when the serials differ
     */
    public void ensureSerialNumberConfirmed(Device device, String typedSerialNumber) {
        String typed = typedSerialNumber.trim().toUpperCase(Locale.ROOT);
        String enrolled = device.getSerialNumber().toUpperCase(Locale.ROOT);
        if (typed.equals(enrolled)) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceActionValidatorLogConstant.SERIAL_NUMBER_MISMATCH,
                device.getId());
        throw new BadRequestException(ExceptionDomainDeviceError.API_SERIAL_NUMBER_MISMATCH);
    }

    /**
     * Ensures the organization queued fewer locks and erases in the budget window than the budget allows.
     *
     * @param actionsInWindow the organization's locks and erases in the window, counted under the
     *                        destructive-action lock
     * @throws TooManyRequestsException GEN_API_004 when the budget is spent
     */
    public void ensureActionBudgetLeft(long actionsInWindow) {
        if (actionsInWindow < DeviceActionConstant.ACTIONS_PER_WINDOW) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceActionValidatorLogConstant.ACTION_BUDGET_SPENT,
                actionsInWindow, DeviceActionConstant.ACTIONS_PER_WINDOW);
        throw new TooManyRequestsException();
    }
}
