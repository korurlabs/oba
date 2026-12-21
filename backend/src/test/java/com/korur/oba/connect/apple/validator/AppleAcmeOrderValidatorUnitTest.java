package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeIdentifier;
import com.korur.oba.connect.apple.dto.request.AppleAcmeNewOrderRequest;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.repository.AppleAcmeOrderRepository;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.LiveEnrollmentRequest;

@ExtendWith(MockitoExtension.class)
@DisplayName("Checking ACME orders")
class AppleAcmeOrderValidatorUnitTest {

    private final UUID accountId = UUID.randomUUID();

    @Mock
    private AppleAcmeOrderRepository appleAcmeOrderRepository;

    private AppleAcmeOrderValidator validator;

    @BeforeEach
    void setUp() {
        validator = new AppleAcmeOrderValidator(appleAcmeOrderRepository, new LoggingService());
    }

    @Nested
    @DisplayName("ensureSingleClientIdentifier")
    class EnsureSingleClientIdentifier {

        @Test
        @DisplayName("One permanent-identifier answers its value")
        void onePermanentIdentifier_answersValue() {
            // Arrange
            AppleAcmeNewOrderRequest request = new AppleAcmeNewOrderRequest(
                    List.of(new AppleAcmeIdentifier("permanent-identifier", "client-one")));

            // Act & Assert
            assertThat(validator.ensureSingleClientIdentifier(accountId, request)).isEqualTo("client-one");
        }

        @Test
        @DisplayName("No, two, a dns or a blank identifier answers APL_API_011")
        void otherIdentifiers_areRefused() {
            // Arrange
            AppleAcmeIdentifier valid = new AppleAcmeIdentifier("permanent-identifier", "client-one");
            List<AppleAcmeNewOrderRequest> refused = List.of(
                    new AppleAcmeNewOrderRequest(null),
                    new AppleAcmeNewOrderRequest(List.of()),
                    new AppleAcmeNewOrderRequest(List.of(valid, valid)),
                    new AppleAcmeNewOrderRequest(List.of(new AppleAcmeIdentifier("dns", "client-one"))),
                    new AppleAcmeNewOrderRequest(List.of(new AppleAcmeIdentifier("permanent-identifier", " "))));

            // Act & Assert
            for (AppleAcmeNewOrderRequest request : refused) {
                assertThatThrownBy(() -> validator.ensureSingleClientIdentifier(accountId, request))
                        .isInstanceOf(BadRequestException.class)
                        .hasFieldOrPropertyWithValue("errorCode", "APL_API_011");
            }
        }
    }

    @Nested
    @DisplayName("ensureLiveRequest")
    class EnsureLiveRequest {

        @Test
        @DisplayName("A live request is answered")
        void liveRequest_isAnswered() {
            // Arrange
            LiveEnrollmentRequest live = new LiveEnrollmentRequest(UUID.randomUUID(), "C02TESTSERIAL");

            // Act & Assert
            assertThat(validator.ensureLiveRequest(accountId, Optional.of(live))).isEqualTo(live);
        }

        @Test
        @DisplayName("No live request answers APL_API_011")
        void noLiveRequest_isRefused() {
            // Act & Assert
            assertThatThrownBy(() -> validator.ensureLiveRequest(accountId, Optional.empty()))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_011");
        }
    }

    @Nested
    @DisplayName("ensureOrderOfAccount")
    class EnsureOrderOfAccount {

        private final UUID orderId = UUID.randomUUID();

        @Test
        @DisplayName("An order of the account is answered")
        void orderOfAccount_isAnswered() {
            // Arrange
            AppleAcmeOrder order = new AppleAcmeOrder();
            when(appleAcmeOrderRepository.findByIdAndAccountId(orderId, accountId)).thenReturn(Optional.of(order));

            // Act & Assert
            assertThat(validator.ensureOrderOfAccount(orderId, accountId)).isSameAs(order);
        }

        @Test
        @DisplayName("An order of another account answers 404 APL_NOT_002 like a missing one")
        void orderOfOtherAccount_isNotFound() {
            // Arrange
            when(appleAcmeOrderRepository.findByIdAndAccountId(orderId, accountId)).thenReturn(Optional.empty());

            // Act & Assert
            assertThatThrownBy(() -> validator.ensureOrderOfAccount(orderId, accountId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_NOT_002");
        }
    }

    @Nested
    @DisplayName("ensurePostAsGet")
    class EnsurePostAsGet {

        @Test
        @DisplayName("An empty payload is a POST-as-GET")
        void emptyPayload_isAccepted() {
            // Act & Assert
            assertThatCode(() -> validator.ensurePostAsGet("chall", accountId, "")).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A payload sent to a read-only resource answers APL_API_018 instead of being dropped")
        void payload_isRefused() {
            // Act & Assert
            assertThatThrownBy(() -> validator.ensurePostAsGet("chall", accountId, "{\"attObj\":\"AAAA\"}"))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_018");
        }
    }
}
