package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.util.AntPathMatcher;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.Map;

// 4. Internal
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.exception.constant.ExceptionConstant;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.internal.infrastructure.ErrorResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;
import com.korur.oba.dojo.security.helper.RequestPathHelper;

/**
 * Purpose:
 * Keeps every multipart request at the default limit of 12 MiB, except the paths in the short
 * override list below, and refuses a larger declared body with 413 before it is parsed. The editor's save
 * callback and Cloudflare's posture request are held to their own limits for a body of any content type.
 *
 * Bigger picture:
 * The servlet multipart limits are the ceiling of the largest override. A multipart body without a
 * declared Content-Length (a chunked body) can not be refused up front, so its parts are counted when
 * they are parsed and the request is refused with 413 once their sum is above the limit. That check
 * can not stop at the limit plus one byte: Tomcat parses the parts from the connector stream itself,
 * not through the request's input stream, so a wrapper can not cut the read short. The servlet
 * ceiling still bounds what is read and spooled to disk, and the refused parts are deleted at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-24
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

    // Override: POST /mail/attachments takes one file of up to 25 MiB, about the most other mail servers accept;
    // one more MiB covers the part headers.
    static final String MAIL_ATTACHMENT_UPLOAD_PATH = "/mail/attachments";
    static final long MAIL_ATTACHMENT_UPLOAD_LIMIT_BYTES = 26L * 1024 * 1024;

    // Override, for a body of any content type: POST of the editor's save callback. The signed token is the
    // callback of record; the body only repeats it as a small JSON, far below 64 KiB.
    static final String EDITOR_CALLBACK_PATH_PATTERN = "/documents/integrations/euro-office/*/*/callback";
    static final long EDITOR_CALLBACK_LIMIT_BYTES = 64L * 1024;

    // Override, for a body of any content type: POST of Cloudflare's posture request. It lists at most 1,000
    // devices of about 700 bytes each at the longest email and hostname, so 1 MiB leaves headroom.
    static final long CLOUDFLARE_POSTURE_LIMIT_BYTES = 1024L * 1024;
    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Passes a request on, or answers 413 when it is a multipart body declared larger than its limit. The
     * editor's save callback and Cloudflare's posture request are refused above their limits whatever their
     * content type, whether the body declares a larger length or a chunked body runs past the limit.
     *
     * Bigger picture:
     * Runs before the multipart resolver, so a body refused here is never read or written to disk. A
     * multipart body without a declared length is passed on in a {@link CountedPartsRequest}, which
     * refuses it when its parts are parsed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-24
     */
    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        // The limit of this method and path, the default unless an override names it
        long limitBytes = selectLimit(request);
        // Only multipart bodies are held to this limit; other bodies keep their own limits
        boolean multipart = StringUtils.startsWithIgnoreCase(request.getContentType(), MULTIPART_PREFIX);
        // The editor's save callback and Cloudflare's posture request are held to their limits whatever
        // their content type
        boolean anyContentType = isEditorCallback(request) || isCloudflarePosture(request);
        // A body held to the limit and declared larger than it is refused unread
        if ((multipart || anyContentType) && request.getContentLengthLong() > limitBytes) {
            refuse(request, response, limitBytes);
            return;
        }
        // Such a body is read within the limit, so a chunked one is cut off at the limit
        if (anyContentType) {
            passBodyWithinLimit(request, response, filterChain, limitBytes);
            return;
        }
        // A multipart body without a declared length has its parts counted when they are parsed
        HttpServletRequest checkedRequest = selectRequestToPass(request, multipart, limitBytes);
        filterChain.doFilter(checkedRequest, response);
    }

    /**
     * Purpose:
     * Gives the multipart limit of the request's method and path: an override, or the default.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-24
     * @param request the incoming request
     * @return the limit in bytes, {@link #CLOUDFLARE_POSTURE_LIMIT_BYTES} for Cloudflare's posture request
     */
    private static long selectLimit(HttpServletRequest request) {
        if (isEditorCallback(request)) {
            return EDITOR_CALLBACK_LIMIT_BYTES;
        }
        // Cloudflare's posture request lists at most 1,000 devices, so it has its own limit
        if (isCloudflarePosture(request)) {
            return CLOUDFLARE_POSTURE_LIMIT_BYTES;
        }
        if (HttpMethod.POST.matches(request.getMethod())
                && DOCUMENT_FILE_UPLOAD_PATH.equals(RequestPathHelper.pathWithinApplication(request))) {
            return DOCUMENT_FILE_UPLOAD_LIMIT_BYTES;
        }
        // A mail takes larger files than the default lets through
        if (HttpMethod.POST.matches(request.getMethod())
                && MAIL_ATTACHMENT_UPLOAD_PATH.equals(RequestPathHelper.pathWithinApplication(request))) {
            return MAIL_ATTACHMENT_UPLOAD_LIMIT_BYTES;
        }
        return DEFAULT_LIMIT_BYTES;
    }

    /**
     * Purpose:
     * Tells whether the request is a POST of the editor's save callback.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    private static boolean isEditorCallback(HttpServletRequest request) {
        return HttpMethod.POST.matches(request.getMethod())
                && PATH_MATCHER.match(EDITOR_CALLBACK_PATH_PATTERN, RequestPathHelper.pathWithinApplication(request));
    }

    /**
     * Purpose:
     * Tells whether the request is a POST of Cloudflare's device posture request, on
     * {@link SecurityConstant#ULAK_CLOUDFLARE_POSTURE_PATH}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param request the incoming request
     * @return true for a POST of the posture path within the application
     */
    private static boolean isCloudflarePosture(HttpServletRequest request) {
        return HttpMethod.POST.matches(request.getMethod())
                && SecurityConstant.ULAK_CLOUDFLARE_POSTURE_PATH.equals(RequestPathHelper.pathWithinApplication(request));
    }

    /**
     * Purpose:
     * Reads a body held to its limit whatever its content type, the editor's callback or Cloudflare's posture
     * request, up to one byte over its limit and passes it on from memory, or answers 413 when it is larger.
     *
     * Bigger picture:
     * A chunked body declares no length, so reading stops at the limit plus one byte instead of taking the
     * whole body; the controller then binds the same bytes as usual.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-24
     * @param request     the incoming request
     * @param response    its response, which gets the 413 when the body is too large
     * @param filterChain the rest of the chain, which gets the body from memory
     * @param limitBytes  the limit of the request's method and path
     * @throws ServletException when the rest of the chain fails
     * @throws IOException      when the body cannot be read or the refusal cannot be written
     */
    private void passBodyWithinLimit(HttpServletRequest request, HttpServletResponse response,
                                     FilterChain filterChain, long limitBytes)
            throws ServletException, IOException {
        byte[] body;
        try (InputStream input = request.getInputStream()) {
            body = input.readNBytes((int) limitBytes + 1);
        }
        // A body longer than its limit is refused; the bytes read so far are dropped
        if (body.length > limitBytes) {
            refuse(request, response, limitBytes);
            return;
        }
        filterChain.doFilter(new CachedBodyRequest(request, body), response);
    }

    /**
     * Purpose:
     * Gives the request to pass on: a {@link CountedPartsRequest} for a multipart body without a
     * declared length (a chunked body reports -1), otherwise the request itself.
     *
     * Bigger picture:
     * A chunked body would otherwise pass unchecked up to the servlet ceiling of the largest override,
     * and a path that reads its file into memory would then hold that much in heap.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param request    the incoming request
     * @param multipart  whether the body is multipart
     * @param limitBytes the limit of the request's method and path
     * @return the request the rest of the chain gets
     */
    private HttpServletRequest selectRequestToPass(HttpServletRequest request, boolean multipart, long limitBytes) {
        if (multipart && request.getContentLengthLong() < 0) {
            return new CountedPartsRequest(request, limitBytes, loggingService);
        }
        return request;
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

    /**
     * Purpose:
     * A multipart request without a declared length whose parts are summed when they are parsed, and
     * refused with {@link MaxUploadSizeExceededException} (413 GEN_API_008) when the sum is above the
     * limit of its method and path.
     *
     * Bigger picture:
     * The multipart resolver reads the parts through {@link #getParts()}, so no controller sees a part
     * of a refused body. The parts of a refused body are deleted from disk before the refusal.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    static final class CountedPartsRequest extends HttpServletRequestWrapper {

        private final long limitBytes;
        private final LoggingService loggingService;

        /**
         * Purpose:
         * Wraps a multipart request with the limit of its method and path.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @param request        the multipart request without a declared length
         * @param limitBytes     the limit of the request's method and path
         * @param loggingService the logger of the refusal
         */
        CountedPartsRequest(HttpServletRequest request, long limitBytes, LoggingService loggingService) {
            super(request);
            this.limitBytes = limitBytes;
            this.loggingService = loggingService;
        }

        /**
         * Purpose:
         * Gives the parsed parts, or refuses the body when their sizes add up to more than the limit.
         *
         * Bigger picture:
         * Tomcat parses and spools the parts within the servlet ceiling; the sum is checked after that.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @return the parts of a body within the limit
         * @throws MaxUploadSizeExceededException when the parts add up to more than the limit
         */
        @Override
        public Collection<Part> getParts() throws IOException, ServletException {
            // Tomcat parses the body and spools its parts
            Collection<Part> parts = super.getParts();
            // The size the chunked body never declared
            long countedBytes = countBytes(parts);
            // A body above the limit loses its parts and is refused
            ensureWithinLimit(parts, countedBytes);
            return parts;
        }

        /**
         * Purpose:
         * Gives one part by name, after every part was counted.
         *
         * Bigger picture:
         * A controller that asks for one part must not get round the check of the whole body.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @param name the part name
         * @return the part, or null when the body has none of that name
         * @throws MaxUploadSizeExceededException when the parts add up to more than the limit
         */
        @Override
        public Part getPart(String name) throws IOException, ServletException {
            // Every part is counted before one is handed out
            getParts();
            return super.getPart(name);
        }

        /**
         * Purpose:
         * Adds up the sizes of the parsed parts.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        private static long countBytes(Collection<Part> parts) {
            long countedBytes = 0;
            for (Part part : parts) {
                countedBytes = countedBytes + part.getSize();
            }
            return countedBytes;
        }

        /**
         * Purpose:
         * Refuses a body whose parts add up to more than the limit: logs the method, path, counted size
         * and limit only, deletes the spooled parts and throws.
         *
         * Bigger picture:
         * A part that can not be deleted is logged at error level and the refusal still goes out; Tomcat
         * deletes the parts again when it recycles the request.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @throws MaxUploadSizeExceededException when the parts add up to more than the limit
         */
        private void ensureWithinLimit(Collection<Part> parts, long countedBytes) {
            if (countedBytes <= limitBytes) {
                return;
            }
            loggingService.info(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.MULTIPART_COUNTED_TOO_LARGE,
                    getMethod(), getRequestURI(), countedBytes, limitBytes);
            for (Part part : parts) {
                try {
                    part.delete();
                } catch (IOException e) {
                    loggingService.error(LOG_PREFIX, LogLayer.FILTER, SecurityLogConstant.MULTIPART_PART_DELETE_FAILED,
                            e, getMethod(), getRequestURI());
                }
            }
            throw new MaxUploadSizeExceededException(limitBytes);
        }
    }
}
