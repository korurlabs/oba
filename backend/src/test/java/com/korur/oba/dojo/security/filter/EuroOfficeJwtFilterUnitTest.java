package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

// 2. Third-party
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.eurooffice.helper.EuroOfficeJwtHelper;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;

class EuroOfficeJwtFilterUnitTest {

    private static final String SECRET = "a-shared-secret-of-at-least-32-bytes";
    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");
    private static final String BACKEND_URL = "http://oba-api-service.sensey.svc.cluster.local";

    private final String filePath = "/documents/integrations/euro-office/" + UUID.randomUUID() + "/"
            + UUID.randomUUID() + "/file";
    private final String callbackPath = "/documents/integrations/euro-office/" + UUID.randomUUID() + "/"
            + UUID.randomUUID() + "/callback";

    private final LoggingService loggingService = mock(LoggingService.class);
    private final EuroOfficeProperties properties = aConfiguredEditor();

    private MockHttpServletResponse response;
    private MockFilterChain chain;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Nested
    @DisplayName("Authenticating a request of the editor server")
    class DoFilter {

        @Test
        @DisplayName("A download whose signed url names the request is authenticated with the signed payload")
        void validDownloadToken_authenticatesAndStoresThePayload() throws Exception {
            // Arrange: a download token naming the requested file.
            MockHttpServletRequest request = aRequest("GET", filePath,
                    bearer(signHeaderToken(SECRET, Map.of("url", BACKEND_URL + filePath), NOW.plusSeconds(300))));

            // Act: run the filter.
            filter().doFilter(request, response, chain);

            // Assert: the editor is authenticated and the unwrapped payload is on the request.
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            assertThat(authentication).isNotNull();
            assertThat(authentication.getPrincipal()).isEqualTo(SecurityConstant.EURO_OFFICE_PRINCIPAL);
            assertThat(authentication.getAuthorities()).extracting(Object::toString)
                    .containsExactly(SecurityConstant.AUTHORITY_INTEGRATION_EURO_OFFICE);
            assertThat(request.getAttribute(SecurityConstant.REQUEST_ATTRIBUTE_EURO_OFFICE_PAYLOAD))
                    .isEqualTo(Map.of("url", BACKEND_URL + filePath));
            assertThat(chain.getRequest()).isSameAs(request);
            assertLoggedOutcome(SecurityLogConstant.OUTCOME_AUTHENTICATED, true);
        }

        @Test
        @DisplayName("A callback is authenticated with the callback the editor signed into the payload claim")
        void validCallbackToken_unwrapsThePayloadClaim() throws Exception {
            // Arrange: a callback token whose payload is the callback.
            Map<String, Object> callback = Map.of("key", "blob-key", "status", 2,
                    "url", "https://otak.example.test/office/cache/files/data/x/output.docx");
            MockHttpServletRequest request = aRequest("POST", callbackPath,
                    bearer(signHeaderToken(SECRET, callback, NOW.plusSeconds(300))));

            // Act: run the filter.
            filter().doFilter(request, response, chain);

            // Assert: the request is authenticated and carries the callback, not the outer claims.
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
            @SuppressWarnings("unchecked")
            Map<String, Object> payload =
                    (Map<String, Object>) request.getAttribute(SecurityConstant.REQUEST_ATTRIBUTE_EURO_OFFICE_PAYLOAD);
            assertThat(payload).containsEntry("key", "blob-key").containsEntry("status", 2L)
                    .doesNotContainKey("exp").doesNotContainKey(SecurityConstant.EURO_OFFICE_PAYLOAD_CLAIM);
            assertLoggedOutcome(SecurityLogConstant.OUTCOME_AUTHENTICATED, true);
        }

