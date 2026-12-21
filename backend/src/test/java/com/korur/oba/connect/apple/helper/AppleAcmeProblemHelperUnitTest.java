package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

// 2. Third-party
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
import com.korur.oba.connect.apple.dto.response.AppleAcmeProblemResponse;
import com.korur.oba.connect.apple.enums.AppleAcmeProblemType;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.service.AppleAcmeNonceService;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * The RFC 8555 problem answers of refused ACME requests.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Apple ACME problem answers")
class AppleAcmeProblemHelperUnitTest {

    private static final String ORIGIN = "https://api.example.test";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleAcmeNonceService appleAcmeNonceService;

    private AppleAcmeProblemHelper helper() {
        AppleAcmeUrlHelper urlHelper = new AppleAcmeUrlHelper(
                new ApplePlatformSettings(null, null, URI.create(ORIGIN)));
        return new AppleAcmeProblemHelper(appleAcmeNonceService, urlHelper, JsonMapper.builder().build(),
                new LoggingService());
    }

    @Nested
    @DisplayName("buildAnswer")
    class BuildAnswer {

        @Test
        @DisplayName("badNonce answers 400 problem+json with a fresh nonce, the index link and no-store")
        void badNonce_carriesFreshNonce() {
            // Arrange
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act
            ResponseEntity<AppleAcmeProblemResponse> answer = helper().buildAnswer(organizationId, connectionId,
                    AppleAcmeProblemType.BAD_NONCE, AppleAcmeProblemType.BAD_NONCE.getDetail());

            // Assert
            assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(answer.getHeaders().getFirst("Content-Type")).isEqualTo("application/problem+json");
            assertThat(answer.getHeaders().getFirst("Replay-Nonce")).isEqualTo("next-nonce");
            assertThat(answer.getHeaders().getFirst("Link"))
                    .isEqualTo("<" + ORIGIN + "/ulak/acme/" + connectionId + "/directory>;rel=\"index\"");
            assertThat(answer.getHeaders().getCacheControl()).isEqualTo("no-store");
            assertThat(answer.getBody().type()).isEqualTo("urn:ietf:params:acme:error:badNonce");
            assertThat(answer.getBody().status()).isEqualTo(400);
        }

        @Test
        @DisplayName("badSignatureAlgorithm answers 400 and lists the accepted algorithms")
        void badSignatureAlgorithm_listsAlgorithms() {
            // Arrange
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act
            ResponseEntity<AppleAcmeProblemResponse> answer = helper().buildAnswer(organizationId, connectionId,
                    AppleAcmeProblemType.BAD_SIGNATURE_ALGORITHM,
                    AppleAcmeProblemType.BAD_SIGNATURE_ALGORITHM.getDetail());

            // Assert
            assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(answer.getBody().type()).isEqualTo("urn:ietf:params:acme:error:badSignatureAlgorithm");
            assertThat(answer.getBody().algorithms()).containsExactly("ES256", "ES384");
        }

        @Test
        @DisplayName("A signed url of another request answers unauthorized with 403 and no algorithms")
        void urlMismatch_answersUnauthorized() {
            // Arrange
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act
            ResponseEntity<AppleAcmeProblemResponse> answer = helper().buildAnswer(organizationId, connectionId,
                    AppleAcmeProblemType.URL_MISMATCH, AppleAcmeProblemType.URL_MISMATCH.getDetail());

            // Assert
            assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(answer.getBody().type()).isEqualTo("urn:ietf:params:acme:error:unauthorized");
            assertThat(answer.getBody().algorithms()).isNull();
        }

        @Test
        @DisplayName("A refused connection keeps 401 with the unauthorized type")
        void enrollmentClosed_keeps401() {
            // Arrange
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");

            // Act
            ResponseEntity<AppleAcmeProblemResponse> answer = helper().buildAnswer(organizationId, connectionId,
                    AppleAcmeProblemType.ENROLLMENT_CLOSED, AppleAcmeProblemType.ENROLLMENT_CLOSED.getDetail());

            // Assert
            assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(answer.getBody().type()).isEqualTo("urn:ietf:params:acme:error:unauthorized");
        }
    }

    @Nested
    @DisplayName("writeAnswer")
    class WriteAnswer {

