package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeJwsVerification;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.enums.AppleAcmeProblemType;
import com.korur.oba.connect.apple.helper.AppleAcmeProblemHelper;
import com.korur.oba.connect.apple.validator.AppleAcmeJwsValidator;
import com.korur.oba.connect.apple.validator.AppleAcmeRequestValidator;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;

@ExtendWith(MockitoExtension.class)
@DisplayName("Authenticating signed ACME requests")
class UlakAcmeJwsFilterUnitTest {

    private static final String PATH = "/ulak/acme/0b7c5a52-5f43-4a4e-9d64-0c8b1f2a3d4e/new-order";

    private static final AppleAcmeJwsVerification BAD_NONCE =
            new AppleAcmeJwsVerification(null, AppleAcmeProblemType.BAD_NONCE);

    private final AppleDeviceConnection connection =
            new AppleDeviceConnection(UUID.randomUUID(), UUID.randomUUID(), true);

    @Mock
    private AppleAcmeRequestValidator appleAcmeRequestValidator;

    @Mock
    private AppleAcmeJwsValidator appleAcmeJwsValidator;

    @Mock
    private AppleAcmeProblemHelper appleAcmeProblemHelper;

    @Mock
    private LoggingService loggingService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private UlakAcmeJwsFilter filter() {
        return new UlakAcmeJwsFilter(appleAcmeRequestValidator, appleAcmeJwsValidator, appleAcmeProblemHelper,
                loggingService);
    }

    private static MockHttpServletRequest post(byte[] body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        request.setContent(body);
        return request;
    }

    @Nested
    @DisplayName("doFilter")
    class DoFilter {

        @Test
        @DisplayName("A verified JWS authenticates the request and hands the same body on")
        void verifiedJws_isAuthenticated() throws Exception {
            // Arrange
            byte[] body = "{\"protected\":\"a\"}".getBytes();
            UlakAcmePrincipal principal = new UlakAcmePrincipal(connection.organizationId(), connection.id(),
                    UUID.randomUUID(), "{}", "{}");
            when(appleAcmeRequestValidator.resolveConnection(PATH)).thenReturn(Optional.of(connection));
            when(appleAcmeJwsValidator.authenticate(eq(connection), eq(PATH), any())).thenReturn(new AppleAcmeJwsVerification(principal, null));
            MockFilterChain chain = new MockFilterChain();

            // Act
            filter().doFilter(post(body), new MockHttpServletResponse(), chain);

            // Assert
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            assertThat(authentication.getPrincipal()).isEqualTo(principal);
            assertThat(authentication.getAuthorities()).extracting(Object::toString)
                    .containsExactly(SecurityConstant.AUTHORITY_INTEGRATION_ULAK_ACME);
            assertThat(chain.getRequest().getInputStream().readAllBytes()).isEqualTo(body);
        }

        @Test
        @DisplayName("A refused JWS is answered with its ACME problem and never reaches the chain")
        void refusedJws_answersProblem() throws Exception {
            // Arrange
            when(appleAcmeRequestValidator.resolveConnection(PATH)).thenReturn(Optional.of(connection));
            when(appleAcmeJwsValidator.authenticate(eq(connection), eq(PATH), any())).thenReturn(BAD_NONCE);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            // Act
            filter().doFilter(post("{}".getBytes()), response, chain);

            // Assert
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            assertThat(chain.getRequest()).isNull();
            verify(appleAcmeProblemHelper).writeAnswer(response, connection.organizationId(), connection.id(),
                    AppleAcmeProblemType.BAD_NONCE, AppleAcmeProblemType.BAD_NONCE.getDetail());
        }

        @Test
        @DisplayName("An unknown connection continues unauthenticated without a JWS check")
        void unknownConnection_continuesUnauthenticated() throws Exception {
            // Arrange
            when(appleAcmeRequestValidator.resolveConnection(PATH)).thenReturn(Optional.empty());
            MockFilterChain chain = new MockFilterChain();

            // Act
            filter().doFilter(post("{}".getBytes()), new MockHttpServletResponse(), chain);

            // Assert
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            verify(appleAcmeJwsValidator, never()).authenticate(any(), any(), any());
        }

        @Test
        @DisplayName("A body of exactly the limit reaches the JWS check intact")
        void bodyAtLimit_isChecked() throws Exception {
            // Arrange
            byte[] body = new byte[SecurityConstant.ULAK_ACME_MAX_BODY_BYTES];
            Arrays.fill(body, (byte) 'a');
            when(appleAcmeRequestValidator.resolveConnection(PATH)).thenReturn(Optional.of(connection));
            when(appleAcmeJwsValidator.authenticate(connection, PATH, body)).thenReturn(BAD_NONCE);
            MockHttpServletResponse response = new MockHttpServletResponse();

            // Act
            filter().doFilter(post(body), response, new MockFilterChain());

            // Assert
            verify(appleAcmeJwsValidator).authenticate(connection, PATH, body);
            verify(appleAcmeProblemHelper, never()).writeAnswer(any(), any(), any(),
                    eq(AppleAcmeProblemType.BODY_TOO_LARGE), any());
        }

        @Test
        @DisplayName("A body one byte above the limit answers the too-large problem and never reaches the chain")
        void bodyAboveLimit_answersTooLarge() throws Exception {
            // Arrange
            byte[] body = new byte[SecurityConstant.ULAK_ACME_MAX_BODY_BYTES + 1];
            Arrays.fill(body, (byte) 'm');
            when(appleAcmeRequestValidator.resolveConnection(PATH)).thenReturn(Optional.of(connection));
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            // Act
            filter().doFilter(post(body), response, chain);

            // Assert
            verify(appleAcmeProblemHelper).writeAnswer(eq(response), eq(connection.organizationId()),
                    eq(connection.id()), eq(AppleAcmeProblemType.BODY_TOO_LARGE), any());
            assertThat(chain.getRequest()).isNull();
            verify(appleAcmeJwsValidator, never()).authenticate(any(), any(), any());
        }

        @Test
        @DisplayName("A declared length above the limit answers the too-large problem before the body is read")
        void declaredLengthAboveLimit_answersTooLarge() throws Exception {
            // Arrange
            MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH) {
                @Override
                public long getContentLengthLong() {
                    return SecurityConstant.ULAK_ACME_MAX_BODY_BYTES + 1L;
                }
            };
            when(appleAcmeRequestValidator.resolveConnection(PATH)).thenReturn(Optional.of(connection));
            MockHttpServletResponse response = new MockHttpServletResponse();

            // Act
            filter().doFilter(request, response, new MockFilterChain());

            // Assert
            verify(appleAcmeProblemHelper).writeAnswer(eq(response), eq(connection.organizationId()),
                    eq(connection.id()), eq(AppleAcmeProblemType.BODY_TOO_LARGE), any());
        }
    }
}
