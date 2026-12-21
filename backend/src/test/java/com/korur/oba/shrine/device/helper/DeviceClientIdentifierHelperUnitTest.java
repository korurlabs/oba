package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;

// 3. Java SDK
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.UUID;
import javax.crypto.Mac;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.helper.DeviceClientIdentifierHelperLogConstant;

@ExtendWith(MockitoExtension.class)
@DisplayName("Deriving and hashing a Mac's ClientIdentifier")
class DeviceClientIdentifierHelperUnitTest {

    private static final String SERIAL = "C02TEST0001";

    private final UUID organizationId = UUID.randomUUID();
    private final Instant expiresAt = Instant.parse("2026-12-21T10:15:30.123456Z");

    @Mock
    private LoggingService loggingService;

    private DeviceClientIdentifierHelper aHelper(String platformValue) {
        return new DeviceClientIdentifierHelper(platformValue, loggingService);
    }

    @Nested
    @DisplayName("deriveClientIdentifier")
    class DeriveClientIdentifier {

        @Test
        @DisplayName("The same request row always gives the same value")
        void sameRow_sameValue() {
            // Arrange: two helpers started with the same platform value.
            DeviceClientIdentifierHelper first = aHelper("platform-value-one");
            DeviceClientIdentifierHelper second = aHelper("platform-value-one");

            // Act: both derive the value of one row.
            String one = first.deriveClientIdentifier(organizationId, SERIAL, expiresAt);
            String two = second.deriveClientIdentifier(organizationId, SERIAL, expiresAt);

            // Assert: the values are equal and URL-safe without padding.
            assertThat(one).isEqualTo(two).hasSize(43).matches("[A-Za-z0-9_-]+");
        }

        @Test
        @DisplayName("Another organization, serial or expiry gives another value")
        void otherRow_otherValue() {
            // Arrange: one helper.
            DeviceClientIdentifierHelper helper = aHelper("platform-value-one");

            // Act: values of rows that differ in one field each.
            String base = helper.deriveClientIdentifier(organizationId, SERIAL, expiresAt);
            String otherOrganization = helper.deriveClientIdentifier(UUID.randomUUID(), SERIAL, expiresAt);
            String otherSerial = helper.deriveClientIdentifier(organizationId, "C02TEST0002", expiresAt);
            String otherExpiry = helper.deriveClientIdentifier(organizationId, SERIAL, expiresAt.plusNanos(1000));

            // Assert: every value differs from the first.
            assertThat(otherOrganization).isNotEqualTo(base);
            assertThat(otherSerial).isNotEqualTo(base);
            assertThat(otherExpiry).isNotEqualTo(base);
        }

        @Test
        @DisplayName("Without the platform value the row gives nothing: another value derives another identifier")
        void otherPlatformValue_otherValue() {
            // Arrange: helpers with different platform values.
            DeviceClientIdentifierHelper first = aHelper("platform-value-one");
            DeviceClientIdentifierHelper second = aHelper("platform-value-two");

            // Act: both derive the value of one row.
            String one = first.deriveClientIdentifier(organizationId, SERIAL, expiresAt);
            String two = second.deriveClientIdentifier(organizationId, SERIAL, expiresAt);

            // Assert: the values differ.
            assertThat(one).isNotEqualTo(two);
        }

        @Test
        @DisplayName("A runtime without HMAC-SHA256 fails as an internal error and logs the exception class")
        void macUnavailable_internalErrorLogged() {
            // Arrange: a helper started normally, then a runtime that offers no HMAC-SHA256.
            DeviceClientIdentifierHelper helper = aHelper("platform-value-one");
            NoSuchAlgorithmException missing = new NoSuchAlgorithmException("no HmacSHA256");
            try (MockedStatic<Mac> mac = mockStatic(Mac.class)) {
                mac.when(() -> Mac.getInstance(anyString())).thenThrow(missing);

                // Act and Assert: the derivation fails with the internal error code.
                assertThatThrownBy(() -> helper.deriveClientIdentifier(organizationId, SERIAL, expiresAt))
                        .isInstanceOf(InternalServerErrorException.class)
                        .extracting("errorCode")
                        .isEqualTo(ExceptionInternalError.UNEXPECTED.getCode());
            }

            // Assert: the failure is logged at error with the exception and its class.
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.HELPER),
                    eq(DeviceClientIdentifierHelperLogConstant.DERIVATION_UNAVAILABLE), eq(missing),
                    eq("NoSuchAlgorithmException"));
        }
    }

    @Nested
    @DisplayName("hashClientIdentifier")
    class HashClientIdentifier {

        @Test
        @DisplayName("The hash is the SHA-256 of the UTF-8 value in lowercase hex, as the ACME order looks it up")
        void hash_matchesOrderLookup() {
            // Arrange: a value.
            DeviceClientIdentifierHelper helper = aHelper("platform-value-one");
            String value = helper.deriveClientIdentifier(organizationId, SERIAL, expiresAt);

            // Act: the value is hashed.
            String hash = helper.hashClientIdentifier(value);

            // Assert: it equals the order lookup's hash.
            assertThat(hash).isEqualTo(DigestUtils.sha256Hex(value)).matches("[0-9a-f]{64}");
        }
    }
}
