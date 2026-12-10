package com.korur.oba.connect.github.config;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.HttpRedirects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;

// 4. Internal
import com.korur.oba.connect.github.client.GithubAppTokenProvider;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.mapper.GithubPayloadMapper;
import com.korur.oba.connect.github.properties.GithubApprovalsProperties;
import com.korur.oba.connect.github.properties.GithubProperties;
import com.korur.oba.connect.github.properties.GithubReviewerProperties;
import com.korur.oba.connect.github.validator.GithubReviewerValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.github.constant.config.GithubConfigLogConstant.*;

/**
 * Configuration of the GitHub integration.
 *
 * The beans exist whether or not the keys are set, so the share domain can always ask
 * {@link GithubClient#isEnabledFor}; with a blank key that answers false and no GitHub call is made.
 * The REST client is built here rather than taken from the application's shared one, because
 * GitHub calls need their own base URL, headers and connect and read timeouts, and it is not a bean,
 * so no other code picks it up by type.
 *
 * The approvals App, which posts the human approval check run and compares commits in the repositories
 * agents work in, gets its own properties, token provider and client. Its token provider is not a bean, so
 * nothing but {@link GithubApprovalsClient} can ask it for a token, and the reading App's provider never
 * holds the approvals App's key.
 *
 * The reviewer account, a GitHub user whose approvals count toward the merge rule, gets its own properties and
 * {@link GithubReviewerClient}, so its token reaches no other client.
 */
