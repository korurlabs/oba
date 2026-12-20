package com.korur.oba.connect.apple.security.config;

// 1. Framework-level
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.HttpRedirects;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.pem.PemSslStoreBundle;
import org.springframework.boot.ssl.pem.PemSslStoreDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;

// 4. Internal
import com.korur.oba.connect.apple.security.client.AppleSecurityReleaseClient;
import com.korur.oba.connect.apple.security.constant.AppleSecurityReleaseConstant;
import com.korur.oba.connect.apple.security.validator.AppleSecurityReleaseValidator;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Builds the client of Apple's public security information with REST clients of its own: they need
 * their own timeouts, follow no redirect, and the update feed's client trusts Apple Root CA alone,
 * because gdmf.apple.com is served under it and the JDK does not trust it. The REST clients are not
 * beans, so no other code picks them up by type.
 */
@Configuration
public class AppleSecurityReleaseConfig {

    /**
     * Creates the client of Apple's security releases.
     *
     * @param restClientBuilder Spring Boot's REST client builder, a new instance per injection
     * @param objectMapper      reads the update feed
     * @param validator         checks what Apple sent
     * @param loggingService    logs each call
     * @return the client
     */
    @Bean
    public AppleSecurityReleaseClient appleSecurityReleaseClient(RestClient.Builder restClientBuilder,
                                                                 ObjectMapper objectMapper,
                                                                 AppleSecurityReleaseValidator validator,
                                                                 LoggingService loggingService) {
        HttpClientSettings supportSiteSettings = HttpClientSettings.defaults()
                .withConnectTimeout(AppleSecurityReleaseConstant.CONNECT_TIMEOUT)
                .withReadTimeout(AppleSecurityReleaseConstant.READ_TIMEOUT)
                .withRedirects(HttpRedirects.DONT_FOLLOW);
        HttpClientSettings updateFeedSettings = supportSiteSettings.withSslBundle(appleRootTrust());
        RestClient updateFeedRestClient = restClientBuilder.clone()
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(updateFeedSettings))
                .build();
        RestClient supportSiteRestClient = restClientBuilder.clone()
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(supportSiteSettings))
                .build();
        return new AppleSecurityReleaseClient(updateFeedRestClient, supportSiteRestClient, objectMapper, validator,
                loggingService);
    }

    /**
     * The trust of the update feed's client: Apple Root CA, bundled with the application.
     *
     * @return the SSL bundle
     */
    SslBundle appleRootTrust() {
        PemSslStoreDetails trustStore = PemSslStoreDetails.forCertificate(AppleSecurityReleaseConstant.APPLE_ROOT_CA_LOCATION);
        return SslBundle.of(new PemSslStoreBundle(null, trustStore));
    }
}
