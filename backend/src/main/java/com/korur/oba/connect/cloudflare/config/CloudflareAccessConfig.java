package com.korur.oba.connect.cloudflare.config;

// 1. Framework-level
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.HttpRedirects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

// 2. Third-party

// 3. Java SDK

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
 * The validator reads each connected team's public keys over HTTPS. Its client fails fast and follows no
 * redirect, so a slow or redirected key read cannot hold a posture request or lead it to another host.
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
     * @return the validator
     */
    @Bean
    public CloudflareAccessTokenValidator cloudflareAccessTokenValidator(
            CloudflareConnectionQueryService cloudflareConnectionQueryService, LoggingService loggingService) {
        // A client that gives up quickly and stays on the team's own host
        HttpClientSettings certsSettings = HttpClientSettings.defaults()
                .withConnectTimeout(CloudflareConnectionConstant.CERTS_CONNECT_TIMEOUT)
                .withReadTimeout(CloudflareConnectionConstant.CERTS_READ_TIMEOUT)
                .withRedirects(HttpRedirects.DONT_FOLLOW);
        RestTemplate certsRestOperations = new RestTemplate(ClientHttpRequestFactoryBuilder.detect().build(certsSettings));
        // The validator matches tokens to connections and verifies them with those keys
        return new CloudflareAccessTokenValidator(cloudflareConnectionQueryService, certsRestOperations, loggingService);
    }
}
