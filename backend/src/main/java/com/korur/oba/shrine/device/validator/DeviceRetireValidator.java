package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceActionConstant;
import com.korur.oba.shrine.device.constant.validator.DeviceRetireValidatorLogConstant;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * Purpose:
 * The rules of retiring a Mac: one retirement at a time per Mac, and the organization has retirement
 * budget left. Each refusal is a client mistake, logged at info before the throw, and queues nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DeviceRetireValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceRetireValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures the Mac is not already being retired, so a second request neither queues a second removal
     * nor spends the budget.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param deviceId             the device ID
     * @param retirementInProgress whether the Mac's ACTIVE enrollment already has a retirement in progress
     * @throws ConflictException DEV_STA_004 when a retirement is in progress
     */
    public void ensureNoRetirementInProgress(UUID deviceId, boolean retirementInProgress) {
        if (!retirementInProgress) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                DeviceRetireValidatorLogConstant.RETIREMENT_ALREADY_IN_PROGRESS, deviceId);
        throw new ConflictException(ExceptionDomainDeviceError.STA_DEVICE_RETIREMENT_IN_PROGRESS);
    }

    /**
     * Ensures the organization retired fewer Macs in the budget window than the budget allows. The budget
     * is apart from the lock and erase budget, so a fleet retirement never blocks the lock of a lost Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param retirementsInWindow the organization's retirements and forced deactivations in the window,
     *                            counted under the destructive-action lock
     * @throws TooManyRequestsException GEN_API_004 when the budget is spent
     */
    public void ensureRetireBudgetLeft(long retirementsInWindow) {
        if (retirementsInWindow < DeviceActionConstant.ACTIONS_PER_WINDOW) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceRetireValidatorLogConstant.RETIRE_BUDGET_SPENT,
                retirementsInWindow, DeviceActionConstant.ACTIONS_PER_WINDOW);
        throw new TooManyRequestsException();
    }
}
