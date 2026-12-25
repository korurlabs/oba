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
import org.springframework.mock.web.MockPart;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Proves the multipart size limits: 12 MiB for every path by default, 251 MiB for POST
 * /documents/files and 26 MiB for POST /mail/attachments, each passing a body of exactly the limit and
 * refusing one byte more with 413 GEN_API_008, a chunked body refused when its parts add up to more, while
 * other bodies pass untouched. The editor's save callback (64 KiB) and Cloudflare's posture request (1 MiB)
 * are held to their limits
 * whatever their content type, declared or chunked.
 *
 * Bigger picture:
 * The servlet multipart ceiling is the largest override, so this filter keeps every other path at
 * the default.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-24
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
     * A part held in memory that records whether it was deleted.
     *
     * Bigger picture:
     * A refused chunked body must lose its spooled parts; the plain mock part refuses deletion.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    private static final class DeletablePart extends MockPart {

        private boolean deleted;

        /**
         * Purpose:
         * Builds a part of the given name and content.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @param name    the part name
         * @param content the part content
         */
        DeletablePart(String name, byte[] content) {
            super(name, content);
        }

        /**
         * Purpose:
         * Records the deletion.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Override
        public void delete() {
            deleted = true;
        }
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
         * The override for files of the document library of up to 250 MiB.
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
         * Proves that an upload for a mail passes at exactly its limit.
         *
         * Bigger picture:
         * A file of up to 25 MiB, with room for the part headers.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-25
         * @updated 2026-12-25
         * @throws Exception when the filter fails
         */
        @Test
        @DisplayName("POST /mail/attachments passes 26 MiB")
        void mailAttachmentAtTheLimit_passes() throws Exception {
            // Act
            filter.doFilter(declaring("POST", "/mail/attachments", "multipart/form-data; boundary=x",
                    MultipartSizeLimitFilter.MAIL_ATTACHMENT_UPLOAD_LIMIT_BYTES), response, chain);

            // Assert
            assertThat(chain.getRequest()).isNotNull();
        }

        /**
         * Purpose:
         * Proves that an upload for a mail is refused one byte above its limit.
         *
         * Bigger picture:
         * The body is refused before it is read.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-25
         * @updated 2026-12-25
         * @throws Exception when the filter fails
         */
        @Test
        @DisplayName("POST /mail/attachments refuses one byte above 26 MiB")
        void mailAttachmentAboveTheLimit_isRefusedWith413() throws Exception {
            // Act
            filter.doFilter(declaring("POST", "/mail/attachments", "multipart/form-data; boundary=x",
                    MultipartSizeLimitFilter.MAIL_ATTACHMENT_UPLOAD_LIMIT_BYTES + 1), response, chain);

            // Assert
            assertThat(response.getStatus()).isEqualTo(413);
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
         * Proves that a multipart body without a declared length is refused once its parts add up to
         * more than the limit.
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
        @DisplayName("A chunked multipart body whose parts add up to one byte above 12 MiB is refused")
        void chunkedMultipartAboveTheLimit_isRefusedWhenParsed() throws Exception {
            // Arrange
            MockHttpServletRequest request = declaring("POST", "/storage/attachments",
                    "multipart/form-data; boundary=x", -1);
            DeletablePart metadata = new DeletablePart("metadata", new byte[1]);
            DeletablePart files = new DeletablePart("files", new byte[(int) MultipartSizeLimitFilter.DEFAULT_LIMIT_BYTES]);
            request.addPart(metadata);
            request.addPart(files);

            // Act
            filter.doFilter(request, response, chain);
            HttpServletRequest passed = (HttpServletRequest) chain.getRequest();

            // Assert
            assertThatThrownBy(() -> passed.getParts())
                    .isInstanceOf(MaxUploadSizeExceededException.class);
            assertThatThrownBy(() -> passed.getPart("files"))
                    .isInstanceOf(MaxUploadSizeExceededException.class);
            assertThat(metadata.deleted).isTrue();
            assertThat(files.deleted).isTrue();
        }

        /**
         * Purpose:
         * Proves that a multipart body without a declared length passes when its parts add up to exactly
         * the limit.
         *
         * Bigger picture:
         * The limit is inclusive for a chunked body as well.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @throws Exception when the filter fails
         */
        @Test
        @DisplayName("A chunked multipart body whose parts add up to exactly 12 MiB passes")
        void chunkedMultipartAtTheLimit_passes() throws Exception {
            // Arrange
            MockHttpServletRequest request = declaring("POST", "/storage/attachments",
                    "multipart/form-data; boundary=x", -1);
            request.addPart(new MockPart("files", new byte[(int) MultipartSizeLimitFilter.DEFAULT_LIMIT_BYTES]));

            // Act
            filter.doFilter(request, response, chain);
            HttpServletRequest passed = (HttpServletRequest) chain.getRequest();

            // Assert
            assertThat(passed.getParts()).hasSize(1);
            assertThat(passed.getPart("files")).isNotNull();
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

        @Test
        @DisplayName("The editor's save callback refuses a declared body one byte above 64 KiB, of any type")
        void editorCallbackDeclaredAboveTheLimit_isRefusedWith413() throws Exception {
            // Act
            filter.doFilter(declaring("POST", CALLBACK_PATH, "application/json",
                    MultipartSizeLimitFilter.EDITOR_CALLBACK_LIMIT_BYTES + 1), response, chain);

            // Assert
            assertThat(chain.getRequest()).isNull();
            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(response.getContentAsString()).contains("GEN_API_008");
        }

        @Test
        @DisplayName("The editor's save callback refuses a chunked body above 64 KiB once it is read past the limit")
        void editorCallbackChunkedAboveTheLimit_isRefusedWith413() throws Exception {
            // Arrange
            MockHttpServletRequest request = declaring("POST", CALLBACK_PATH, "application/json", -1);
            request.setContent(new byte[(int) MultipartSizeLimitFilter.EDITOR_CALLBACK_LIMIT_BYTES + 1]);

            // Act
            filter.doFilter(request, response, chain);

            // Assert
            assertThat(chain.getRequest()).isNull();
            assertThat(response.getStatus()).isEqualTo(413);
        }

        @Test
        @DisplayName("The editor's save callback passes a body of exactly 64 KiB intact")
        void editorCallbackAtTheLimit_passesIntact() throws Exception {
            // Arrange
            byte[] body = new byte[(int) MultipartSizeLimitFilter.EDITOR_CALLBACK_LIMIT_BYTES];
            body[body.length - 1] = 7;
            MockHttpServletRequest request = new MockHttpServletRequest("POST", CALLBACK_PATH);
            request.setContentType("application/json");
            request.setContent(body);

            // Act
            filter.doFilter(request, response, chain);

            // Assert
            assertThat(chain.getRequest()).isNotNull();
            assertThat(chain.getRequest().getInputStream().readAllBytes()).isEqualTo(body);
        }

        @Test
        @DisplayName("Cloudflare's posture request refuses a chunked JSON body one byte above 1 MiB")
        void cloudflarePostureAboveTheLimit_isRefusedWith413() throws Exception {
            // Arrange: a chunked JSON body one byte above the limit.
            MockHttpServletRequest request = declaring("POST", "/ulak/cloudflare/posture", "application/json", -1);
            request.setContent(new byte[(int) MultipartSizeLimitFilter.CLOUDFLARE_POSTURE_LIMIT_BYTES + 1]);

            // Act: filter it.
            filter.doFilter(request, response, chain);

            // Assert: refused before any chain runs.
            assertThat(chain.getRequest()).isNull();
            assertThat(response.getStatus()).isEqualTo(413);
        }

        @Test
        @DisplayName("Cloudflare's posture request declared above 1 MiB is refused unread")
        void cloudflarePostureDeclaredAboveTheLimit_isRefusedUnread() throws Exception {
            // Arrange: a JSON body whose declared length is one byte above the limit.
            MockHttpServletRequest request = declaring("POST", "/ulak/cloudflare/posture", "application/json",
                    MultipartSizeLimitFilter.CLOUDFLARE_POSTURE_LIMIT_BYTES + 1);

            // Act: filter it.
            filter.doFilter(request, response, chain);

            // Assert: refused with 413 before any chain runs.
            assertThat(chain.getRequest()).isNull();
            assertThat(response.getStatus()).isEqualTo(413);
        }

        @Test
        @DisplayName("Cloudflare's posture request passes a JSON body of exactly 1 MiB intact")
        void cloudflarePostureAtTheLimit_passesIntact() throws Exception {
            // Arrange: a JSON body of exactly the limit.
            byte[] body = new byte[(int) MultipartSizeLimitFilter.CLOUDFLARE_POSTURE_LIMIT_BYTES];
            body[body.length - 1] = 7;
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ulak/cloudflare/posture");
            request.setContentType("application/json");
            request.setContent(body);

            // Act: filter it.
            filter.doFilter(request, response, chain);

            // Assert: the same bytes reach the chain.
            assertThat(chain.getRequest()).isNotNull();
            assertThat(chain.getRequest().getInputStream().readAllBytes()).isEqualTo(body);
        }
    }

    private static final String CALLBACK_PATH = "/documents/integrations/euro-office/"
            + "6f1c2b0a-0000-4000-8000-000000000001/6f1c2b0a-0000-4000-8000-000000000002/callback";
}
