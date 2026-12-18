package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;
import com.korur.oba.support.TestJwtDecoderConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Keeps the 12 MiB default multipart limit in place through the real filter chain: a multipart
 * body declared above it, or sent chunked with more than the limit, gets 413 GEN_API_008 in the
 * API's error format, and a body within the limit is not refused by the filter.
 *
 * Bigger picture:
 * The unit test of MultipartSizeLimitFilter proves the logic in isolation. This test proves the
 * filter is registered ahead of Spring Security and the multipart resolver, so a new upload
 * endpoint gets the default without code of its own and the limit can not be dropped unnoticed.
 * The chunked cases go over real HTTP, because only the server's own multipart parsing shows that
 * the parts of a chunked body are counted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
class MultipartSizeLimitFilterIT extends AbstractTenantIT {

    private static final String DEFAULT_PATH_URL = "/storage/attachments";
    private static final int DEFAULT_LIMIT_BYTES = 12 * 1024 * 1024;
    private static final String BOUNDARY = "limit-it-boundary";

    @LocalServerPort
    private int port;

    /**
     * Purpose:
     * Builds a multipart body with one file part of the given size.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param fileBytes the size of the file part
     * @return the encoded body
     */
    private static byte[] multipartBody(int fileBytes) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\"big.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(new byte[fileBytes]);
        body.write(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return body.toByteArray();
    }

    /**
     * Purpose:
     * Sends a multipart body chunked, without a Content-Length, to a default path as a signed-in member.
     *
     * Bigger picture:
     * A body from a stream of unknown length goes out chunked over HTTP/1.1.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param body the encoded multipart body
     * @return the response
     */
    private HttpResponse<String> postChunked(byte[] body) throws Exception {
        Tenant tenant = newTenant();
        Person person = signIn(tenant, "limit");
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + DEFAULT_PATH_URL))
                .header(HttpHeaders.AUTHORIZATION, "Bearer "
                        + TestJwtDecoderConfiguration.tokenOf(person.keycloakId(), person.email()))
                .header("X-Organization-ID", tenant.id())
                .header(HttpHeaders.CONTENT_TYPE, "multipart/form-data; boundary=" + BOUNDARY)
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body)))
                .build();
        try (HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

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
            // MockMvc derives the Content-Length from the content and ignores a Content-Length header
            byte[] body = new byte[DEFAULT_LIMIT_BYTES + 1];

            // Act and assert
            mockMvc.perform(post(DEFAULT_PATH_URL)
                            .contentType(MediaType.MULTIPART_FORM_DATA)
                            .content(body))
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
            // MockMvc derives the Content-Length from the content and ignores a Content-Length header
            byte[] body = new byte[DEFAULT_LIMIT_BYTES];

            // Act
            MvcResult result = mockMvc.perform(post(DEFAULT_PATH_URL)
                            .contentType(MediaType.MULTIPART_FORM_DATA)
                            .content(body))
                    .andReturn();

            // Assert
            assertNotEquals(413, result.getResponse().getStatus());
        }

        /**
         * Purpose:
         * Proves a chunked multipart body whose file is one byte above 12 MiB is refused with 413
         * GEN_API_008 when the server parses it.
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
        void chunkedMultipartAboveTheLimit_returns413() throws Exception {
            // Arrange
            byte[] body = multipartBody(DEFAULT_LIMIT_BYTES + 1);

            // Act
            HttpResponse<String> response = postChunked(body);

            // Assert
            assertEquals(413, response.statusCode(), response.body());
            assertTrue(response.body().contains("GEN_API_008"), response.body());
        }

        /**
         * Purpose:
         * Proves a small chunked multipart body is not refused by the filter.
         *
         * Bigger picture:
         * The request reaches the controller, which answers for its missing metadata, so the status is
         * anything but 413.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        void chunkedMultipartWithinTheLimit_isNotRefusedByTheFilter() throws Exception {
            // Arrange
            byte[] body = multipartBody(1024);

            // Act
            HttpResponse<String> response = postChunked(body);

            // Assert
            assertNotEquals(413, response.statusCode(), response.body());
        }
    }
}
