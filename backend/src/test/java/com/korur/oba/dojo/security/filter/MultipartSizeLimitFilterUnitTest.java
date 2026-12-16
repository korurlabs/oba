package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Proves the multipart size limits: 12 MiB for every path by default and 251 MiB for POST
 * /documents/files, each passing a body of exactly the limit and refusing one byte more with 413
 * GEN_API_008, while other bodies pass untouched.
 *
 * Bigger picture:
 * The servlet multipart ceiling is the largest override, so this filter keeps every other path at
 * the default.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
@ExtendWith(MockitoExtension.class)
class MultipartSizeLimitFilterUnitTest {

    @Mock
    private LoggingService loggingService;

    private MultipartSizeLimitFilter filter;
    private MockHttpServletResponse response;
    private MockFilterChain chain;

    /**
     * Purpose:
     * Builds the filter with a real object mapper and a fresh response and chain.
     *
     * Bigger picture:
     * The refusal body is written by the filter itself, so the mapper is real.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @BeforeEach
    void setUp() {
        filter = new MultipartSizeLimitFilter(new ObjectMapper(), loggingService);
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
    }

    /**
     * Purpose:
     * Builds a request that declares a body length without carrying the bytes.
     *
     * Bigger picture:
     * The filter only reads the declared length, so no large array is needed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param method      the HTTP method
     * @param path        the path
     * @param contentType the content type
     * @param length      the declared length
     * @return the request
     */
    private static MockHttpServletRequest declaring(String method, String path, String contentType, long length) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path) {
            @Override
            public long getContentLengthLong() {
                return length;
            }
        };
        request.setContentType(contentType);
        return request;
    }

    /**
     * Purpose:
     * Tests of the filter's request handling.
     *
     * Bigger picture:
     * One test per limit edge.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Nested
    class DoFilter {

        /**
         * Purpose:
         * Proves that a multipart body of exactly the default limit passes.
         *
         * Bigger picture:
         * The limit is inclusive.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @throws Exception when the filter fails
         */
        @Test
        @DisplayName("A multipart body of exactly 12 MiB passes on a default path")
        void defaultPathAtTheLimit_passes() throws Exception {
            // Act
            filter.doFilter(declaring("POST", "/storage/attachments", "multipart/form-data; boundary=x",
                    MultipartSizeLimitFilter.DEFAULT_LIMIT_BYTES), response, chain);

            // Assert
            assertThat(chain.getRequest()).isNotNull();
        }

        /**
         * Purpose:
         * Proves that one byte above the default answers 413 in the API's error format.
         *
         * Bigger picture:
         * Every multipart path without an override keeps 12 MiB.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @throws Exception when the filter fails
         */
        @Test
        @DisplayName("A multipart body one byte above 12 MiB on a default path answers 413 GEN_API_008")
        void defaultPathAboveTheLimit_isRefusedWith413() throws Exception {
            // Act
            filter.doFilter(declaring("POST", "/storage/attachments", "multipart/form-data; boundary=x",
                    MultipartSizeLimitFilter.DEFAULT_LIMIT_BYTES + 1), response, chain);

            // Assert
            assertThat(chain.getRequest()).isNull();
            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(response.getContentAsString()).contains("GEN_API_008")
                    .contains(String.valueOf(MultipartSizeLimitFilter.DEFAULT_LIMIT_BYTES));
        }

        /**
         * Purpose:
         * Proves that the document file upload passes a body of exactly its limit and refuses one byte more.
         *
         * Bigger picture:
         * The only override, for files of the document library of up to 250 MiB.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @throws Exception when the filter fails
         */
        @Test
        @DisplayName("POST /documents/files passes 251 MiB and refuses one byte more")
        void documentFileUpload_hasItsOwnLimit() throws Exception {
            // Arrange
            long limit = MultipartSizeLimitFilter.DOCUMENT_FILE_UPLOAD_LIMIT_BYTES;
            MockHttpServletResponse refused = new MockHttpServletResponse();

            // Act
            filter.doFilter(declaring("POST", "/documents/files", "multipart/form-data; boundary=x", limit),
                    response, chain);
            filter.doFilter(declaring("POST", "/documents/files", "multipart/form-data; boundary=x", limit + 1),
                    refused, new MockFilterChain());

            // Assert
            assertThat(chain.getRequest()).isNotNull();
            assertThat(refused.getStatus()).isEqualTo(413);
        }

        /**
         * Purpose:
         * Proves that the override names one method: a PUT to the same path keeps the default.
         *
         * Bigger picture:
         * An override never widens other methods.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @throws Exception when the filter fails
         */
        @Test
        @DisplayName("Another method on the override path keeps the default limit")
        void otherMethodOnTheOverridePath_keepsTheDefault() throws Exception {
            // Act
            filter.doFilter(declaring("PUT", "/documents/files", "multipart/form-data; boundary=x",
                    MultipartSizeLimitFilter.DEFAULT_LIMIT_BYTES + 1), response, chain);

            // Assert
            assertThat(response.getStatus()).isEqualTo(413);
        }

        /**
         * Purpose:
         * Proves that a multipart body without a declared length answers 413 in the API's error format.
         *
         * Bigger picture:
         * A chunked body could otherwise grow to the servlet ceiling of the largest override on any path.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @throws Exception when the filter fails
         */
        @Test
        @DisplayName("A chunked multipart body without a length answers 413 GEN_API_008")
        void chunkedMultipartBody_isRefusedWith413() throws Exception {
            // Act
            filter.doFilter(declaring("POST", "/documents/files", "multipart/form-data; boundary=x", -1),
                    response, chain);

            // Assert
            assertThat(chain.getRequest()).isNull();
            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(response.getContentAsString()).contains("GEN_API_008");
        }

        /**
         * Purpose:
         * Proves that a body that is not multipart is left to its own limits.
         *
         * Bigger picture:
         * The filter is about multipart uploads only.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @throws Exception when the filter fails
         */
        @Test
        @DisplayName("A body that is not multipart passes whatever its length")
        void nonMultipartBody_passes() throws Exception {
            // Act
            filter.doFilter(declaring("POST", "/documents", "application/json",
                    MultipartSizeLimitFilter.DEFAULT_LIMIT_BYTES + 1), response, chain);

            // Assert
            assertThat(chain.getRequest()).isNotNull();
        }
    }
}
