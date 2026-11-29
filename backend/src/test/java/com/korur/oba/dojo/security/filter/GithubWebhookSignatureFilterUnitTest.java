package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

// 2. Third-party

// 3. Java SDK
import java.io.IOException;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.github.dto.GithubWebhookPrincipal;
import com.korur.oba.connect.github.mock_data.GithubWebhookMocks;
import com.korur.oba.connect.github.validator.GithubWebhookSignatureValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;

@ExtendWith(MockitoExtension.class)
class GithubWebhookSignatureFilterUnitTest {

    private static final byte[] BODY = GithubWebhookMocks.bytes("{\"action\":\"opened\"}");

    @Mock
    private LoggingService loggingService;

    private final UUID organizationId = UUID.randomUUID();

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockFilterChain chain;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        request = new MockHttpServletRequest("POST", "/kazan/integrations/github");
        request.setRemoteAddr("140.82.115.1");
        request.addHeader("X-GitHub-Delivery", GithubWebhookMocks.DELIVERY_ID);
        request.setContent(BODY);
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private GithubWebhookSignatureFilter filter(String secret) {
        return new GithubWebhookSignatureFilter(
                new GithubWebhookSignatureValidator(GithubWebhookMocks.webhookProperties(secret, organizationId)),
                loggingService);
    }

    private void assertLoggedOutcome(String outcome, String signature) {
        ArgumentCaptor<Object> arguments = ArgumentCaptor.forClass(Object.class);
        verify(loggingService).info(any(), eq(LogLayer.FILTER), eq(SecurityLogConstant.GITHUB_WEBHOOK_AUTHENTICATION),
                arguments.capture(), arguments.capture(), arguments.capture(), arguments.capture(), arguments.capture());
        assertThat(arguments.getAllValues()).contains(outcome, GithubWebhookMocks.DELIVERY_ID);
        assertThat(arguments.getAllValues()).doesNotContain(GithubWebhookMocks.SECRET);
        if (signature != null) {
            assertThat(arguments.getAllValues()).doesNotContain(signature);
        }
    }

    @Test
    void doFilter_validSignature_setsPrincipalAndForwardsTheSignedBody() throws Exception {
        // Arrange
        String signature = GithubWebhookMocks.sign(GithubWebhookMocks.SECRET, BODY);
        request.addHeader("X-Hub-Signature-256", signature);

        // Act
        filter(GithubWebhookMocks.SECRET).doFilter(request, response, chain);

        // Assert
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getPrincipal()).isEqualTo(new GithubWebhookPrincipal(organizationId));
        assertThat(authentication.getAuthorities()).extracting(Object::toString)
                .containsExactly(SecurityConstant.AUTHORITY_INTEGRATION_GITHUB);
        assertThat(chain.getRequest()).isInstanceOf(CachedBodyRequest.class);
        assertThat(chain.getRequest().getInputStream().readAllBytes()).isEqualTo(BODY);
        assertLoggedOutcome(SecurityLogConstant.OUTCOME_AUTHENTICATED, signature);
    }

    @Test
    void doFilter_wrongSignature_goesOnUnauthenticated() throws Exception {
        String signature = GithubWebhookMocks.sign("another secret", BODY);
        request.addHeader("X-Hub-Signature-256", signature);

        filter(GithubWebhookMocks.SECRET).doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isSameAs(request);
        assertLoggedOutcome(SecurityLogConstant.OUTCOME_SIGNATURE_MISMATCH, signature);
    }

    @Test
    void doFilter_missingSignature_goesOnUnauthenticatedWithoutReadingTheBody() throws Exception {
        filter(GithubWebhookMocks.SECRET).doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(request.getInputStream().readAllBytes()).isEqualTo(BODY);
        assertLoggedOutcome(SecurityLogConstant.OUTCOME_SIGNATURE_MISSING, null);
    }

    @Test
    void doFilter_legacySha1HeaderOnly_goesOnUnauthenticated() throws Exception {
        request.addHeader("X-Hub-Signature", "sha1=0123456789abcdef0123456789abcdef01234567");

        filter(GithubWebhookMocks.SECRET).doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertLoggedOutcome(SecurityLogConstant.OUTCOME_SIGNATURE_MISSING, null);
    }

    @Test
    void doFilter_webhookNotConfigured_goesOnUnauthenticated() throws Exception {
        request.addHeader("X-Hub-Signature-256", GithubWebhookMocks.sign(GithubWebhookMocks.SECRET, BODY));

        filter(null).doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertLoggedOutcome(SecurityLogConstant.OUTCOME_NOT_CONFIGURED, null);
    }

    @Test
    void doFilter_declaredLengthAboveLimit_goesOnUnauthenticatedWithoutReadingTheBody() throws Exception {
        byte[] large = new byte[SecurityConstant.GITHUB_WEBHOOK_MAX_BODY_BYTES + 1];
        request.setContent(large);
        request.addHeader("X-Hub-Signature-256", GithubWebhookMocks.sign(GithubWebhookMocks.SECRET, large));

        filter(GithubWebhookMocks.SECRET).doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(request.getInputStream().available()).isEqualTo(large.length);
        assertLoggedOutcome(SecurityLogConstant.OUTCOME_BODY_TOO_LARGE, null);
    }

    @Test
    void doFilter_streamedBodyAboveLimitWithoutLength_goesOnUnauthenticated() throws Exception {
        byte[] large = new byte[SecurityConstant.GITHUB_WEBHOOK_MAX_BODY_BYTES + 1];
        MockHttpServletRequest chunked = new MockHttpServletRequest("POST", "/kazan/integrations/github") {
            @Override
            public long getContentLengthLong() {
                return -1;
            }
        };
        chunked.addHeader("X-GitHub-Delivery", GithubWebhookMocks.DELIVERY_ID);
        chunked.setContent(large);
        chunked.addHeader("X-Hub-Signature-256", GithubWebhookMocks.sign(GithubWebhookMocks.SECRET, large));

        filter(GithubWebhookMocks.SECRET).doFilter(chunked, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertLoggedOutcome(SecurityLogConstant.OUTCOME_BODY_TOO_LARGE, null);
    }

    @Test
    void doFilter_bodyAtTheLimit_isAccepted() throws IOException, jakarta.servlet.ServletException {
        byte[] atLimit = new byte[SecurityConstant.GITHUB_WEBHOOK_MAX_BODY_BYTES];
        request.setContent(atLimit);
        request.addHeader("X-Hub-Signature-256", GithubWebhookMocks.sign(GithubWebhookMocks.SECRET, atLimit));

        filter(GithubWebhookMocks.SECRET).doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }
}
