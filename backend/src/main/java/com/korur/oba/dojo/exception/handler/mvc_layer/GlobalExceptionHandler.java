package com.korur.oba.dojo.exception.handler.mvc_layer;

// 1. Framework-level
import lombok.RequiredArgsConstructor;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

// 2. Third-party
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.MismatchedInputException;
import jakarta.persistence.OptimisticLockException;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;

// 3. Java SDK
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

// 4. Internal
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.exception.constant.ExceptionConstant;
import com.korur.oba.dojo.exception.constant.ExceptionHandlerLogConstant;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.enums.ExceptionNotFoundError;
import com.korur.oba.dojo.exception.enums.ExceptionStateError;
import com.korur.oba.dojo.exception.enums.ExceptionUpstreamError;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ErrorResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.ResponseUtil;

/**
 * Global exception handler for the Village application.
 *
 * <p>Intercepts exceptions thrown across all controllers and translates them into standardized
 * {@link CustomResponse} HTTP responses via {@link ResponseUtil}.
 *
 * <h2>Handled exceptions by group:</h2>
 *
 * <h3>1. Syntax / Parse errors</h3>
 * <table>
 *   <tr><th>Exception</th><th>Status</th><th>When</th></tr>
 *   <tr>
 *     <td>{@link HttpMessageNotReadableException}</td>
 *     <td>400 / 422</td>
 *     <td>Malformed JSON or invalid field value in {@code @RequestBody}; 422 when a required
 *     primitive field is missing or null</td>
 *   </tr>
 * </table>
 *
 * <h3>2. Validation errors</h3>
 * <table>
 *   <tr><th>Exception</th><th>Status</th><th>When</th></tr>
 *   <tr>
 *     <td>{@link MethodArgumentNotValidException}</td>
 *     <td>400</td>
 *     <td>{@code @Valid} fails on {@code @RequestBody} or {@code @ModelAttribute} DTO</td>
 *   </tr>
 *   <tr>
 *     <td>{@link ConstraintViolationException}</td>
 *     <td>400</td>
 *     <td>{@code @Validated} service bean method params fail (safety net)</td>
 *   </tr>
 *   <tr>
 *     <td>{@link HandlerMethodValidationException}</td>
 *     <td>400</td>
 *     <td>Spring 6 replacement for {@code ConstraintViolationException} at controller level (safety net)</td>
 *   </tr>
 *   <tr>
 *     <td>{@link MultipartException}</td>
 *     <td>400 / 413</td>
 *     <td>File upload fails — 413 if file too large, 400 for other multipart errors</td>
 *   </tr>
 *   <tr>
 *     <td>{@link HttpMediaTypeNotSupportedException}</td>
 *     <td>415</td>
 *     <td>Wrong {@code Content-Type} header (e.g., XML instead of JSON)</td>
 *   </tr>
 *   <tr>
 *     <td>{@link MethodArgumentTypeMismatchException}</td>
 *     <td>400</td>
 *     <td>Path variable, query param, or header cannot be converted (e.g., invalid UUID)</td>
 *   </tr>
 *   <tr>
 *     <td>{@link MissingServletRequestParameterException}</td>
 *     <td>400</td>
 *     <td>Required {@code @RequestParam} is missing from the request</td>
 *   </tr>
 *   <tr>
 *     <td>{@link MissingRequestHeaderException}</td>
 *     <td>400</td>
 *     <td>Required {@code @RequestHeader} is missing (e.g., {@code X-Organization-ID})</td>
 *   </tr>
 *   <tr>
 *     <td>{@link HttpRequestMethodNotSupportedException}</td>
 *     <td>405</td>
 *     <td>Wrong HTTP method for the endpoint (e.g., POST on a GET-only path)</td>
 *   </tr>
 * </table>
 *
 * <h3>3. Application (business logic)</h3>
 * <p>All subclasses of {@link ApplicationException} are caught by a single handler. Each subclass
 * locks in its HTTP status via the constructor — the handler simply reads it.
 *
 * 4. Concurrency
 * - OptimisticLockingFailureException, OptimisticLockException: 409, when another transaction
 *   saved a versioned entity after this request read it.
 *
 * 5. Time limit of database work
 * - QueryTimeoutException, TransactionTimedOutException: 503 GEN_UPS_004, when the work ran past
 *   the timeout of its transaction.
 *
 * <h3>6. Generic / Fallback</h3>
 * <table>
 *   <tr><th>Exception</th><th>Status</th><th>When</th></tr>
 *   <tr>
 *     <td>{@link NoResourceFoundException}</td>
 *     <td>404</td>
 *     <td>Request passes security but no controller endpoint matches the path</td>
 *   </tr>
 *   <tr>
 *     <td>{@link Exception}</td>
 *     <td>500</td>
 *     <td>Catch-all fallback — any uncaught exception, no details exposed to client</td>
 *   </tr>
 * </table>
 */
@ControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GlobalExceptionHandler.class);
    private final LoggingService loggingService;

    // ========= SYNTAX / PARSE ERRORS ========= //

    /**
     * Turns a request body that Jackson could not read into the answer that tells the client what
     * to fix.
     *
     * Step 1 - Look at what Jackson reported:
     * Spring wraps the Jackson failure in {@link HttpMessageNotReadableException}; its cause says
     * what went wrong. Any POST, PUT or PATCH endpoint with a request body can end up here.
     *
     * Step 2 - A value of the wrong type ({@link InvalidFormatException}):
     * The JSON is valid, but a value cannot become its Java type, such as "INVALID_ROLE" for an
     * enum or "not-a-number" for a number. The answer is 400 {@link ExceptionApiError#BAD_REQUEST}
     * with {@link ExceptionConstant#MSG_INVALID_FIELD_VALUE}, and the field path, built by
     * {@link #fieldPathOf(JacksonException)}, maps to {@link ExceptionConstant#MSG_INVALID_ENUM_VALUE}
     * or {@link ExceptionConstant#MSG_INVALID_VALUE}.
     *
     * Step 3 - A required primitive left out or sent as null ({@link MismatchedInputException}):
     * A number or true/false field of a primitive type, such as "long version", cannot hold null,
     * so Jackson refuses the body when the field is missing or null, see
     * {@link #isNullForPrimitive(MismatchedInputException)}. That is a missing value, not
     * broken JSON, so {@link #requiredPrimitiveMissing(MismatchedInputException)}
     * answers 422 in the same shape as {@link #handleMethodArgumentNotValidException}. This check
     * comes after step 2 because {@link InvalidFormatException} is itself a
     * {@link MismatchedInputException}, and a wrong-type value keeps its 400.
     *
     * Step 4 - Anything else:
     * Broken syntax (missing braces, trailing commas, unquoted keys) and every other mismatch
     * answer 400 with {@link ExceptionConstant#MSG_MALFORMED_JSON}. An empty or unreadable body
     * has no cause at all and gets the same message with empty details.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-31
     * @param ex the failure Spring raised while reading the request body
     * @return 422 UNPROCESSABLE ENTITY for a missing required primitive, otherwise 400 BAD REQUEST
     *         with field feedback for a wrong-type value or the malformed JSON message
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<CustomResponse<Void>> handleHttpMessageNotReadableException(HttpMessageNotReadableException ex) {
        Map<String, Object> badRequestDetails = new HashMap<>();
        String outerMessage = ExceptionConstant.MSG_MALFORMED_JSON;

        // Only a body Jackson actually tried to read has a cause; an empty body skips straight to the
        // generic answer, because there is no field to point the client at.
        if (ex.getCause() != null) {
            // Pick the answer by the kind of Jackson failure, so that each client mistake gets the
            // most precise message the handler can give.
            switch (ex.getCause()) {
                // A value of the wrong type, such as text for a number: the client is told which field
                // holds the bad value, so it can correct that value instead of guessing.
                case InvalidFormatException ife -> {
                    outerMessage = ExceptionConstant.MSG_INVALID_FIELD_VALUE;
                    String field = fieldPathOf(ife);

                    // An enum gets its own message so the client knows to pick one of the allowed
                    // options rather than fix a format.
                    if (ife.getTargetType() != null && ife.getTargetType().isEnum()) {
                        badRequestDetails.put(field, ExceptionConstant.MSG_INVALID_ENUM_VALUE);
                    } else {
                        badRequestDetails.put(field, ExceptionConstant.MSG_INVALID_VALUE);
                    }
                }
                // A primitive cannot hold null, so this mismatch means a required number or true/false
                // was left out or sent as null; the client is told which field is missing, in the
                // validation format, instead of "malformed JSON".
                case MismatchedInputException mie when isNullForPrimitive(mie) -> {
                    return requiredPrimitiveMissing(mie);
                }
                // Broken syntax or any other mismatch has no single field to blame, so the client gets
                // the general "malformed JSON" answer it has today.
                default -> badRequestDetails.put(ExceptionConstant.ERROR, ExceptionConstant.MSG_MALFORMED_JSON);
            }
        }

        // A body that was never parsed has no cause, so the Spring failure itself names the problem.
        Throwable failure = ex.getCause();
        if (failure == null) {
            failure = ex;
        }

        // Only the failure type is logged: the message and the stack trace can quote the body, and the
        // field path can hold names the client chose, such as the keys of a map.
        loggingService.info(LOG_PREFIX, LogLayer.HANDLER, ExceptionHandlerLogConstant.LOG_UNREADABLE_BODY,
                failure.getClass().getSimpleName());
        return asJson(ResponseUtil.error(HttpStatus.BAD_REQUEST, outerMessage, new ErrorResponse(
                ExceptionApiError.BAD_REQUEST.getCode(),
                ExceptionApiError.BAD_REQUEST.getMessage(),
                badRequestDetails
        )));
    }

    /**
     * Background:
     * Jackson runs with FAIL_ON_NULL_FOR_PRIMITIVES on, so a primitive field such as "long version"
     * or "boolean flag" that a request body leaves out, or sends as null, fails with
     * {@link MismatchedInputException} whose target type is that primitive.
     *
     * The Problem:
     * A primitive that gets an array, an object or a boolean where a number belongs fails with the
     * same exception type and the same primitive target type. Checking the target type alone would
     * tell that client its field is missing, when it actually sent a value of the wrong type.
     *
     * Troubleshoot:
     * The exception carries no flag or subtype for the null case, and its parser is already
     * released when Spring hands it over, so the current token cannot be read either. Jackson
     * writes the null case in one place only, with a message that starts with
     * {@link ExceptionConstant#JACKSON_NULL_FOR_PRIMITIVE_PREFIX}.
     *
     * Solution:
     * A failure counts as a missing primitive only when its target type is primitive and its
     * original message starts with that prefix. Every other mismatch keeps the 400 malformed JSON
     * answer. The handler tests send a missing and a null field, so a Jackson upgrade that changes
     * the message fails the build instead of quietly bringing the 400 back.
     *
     * @docType PROBLEM
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param mie the Jackson failure to classify
     * @return true when a required primitive field was left out or sent as null
     */
    private static boolean isNullForPrimitive(MismatchedInputException mie) {
        Class<?> targetType = mie.getTargetType();
        String originalMessage = mie.getOriginalMessage();

        // Without a primitive target or a message there is nothing to show the value was missing, so
        // the failure stays a malformed body.
        if (targetType == null || !targetType.isPrimitive() || originalMessage == null) {
            return false;
        }
        return originalMessage.startsWith(ExceptionConstant.JACKSON_NULL_FOR_PRIMITIVE_PREFIX);
    }

    /**
     * Purpose:
     * Answers a request body that left out a required primitive field, or sent null for it, with
     * the field path mapped to {@link ExceptionConstant#MSG_REQUIRED_VALUE}.
     *
     * Bigger picture:
     * A client that forgets a required number should learn which field is missing. The answer is
     * 422 {@link ExceptionValidationError#VALIDATION} with {@link ExceptionConstant#MSG_VALIDATION_ERROR},
     * the same shape {@link #handleMethodArgumentNotValidException} gives, so clients read one
     * validation format whether Jackson or Bean Validation found the gap. It is logged as a warning,
     * because a client leaving out a field is a client mistake, not a server error.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-31
     * @param mie the Jackson failure that names the primitive field without a value
     * @return 422 UNPROCESSABLE ENTITY with the missing field in the error details
     */
    private ResponseEntity<CustomResponse<Void>> requiredPrimitiveMissing(MismatchedInputException mie) {
        Map<String, Object> validationErrors = new HashMap<>();
        validationErrors.put(fieldPathOf(mie), ExceptionConstant.MSG_REQUIRED_VALUE);

        // The field path goes only into the answer, not into the log: it can hold names the client chose,
        // such as the keys of a map.
        loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, ExceptionHandlerLogConstant.LOG_REQUIRED_PRIMITIVE_MISSING);
        return asJson(ResponseUtil.error(HttpStatus.UNPROCESSABLE_ENTITY, ExceptionConstant.MSG_VALIDATION_ERROR, new ErrorResponse(
                ExceptionValidationError.VALIDATION.getCode(),
                ExceptionValidationError.VALIDATION.getMessage(),
                validationErrors
        )));
    }

    /**
     * Purpose:
     * Builds the dotted path of the field Jackson failed on from its {@link JacksonException.Reference}
     * chain, such as "organization.contact.email" or "items[2].quantity".
     *
     * Bigger picture:
     * Both {@link #handleHttpMessageNotReadableException} for a wrong-type value and
     * {@link #requiredPrimitiveMissing(MismatchedInputException)}
     * name the field this way, so a nested field reads the same in every answer. When Jackson gives
     * no usable path, {@link ExceptionConstant#FALLBACK_UNKNOWN_FIELD} is returned.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-31
     * @param failure the Jackson failure that carries the path to the field
     * @return the field path, or {@link ExceptionConstant#FALLBACK_UNKNOWN_FIELD} when there is none
     */
    private static String fieldPathOf(JacksonException failure) {
        StringBuilder pathBuilder = new StringBuilder();

        // Walk from the outer object down to the failing field, so the client sees the full path to
        // a nested field and not only its last name.
        for (JacksonException.Reference ref : failure.getPath()) {
            // A named property joins the path with a dot; an array element adds its index in
            // brackets, so the client can find the exact item in a list.
            if (ref.getPropertyName() != null) {
                // The first name starts the path; every later one is separated by a dot.
                if (!pathBuilder.isEmpty()) {
                    pathBuilder.append(".");
                }
                pathBuilder.append(ref.getPropertyName());
            } else if (ref.getIndex() >= 0) {
                pathBuilder.append("[").append(ref.getIndex()).append("]");
            }
        }

        // Without a single name or index the client would get an empty key, so name the field
        // "unknown" instead.
        if (pathBuilder.isEmpty()) {
            return ExceptionConstant.FALLBACK_UNKNOWN_FIELD;
        }
        return pathBuilder.toString();
    }

    // ========= VALIDATION ERRORS ========= //

    /**
     * Handles {@link MethodArgumentNotValidException} thrown when Jakarta Bean Validation
     * constraints fail on a {@code @Valid}-annotated {@code @RequestBody} or {@code @ModelAttribute}.
     *
     * @param ex the MethodArgumentNotValidException triggered on failed validation
     * @return 422 UNPROCESSABLE ENTITY with field-specific validation messages
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<CustomResponse<Void>> handleMethodArgumentNotValidException(MethodArgumentNotValidException ex) {
        Map<String, Object> validationErrors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach(error -> {
            String field;
            if (error instanceof FieldError fieldError) {
                field = fieldError.getField();
            } else {
                field = error.getObjectName();
            }
            validationErrors.put(field, error.getDefaultMessage());
        });

        loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ex.getMessage(), ex);
        return asJson(ResponseUtil.error(HttpStatus.UNPROCESSABLE_ENTITY, ExceptionConstant.MSG_VALIDATION_ERROR, new ErrorResponse(
                ExceptionValidationError.VALIDATION.getCode(),
                ExceptionValidationError.VALIDATION.getMessage(),
                validationErrors
        )));
    }

    /**
     * Handles {@link ConstraintViolationException} thrown by Jakarta Bean Validation.
     *
     * <p>This handler is currently a safety net. This codebase uses {@code @Valid} on
     * {@code @RequestBody}/{@code @ModelAttribute} DTOs, which triggers
     * {@link MethodArgumentNotValidException} instead. This handler catches validation
     * failures from {@code @Validated} service beans deeper in the call chain.
     *
     * @param ex the ConstraintViolationException thrown by the validator
     * @return 422 UNPROCESSABLE ENTITY with field-specific validation messages
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<CustomResponse<Void>> handleConstraintViolationException(ConstraintViolationException ex) {
        Map<String, Object> validationErrors = new HashMap<>();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            String propertyPath = violation.getPropertyPath().toString();
            String field = propertyPath.contains(".")
                    ? propertyPath.substring(propertyPath.indexOf(".") + 1)
                    : propertyPath;
            validationErrors.put(field, violation.getMessage());
        }

        loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ex.getMessage(), ex);
        return asJson(ResponseUtil.error(HttpStatus.UNPROCESSABLE_ENTITY, ExceptionConstant.MSG_VALIDATION_ERROR, new ErrorResponse(
                ExceptionValidationError.VALIDATION.getCode(),
                ExceptionValidationError.VALIDATION.getMessage(),
                validationErrors
        )));
    }

    /**
     * Handles {@link HandlerMethodValidationException}, introduced in Spring 6 (Spring Boot 3.2+)
     * as the replacement for {@link ConstraintViolationException} at the controller level.
     *
     * <p>This handler is currently a safety net. All controllers use {@code @Valid} on DTO parameters,
     * which triggers {@link MethodArgumentNotValidException} instead. This handler exists in case
     * a developer adds direct constraints on controller method parameters in the future.
     *
     * @param ex the HandlerMethodValidationException from Spring 6+
     * @return 422 UNPROCESSABLE ENTITY with a map of field names to their validation error messages
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<CustomResponse<Void>> handleHandlerMethodValidationException(HandlerMethodValidationException ex) {
        Map<String, Object> validationErrors = new HashMap<>();
        ex.getAllErrors().forEach(error -> {
            String field = ExceptionConstant.FALLBACK_UNKNOWN_FIELD;
            String message = error.getDefaultMessage() != null ? error.getDefaultMessage() : ExceptionConstant.FALLBACK_VALIDATION_FAILED;

            // Primary: extract field name from MethodParameter in error arguments (most reliable)
            if (error.getArguments() != null) {
                for (Object arg : error.getArguments()) {
                    if (arg instanceof MethodParameter param) {
                        field = param.getParameterName() != null
                                ? param.getParameterName()
                                : ExceptionConstant.FALLBACK_PARAM_PREFIX + param.getParameterIndex();
                        break;
                    }
                }
            }

            // Fallback: try codes from DefaultMessageSourceResolvable
            if (field.equals(ExceptionConstant.FALLBACK_UNKNOWN_FIELD)
                    && error instanceof DefaultMessageSourceResolvable resolvable
                    && resolvable.getCodes() != null
                    && resolvable.getCodes().length > 0) {
                String code = resolvable.getCodes()[0];
                field = code.contains(".") ? code.substring(code.lastIndexOf(".") + 1) : code;
            }

            validationErrors.put(field, message);
        });

        loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ex.getMessage(), ex);
        return asJson(ResponseUtil.error(HttpStatus.UNPROCESSABLE_ENTITY, ExceptionConstant.MSG_VALIDATION_ERROR, new ErrorResponse(
                ExceptionValidationError.VALIDATION.getCode(),
                ExceptionValidationError.VALIDATION.getMessage(),
                validationErrors
        )));
    }

    /**
     * Handles {@link MultipartException} thrown when a file upload request fails.
     *
     * <p>Differentiates between two cases:
     * <ol>
     *   <li><b>File too large</b> ({@code MaxUploadSizeExceededException}) → <b>413 Payload Too Large</b></li>
     *   <li><b>Any other multipart error</b> → <b>400 Bad Request</b></li>
     * </ol>
     *
     * @param ex MultipartException from Spring's multipart resolver
     * @return 413 PAYLOAD TOO LARGE for oversized files, 400 BAD REQUEST for other multipart errors
     */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<CustomResponse<Void>> handleMultipartException(MultipartException ex) {
        loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ex.getMessage(), ex);

        if (ex instanceof MaxUploadSizeExceededException) {
            return asJson(ResponseUtil.error(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    ExceptionConstant.MSG_FILE_TOO_LARGE,
                    new ErrorResponse(
                            ExceptionApiError.FILE_TOO_LARGE.getCode(),
                            ExceptionApiError.FILE_TOO_LARGE.getMessage(),
                            Map.of()
                    )
            ));
        }

        return asJson(ResponseUtil.error(
                HttpStatus.BAD_REQUEST,
                ExceptionConstant.MSG_INVALID_FILE_UPLOAD,
                new ErrorResponse(
                        ExceptionApiError.BAD_REQUEST.getCode(),
                        ExceptionApiError.BAD_REQUEST.getMessage(),
                        Map.of()
                )
        ));
    }

    /**
     * Handles {@link HttpMediaTypeNotSupportedException} thrown when the {@code Content-Type}
     * header does not match what the controller endpoint can consume.
     *
     * @param ex the exception thrown by Spring when the media type is not supported
     * @return 415 UNSUPPORTED MEDIA TYPE
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<CustomResponse<Void>> handleHttpMediaTypeNotSupportedException(HttpMediaTypeNotSupportedException ex) {
        loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ex.getMessage(), ex);
        return asJson(ResponseUtil.error(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                ExceptionConstant.MSG_UNSUPPORTED_CONTENT_TYPE,
                new ErrorResponse(
                        ExceptionApiError.UNSUPPORTED_CONTENT_TYPE.getCode(),
                        ExceptionApiError.UNSUPPORTED_CONTENT_TYPE.getMessage(),
                        Map.of()
                )
        ));
    }

    /**
     * Handles {@link MethodArgumentTypeMismatchException} thrown when a controller method parameter
     * (path variable, request parameter, or header) cannot be converted to its expected Java type.
     *
     * @param ex the exception thrown when Spring cannot convert a method parameter to its target type
     * @return 400 BAD REQUEST with the parameter name and a message indicating the value is invalid
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<CustomResponse<Void>> handleMethodArgumentTypeMismatchException(MethodArgumentTypeMismatchException ex) {
        Map<String, Object> validationErrors = new HashMap<>();
        String paramName = ex.getName() != null ? ex.getName() : ExceptionConstant.FALLBACK_UNKNOWN_FIELD;
        validationErrors.put(paramName, ExceptionConstant.MSG_INVALID_VALUE);

        loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ex.getMessage(), ex);
        return asJson(ResponseUtil.error(HttpStatus.BAD_REQUEST, ExceptionConstant.MSG_TYPE_MISMATCH, new ErrorResponse(
                ExceptionApiError.BAD_REQUEST.getCode(),
                ExceptionApiError.BAD_REQUEST.getMessage(),
                validationErrors
        )));
    }

    /**
     * Handles {@link MissingServletRequestParameterException} thrown when a required
     * {@code @RequestParam} is not included in the request.
     *
     * @param ex the exception containing the missing parameter name and type
     * @return 400 BAD REQUEST with the missing parameter name in the error details
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<CustomResponse<Void>> handleMissingServletRequestParameterException(MissingServletRequestParameterException ex) {
        loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ex.getMessage(), ex);
        return asJson(ResponseUtil.error(HttpStatus.BAD_REQUEST, ExceptionConstant.MSG_MISSING_PARAMETER, new ErrorResponse(
                ExceptionApiError.MISSING_PROPERTY.getCode(),
                ExceptionApiError.MISSING_PROPERTY.getMessage(),
                Map.of(ex.getParameterName(), ExceptionConstant.MSG_MISSING_PARAMETER)
        )));
    }

    /**
     * Handles {@link MissingRequestHeaderException} thrown when a required {@code @RequestHeader}
     * is not included in the request.
     *
     * @param ex the exception containing the missing header name
     * @return 400 BAD REQUEST with the missing header name in the error details
     */
    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<CustomResponse<Void>> handleMissingRequestHeaderException(MissingRequestHeaderException ex) {
        loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ex.getMessage(), ex);
        return asJson(ResponseUtil.error(HttpStatus.BAD_REQUEST, ExceptionConstant.MSG_MISSING_HEADER, new ErrorResponse(
                ExceptionApiError.MISSING_HEADER.getCode(),
                ExceptionApiError.MISSING_HEADER.getMessage(),
                Map.of(ex.getHeaderName(), ExceptionConstant.MSG_MISSING_HEADER)
        )));
    }

    /**
     * Handles {@link HttpRequestMethodNotSupportedException} thrown when the client uses an
     * HTTP method that the endpoint does not support.
     *
     * @param ex the exception containing the unsupported method and the list of supported methods
     * @return 405 METHOD NOT ALLOWED
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<CustomResponse<Void>> handleHttpRequestMethodNotSupportedException(HttpRequestMethodNotSupportedException ex) {
        loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ex.getMessage(), ex);
        return asJson(ResponseUtil.error(HttpStatus.METHOD_NOT_ALLOWED, ExceptionConstant.MSG_METHOD_NOT_ALLOWED, new ErrorResponse(
                ExceptionApiError.METHOD_NOT_ALLOWED.getCode(),
                ExceptionApiError.METHOD_NOT_ALLOWED.getMessage(),
                Map.of("method", ex.getMethod())
        )));
    }

    // ========= APPLICATION ========= //

    /**
     * Handles {@link ApplicationException} and all its subclasses — the business-level exceptions
     * thrown deliberately by service-layer code throughout this application. A refusal that lifts
     * with time, see {@link ApplicationException#getRetryAfter()}, also carries Retry-After.
     *
     * @param ex the application exception carrying status code, error code, message, and details
     * @return error response with the status code and error metadata from the exception
     */
    @ExceptionHandler(ApplicationException.class)
    public ResponseEntity<CustomResponse<Void>> handleApplicationException(ApplicationException ex) {
        loggingService.error(
                LOG_PREFIX,
                LogLayer.HANDLER,
                ExceptionHandlerLogConstant.LOG_APPLICATION_ERROR,
                ex,
                ex.getMessage()
        );
        return withRetryAfter(asJson(ResponseUtil.error(
                ex.getStatusCode(),
                new ErrorResponse(ex.getErrorCode(), ex.getErrorMessage(), ex.getErrorValues())
        )), ex.getRetryAfter());
    }

    // ========= CONCURRENCY ========= //

    /**
     * Handles an optimistic lock failure: another transaction saved the same
     * versioned entity after this request read it, so this request's save would
     * have overwritten that change. Spring translates the JPA exception into
     * {@link OptimisticLockingFailureException} on repository calls and at commit;
     * the raw {@link OptimisticLockException} is caught too, for a flush outside
     * both. The client is told to reload and try again, since repeating the same
     * request body would only fail again or overwrite the other change.
     *
     * @param ex the optimistic lock failure
     * @return 409 CONFLICT with the generic conflict code and no details exposed
     */
    @ExceptionHandler({OptimisticLockingFailureException.class, OptimisticLockException.class})
    public ResponseEntity<CustomResponse<Void>> handleOptimisticLockFailure(Exception ex) {
        loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, ExceptionHandlerLogConstant.LOG_CONCURRENT_UPDATE, ex.getMessage());
        return asJson(ResponseUtil.error(HttpStatus.CONFLICT, ExceptionConstant.MSG_CONCURRENT_UPDATE, new ErrorResponse(
                ExceptionStateError.CONFLICT.getCode(),
                ExceptionStateError.CONFLICT.getMessage(),
                Map.of()
        )));
    }

    // ========= TIME LIMIT OF DATABASE WORK ========= //

    /**
     * Handles database work that ran past the timeout of its transaction, see
     * {@link org.springframework.transaction.annotation.Transactional#timeout()}. The database cancels
     * the statement that runs at the limit, which Spring reports as {@link QueryTimeoutException};
     * a statement that would start after it is refused before it reaches the database with
     * {@link TransactionTimedOutException}. The database, not the request, was slow, so the client
     * is told to try again later, with {@link ExceptionConstant#DATABASE_TIMEOUT_RETRY_AFTER} as
     * Retry-After, instead of getting the 500 of a bug. It is logged at error level with the
     * exception: a timeout means a lock or a database under strain that someone should see.
     *
     * @param ex the timeout
     * @return 503 SERVICE UNAVAILABLE with GEN_UPS_004, Retry-After and no details exposed
     */
    @ExceptionHandler({QueryTimeoutException.class, TransactionTimedOutException.class})
    public ResponseEntity<CustomResponse<Void>> handleDatabaseTimeout(Exception ex) {
        loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ExceptionHandlerLogConstant.LOG_DATABASE_TIMEOUT, ex, ex.getMessage());
        return withRetryAfter(asJson(ResponseUtil.error(HttpStatus.SERVICE_UNAVAILABLE, ExceptionConstant.MSG_DATABASE_TIMEOUT,
                new ErrorResponse(
                        ExceptionUpstreamError.DATABASE_TIMEOUT.getCode(),
                        ExceptionUpstreamError.DATABASE_TIMEOUT.getMessage(),
                        Map.of()
                ))), ExceptionConstant.DATABASE_TIMEOUT_RETRY_AFTER);
    }

    // ========= GENERIC / FALLBACK ========= //

    /**
     * Handles {@link AsyncRequestTimeoutException}, raised when an async request such as the session
     * stream reaches its timeout. A long-lived stream timing out is routine, so it is logged at
     * debug only. A stream has already sent its status and events, so the response just ends;
     * one that sent nothing yet answers 503 without a body.
     *
     * @param ex the timeout
     * @param response the response of the timed-out request
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public void handleAsyncRequestTimeoutException(AsyncRequestTimeoutException ex, HttpServletResponse response) {
        loggingService.debug(LOG_PREFIX, LogLayer.HANDLER, ExceptionHandlerLogConstant.LOG_ASYNC_REQUEST_TIMED_OUT, ex.getMessage());
        if (!response.isCommitted()) {
            response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        }
    }

    /**
     * Handles {@link AsyncRequestNotUsableException}, raised when the client of an async request
     * has gone away, such as a closed browser tab on the session stream. That is normal, so it is
     * logged at debug only, and nothing is written because no one is reading.
     *
     * @param ex the failure to use the response
     * @param response the unusable response; taking it marks the request as handled
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncRequestNotUsableException(AsyncRequestNotUsableException ex, HttpServletResponse response) {
        // rule-10-no-op -- reason: the client closed the connection, so no one can be told and nothing is retried
        loggingService.debug(LOG_PREFIX, LogLayer.HANDLER, ExceptionHandlerLogConstant.LOG_CLIENT_GONE, ex.getMessage());
    }

    /**
     * Handles {@link NoResourceFoundException} thrown when a request passes through security
     * but no controller endpoint matches the requested path.
     *
     * @param ex the NoResourceFoundException thrown by Spring MVC's DispatcherServlet
     * @return 404 NOT FOUND with the requested path in the error details
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<CustomResponse<Void>> handleNoResourceFoundException(NoResourceFoundException ex) {
        loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, ex.getMessage());
        return asJson(ResponseUtil.error(HttpStatus.NOT_FOUND, new ErrorResponse(
                ExceptionNotFoundError.RESOURCE_FOUND.getCode(),
                ExceptionNotFoundError.RESOURCE_FOUND.getMessage(),
                Map.of(ExceptionConstant.FIELD_PATH, ex.getResourcePath())
        )));
    }

    /**
     * Catch-all fallback handler for any exception not matched by the more specific handlers above.
     *
     * <p>This handler intentionally returns only a generic error code and message.
     * Exposing internal exception details (class names, stack traces, SQL queries)
     * to the client would be a security risk. The full exception is logged server-side.
     *
     * @param ex any uncaught exception that was not handled by a more specific handler
     * @return 500 INTERNAL SERVER ERROR with a generic error code and no details exposed
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<CustomResponse<Void>> handleUnhandledExceptions(Exception ex) {
        loggingService.error(
                LOG_PREFIX,
                LogLayer.HANDLER,
                ExceptionHandlerLogConstant.LOG_UNEXPECTED_ERROR,
                ex,
                ex.getMessage()
        );
        return asJson(ResponseUtil.error(HttpStatus.INTERNAL_SERVER_ERROR, new ErrorResponse(
                ExceptionInternalError.UNEXPECTED.getCode(),
                ExceptionInternalError.UNEXPECTED.getMessage(),
                Map.of()
        )));
    }

    /**
     * Fixes the error answer's type to JSON, so that content negotiation does not look for a
     * converter of the requested type, which fails for text/event-stream.
     */
    private static ResponseEntity<CustomResponse<Void>> asJson(ResponseEntity<CustomResponse<Void>> response) {
        return ResponseEntity.status(response.getStatusCode())
                .headers(response.getHeaders())
                .contentType(MediaType.APPLICATION_JSON)
                .body(response.getBody());
    }

    /**
     * Adds Retry-After in delay-seconds, see {@link ResponseUtil#retryAfterSeconds}. Without a delay the
     * answer is returned unchanged.
     */
    private static ResponseEntity<CustomResponse<Void>> withRetryAfter(ResponseEntity<CustomResponse<Void>> response,
                                                                       Duration retryAfter) {
        if (retryAfter == null) {
            return response;
        }
        return ResponseEntity.status(response.getStatusCode())
                .headers(response.getHeaders())
                .header(HttpHeaders.RETRY_AFTER, ResponseUtil.retryAfterSeconds(retryAfter))
                .body(response.getBody());
    }
}
