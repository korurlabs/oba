package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.connect.cloudflare.validator.CloudflareAccessTokenValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;

/**
 * Purpose:
 * Unit tests of the posture filter: which requests it authenticates, with which principal, and that the Access
 * token never reaches the log.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Authenticating Cloudflare's posture request")
class CloudflarePostureFilterUnitTest {

    private static final String TOKEN = "access-token-that-must-never-be-printed";

    @Mock
    private CloudflareAccessTokenValidator cloudflareAccessTokenValidator;

    @Mock
    private LoggingService loggingService;

    private CloudflarePostureFilter filter;
    private MockHttpServletRequest request;
    private MockFilterChain chain;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        filter = new CloudflarePostureFilter(cloudflareAccessTokenValidator, loggingService);
        request = new MockHttpServletRequest("POST", SecurityConstant.ULAK_CLOUDFLARE_POSTURE_PATH);
        chain = new MockFilterChain();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Nested
    @DisplayName("doFilter")
    class DoFilter {

        @Test
        @DisplayName("A trusted token authenticates the request as the connection's organization")
        void trustedToken_authenticatesWithConnectionOrganization() throws Exception {
            // Arrange: the validator trusts the token.
            CloudflarePosturePrincipal principal = new CloudflarePosturePrincipal(UUID.randomUUID(), UUID.randomUUID(),
                    "korur.cloudflareaccess.com", "a".repeat(64));
            request.addHeader(SecurityConstant.CLOUDFLARE_ACCESS_TOKEN_HEADER, TOKEN);
            when(cloudflareAccessTokenValidator.authenticate(TOKEN)).thenReturn(Optional.of(principal));

            // Act: filter the request.
            filter.doFilter(request, new MockHttpServletResponse(), chain);

            // Assert: authenticated with the principal and the chain's authority, and passed on.
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            assertThat(authentication.getPrincipal()).isEqualTo(principal);
            assertThat(authentication.getAuthorities()).extracting("authority")
                    .containsExactly(SecurityConstant.AUTHORITY_INTEGRATION_CLOUDFLARE_POSTURE);
            assertThat(chain.getRequest()).isNotNull();
            verify(loggingService).info(any(LogPrefix.class), eq(LogLayer.FILTER),
                    eq(SecurityLogConstant.CLOUDFLARE_POSTURE_AUTHENTICATION), eq("POST"),
                    eq(SecurityConstant.ULAK_CLOUDFLARE_POSTURE_PATH), eq(SecurityLogConstant.OUTCOME_AUTHENTICATED));
        }

        @Test
        @DisplayName("A refused token passes on unauthenticated, which the chain answers 401")
        void refusedToken_staysUnauthenticated() throws Exception {
            // Arrange: the validator refuses the token.
            request.addHeader(SecurityConstant.CLOUDFLARE_ACCESS_TOKEN_HEADER, TOKEN);
            when(cloudflareAccessTokenValidator.authenticate(TOKEN)).thenReturn(Optional.empty());

            // Act: filter the request.
            filter.doFilter(request, new MockHttpServletResponse(), chain);

            // Assert: no authentication, passed on, a refused outcome, and the token appears in no log argument.
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            assertThat(chain.getRequest()).isNotNull();
            verify(loggingService).warn(any(LogPrefix.class), eq(LogLayer.FILTER),
                    eq(SecurityLogConstant.CLOUDFLARE_POSTURE_AUTHENTICATION), eq("POST"),
                    eq(SecurityConstant.ULAK_CLOUDFLARE_POSTURE_PATH), eq(SecurityLogConstant.OUTCOME_TOKEN_REFUSED));
            ArgumentCaptor<Object[]> warnArguments = ArgumentCaptor.forClass(Object[].class);
            verify(loggingService, atLeastOnce()).warn(any(LogPrefix.class), any(LogLayer.class), anyString(),
                    warnArguments.capture());
            ArgumentCaptor<Object[]> observeArguments = ArgumentCaptor.forClass(Object[].class);
            verify(loggingService, atLeastOnce()).observe(any(LogPrefix.class), any(LogLayer.class), anyString(),
                    observeArguments.capture());
            assertThat(Arrays.deepToString(warnArguments.getAllValues().toArray())).doesNotContain(TOKEN);
            assertThat(Arrays.deepToString(observeArguments.getAllValues().toArray())).doesNotContain(TOKEN);
        }

        @Test
        @DisplayName("A blank Access token header is not checked and stays unauthenticated")
        void blankHeader_staysUnauthenticatedWithoutCheck() throws Exception {
            // Arrange: a header of spaces only.
            request.addHeader(SecurityConstant.CLOUDFLARE_ACCESS_TOKEN_HEADER, "   ");

            // Act: filter the request.
            filter.doFilter(request, new MockHttpServletResponse(), chain);

            // Assert: no authentication, no token check, passed on with the missing outcome.
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            verifyNoInteractions(cloudflareAccessTokenValidator);
            assertThat(chain.getRequest()).isNotNull();
            verify(loggingService).warn(any(LogPrefix.class), eq(LogLayer.FILTER),
                    eq(SecurityLogConstant.CLOUDFLARE_POSTURE_AUTHENTICATION), eq("POST"),
                    eq(SecurityConstant.ULAK_CLOUDFLARE_POSTURE_PATH), eq(SecurityLogConstant.OUTCOME_TOKEN_MISSING));
        }

        @Test
        @DisplayName("A request without the Access token header is not checked and stays unauthenticated")
        void missingHeader_staysUnauthenticatedWithoutCheck() throws Exception {
            // Arrange: no Cf-Access-Jwt-Assertion header.

            // Act: filter the request.
            filter.doFilter(request, new MockHttpServletResponse(), chain);

            // Assert: no authentication and no token check.
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            verifyNoInteractions(cloudflareAccessTokenValidator);
        }

        @Test
        @DisplayName("A token longer than any real one is not checked and stays unauthenticated")
        void oversizedToken_staysUnauthenticatedWithoutCheck() throws Exception {
            // Arrange: a header above the token length limit.
            request.addHeader(SecurityConstant.CLOUDFLARE_ACCESS_TOKEN_HEADER,
                    "a".repeat(SecurityConstant.CLOUDFLARE_ACCESS_TOKEN_MAX_CHARS + 1));

            // Act: filter the request.
            filter.doFilter(request, new MockHttpServletResponse(), chain);

            // Assert: no authentication and no token check.
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            verifyNoInteractions(cloudflareAccessTokenValidator);
        }
    }
}
