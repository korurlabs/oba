package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Keeps the 12 MiB default multipart limit in place through the real filter chain: a multipart
 * body declared above it, or declared without a length, gets 413 GEN_API_008 in the API's error
 * format, and a body of exactly the limit is not refused by the filter.
 *
 * Bigger picture:
 * The unit test of MultipartSizeLimitFilter proves the logic in isolation. This test proves the
 * filter is registered ahead of Spring Security and the multipart resolver, so a new upload
 * endpoint gets the default without code of its own and the limit can not be dropped unnoticed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
class MultipartSizeLimitFilterIT extends ObaIntegrationTest {

    private static final String DEFAULT_PATH_URL = "/storage/attachments";
    private static final int DEFAULT_LIMIT_BYTES = 12 * 1024 * 1024;

    @Nested
    class DefaultLimit {

        /**
         * Purpose:
         * Proves a multipart body declared one byte above 12 MiB is refused with 413 GEN_API_008.
         *
         * Bigger picture:
         * The refusal happens before authentication and parsing, in the repo's error envelope.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        void multipartAboveTheLimit_returns413WithTheErrorEnvelope() throws Exception {
            // Arrange
            int declaredLength = DEFAULT_LIMIT_BYTES + 1;

            // Act and assert
            mockMvc.perform(post(DEFAULT_PATH_URL)
                            .contentType(MediaType.MULTIPART_FORM_DATA)
                            .header(HttpHeaders.CONTENT_LENGTH, declaredLength))
                    .andExpect(status().isPayloadTooLarge())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.code").value("GEN_API_008"))
                    .andExpect(jsonPath("$.error.errorValues.limitBytes").value(DEFAULT_LIMIT_BYTES));
        }

        /**
         * Purpose:
         * Proves a multipart body declared as exactly 12 MiB is not refused by the filter.
         *
         * Bigger picture:
         * The request reaches a later check (here the login gate), so the status is anything but 413.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        void multipartOfExactlyTheLimit_isNotRefusedByTheFilter() throws Exception {
            // Arrange
            int declaredLength = DEFAULT_LIMIT_BYTES;

            // Act
            MvcResult result = mockMvc.perform(post(DEFAULT_PATH_URL)
                            .contentType(MediaType.MULTIPART_FORM_DATA)
                            .header(HttpHeaders.CONTENT_LENGTH, declaredLength))
                    .andReturn();

            // Assert
            assertNotEquals(413, result.getResponse().getStatus());
        }

        /**
         * Purpose:
         * Proves a chunked multipart body, declared without a Content-Length, is refused with 413.
         *
         * Bigger picture:
         * Its size can not be checked up front, so it would otherwise reach the servlet ceiling.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        void chunkedMultipartWithoutContentLength_returns413() throws Exception {
            // Arrange
            String chunkedEncoding = "chunked";

            // Act and assert
            mockMvc.perform(post(DEFAULT_PATH_URL)
                            .contentType(MediaType.MULTIPART_FORM_DATA)
                            .header(HttpHeaders.TRANSFER_ENCODING, chunkedEncoding))
                    .andExpect(status().isPayloadTooLarge())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_008"));
        }
    }
}
