package com.korur.oba.connect.github.config;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

// 4. Internal
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.mapper.GithubPayloadMapperImpl;
import com.korur.oba.connect.github.properties.GithubReviewerProperties;
import com.korur.oba.connect.github.validator.GithubReviewerValidator;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The job log and reviewer clients over real connections, with the request factory the application
 * detects at runtime. GitHub answers a job log request with a 302 to a download address on another
 * host; the client must hand that address back instead of following it, so the installation token on
 * the API request never reaches the download host. The reviewer client follows no redirect either, so
 * the reviewer account's token stays on GitHub. Both hosts are local servers on their own ports, and
 * plain http, so a client that followed the redirect would reach the second one.
 */
@ExtendWith(MockitoExtension.class)
class GithubConfigUnitTest {

    private static final String LOOPBACK = "127.0.0.1";
    private static final String TOKEN = "ghs_redirect";
    private static final String LOG_PATH = "/repos/acme/shop/actions/jobs/42/logs";
    private static final String REVIEW_PATH = "/repos/acme/shop/pulls/7/reviews";
    private static final String DOWNLOAD_PATH = "/logs/job-42.txt";
    private static final String DOWNLOAD_QUERY = "?sig=one-minute";

    @Mock
    private LoggingService loggingService;

    private HttpServer apiServer;
    private HttpServer downloadServer;
    // The Authorization header of every request each server received, "null" when there was none.
    private final List<String> apiRequests = new CopyOnWriteArrayList<>();
    private final List<String> downloadRequests = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() throws IOException {
        downloadServer = HttpServer.create(new InetSocketAddress(LOOPBACK, 0), 0);
        downloadServer.createContext("/", exchange -> {
            downloadRequests.add(String.valueOf(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION)));
            byte[] log = "line one\n".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(HttpStatus.OK.value(), log.length);
            try (OutputStream body = exchange.getResponseBody()) {
                body.write(log);
            }
        });
        downloadServer.start();

        apiServer = HttpServer.create(new InetSocketAddress(LOOPBACK, 0), 0);
        apiServer.createContext(LOG_PATH, exchange -> {
            apiRequests.add(String.valueOf(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION)));
            exchange.getResponseHeaders().add(HttpHeaders.LOCATION, downloadLocation().toString());
            exchange.sendResponseHeaders(HttpStatus.FOUND.value(), -1);
            exchange.close();
        });
        // A 307 keeps the method and the body, so a client that followed it would post the review again there.
        apiServer.createContext(REVIEW_PATH, exchange -> {
            apiRequests.add(String.valueOf(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION)));
            exchange.getResponseHeaders().add(HttpHeaders.LOCATION, downloadLocation().toString());
            exchange.sendResponseHeaders(HttpStatus.TEMPORARY_REDIRECT.value(), -1);
            exchange.close();
        });
        apiServer.start();
    }

    @AfterEach
    void tearDown() {
        apiServer.stop(0);
        downloadServer.stop(0);
    }

    private URI downloadLocation() {
        return URI.create("http://" + LOOPBACK + ":" + downloadServer.getAddress().getPort() + DOWNLOAD_PATH
                + DOWNLOAD_QUERY);
    }

    private URI apiLogUri() {
        return URI.create("http://" + LOOPBACK + ":" + apiServer.getAddress().getPort() + LOG_PATH);
    }

    private URI apiReviewUri() {
        return URI.create("http://" + LOOPBACK + ":" + apiServer.getAddress().getPort() + REVIEW_PATH);
    }

    @Test
    void jobLogRestClient_redirectToAnotherServer_returnsTheLocationWithoutFollowingIt() {
        // Arrange
        RestClient logRestClient = new GithubConfig(loggingService).jobLogRestClient(RestClient.builder());

        // Act
        ResponseEntity<Void> answer = logRestClient.get()
                .uri(apiLogUri())
                .headers(headers -> headers.setBearerAuth(TOKEN))
                .retrieve()
                .toBodilessEntity();

        // Assert
        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(answer.getHeaders().getLocation()).isEqualTo(downloadLocation());
        assertThat(apiRequests).containsExactly("Bearer " + TOKEN);
        assertThat(downloadRequests).isEmpty();
    }

    /** The reviewer account's token can approve pull requests, so a redirect never carries it to another host. */
    @Test
    @DisplayName("The reviewer client hands a redirect back instead of sending the token to its target")
    void reviewerRestClient_redirectToAnotherServer_returnsTheRedirectWithoutFollowingIt() {
        // Arrange: the reviewer client as the application builds it.
        RestClient reviewerRestClient = new GithubConfig(loggingService).reviewerRestClient(RestClient.builder());

        // Act: a review is posted with the reviewer account's token, and the API answers with a redirect.
        ResponseEntity<Void> answer = reviewerRestClient.post()
                .uri(apiReviewUri())
                .headers((HttpHeaders headers) -> headers.setBearerAuth(TOKEN))
                .retrieve()
                .toBodilessEntity();

        // Assert: the redirect comes back, and the other server never saw the token.
        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.TEMPORARY_REDIRECT);
        assertThat(apiRequests).containsExactly("Bearer " + TOKEN);
        assertThat(downloadRequests).isEmpty();
    }

    /** Without the environment's token the reviewer client is built but posts nothing. */
    @Test
    @DisplayName("A blank reviewer token builds a reviewer client that reports its token as not set")
    void githubReviewerClient_blankToken_hasNoTokenSet() {
        // Arrange: the environment left the token empty, its default.
        GithubConfig config = new GithubConfig(loggingService);
        GithubReviewerProperties properties = config.githubReviewerProperties();
        properties.setToken("");

        // Act: the reviewer client is built.
        GithubReviewerClient client = config.githubReviewerClient(RestClient.builder(), properties,
                new GithubPayloadMapperImpl(), new GithubReviewerValidator(properties, loggingService));

        // Assert: agent reviews stay off.
        assertThat(client.isTokenSet()).isFalse();
    }

    /** The environment's token turns the reviewer client on. */
    @Test
    @DisplayName("A set reviewer token builds a reviewer client that reports its token as set")
    void githubReviewerClient_tokenSet_hasTokenSet() {
        // Arrange: the environment set the reviewer account's token.
        GithubConfig config = new GithubConfig(loggingService);
        GithubReviewerProperties properties = config.githubReviewerProperties();
        properties.setToken("ghp_reviewer0123456789");

        // Act: the reviewer client is built.
        GithubReviewerClient client = config.githubReviewerClient(RestClient.builder(), properties,
                new GithubPayloadMapperImpl(), new GithubReviewerValidator(properties, loggingService));

        // Assert: agent reviews can be posted.
        assertThat(client.isTokenSet()).isTrue();
    }
}
