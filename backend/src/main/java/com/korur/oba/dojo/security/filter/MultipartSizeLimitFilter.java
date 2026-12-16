package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// 3. Java SDK
import java.io.IOException;
import java.util.Map;

// 4. Internal
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.exception.constant.ExceptionConstant;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.internal.infrastructure.ErrorResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;
import com.korur.oba.dojo.security.helper.RequestPathHelper;

/**
 * Purpose:
 * Keeps every multipart request at the default limit of 12 MiB, except the paths in the short
 * override list below, and refuses a larger declared body with 413 before it is parsed.
 *
 * Bigger picture:
 * The servlet multipart limits are the ceiling of the largest override. A multipart body without a
 * declared Content-Length (a chunked body) is refused as well, since its size can not be checked up
 * front; the ingress buffers bodies and always forwards a length, so real clients are not affected.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
@RequiredArgsConstructor
public class MultipartSizeLimitFilter extends OncePerRequestFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MultipartSizeLimitFilter.class);
    private static final String MULTIPART_PREFIX = "multipart/";
    private static final String FIELD_LIMIT_BYTES = "limitBytes";

    // The default for every multipart path: the 12 MiB that attachment, template and chat uploads had.
    static final long DEFAULT_LIMIT_BYTES = 12L * 1024 * 1024;

    // Override: POST /documents/files stores one library file of up to 250 MiB; one more MiB covers
    // the folderId and title fields and the part headers.
    static final String DOCUMENT_FILE_UPLOAD_PATH = "/documents/files";
    static final long DOCUMENT_FILE_UPLOAD_LIMIT_BYTES = 251L * 1024 * 1024;

    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Passes a request on, or answers 413 when it is a multipart body declared larger than its limit
     * or declared without a length.
     *
     * Bigger picture:
     * Runs before the multipart resolver, so a refused body is never read or written to disk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        // The limit of this method and path, the default unless an override names it
        long limitBytes = selectLimit(request);
        // A multipart body without a declared length or declared larger than the limit is refused
        // unread; other bodies keep their own limits
        if (StringUtils.startsWithIgnoreCase(request.getContentType(), MULTIPART_PREFIX)
                && isLengthUnknownOrAboveLimit(request.getContentLengthLong(), limitBytes)) {
            refuse(request, response, limitBytes);
            return;
        }
        filterChain.doFilter(request, response);
    }

    /**
     * Purpose:
     * Gives the multipart limit of the request's method and path: an override, or the default.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    private static long selectLimit(HttpServletRequest request) {
        if (HttpMethod.POST.matches(request.getMethod())
                && DOCUMENT_FILE_UPLOAD_PATH.equals(RequestPathHelper.pathWithinApplication(request))) {
            return DOCUMENT_FILE_UPLOAD_LIMIT_BYTES;
        }
        return DEFAULT_LIMIT_BYTES;
    }

    /**
     * Purpose:
     * Tells whether a declared body length can not be accepted: missing (a chunked body reports -1)
     * or above the limit.
     *
     * Bigger picture:
     * A chunked body would otherwise pass unchecked up to the servlet ceiling of the largest override,
     * and a path that reads its file into memory would then hold that much in heap.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param declaredLength the declared Content-Length, below 0 when none was sent
     * @param limitBytes     the limit of the request's method and path
     * @return true when the request must be refused
     */
    private static boolean isLengthUnknownOrAboveLimit(long declaredLength, long limitBytes) {
        if (declaredLength < 0) {
            return true;
        }
        return declaredLength > limitBytes;
    }

    /**
     * Purpose:
     * Logs the refusal with the method, path, declared length and limit only, and answers 413
     * GEN_API_008 in the API's error format, the code of the multipart resolver's own refusal.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    private void refuse(HttpServletRequest request, HttpServletResponse response, long limitBytes)
            throws IOException {
        loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.MULTIPART_TOO_LARGE, request.getMethod(),
                request.getRequestURI(), request.getContentLengthLong(), limitBytes);
        CustomResponse<Void> body = new CustomResponse<>(false, ExceptionConstant.MSG_FILE_TOO_LARGE, null, null,
                new ErrorResponse(ExceptionApiError.FILE_TOO_LARGE.getCode(),
                        ExceptionApiError.FILE_TOO_LARGE.getMessage(), Map.of(FIELD_LIMIT_BYTES, limitBytes)));
        response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        try {
            objectMapper.writeValue(response.getWriter(), body);
        } catch (IOException | JacksonException e) {
            loggingService.error(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.MULTIPART_ERROR_WRITE_FAILED, e,
                    request.getMethod(), request.getRequestURI());
            throw e;
        }
    }
}
