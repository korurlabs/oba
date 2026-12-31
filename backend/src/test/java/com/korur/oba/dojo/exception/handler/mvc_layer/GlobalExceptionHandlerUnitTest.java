package com.korur.oba.dojo.exception.handler.mvc_layer;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// 3. Java SDK
import java.time.Duration;
import java.util.List;

// 4. Internal
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.exception.constant.ExceptionConstant;
import com.korur.oba.dojo.exception.constant.ExceptionHandlerLogConstant;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.enums.ExceptionUpstreamError;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerUnitTest {

    @Mock
    private LoggingService loggingService;

    private ResponseEntity<CustomResponse<Void>> tooManyRequests(Duration retryAfter) {
        return new GlobalExceptionHandler(loggingService).handleApplicationException(
                new TooManyRequestsException(ExceptionApiError.TOO_MANY_REQUESTS, retryAfter));
    }

    @Nested
    class RetryAfter {

        @Test
        void wholeSeconds_areSentAsTheyAre() {
            ResponseEntity<CustomResponse<Void>> response = tooManyRequests(Duration.ofSeconds(60));

            assertEquals(HttpStatus.TOO_MANY_REQUESTS, response.getStatusCode());
            assertEquals("60", response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
        }

        @Test
        void rateLimit_namesTheWaitOnlyInTheHeaderAndNoDetailsInTheBody() {
            ResponseEntity<CustomResponse<Void>> response = tooManyRequests(Duration.ofSeconds(30));

            assertEquals("30", response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
            assertEquals(ExceptionApiError.TOO_MANY_REQUESTS.getCode(), response.getBody().error().code());
            assertNull(response.getBody().error().errorValues());
        }

        @Test
        void partOfASecond_isRoundedUpSoTheLimitHasFreedWhenTheClientComesBack() {
            assertEquals("40", tooManyRequests(Duration.ofMillis(39_600)).getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
            assertEquals("1", tooManyRequests(Duration.ofMillis(1)).getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
        }

        @Test
        void noWait_isSentAsOneSecond() {
            assertEquals("1", tooManyRequests(Duration.ZERO).getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
        }

        @Test
        void serviceUnavailable_carriesItsDelayAndStaysJson() {
            ResponseEntity<CustomResponse<Void>> response = new GlobalExceptionHandler(loggingService).handleApplicationException(
                    new ServiceUnavailableException(ExceptionUpstreamError.SERVER_BUSY, Duration.ofSeconds(1)));

            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
            assertEquals("1", response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
            assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
            assertEquals(ExceptionUpstreamError.SERVER_BUSY.getCode(), response.getBody().error().code());
        }

        @Test
        void databaseTimeout_carriesItsFixedDelayAndStaysJson() {
            ResponseEntity<CustomResponse<Void>> response = new GlobalExceptionHandler(loggingService).handleDatabaseTimeout(
                    new QueryTimeoutException("canceling statement due to statement timeout"));

            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
            assertEquals("5", response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
            assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
            assertEquals(ExceptionUpstreamError.DATABASE_TIMEOUT.getCode(), response.getBody().error().code());
        }

        @Test
        void refusalWithoutADelay_carriesNoRetryAfter() {
            ResponseEntity<CustomResponse<Void>> response = new GlobalExceptionHandler(loggingService).handleApplicationException(
                    new TooManyRequestsException(ExceptionApiError.TOO_MANY_REQUESTS));

            assertFalse(response.getHeaders().containsHeader(HttpHeaders.RETRY_AFTER));
        }
    }

    /**
     * Purpose:
     * A body with required primitives, read by the default Jackson mapper of Spring MVC, which
     * refuses null for a primitive.
     *
     * Bigger picture:
     * Stands in for any request record of the API with a field such as "long version".
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    record PrimitiveBody(long version, boolean flag, List<PrimitiveItem> items) {
    }

    /**
     * Purpose:
     * A list element with a required primitive, so a nested path can be checked.
     *
     * Bigger picture:
     * Shows that the answer names the exact list item, such as "items[1].quantity".
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    record PrimitiveItem(int quantity) {
    }

    /**
     * Purpose:
     * The smallest endpoint that reads a {@link PrimitiveBody}.
     *
     * Bigger picture:
     * The request runs through Spring's real message conversion and the real
     * {@link GlobalExceptionHandler}, so the tests see the answers the API serves.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @RestController
    static class PrimitiveBodyController {

        /**
         * Purpose:
         * Accepts a {@link PrimitiveBody} and does nothing with it.
         *
         * Bigger picture:
         * Declaring the body is enough to make Jackson read it, which is what the tests exercise.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         * @param body the body Jackson read
         */
        @PostMapping("/primitive-body")
        void accept(@RequestBody PrimitiveBody body) {
            // Nothing to do: the body is declared only so that Jackson reads it, and the tests look at
            // the error answers.
        }
    }

    @Nested
    class UnreadableBody {

        /** A word that stands for anything a client may write in a body. */
        private static final String MARKER = "zeester";

        private MockMvc mockMvc;

        /**
         * Purpose:
         * Builds a standalone MockMvc with {@link PrimitiveBodyController} and the real handler.
         *
         * Bigger picture:
         * No Spring context is needed to check how an unreadable body is answered.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @BeforeEach
        void setUp() {
            mockMvc = MockMvcBuilders.standaloneSetup(new PrimitiveBodyController())
                    .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                    .build();
        }

        /**
         * Purpose:
         * Posts the given raw JSON to {@link PrimitiveBodyController}.
         *
         * Bigger picture:
         * Raw text lets a test send a missing field, a null or broken syntax exactly as a client would.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         * @param json the request body as written
         * @return the result to assert on
         */
        private ResultActions send(String json) throws Exception {
            return mockMvc.perform(post("/primitive-body").contentType(MediaType.APPLICATION_JSON).content(json));
        }

        /**
         * Purpose:
         * Asserts the 422 validation answer that names the given field as required.
         *
         * Bigger picture:
         * Checks the same shape {@link GlobalExceptionHandler#handleMethodArgumentNotValidException}
         * gives, so clients read one validation format.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         * @param result the answer to check
         * @param field the field path that must be reported as required
         */
        private void assertRequired(ResultActions result, String field) throws Exception {
            result.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.message").value(ExceptionConstant.MSG_VALIDATION_ERROR))
                    .andExpect(jsonPath("$.error.code").value(ExceptionValidationError.VALIDATION.getCode()))
                    .andExpect(jsonPath("$.error.errorValues['" + field + "']").value(ExceptionConstant.MSG_REQUIRED_VALUE));
        }

        @Test
        void missingLong_answers422NamingTheField() throws Exception {
            assertRequired(send("{\"flag\": true}"), "version");
        }

        @Test
        void nullLong_answers422NamingTheField() throws Exception {
            assertRequired(send("{\"version\": null, \"flag\": true}"), "version");
        }

        @Test
        void missingBoolean_answers422NamingTheField() throws Exception {
            assertRequired(send("{\"version\": 1}"), "flag");
        }

        @Test
        void nullBoolean_answers422NamingTheField() throws Exception {
            assertRequired(send("{\"version\": 1, \"flag\": null}"), "flag");
        }

        @Test
        void missingPrimitiveInAListElement_answers422WithTheFullPath() throws Exception {
            assertRequired(send("{\"version\": 1, \"flag\": true, \"items\": [{\"quantity\": 2}, {}]}"), "items[1].quantity");
        }

        @Test
        void wrongTypeString_keepsThe400InvalidValue() throws Exception {
            send("{\"version\": \"abc\", \"flag\": true}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(ExceptionConstant.MSG_INVALID_FIELD_VALUE))
                    .andExpect(jsonPath("$.error.code").value(ExceptionApiError.BAD_REQUEST.getCode()))
                    .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_INVALID_VALUE));
        }

        @Test
        void wrongTypeArrayForAPrimitive_keepsThe400MalformedJson() throws Exception {
            send("{\"version\": [1], \"flag\": true}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(ExceptionConstant.MSG_MALFORMED_JSON))
                    .andExpect(jsonPath("$.error.code").value(ExceptionApiError.BAD_REQUEST.getCode()));
        }

        @Test
        void brokenJson_keepsThe400MalformedJson() throws Exception {
            send("{\"version\": 1,")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(ExceptionConstant.MSG_MALFORMED_JSON))
                    .andExpect(jsonPath("$.error.code").value(ExceptionApiError.BAD_REQUEST.getCode()))
                    .andExpect(jsonPath("$.error.errorValues.error").value(ExceptionConstant.MSG_MALFORMED_JSON));
        }

        private static List<Arguments> unreadableBodies() {
            return List.of(
                    Arguments.of(Named.of("unknown token", "{\"version\": " + MARKER + "}"), "StreamReadException"),
                    Arguments.of(Named.of("top-level text", "\"" + MARKER + "\""), "MismatchedInputException"),
                    Arguments.of(Named.of("text for a number", "{\"version\": \"" + MARKER + "\"}"), "InvalidFormatException"),
                    Arguments.of(Named.of("unknown text for a boolean", "{\"version\": 1, \"flag\": \"" + MARKER + "\"}"),
                            "InvalidFormatException"));
        }

        private void assertLogHoldsNothingOfTheBody() {
            for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertFalse(argument instanceof Throwable, "a Throwable reached the log");
                    assertFalse(String.valueOf(argument).contains(MARKER), "the marker reached the log");
                }
            }
        }

        @ParameterizedTest
        @MethodSource("unreadableBodies")
        @DisplayName("An unreadable body is logged by its failure type only")
        void unreadableBody_keepsItsContentOutOfTheLog(String json, String failureType) throws Exception {
            // Act: the body is refused.
            send(json).andExpect(status().isBadRequest());

            // Assert: one line with the failure type is logged, and no log call holds the marker.
            verify(loggingService).info(any(), eq(LogLayer.HANDLER),
                    eq(ExceptionHandlerLogConstant.LOG_UNREADABLE_BODY), eq(failureType));
            assertLogHoldsNothingOfTheBody();
        }

        @Test
        @DisplayName("An empty body has no cause, so the Spring failure is named in the log")
        void emptyBody_logsTheSpringFailure() throws Exception {
            // Act: nothing is sent.
            send("").andExpect(status().isBadRequest());

            // Assert: the exception itself gives the type.
            verify(loggingService).info(any(), eq(LogLayer.HANDLER),
                    eq(ExceptionHandlerLogConstant.LOG_UNREADABLE_BODY), eq("HttpMessageNotReadableException"));
        }

        @Test
        @DisplayName("A missing primitive is logged without any detail of the body")
        void missingPrimitive_logsNoDetailOfTheBody() throws Exception {
            // Act: the version is missing, and another field holds the marker.
            assertRequired(send("{\"flag\": true, \"note\": \"" + MARKER + "\"}"), "version");

            // Assert: the fixed text is logged without an argument, so not even the field path is in it.
            verify(loggingService).warn(any(), eq(LogLayer.HANDLER),
                    eq(ExceptionHandlerLogConstant.LOG_REQUIRED_PRIMITIVE_MISSING));
            assertLogHoldsNothingOfTheBody();
        }
    }
}
