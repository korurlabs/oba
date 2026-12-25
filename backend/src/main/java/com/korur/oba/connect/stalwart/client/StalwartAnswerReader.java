package com.korur.oba.connect.stalwart.client;

// 2. Third-party
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 4. Internal
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.client.StalwartAnswerReaderLogConstant.*;

/**
 * Turns what Stalwart answers into Oba's own records, for the clients of this package. An answer that does not fit
 * is a failure of the mail server like any other, not one of Oba.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public class StalwartAnswerReader {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(StalwartAnswerReader.class);

    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    /**
     * Creates the reader.
     *
     * @param objectMapper   the application's JSON mapper
     * @param loggingService the logging service
     */
    public StalwartAnswerReader(ObjectMapper objectMapper, LoggingService loggingService) {
        this.objectMapper = objectMapper;
        this.loggingService = loggingService;
    }

    /**
     * Reads one object of an answer.
     *
     * @param answer the object
     * @param record what to read it as
     * @param <T>    the record
     * @return the record
     * @throws BadGatewayException when the object does not fit the record
     */
    public <T> T read(JsonNode answer, Class<T> record) {
        // A word where a number or a date belongs is refused, and so is a number the server leaves out: read as 0 it
        // would show the user an empty folder
        try {
            return objectMapper.treeToValue(answer, record);
        } catch (JacksonException exception) {
            // The class only, and no cause: the message quotes the value it could not read, which may be mail
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_UNREADABLE, record.getSimpleName(),
                    exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }
}
