package com.korur.oba.connect.cloudflare.config;

// 1. Framework-level
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// 2. Third-party
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.jose.util.ResourceRetriever;

// 3. Java SDK
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Clock;

// 4. Internal
import com.korur.oba.connect.cloudflare.constant.CloudflareConnectionConstant;
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.connect.cloudflare.validator.CloudflareAccessTokenValidator;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Creates the validator of the Access tokens Cloudflare sends to the posture API.
 *
 * Bigger picture:
 * The validator reads each connected team's public keys over HTTPS. Its reader fails fast, reads at most
 * {@link CloudflareConnectionConstant#CERTS_SIZE_LIMIT_BYTES} and follows no redirect, so a slow, oversized or
 * redirected key read cannot hold a posture request, fill memory or lead it to another host.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Configuration
public class CloudflareAccessConfig {

    /**
     * Purpose:
     * Creates the Access token validator with its key-reading client.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param cloudflareConnectionQueryService finds the connection a token was signed for
     * @param loggingService                   logs each authentication
     * @param clock                            the application's UTC clock, against which token lifetimes are judged
     * @return the validator
     */
    @Bean
    public CloudflareAccessTokenValidator cloudflareAccessTokenValidator(
            CloudflareConnectionQueryService cloudflareConnectionQueryService, LoggingService loggingService,
            Clock clock) {
        // A reader that gives up quickly, stops at the size cap and stays on the team's own host
        ResourceRetriever certsResourceRetriever = new NoRedirectResourceRetriever();
        // The validator matches tokens to connections and verifies them with those keys
        return new CloudflareAccessTokenValidator(cloudflareConnectionQueryService, certsResourceRetriever,
                loggingService, clock);
    }

    /**
     * Purpose:
     * Reads a team's key set with the key read timeouts and size cap, and refuses a redirect.
     *
     * Bigger picture:
     * A redirect answer is not followed, so the reader fails on it like on any other non-success status and the
     * key read never leaves the team domain the connection holds.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private static final class NoRedirectResourceRetriever extends DefaultResourceRetriever {

        private NoRedirectResourceRetriever() {
            super(CloudflareConnectionConstant.CERTS_CONNECT_TIMEOUT_MILLIS,
                    CloudflareConnectionConstant.CERTS_READ_TIMEOUT_MILLIS,
                    CloudflareConnectionConstant.CERTS_SIZE_LIMIT_BYTES);
        }

        /**
         * Purpose:
         * Opens the HTTPS connection to the team's key set without following redirects.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-24
         * @updated 2026-12-24
         * @param url the team's key set address
         * @return the connection, set not to follow redirects
         * @throws IOException when the connection cannot be opened
         */
        @Override
        protected HttpURLConnection openHTTPConnection(URL url) throws IOException {
            // Open the connection as the default reader does
            HttpURLConnection connection = super.openHTTPConnection(url);
            // A redirect is answered as a failure, never followed to another host
            connection.setInstanceFollowRedirects(false);
            return connection;
        }
    }
}