@Configuration
@RequiredArgsConstructor
public class GithubConfig {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GithubConfig.class);

    private final LoggingService loggingService;

    /**
     * Creates the GitHub App properties bean.
     *
     * @return the bound properties
     */
    @Bean
    @ConfigurationProperties(prefix = GithubConstant.PROPERTIES_PREFIX)
    public GithubProperties githubProperties() {
        return new GithubProperties();
    }

    /**
     * Creates the provider of installation tokens.
     *
     * @param restClientBuilder Spring Boot's REST client builder, a new instance per injection
     * @param properties        the App's configuration
     * @param clock             the application clock
     * @return the provider
     */
    @Bean
    public GithubAppTokenProvider githubAppTokenProvider(RestClient.Builder restClientBuilder,
                                                         GithubProperties properties, Clock clock) {
        return new GithubAppTokenProvider(githubRestClient(restClientBuilder), properties, clock, loggingService);
    }

    /**
     * Creates the GitHub REST client and logs whether the integration is on.
     *
     * @param restClientBuilder Spring Boot's REST client builder, a new instance per injection
     * @param tokenProvider     the provider of installation tokens
     * @param properties        the App's configuration
     * @param payloadMapper     maps GitHub's payloads
     * @param clock             the application clock
     * @return the client
     */
    @Bean
    public GithubClient githubClient(RestClient.Builder restClientBuilder, GithubAppTokenProvider tokenProvider,
                                     GithubProperties properties, GithubPayloadMapper payloadMapper, Clock clock) {
        if (properties.isConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, INTEGRATION_ENABLED, properties.getOrganizationId());
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, INTEGRATION_DISABLED);
        }
        RestClient restClient = githubRestClient(restClientBuilder.clone());
        RestClient logRestClient = jobLogRestClient(restClientBuilder.clone());
        return new GithubClient(restClient, logRestClient, tokenProvider, properties, payloadMapper, clock,
                loggingService);
    }

    /**
     * Creates the approvals App properties bean.
     *
     * @return the bound properties
     */
    @Bean
    @ConfigurationProperties(prefix = GithubConstant.APPROVALS_PROPERTIES_PREFIX)
    public GithubApprovalsProperties githubApprovalsProperties() {
        return new GithubApprovalsProperties();
    }

    /**
     * Creates the client of the approvals App, with a token provider of its own.
     *
     * @param restClientBuilder Spring Boot's REST client builder, a new instance per injection
     * @param properties        the approvals App's configuration
     * @param payloadMapper     maps GitHub's payloads
     * @param clock             the application clock
     * @return the client
     */
    @Bean
    public GithubApprovalsClient githubApprovalsClient(RestClient.Builder restClientBuilder,
                                                       GithubApprovalsProperties properties,
                                                       GithubPayloadMapper payloadMapper, Clock clock) {
        if (properties.isConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, APPROVALS_APP_ENABLED);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, APPROVALS_APP_DISABLED);
        }
        GithubAppTokenProvider tokenProvider = new GithubAppTokenProvider(
                githubRestClient(restClientBuilder.clone()), properties, clock, loggingService);
        return new GithubApprovalsClient(githubRestClient(restClientBuilder.clone()), tokenProvider, properties,
                payloadMapper, loggingService);
    }

    /**
     * Creates the reviewer account properties bean.
     *
     * @return the bound properties
     */
    @Bean
    @ConfigurationProperties(prefix = GithubConstant.REVIEWER_PROPERTIES_PREFIX)
    public GithubReviewerProperties githubReviewerProperties() {
        return new GithubReviewerProperties();
    }

    /**
     * Creates the client that posts pull request reviews as the reviewer account.
     *
     * @param restClientBuilder       Spring Boot's REST client builder, a new instance per injection
     * @param properties              the reviewer account's configuration
     * @param payloadMapper           maps GitHub's payloads
     * @param githubReviewerValidator checks the token, the repository name and GitHub's answer
     * @return the client
     */
    @Bean
    public GithubReviewerClient githubReviewerClient(RestClient.Builder restClientBuilder,
                                                     GithubReviewerProperties properties,
                                                     GithubPayloadMapper payloadMapper,
                                                     GithubReviewerValidator githubReviewerValidator) {
        // Say at startup whether agent reviews can be posted, so a missing token shows before the first refusal.
        logReviewerState(properties);
        return new GithubReviewerClient(reviewerRestClient(restClientBuilder.clone()), properties, payloadMapper,
                githubReviewerValidator, loggingService);
    }

    /**
     * Builds the client that posts reviews as the reviewer account. It follows no redirect, so the account's
     * token, which can approve pull requests, never travels to the address a redirect names.
     *
     * @param restClientBuilder a REST client builder of its own
     * @return the reviewer client's REST client
     */
    RestClient reviewerRestClient(RestClient.Builder restClientBuilder) {
        return githubRestClient(restClientBuilder, HttpClientSettings.defaults()
                .withConnectTimeout(GithubConstant.CONNECT_TIMEOUT)
                .withReadTimeout(GithubConstant.READ_TIMEOUT)
                .withRedirects(HttpRedirects.DONT_FOLLOW));
    }

    /**
     * Builds the client that reads job logs. It follows no redirect, so the job log's download
     * address is read from GitHub's answer and fetched without the installation token instead of the
     * token travelling along, and it waits longer for a log than for an API answer.
     *
     * @param restClientBuilder a REST client builder of its own
     * @return the job log client
     */
    RestClient jobLogRestClient(RestClient.Builder restClientBuilder) {
        return githubRestClient(restClientBuilder, HttpClientSettings.defaults()
                .withConnectTimeout(GithubConstant.CONNECT_TIMEOUT)
                .withReadTimeout(GithubConstant.JOB_LOG_READ_TIMEOUT)
                .withRedirects(HttpRedirects.DONT_FOLLOW));
    }

    private void logReviewerState(GithubReviewerProperties properties) {
        // Name the state either way, so the log of every start says whether agent reviews are on.
        if (properties.isTokenSet()) {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, REVIEWER_ENABLED);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, REVIEWER_DISABLED);
        }
    }

    private RestClient githubRestClient(RestClient.Builder restClientBuilder) {
        return githubRestClient(restClientBuilder, HttpClientSettings.defaults()
                .withConnectTimeout(GithubConstant.CONNECT_TIMEOUT)
                .withReadTimeout(GithubConstant.READ_TIMEOUT));
    }

    private RestClient githubRestClient(RestClient.Builder restClientBuilder,
                                        HttpClientSettings settings) {
        return restClientBuilder
                .baseUrl(GithubConstant.API_BASE_URL)
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .defaultHeader(HttpHeaders.ACCEPT, GithubConstant.MEDIA_TYPE_GITHUB_JSON)
                .defaultHeader(GithubConstant.HEADER_API_VERSION, GithubConstant.API_VERSION)
                .build();
    }
}
