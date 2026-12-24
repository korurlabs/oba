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
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.net.URI;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeAccountRegistration;
import com.korur.oba.connect.apple.dto.AppleAcmeCreatedOrder;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.response.AppleAcmeChallengeResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.AppleAcmeProblemHelper;
import com.korur.oba.connect.apple.helper.AppleAcmeUrlHelper;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.service.AppleAcmeAccountService;
import com.korur.oba.connect.apple.service.AppleAcmeNonceService;
import com.korur.oba.connect.apple.service.AppleAcmeOrderQueryService;
import com.korur.oba.connect.apple.service.AppleAcmeOrderService;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * The signed ACME endpoints, dispatched through a standalone MockMvc with the JWS chain's principal, so
 * the status codes and headers are those a Mac gets.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Apple ACME signed endpoints")
class AppleAcmeControllerUnitTest {

    private static final String ORIGIN = "https://api.example.test";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();
    private final UlakAcmePrincipal principal =
            new UlakAcmePrincipal(organizationId, connectionId, null, "{}", "{}");

    @Mock
    private AppleAcmeAccountService appleAcmeAccountService;

    @Mock
    private AppleAcmeNonceService appleAcmeNonceService;

    @Mock
    private AppleAcmeOrderService appleAcmeOrderService;

    @Mock
    private AppleAcmeOrderQueryService appleAcmeOrderQueryService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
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
        AppleAcmeProblemHelper problemHelper = new AppleAcmeProblemHelper(appleAcmeNonceService, urlHelper,
                JsonMapper.builder().build(), new LoggingService());
        mockMvc = MockMvcBuilders.standaloneSetup(new AppleAcmeController(appleAcmeAccountService,
                        appleAcmeNonceService, appleAcmeOrderService, appleAcmeOrderQueryService, urlHelper, new LoggingService()))
                .setControllerAdvice(new AppleAcmeExceptionHandler(problemHelper, new LoggingService()))
                .setCustomArgumentResolvers(principalResolver)
                .build();
    }

    private String path(String resource) {
        return "/ulak/acme/" + connectionId + "/" + resource;
    }

    @Nested
    @DisplayName("new-account")
    class NewAccount {

        @Test
        @DisplayName("A new key answers 201 with the account URL, a fresh nonce and the index link")
        void newKey_answers201() throws Exception {
            // Arrange
            when(appleAcmeAccountService.registerAccount(principal))
                    .thenReturn(new AppleAcmeAccountRegistration(accountId, true));
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("new-account")))
                    .andExpect(status().isCreated())
                    .andExpect(header().string("Location", ORIGIN + path("account/" + accountId)))
                    .andExpect(header().string("Replay-Nonce", "next-nonce"))
                    .andExpect(header().string("Link", "<" + ORIGIN + path("directory") + ">;rel=\"index\""))
                    .andExpect(jsonPath("$.status").value("valid"));
        }

        @Test
        @DisplayName("A refusal answers an ACME problem document with a fresh nonce")
        void refusal_answersProblem() throws Exception {
            // Arrange
            when(appleAcmeAccountService.registerAccount(principal))
                    .thenThrow(new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ACCOUNT_MISSING));
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("new-account")))
                    .andExpect(status().isBadRequest())
                    .andExpect(header().string("Content-Type", "application/problem+json"))
                    .andExpect(header().string("Replay-Nonce", "next-nonce"))
                    .andExpect(jsonPath("$.type").value("urn:ietf:params:acme:error:accountDoesNotExist"))
                    .andExpect(jsonPath("$.status").value(400));
        }

        @Test
        @DisplayName("An unexpected failure answers serverInternal without its message")
        void unexpectedFailure_answersServerInternal() throws Exception {
            // Arrange
            when(appleAcmeAccountService.registerAccount(principal))
                    .thenThrow(new IllegalStateException("plain-text-that-must-never-be-printed"));
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("new-account")))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.type").value("urn:ietf:params:acme:error:serverInternal"))
                    .andExpect(content().string(not(containsString("plain-text-that-must-never-be-printed"))));
        }

        @Test
        @DisplayName("A path id that is no UUID is the Mac's mistake: malformed with 400, not serverInternal")
        void pathIdNotUuid_answersMalformed() throws Exception {
            // Arrange
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("order/not-a-uuid")))
                    .andExpect(status().isBadRequest())
                    .andExpect(header().string("Content-Type", "application/problem+json"))
                    .andExpect(header().string("Replay-Nonce", "next-nonce"))
                    .andExpect(jsonPath("$.type").value("urn:ietf:params:acme:error:malformed"))
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.algorithms").doesNotExist());
        }

        @Test
        @DisplayName("A known key answers 200 with its existing account")
        void knownKey_answers200() throws Exception {
            // Arrange
            when(appleAcmeAccountService.registerAccount(principal))
                    .thenReturn(new AppleAcmeAccountRegistration(accountId, false));
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("new-account")))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Location", ORIGIN + path("account/" + accountId)));
        }
    }

    @Nested
    @DisplayName("new-order")
    class NewOrder {

        @Test
        @DisplayName("A placed order answers 201 with the order URL and a fresh nonce")
        void placedOrder_answers201() throws Exception {
            // Arrange
            UUID orderId = UUID.randomUUID();
            AppleAcmeOrderResponse order = new AppleAcmeOrderResponse("pending", null, null, null,
                    ORIGIN + path("finalize/" + orderId), null);
            when(appleAcmeOrderService.createOrder(principal)).thenReturn(new AppleAcmeCreatedOrder(orderId, order));
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("new-order")))
                    .andExpect(status().isCreated())
                    .andExpect(header().string("Location", ORIGIN + path("order/" + orderId)))
                    .andExpect(header().string("Replay-Nonce", "next-nonce"))
                    .andExpect(jsonPath("$.status").value("pending"))
                    .andExpect(jsonPath("$.finalize").value(ORIGIN + path("finalize/" + orderId)))
                    .andExpect(jsonPath("$.certificate").doesNotExist());
        }
    }

    @Nested
    @DisplayName("Reading an order")
    class GetOrder {

        private final UUID orderId = UUID.randomUUID();

        @Test
        @DisplayName("POST-as-GET of an order answers 200 with a fresh nonce and no Location")
        void orderRead_answers200() throws Exception {
            // Arrange
            when(appleAcmeOrderQueryService.getOrder(principal, orderId))
                    .thenReturn(new AppleAcmeOrderResponse("ready", null, null, null, null, null));
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("order/" + orderId)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Replay-Nonce", "next-nonce"))
                    .andExpect(header().doesNotExist("Location"))
                    .andExpect(jsonPath("$.status").value("ready"));
        }
    }

    @Nested
    @DisplayName("Reading an authorization")
    class GetAuthorization {

        private final UUID orderId = UUID.randomUUID();

        @Test
        @DisplayName("The authorization is read for the kid account")
        void authorizationRead_usesKidAccount() throws Exception {
            // Arrange
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act
            mockMvc.perform(post(path("authz/" + orderId))).andExpect(status().isOk());

            // Assert
            verify(appleAcmeOrderQueryService).getAuthorization(principal, orderId);
        }
    }

    @Nested
    @DisplayName("Answering a challenge")
    class AnswerChallenge {

        private final UUID orderId = UUID.randomUUID();

        @Test
        @DisplayName("The challenge answers its token")
        void challengeRead_answersToken() throws Exception {
            // Arrange
            when(appleAcmeOrderService.answerChallenge(principal, orderId)).thenReturn(
                    new AppleAcmeChallengeResponse("device-attest-01", "url", "pending", "token-one"));
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("chall/" + orderId)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("device-attest-01"))
                    .andExpect(jsonPath("$.token").value("token-one"));
        }
    }

    @Nested
    @DisplayName("Finalizing an order")
    class FinalizeOrder {

        private final UUID orderId = UUID.randomUUID();

        @Test
        @DisplayName("A finalize answers 200 with the VALID order, its URL in Location and a fresh nonce")
        void finalize_answersValidOrder() throws Exception {
            // Arrange
            when(appleAcmeOrderService.finalizeOrder(principal, orderId)).thenReturn(new AppleAcmeOrderResponse(
                    "valid", null, null, null, null, ORIGIN + path("cert/" + orderId)));
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("finalize/" + orderId)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Location", ORIGIN + path("order/" + orderId)))
                    .andExpect(header().string("Replay-Nonce", "next-nonce"))
                    .andExpect(jsonPath("$.status").value("valid"))
                    .andExpect(jsonPath("$.certificate").value(ORIGIN + path("cert/" + orderId)));
        }

        @Test
        @DisplayName("A refused CSR answers a 400 badCSR problem")
        void refusedCsr_answersBadCsr() throws Exception {
            // Arrange
            when(appleAcmeOrderService.finalizeOrder(principal, orderId))
                    .thenThrow(new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_CSR_REFUSED));
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("finalize/" + orderId)))
                    .andExpect(status().isBadRequest())
                    .andExpect(header().string("Replay-Nonce", "next-nonce"))
                    .andExpect(jsonPath("$.type").value("urn:ietf:params:acme:error:badCSR"));
        }

        @Test
        @DisplayName("A finalize of an order that is not ready answers a 403 orderNotReady problem")
        void notReady_answersOrderNotReady() throws Exception {
            // Arrange
            when(appleAcmeOrderService.finalizeOrder(principal, orderId))
                    .thenThrow(new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ORDER_NOT_READY));
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("finalize/" + orderId)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.type").value("urn:ietf:params:acme:error:orderNotReady"));
        }

    }

    @Nested
    @DisplayName("Reading a certificate")
    class GetCertificate {

        private final UUID orderId = UUID.randomUUID();

        @Test
        @DisplayName("The certificate answers the PEM chain as application/pem-certificate-chain")
        void cert_answersPemChain() throws Exception {
            // Arrange
            when(appleAcmeOrderQueryService.getCertificateChain(principal, orderId)).thenReturn("leaf-and-ca");
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act & Assert
            mockMvc.perform(post(path("cert/" + orderId)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Replay-Nonce", "next-nonce"))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(content().contentTypeCompatibleWith("application/pem-certificate-chain"))
                    .andExpect(content().string("leaf-and-ca"));
        }
    }
}
