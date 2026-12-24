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
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakAcmeDirectoryPrincipal;
import com.korur.oba.connect.apple.validator.AppleAcmeRequestValidator;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;

@ExtendWith(MockitoExtension.class)
@DisplayName("Admitting ACME directory reads")
class UlakAcmeDirectoryFilterUnitTest {

    private static final String PATH = "/ulak/acme/0b7c5a52-5f43-4a4e-9d64-0c8b1f2a3d4e/directory";

    @Mock
    private AppleAcmeRequestValidator appleAcmeRequestValidator;

    @Mock
    private LoggingService loggingService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Nested
    @DisplayName("doFilter")
    class DoFilter {

        @Test
        @DisplayName("A known connection authenticates the request with its organization")
        void knownConnection_isAuthenticated() throws Exception {
            // Arrange
            UUID connectionId = UUID.randomUUID();
            UUID organizationId = UUID.randomUUID();
            when(appleAcmeRequestValidator.resolveConnection(PATH))
                    .thenReturn(Optional.of(
                            new AppleDeviceConnection(connectionId, organizationId, false, null, null)));
            UlakAcmeDirectoryFilter filter = new UlakAcmeDirectoryFilter(appleAcmeRequestValidator, loggingService);
            MockFilterChain chain = new MockFilterChain();

            // Act
            filter.doFilter(new MockHttpServletRequest("GET", PATH), new MockHttpServletResponse(), chain);

            // Assert: the principal names the path connection and the authority opens this chain only.
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            assertThat(authentication.getPrincipal())
                    .isEqualTo(new UlakAcmeDirectoryPrincipal(organizationId, connectionId));
            assertThat(authentication.getAuthorities()).extracting(Object::toString)
                    .containsExactly(SecurityConstant.AUTHORITY_INTEGRATION_ULAK_ACME_DIRECTORY);
            assertThat(chain.getRequest()).isNotNull();
        }

        @Test
        @DisplayName("An unknown connection continues unauthenticated")
        void unknownConnection_continuesUnauthenticated() throws Exception {
            // Arrange
            when(appleAcmeRequestValidator.resolveConnection(PATH)).thenReturn(Optional.empty());
            UlakAcmeDirectoryFilter filter = new UlakAcmeDirectoryFilter(appleAcmeRequestValidator, loggingService);
            MockFilterChain chain = new MockFilterChain();

            // Act
            filter.doFilter(new MockHttpServletRequest("GET", PATH), new MockHttpServletResponse(), chain);

            // Assert
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            assertThat(chain.getRequest()).isNotNull();
        }
    }
}
