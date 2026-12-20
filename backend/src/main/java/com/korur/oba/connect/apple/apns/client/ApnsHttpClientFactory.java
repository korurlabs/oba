package com.korur.oba.connect.apple.apns.client;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.net.http.HttpClient;
import javax.net.ssl.SSLContext;

// 4. Internal
import com.korur.oba.connect.apple.apns.constant.ApnsConstant;

/**
 * Purpose:
 * Builds the HTTP/2 client that talks to Apple's push service with one push certificate.
 *
 * Bigger picture:
 * APNs speaks only HTTP/2 and authenticates the sender by the TLS client certificate, so each certificate
 * gets its own client. Redirects are never followed: a push goes to Apple's host and nowhere else. Tests
 * replace this factory to answer as APNs would.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class ApnsHttpClientFactory {

    /**
     * Purpose:
     * Builds a client that presents the certificate of the TLS context.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param sslContext the TLS context holding the push certificate and its key
     * @return the client
     */
    public HttpClient create(SSLContext sslContext) {
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_2)
                .sslContext(sslContext)
                .connectTimeout(ApnsConstant.CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }
}
