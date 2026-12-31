package com.korur.oba.connect.google.client;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.time.Duration;

// 4. Internal
import com.korur.oba.connect.google.constant.GoogleConstant;
import com.korur.oba.connect.google.exception.ExceptionDomainGoogleError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.google.constant.client.GoogleRequestSenderLogConstant.*;

/**
 * Purpose:
 * Sends a request to Google, repeats it when the failure can pass by itself, and reads the answer.
 *
 * Bigger picture:
 * A request can carry a token, which is neither kept nor logged here. An exception of the HTTP client can quote the
 * address of a request and one of the parser the answer, so only their class names are logged and no exception
 * thrown here carries a cause. The REST client that built the request must follow no redirects: otherwise a token
 * could reach another host before this class sees the answer.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@RequiredArgsConstructor
public class GoogleRequestSender {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GoogleRequestSender.class);

    private final ObjectMapper objectMapper;
    private final GooglePause pause;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Sends one request to Google and returns its answer as the asked type.
     *
     * Bigger picture:
     * Never call it inside a database transaction: it can hold the thread for about 42 seconds when Google does
     * not answer.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param request the complete request, built by a REST client that follows no redirects
     * @param step the name of the call in the log, never a value from the request
     * @param refusal the error to report when Google refuses the request
     * @param answerType the type to read the answer as
     * @param <T> the type of the answer
     * @return the answer; null when Google answers with JSON null, which the caller must refuse
     * @throws BadGatewayException the given refusal when Google refuses the request, GGL_UPS_004 when it cannot be
     *                             reached or the wait for another attempt is interrupted, GGL_UPS_005 when its
     *                             answer cannot be used
     */
    public <T> T send(RestClient.RequestBodySpec request, String step, ExceptionDomainGoogleError refusal,
                      Class<T> answerType) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, CALLING_GOOGLE, step);
        // Get Google's answer, trying again when the failure can pass by itself.
        byte[] answer = sendWithAttempts(request, step, refusal);
        // Turn the answer into the type the caller works with.
        T parsedAnswer = readAnswer(answer, step, answerType);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, GOOGLE_CALLED, step);
        return parsedAnswer;
    }

    /** Sends a request until Google answers it for good, and returns the body of a success, cut above the limit. */
    private byte[] sendWithAttempts(RestClient.RequestBodySpec request, String step,
                                    ExceptionDomainGoogleError refusal) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_REQUEST, step);
        Duration wait = GoogleConstant.FIRST_BACKOFF;
        String failure = null;
        // Each pass is one attempt; only a failure that can pass leads to another one.
        for (int attempt = 1; attempt <= GoogleConstant.MAX_ATTEMPTS; attempt++) {
            try {
                ResponseEntity<byte[]> answer = request.exchange((sentRequest, response) -> {
                    // The body of any other answer is not needed and could repeat what was sent, so it is not read.
                    if (!response.getStatusCode().is2xxSuccessful()) {
                        return ResponseEntity.status(response.getStatusCode()).build();
                    }
                    // One byte more than the limit tells an oversized answer from one at the limit.
                    return ResponseEntity.status(response.getStatusCode())
                            .body(response.getBody().readNBytes(GoogleConstant.MAX_ANSWER_BYTES + 1));
                });
                HttpStatusCode status = answer.getStatusCode();
                if (status.is2xxSuccessful()) {
                    loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, REQUEST_ANSWERED, step);
                    return answer.getBody();
                }
                // A redirect is not followed, so nothing that was sent, such as a token, reaches another host.
                if (!status.is4xxClientError() && !status.is5xxServerError()) {
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, STATUS_UNUSABLE, step, status.value());
                    throw new BadGatewayException(ExceptionDomainGoogleError.UPS_GOOGLE_ANSWER_UNREADABLE);
                }
                // A refusal stays one until an operator corrects the setup; too many requests passes by itself.
                if (status.is4xxClientError() && status.value() != HttpStatus.TOO_MANY_REQUESTS.value()) {
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, REFUSED, step, status.value());
                    throw new BadGatewayException(refusal);
                }
                failure = String.valueOf(status.value());
            } catch (RestClientException exception) {
                // A timeout or a lost connection, also while the answer is read; the message can hold the address.
                failure = exception.getClass().getSimpleName();
            }
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, ATTEMPT_FAILED, step, attempt, failure);
            // Give Google time before the next attempt, twice as long each time; after the last one none follows.
            if (attempt < GoogleConstant.MAX_ATTEMPTS) {
                try {
                    pause.pause(wait);
                } catch (InterruptedException exception) {
                    // Keep the interrupt for the code that asked for it, and send nothing more.
                    Thread.currentThread().interrupt();
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, WAIT_INTERRUPTED, exception, step);
                    throw new BadGatewayException(ExceptionDomainGoogleError.UPS_GOOGLE_UNAVAILABLE);
                }
                wait = wait.multipliedBy(2);
            }
        }
        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, UNREACHABLE, step, GoogleConstant.MAX_ATTEMPTS, failure);
        throw new BadGatewayException(ExceptionDomainGoogleError.UPS_GOOGLE_UNAVAILABLE);
    }

    /** Reads an answer as the type the caller asked for; null when the answer is JSON null. */
    private <T> T readAnswer(byte[] answer, String step, Class<T> answerType) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, READING_ANSWER, step);
        // A larger answer is not Google's, so it is not parsed.
        if (answer.length > GoogleConstant.MAX_ANSWER_BYTES) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_TOO_LARGE, step, GoogleConstant.MAX_ANSWER_BYTES);
            throw new BadGatewayException(ExceptionDomainGoogleError.UPS_GOOGLE_ANSWER_UNREADABLE);
        }
        T parsedAnswer;
        try {
            parsedAnswer = objectMapper.readValue(answer, answerType);
        } catch (JacksonException exception) {
            // The parser's message can quote the answer, so only its class is logged.
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_UNREADABLE, step,
                    exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainGoogleError.UPS_GOOGLE_ANSWER_UNREADABLE);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ANSWER_READ, step);
        return parsedAnswer;
    }
}