        @Test
        @DisplayName("The filter's answer carries the status, headers and problem document")
        void unauthorized_writtenToResponse() throws Exception {
            // Arrange
            when(appleAcmeNonceService.issueNonce(organizationId, connectionId)).thenReturn("next-nonce");
            MockHttpServletResponse response = new MockHttpServletResponse();

            // Act
            helper().writeAnswer(response, organizationId, connectionId, AppleAcmeProblemType.UNAUTHORIZED,
                    AppleAcmeProblemType.UNAUTHORIZED.getDetail());

            // Assert
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentType()).isEqualTo("application/problem+json");
            assertThat(response.getHeader("Replay-Nonce")).isEqualTo("next-nonce");
            assertThat(response.getContentAsString()).contains("urn:ietf:params:acme:error:unauthorized");
        }
    }

    @Nested
    @DisplayName("selectProblemType")
    class SelectProblemType {

        @Test
        @DisplayName("A known ACME refusal answers its ACME type")
        void knownCode_answersItsType() {
            // Act
            AppleAcmeProblemType type = helper().selectProblemType(
                    new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_IDENTIFIER_REJECTED));

            // Assert
            assertThat(type).isEqualTo(AppleAcmeProblemType.REJECTED_IDENTIFIER);
        }

        @Test
        @DisplayName("Another account's order answers 404 malformed")
        void orderNotFound_answersNotFound() {
            // Act
            AppleAcmeProblemType type = helper().selectProblemType(
                    new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_ACME_ORDER_FOUND));

            // Assert
            assertThat(type).isEqualTo(AppleAcmeProblemType.NOT_FOUND);
        }

        @Test
        @DisplayName("An enrollment request that expired or was used before finalize answers unauthorized")
        void enrollmentRequestClosed_answersUnauthorized() {
            // Act
            AppleAcmeProblemType type = helper().selectProblemType(
                    new ConflictException(ExceptionDomainDeviceError.STA_ENROLLMENT_REQUEST_CLOSED));

            // Assert
            assertThat(type).isEqualTo(AppleAcmeProblemType.UNAUTHORIZED);
        }

        @Test
        @DisplayName("An unknown client refusal answers malformed")
        void unknownClientCode_answersMalformed() {
            // Act
            AppleAcmeProblemType type = helper().selectProblemType(
                    new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_BODY_TOO_LARGE));

            // Assert
            assertThat(type).isEqualTo(AppleAcmeProblemType.MALFORMED);
        }

        @Test
        @DisplayName("A server fault answers serverInternal")
        void serverFault_answersServerInternal() {
            // Act
            AppleAcmeProblemType type = helper().selectProblemType(
                    new InternalServerErrorException(ExceptionInternalError.UNEXPECTED));

            // Assert
            assertThat(type).isEqualTo(AppleAcmeProblemType.SERVER_INTERNAL);
        }
    }

    @Nested
    @DisplayName("selectUnexpectedProblemType")
    class SelectUnexpectedProblemType {

        @Test
        @DisplayName("A path value Spring cannot convert is the Mac's mistake")
        void typeMismatch_answersRequestUnreadable() {
            // Arrange
            MethodArgumentTypeMismatchException mismatch = new MethodArgumentTypeMismatchException("not-a-uuid",
                    UUID.class, "orderId", null, new IllegalArgumentException("not-a-uuid"));

            // Act
            AppleAcmeProblemType type = helper().selectUnexpectedProblemType(mismatch);

            // Assert
            assertThat(type).isEqualTo(AppleAcmeProblemType.REQUEST_UNREADABLE);
        }

        @Test
        @DisplayName("A 4xx of Spring MVC is the Mac's mistake")
        void springClientError_answersRequestUnreadable() {
            // Act
            AppleAcmeProblemType type = helper().selectUnexpectedProblemType(
                    new HttpRequestMethodNotSupportedException("GET"));

            // Assert
            assertThat(type).isEqualTo(AppleAcmeProblemType.REQUEST_UNREADABLE);
        }

        @Test
        @DisplayName("Any other failure is a server fault")
        void otherFailure_answersServerInternal() {
            // Act
            AppleAcmeProblemType type = helper().selectUnexpectedProblemType(new IllegalStateException("broken"));

            // Assert
            assertThat(type).isEqualTo(AppleAcmeProblemType.SERVER_INTERNAL);
        }
    }
}
