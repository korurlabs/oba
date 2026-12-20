package com.korur.oba.connect.apple.handler;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.connect.apple.apns.service.ApnsPushService;
import com.korur.oba.connect.apple.constant.handler.AppleOutboxHandlerLogConstant;
import com.korur.oba.connect.outbox.dto.payload.UlakDevicePushPayload;
import com.korur.oba.connect.outbox.entity.OutboxEvent;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.exception.ExceptionDomainOutboxError;
import com.korur.oba.connect.outbox.handler.OutboxEventHandler;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;

/**
 * Purpose:
 * Handles the outbox events sent to Apple: the MDM push that wakes a Mac after a command was queued for it.
 *
 * Bigger picture:
 * The event is written in the transaction that queues the command, so a push leaves only for a committed
 * command, and the outbox retries a push Apple could not take.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class AppleOutboxEventHandler implements OutboxEventHandler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleOutboxEventHandler.class);

    private final ApnsPushService apnsPushService;
    private final LoggingService loggingService;

    @Override
    public boolean supports(ConnectOutboxSystem connectOutboxSystem) {
        return ConnectOutboxSystem.APPLE.equals(connectOutboxSystem);
    }

    @Override
    public void handle(OutboxEvent event) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, AppleOutboxHandlerLogConstant.HANDLING, event.getId(),
                event.getOutboxEventType());
        switch (event.getOutboxEventType()) {
            case ULAK_DEVICE_PUSH -> {
                // The payload holds only ids; the push token and magic are read when the push is sent.
                UlakDevicePushPayload payload = JsonUtil.fromJson(event.getPayload(), UlakDevicePushPayload.class);
                apnsPushService.pushEnrollment(payload.organizationId(), payload.enrollmentId());
            }
            default -> throw new InternalProcessException(ExceptionDomainOutboxError.INT_UNSUPPORTED_EVENT_TYPE,
                    null);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, AppleOutboxHandlerLogConstant.HANDLED, event.getId(),
                event.getOutboxEventType());
    }
}
