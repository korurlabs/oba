package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 4. Internal
import com.korur.oba.connect.apple.constant.helper.AppleAcmePayloadHelperLogConstant;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Reads the verified payload of a signed ACME request into its request record.
 *
 * Bigger picture:
 * The controller never binds the raw body, which is the JWS; it reads the payload the JWS filter
 * verified. A payload that does not read is the Mac's error and answers 400 without echoing it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleAcmePayloadHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmePayloadHelper.class);

    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Reads a payload as the given record.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param payload the verified payload
     * @param type    the request record
     * @param <T>     the request type
     * @return the request
     * @throws BadRequestException API_APPLE_ACME_PAYLOAD_MALFORMED when it does not read as an object of that type
     */
    public <T> T readPayload(String payload, Class<T> type) {
        try {
            T request = objectMapper.readValue(payload, type);
            if (request == null) {
                throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_PAYLOAD_MALFORMED);
            }
            return request;
        } catch (JacksonException e) {
            // A refused parse is the Mac's error: log the expected shape only, never the message, which
            // can repeat the payload.
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, AppleAcmePayloadHelperLogConstant.PAYLOAD_MALFORMED,
                    type.getSimpleName());
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_PAYLOAD_MALFORMED);
        }
    }
}