        @Test
        @DisplayName("A request without an Authorization header is not authenticated")
        void missingToken_goesOnUnauthenticated() throws Exception {
            // Arrange: no header.
            MockHttpServletRequest request = aRequest("GET", filePath, null);

            // Act: run the filter.
            filter().doFilter(request, response, chain);

            // Assert: no authentication, no payload, the refusal logged.
            assertRefused(request, SecurityLogConstant.OUTCOME_TOKEN_MISSING);
        }

        @Test
        @DisplayName("An Authorization header that is no bearer token is not authenticated")
        void nonBearerHeader_goesOnUnauthenticated() throws Exception {
            // Arrange: a basic credential.
            MockHttpServletRequest request = aRequest("GET", filePath, "Basic dXNlcjpwYXNz");

            // Act: run the filter.
            filter().doFilter(request, response, chain);

            // Assert: refused as missing.
            assertRefused(request, SecurityLogConstant.OUTCOME_TOKEN_MISSING);
        }

        @Test
        @DisplayName("A malformed token is not authenticated")
        void malformedToken_goesOnUnauthenticated() throws Exception {
            // Arrange: a bearer value that is no JWT.
            MockHttpServletRequest request = aRequest("GET", filePath, bearer("not-a-jwt"));

            // Act: run the filter.
            filter().doFilter(request, response, chain);

            // Assert: refused.
            assertRefused(request, SecurityLogConstant.OUTCOME_TOKEN_REFUSED);
        }

        @Test
        @DisplayName("A token signed with another secret is not authenticated")
        void wrongSignature_goesOnUnauthenticated() throws Exception {
            // Arrange: a token signed with a different secret of valid length.
            String token = signHeaderToken("another-secret-of-at-least-32-bytes!!",
                    Map.of("url", BACKEND_URL + filePath), NOW.plusSeconds(300));
            MockHttpServletRequest request = aRequest("GET", filePath, bearer(token));

            // Act: run the filter.
            filter().doFilter(request, response, chain);

            // Assert: refused.
            assertRefused(request, SecurityLogConstant.OUTCOME_TOKEN_REFUSED);
        }

        @Test
        @DisplayName("An expired token is not authenticated")
        void expiredToken_goesOnUnauthenticated() throws Exception {
            // Arrange: a token that expired ten minutes ago.
            String token = signHeaderToken(SECRET, Map.of("url", BACKEND_URL + filePath), NOW.minusSeconds(600));
            MockHttpServletRequest request = aRequest("GET", filePath, bearer(token));

            // Act: run the filter.
            filter().doFilter(request, response, chain);

            // Assert: refused.
            assertRefused(request, SecurityLogConstant.OUTCOME_TOKEN_REFUSED);
        }

        @Test
        @DisplayName("A verified token without the payload claim is not authenticated")
        void tokenWithoutPayloadClaim_goesOnUnauthenticated() throws Exception {
            // Arrange: the url signed at the top level instead of inside the payload claim.
            String token = signClaims(SECRET, new JWTClaimsSet.Builder()
                    .claim("url", BACKEND_URL + filePath)
                    .expirationTime(Date.from(NOW.plusSeconds(300)))
                    .build());
            MockHttpServletRequest request = aRequest("GET", filePath, bearer(token));

            // Act: run the filter.
            filter().doFilter(request, response, chain);

            // Assert: refused.
            assertRefused(request, SecurityLogConstant.OUTCOME_PAYLOAD_MISSING);
        }

        @Test
        @DisplayName("A download token for another document does not open this one")
        void downloadTokenForAnotherPath_goesOnUnauthenticated() throws Exception {
            // Arrange: a token naming another document's file.
            String otherPath = "/documents/integrations/euro-office/" + UUID.randomUUID() + "/"
                    + UUID.randomUUID() + "/file";
            String token = signHeaderToken(SECRET, Map.of("url", BACKEND_URL + otherPath), NOW.plusSeconds(300));
            MockHttpServletRequest request = aRequest("GET", filePath, bearer(token));

            // Act: run the filter.
            filter().doFilter(request, response, chain);

            // Assert: refused.
            assertRefused(request, SecurityLogConstant.OUTCOME_PATH_MISMATCH);
        }

