package com.korur.oba.connect.apple.apns.client;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.net.http.HttpClient;
import javax.net.ssl.SSLContext;

/**
 * Purpose:
 * Pins the transport of the APNs client: HTTP/2, the given TLS context, a connect timeout and no redirects.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Building the APNs HTTP client")
class ApnsHttpClientFactoryUnitTest {

    /**
     * Purpose:
     * Building a client for a TLS context.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Building a client")
    class Create {

        @Test
        @DisplayName("The client speaks HTTP/2 with the push certificate's TLS context and never follows a redirect")
        void anyContext_buildsHttp2ClientWithoutRedirects() throws Exception {
            // Arrange
            SSLContext sslContext = SSLContext.getDefault();

            // Act
            HttpClient httpClient = new ApnsHttpClientFactory().create(sslContext);

            // Assert
            assertThat(httpClient.version()).isEqualTo(HttpClient.Version.HTTP_2);
            assertThat(httpClient.sslContext()).isSameAs(sslContext);
            assertThat(httpClient.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
            assertThat(httpClient.connectTimeout()).isPresent();
            httpClient.shutdownNow();
        }
    }
}
