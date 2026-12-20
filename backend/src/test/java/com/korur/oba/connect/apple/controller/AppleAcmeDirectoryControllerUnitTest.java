package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.springframework.core.MethodParameter;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.net.URI;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.UlakAcmeDirectoryPrincipal;
import com.korur.oba.connect.apple.helper.AppleAcmeUrlHelper;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.service.AppleAcmeNonceService;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * The unsigned ACME reads, dispatched through a standalone MockMvc with the directory chain's principal,
 * so the status codes and headers are those a Mac gets.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Apple ACME directory endpoints")
class AppleAcmeDirectoryControllerUnitTest {

    private static final String ORIGIN = "https://api.example.test";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleAcmeNonceService appleAcmeNonceService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        UlakAcmeDirectoryPrincipal principal = new UlakAcmeDirectoryPrincipal(organizationId, connectionId);
        HandlerMethodArgumentResolver principalResolver = new HandlerMethodArgumentResolver() {
            @Override
            public boolean supportsParameter(MethodParameter parameter) {
                return parameter.hasParameterAnnotation(AuthenticationPrincipal.class);
            }

            @Override
            public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                          NativeWebRequest request, WebDataBinderFactory binderFactory) {
                return principal;
            }
        };
        AppleAcmeUrlHelper urlHelper = new AppleAcmeUrlHelper(
                new ApplePlatformSettings(null, null, URI.create(ORIGIN)));
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new AppleAcmeDirectoryController(appleAcmeNonceService, urlHelper, new LoggingService()))
                .setCustomArgumentResolvers(principalResolver)
                .build();
    }

    private String path(String resource) {
        return "/ulak/acme/" + connectionId + "/" + resource;
    }

    @Nested
    @DisplayName("Reading the directory")
    class GetDirectory {

        @Test
        @DisplayName("The directory answers plain RFC 8555 JSON under the public origin")
        void directory_answersPlainJson() throws Exception {
            // Act and Assert: no response envelope, the URLs start with the public origin.
            mockMvc.perform(get(path("directory")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.newNonce").value(ORIGIN + path("new-nonce")))
                    .andExpect(jsonPath("$.newAccount").value(ORIGIN + path("new-account")))
                    .andExpect(jsonPath("$.newOrder").value(ORIGIN + path("new-order")));
        }
    }

    @Nested
    @DisplayName("Getting a nonce with HEAD")
    class HeadNonce {

        @Test
        @DisplayName("HEAD answers 200 with a nonce of the principal's connection")
        void head_answersOkWithNonce() throws Exception {
            // Arrange
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("fresh");

            // Act and Assert
            mockMvc.perform(head(path("new-nonce")))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Replay-Nonce", "fresh"))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(header().string("Link", "<" + ORIGIN + path("directory") + ">;rel=\"index\""));
        }
    }

    @Nested
    @DisplayName("Getting a nonce with GET")
    class GetNonce {

        @Test
        @DisplayName("GET answers 204 with a nonce of the principal's connection")
        void get_answersNoContentWithNonce() throws Exception {
            // Arrange
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("fresh");

            // Act and Assert
            mockMvc.perform(get(path("new-nonce")))
                    .andExpect(status().isNoContent())
                    .andExpect(header().string("Replay-Nonce", "fresh"));
        }
    }
}
