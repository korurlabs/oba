package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.GoneException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.validator.DeviceCheckInValidatorLogConstant;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * Purpose:
 * The refusals of a Mac's check-in message.
 *
 * Bigger picture:
 * A message that breaks a rule of the enrollment state machine answers 401 with no state change and
 * the same body whatever the rule, so a caller learns nothing about the enrollment it names; the rule
 * goes to the log only. A message of a user channel answers 410, which tells the Mac to stop asking.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class DeviceCheckInValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceCheckInValidator.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Refuses the message with 401 when a rule of the check-in does not hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param holds        whether the rule holds
     * @param enrollmentId the enrollment that signed the message
     * @param messageType  the kind of message
     * @param rule         the rule, from {@link DeviceCheckInValidatorLogConstant}
     * @throws UnauthorizedException when the rule does not hold
     */
    public void ensureRule(boolean holds, UUID enrollmentId, DeviceCheckInMessageType messageType, String rule) {
        if (!holds) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceCheckInValidatorLogConstant.MESSAGE_REFUSED,
                    enrollmentId, messageType, rule);
            throw new UnauthorizedException();
        }
    }

    /**
     * Purpose:
     * Refuses with 410 a message of a user channel.
     *
     * Bigger picture:
     * Ulak manages the Mac and never its users, so UserAuthenticate and a TokenUpdate naming a user are
     * refused before anything is read or written.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param userChannel  whether the message belongs to a user channel
     * @param enrollmentId the enrollment that signed the message
     * @param messageType  the kind of message
     * @throws GoneException DEV_STA_003 when the message belongs to a user channel
     */
    public void ensureDeviceChannel(boolean userChannel, UUID enrollmentId, DeviceCheckInMessageType messageType) {
        if (userChannel) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DeviceCheckInValidatorLogConstant.USER_CHANNEL_REFUSED, enrollmentId, messageType);
            throw new GoneException(ExceptionDomainDeviceError.STA_DEVICE_USER_CHANNEL_UNSUPPORTED);
        }
    }
}
