package com.korur.oba.dojo.security.config;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.connect.cloudflare.validator.CloudflareAccessTokenValidator;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.TestJwtDecoderConfiguration;

/**
 * Purpose:
 * Sends Cloudflare's posture requests through the real filter chain: a request without an Access token, with
 * a token the validator refuses, or with a Keycloak token answers 401, and a request with a token the
 * validator trusts is not refused by the chain.
 *
 * Bigger picture:
 * The unit tests prove the posture filter and the RequiredUserAccess check in isolation. This test proves
 * the wiring: the posture chain matches a POST of the posture path ahead of the JWT chain, and its entry
 * point answers a caller without the posture authority 401. The validator is the shared spy of the base
 * class, so no Cloudflare team's keys are needed.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
class CloudflarePostureSecurityConfigIT extends ObaIntegrationTest {

    private static final String TRUSTED_TOKEN = "trusted-access-token";
    private static final String REFUSED_TOKEN = "refused-access-token";
    private static final String EMPTY_POSTURE_REQUEST = "{\"devices\":[]}";

    @Autowired
    private CloudflareAccessTokenValidator cloudflareAccessTokenValidator;

    /**
     * Purpose:
     * Builds a POST of the posture path with an empty device list and no credential.
     *
     * @docType TEST
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return the request
     */
    private static MockHttpServletRequestBuilder postureRequest() {
        return post(SecurityConstant.ULAK_CLOUDFLARE_POSTURE_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content(EMPTY_POSTURE_REQUEST);
    }

    @Nested
    @DisplayName("POST /ulak/cloudflare/posture")
    class PostureChain {

        @Test
        @DisplayName("A request without an Access token answers 401")
        void missingAccessToken_answers401() throws Exception {
            // Arrange
            MockHttpServletRequestBuilder request = postureRequest();

            // Act
            ResultActions response = mockMvc.perform(request);

            // Assert: refused by the chain, and no token was checked
            response.andExpect(status().isUnauthorized());
            verify(cloudflareAccessTokenValidator, never()).authenticate(anyString());
        }

        @Test
        @DisplayName("A request with an Access token the validator refuses answers 401")
        void refusedAccessToken_answers401() throws Exception {
            // Arrange: the validator refuses the token
            doReturn(Optional.empty()).when(cloudflareAccessTokenValidator).authenticate(REFUSED_TOKEN);
            MockHttpServletRequestBuilder request = postureRequest()
                    .header(SecurityConstant.CLOUDFLARE_ACCESS_TOKEN_HEADER, REFUSED_TOKEN);

            // Act
            ResultActions response = mockMvc.perform(request);

            // Assert: refused by the chain after the token was checked
            response.andExpect(status().isUnauthorized());
            verify(cloudflareAccessTokenValidator).authenticate(REFUSED_TOKEN);
        }

        @Test
        @DisplayName("A request with only a Keycloak token answers 401, because the posture chain runs first")
        void keycloakTokenOnly_answers401() throws Exception {
            // Arrange: a member's Keycloak token and no Access token
            MockHttpServletRequestBuilder request = postureRequest()
                    .header(HttpHeaders.AUTHORIZATION, "Bearer "
                            + TestJwtDecoderConfiguration.tokenOf(UUID.randomUUID().toString(), "posture@korur.test"));

            // Act
            ResultActions response = mockMvc.perform(request);

            // Assert: the JWT chain never sees it, so the posture chain refuses it
            response.andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("A request with an Access token the validator trusts is not refused by the chain")
        void trustedAccessToken_isNotRefusedByTheChain() throws Exception {
            // Arrange: the validator trusts the token for a connection
            CloudflarePosturePrincipal principal = new CloudflarePosturePrincipal(UUID.randomUUID(),
                    UUID.randomUUID(), "posture-it.cloudflareaccess.com", "posture-it-aud");
            doReturn(Optional.of(principal)).when(cloudflareAccessTokenValidator).authenticate(TRUSTED_TOKEN);
            MockHttpServletRequestBuilder request = postureRequest()
                    .header(SecurityConstant.CLOUDFLARE_ACCESS_TOKEN_HEADER, TRUSTED_TOKEN);

            // Act
            int status = mockMvc.perform(request).andReturn().getResponse().getStatus();

            // Assert: neither the chain's 401 nor the RequiredUserAccess check's 403
            assertNotEquals(401, status);
            assertNotEquals(403, status);
        }
    }
}
