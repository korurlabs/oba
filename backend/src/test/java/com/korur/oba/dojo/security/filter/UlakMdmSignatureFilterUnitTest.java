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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.connect.apple.validator.AppleMdmRequestValidator;
import com.korur.oba.connect.apple.validator.AppleMdmSignatureValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.constant.SecurityLogConstant;

/**
 * Unit tests of the device check-in filter: what it reads, what it admits and what it logs.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Authenticating a Mac's check-in")
class UlakMdmSignatureFilterUnitTest {

    private static final byte[] BODY = "plain-text-that-must-never-be-printed".getBytes(StandardCharsets.UTF_8);
    private static final String SIGNATURE = "signature-that-must-never-be-printed";

    private final UUID connectionId = UUID.randomUUID();
    private final String path = "/ulak/mdm/" + connectionId + "/checkin";

    @Mock
    private AppleMdmRequestValidator appleMdmRequestValidator;

    @Mock
    private AppleMdmSignatureValidator appleMdmSignatureValidator;

    @Mock
    private LoggingService loggingService;

    private UlakMdmSignatureFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockFilterChain chain;
    private AppleDeviceConnection connection;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        filter = new UlakMdmSignatureFilter(appleMdmRequestValidator, appleMdmSignatureValidator,
                new ObjectMapper(), loggingService);
        request = new MockHttpServletRequest("PUT", path);
        request.setContent(BODY);
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
        connection = new AppleDeviceConnection(connectionId, UUID.randomUUID(), false, null, null);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void assertLoggedOutcome(String outcome) {
        ArgumentCaptor<Object> arguments = ArgumentCaptor.forClass(Object.class);
        verify(loggingService).info(any(), eq(LogLayer.FILTER), eq(SecurityLogConstant.ULAK_MDM_AUTHENTICATION),
                arguments.capture(), arguments.capture(), arguments.capture());
        assertThat(arguments.getAllValues()).contains(outcome);
        assertThat(arguments.getAllValues().toString()).doesNotContain(SIGNATURE)
                .doesNotContain(new String(BODY, StandardCharsets.UTF_8));
    }

    @Nested
    @DisplayName("doFilter")
    class DoFilter {

        @Test
        @DisplayName("A verified signature authenticates the Mac and hands the same body on")
        void verifiedSignature_authenticatesAndForwardsBody() throws Exception {
            // Arrange
            UlakDevicePrincipal principal = new UlakDevicePrincipal(connection.organizationId(), connectionId,
                    UUID.randomUUID(), UUID.randomUUID());
            when(appleMdmRequestValidator.resolveConnection(path)).thenReturn(Optional.of(connection));
            when(appleMdmSignatureValidator.authenticate(connection, SIGNATURE, BODY)).thenReturn(Optional.of(principal));
            request.addHeader(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER, SIGNATURE);

            // Act
            filter.doFilter(request, response, chain);

            // Assert
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            assertThat(authentication.getPrincipal()).isEqualTo(principal);
            assertThat(authentication.getAuthorities()).extracting(Object::toString)
                    .containsExactly(SecurityConstant.AUTHORITY_INTEGRATION_ULAK_DEVICE);
            assertThat(chain.getRequest().getInputStream().readAllBytes()).isEqualTo(BODY);
            assertLoggedOutcome(SecurityLogConstant.OUTCOME_AUTHENTICATED);
        }

        @Test
        @DisplayName("The connection is read from the path within the application, without the context path")
        void contextPath_resolvesConnectionFromPathWithinApplication() throws Exception {
            // Arrange
            request.setContextPath("/api");
            request.setRequestURI("/api" + path);
            when(appleMdmRequestValidator.resolveConnection(path)).thenReturn(Optional.empty());

            // Act
            filter.doFilter(request, response, chain);

            // Assert
            verify(appleMdmRequestValidator).resolveConnection(path);
            verify(appleMdmSignatureValidator, never()).authenticate(any(), any(), any());
        }

        @Test
        @DisplayName("A refused signature goes on unauthenticated and is logged without body or signature")
        void refusedSignature_goesOnUnauthenticated() throws Exception {
            // Arrange
            when(appleMdmRequestValidator.resolveConnection(path)).thenReturn(Optional.of(connection));
            when(appleMdmSignatureValidator.authenticate(connection, SIGNATURE, BODY)).thenReturn(Optional.empty());
            request.addHeader(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER, SIGNATURE);

            // Act
            filter.doFilter(request, response, chain);

            // Assert
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            assertThat(chain.getRequest()).isSameAs(request);
            assertLoggedOutcome(SecurityLogConstant.OUTCOME_SIGNATURE_REFUSED);
        }

        @Test
        @DisplayName("An unknown connection goes on unauthenticated without reading the body")
        void unknownConnection_goesOnWithoutReadingBody() throws Exception {
            // Arrange
            when(appleMdmRequestValidator.resolveConnection(path)).thenReturn(Optional.empty());
            request.addHeader(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER, SIGNATURE);

            // Act
            filter.doFilter(request, response, chain);

            // Assert
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            assertThat(request.getInputStream().readAllBytes()).isEqualTo(BODY);
            verify(appleMdmSignatureValidator, never()).authenticate(any(), any(), any());
            assertLoggedOutcome(SecurityLogConstant.OUTCOME_CONNECTION_UNKNOWN);
        }

        @Test
        @DisplayName("An unsigned request goes on unauthenticated without reading the body")
        void missingSignature_goesOnWithoutReadingBody() throws Exception {
            // Arrange
            when(appleMdmRequestValidator.resolveConnection(path)).thenReturn(Optional.of(connection));

            // Act
            filter.doFilter(request, response, chain);

            // Assert
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            assertThat(request.getInputStream().readAllBytes()).isEqualTo(BODY);
            assertLoggedOutcome(SecurityLogConstant.OUTCOME_SIGNATURE_MISSING);
        }

        @Test
        @DisplayName("A signature longer than 16 KiB goes on unauthenticated without reading the body")
        void signatureOverLimit_goesOnWithoutReadingBody() throws Exception {
            // Arrange
            when(appleMdmRequestValidator.resolveConnection(path)).thenReturn(Optional.of(connection));
            request.addHeader(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER,
                    "a".repeat(SecurityConstant.ULAK_MDM_SIGNATURE_MAX_CHARS + 1));

            // Act
            filter.doFilter(request, response, chain);

            // Assert
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            assertThat(request.getInputStream().readAllBytes()).isEqualTo(BODY);
            verify(appleMdmSignatureValidator, never()).authenticate(any(), any(), any());
        }

        @Test
        @DisplayName("A body above 1 MiB answers 413 before the signature is checked")
        void bodyOverLimit_answers413() throws Exception {
            // Arrange
            when(appleMdmRequestValidator.resolveConnection(path)).thenReturn(Optional.of(connection));
            request.addHeader(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER, SIGNATURE);
            request.setContent(new byte[SecurityConstant.ULAK_MDM_CHECKIN_MAX_BODY_BYTES + 1]);

            // Act
            filter.doFilter(request, response, chain);

            // Assert
            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(response.getContentAsString()).contains("APL_API_016");
            assertThat(chain.getRequest()).isNull();
            verify(appleMdmSignatureValidator, never()).authenticate(any(), any(), any());
        }

        @Test
        @DisplayName("A body of exactly 1 MiB is read whole and checked")
        void bodyAtLimit_isChecked() throws Exception {
            // Arrange
            byte[] body = new byte[SecurityConstant.ULAK_MDM_CHECKIN_MAX_BODY_BYTES];
            when(appleMdmRequestValidator.resolveConnection(path)).thenReturn(Optional.of(connection));
            when(appleMdmSignatureValidator.authenticate(connection, SIGNATURE, body)).thenReturn(Optional.empty());
            request.addHeader(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER, SIGNATURE);
            request.setContent(body);

            // Act
            filter.doFilter(request, response, chain);

            // Assert
            verify(appleMdmSignatureValidator).authenticate(connection, SIGNATURE, body);
            assertThat(response.getStatus()).isEqualTo(200);
        }
    

        @Test
        @DisplayName("On the connect path a body above 1 MiB and of exactly 4 MiB is read whole and checked")
        void connectBodyAtLimit_isChecked() throws Exception {
            // Arrange
            String connectPath = "/ulak/mdm/" + connectionId + "/connect";
            byte[] body = new byte[SecurityConstant.ULAK_MDM_CONNECT_MAX_BODY_BYTES];
            MockHttpServletRequest connect = new MockHttpServletRequest("PUT", connectPath);
            when(appleMdmRequestValidator.resolveConnection(connectPath)).thenReturn(Optional.of(connection));
            when(appleMdmSignatureValidator.authenticate(connection, SIGNATURE, body)).thenReturn(Optional.empty());
            connect.addHeader(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER, SIGNATURE);
            connect.setContent(body);

            // Act
            filter.doFilter(connect, response, chain);

            // Assert
            verify(appleMdmSignatureValidator).authenticate(connection, SIGNATURE, body);
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("On the connect path a body above 4 MiB answers 413 naming the 4 MiB limit")
        void connectBodyOverLimit_answers413() throws Exception {
            // Arrange
            String connectPath = "/ulak/mdm/" + connectionId + "/connect";
            MockHttpServletRequest connect = new MockHttpServletRequest("PUT", connectPath);
            when(appleMdmRequestValidator.resolveConnection(connectPath)).thenReturn(Optional.of(connection));
            connect.addHeader(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER, SIGNATURE);
            connect.setContent(new byte[SecurityConstant.ULAK_MDM_CONNECT_MAX_BODY_BYTES + 1]);

            // Act
            filter.doFilter(connect, response, chain);

            // Assert
            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(response.getContentAsString()).contains("APL_API_016")
                    .contains(String.valueOf(SecurityConstant.ULAK_MDM_CONNECT_MAX_BODY_BYTES));
            verify(appleMdmSignatureValidator, never()).authenticate(any(), any(), any());
        }
    }
}