        @Test
        @DisplayName("A callback token cannot download a file, as it names no download address")
        void callbackTokenOnDownload_goesOnUnauthenticated() throws Exception {
            // Arrange: a callback payload sent to the download path.
            String token = signHeaderToken(SECRET, Map.of("key", "blob-key", "status", 2), NOW.plusSeconds(300));
            MockHttpServletRequest request = aRequest("GET", filePath, bearer(token));

            // Act: run the filter.
            filter().doFilter(request, response, chain);

            // Assert: refused.
            assertRefused(request, SecurityLogConstant.OUTCOME_PATH_MISMATCH);
        }

        @Test
        @DisplayName("Without the integration configured no request is authenticated")
        void notConfigured_goesOnUnauthenticated() throws Exception {
            // Arrange: a valid token, then the secret removed.
            String token = signHeaderToken(SECRET, Map.of("url", BACKEND_URL + filePath), NOW.plusSeconds(300));
            properties.setJwtSecret("");
            MockHttpServletRequest request = aRequest("GET", filePath, bearer(token));

            // Act: run the filter.
            filter().doFilter(request, response, chain);

            // Assert: refused.
            assertRefused(request, SecurityLogConstant.OUTCOME_NOT_CONFIGURED);
        }
    }

    private EuroOfficeJwtFilter filter() {
        EuroOfficeJwtHelper helper = new EuroOfficeJwtHelper(properties, Clock.fixed(NOW, ZoneOffset.UTC),
                mock(LoggingService.class));
        return new EuroOfficeJwtFilter(properties, helper, loggingService);
    }

    private static EuroOfficeProperties aConfiguredEditor() {
        EuroOfficeProperties editor = new EuroOfficeProperties();
        editor.setPublicUrl("https://otak.example.test/office");
        editor.setInternalUrl("http://euro-office-service.sensey.svc.cluster.local");
        editor.setBackendUrl(BACKEND_URL);
        editor.setJwtSecret(SECRET);
        return editor;
    }

    private static MockHttpServletRequest aRequest(String method, String path, String authorization) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr("10.244.0.12");
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        return request;
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String signHeaderToken(String secret, Map<String, Object> payload, Instant expiresAt)
            throws Exception {
        return signClaims(secret, new JWTClaimsSet.Builder()
                .claim(SecurityConstant.EURO_OFFICE_PAYLOAD_CLAIM, payload)
                .expirationTime(Date.from(expiresAt))
                .build());
    }

    private static String signClaims(String secret, JWTClaimsSet claims) throws Exception {
        SignedJWT token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        token.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return token.serialize();
    }

    private void assertRefused(MockHttpServletRequest request, String outcome) {
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(request.getAttribute(SecurityConstant.REQUEST_ATTRIBUTE_EURO_OFFICE_PAYLOAD)).isNull();
        assertThat(chain.getRequest()).isSameAs(request);
        assertLoggedOutcome(outcome, false);
    }

    private void assertLoggedOutcome(String outcome, boolean authenticated) {
        ArgumentCaptor<Object> arguments = ArgumentCaptor.forClass(Object.class);
        if (authenticated) {
            verify(loggingService).info(any(), eq(LogLayer.FILTER), eq(SecurityLogConstant.EURO_OFFICE_AUTHENTICATION),
                    arguments.capture(), arguments.capture(), arguments.capture(), arguments.capture());
        } else {
            verify(loggingService).warn(any(), eq(LogLayer.FILTER), eq(SecurityLogConstant.EURO_OFFICE_AUTHENTICATION),
                    arguments.capture(), arguments.capture(), arguments.capture(), arguments.capture());
        }
        assertThat(arguments.getAllValues()).contains(outcome).doesNotContain(SECRET);
    }
}
