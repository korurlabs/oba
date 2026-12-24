package com.korur.oba.connect.apple.helper;

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeAttestation;
import com.korur.oba.connect.apple.dto.AppleAttestationRoot;
import com.korur.oba.connect.apple.fixture.AppleAcmeAttestationTestData;
import com.korur.oba.connect.apple.fixture.AppleAcmeAttestationTestData.AttestationAuthority;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Purpose:
 * Verifying a Mac's device attestation against the attestation root, with attestations built at runtime
 * under a test root that stands in for Apple's.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-21
 */
@DisplayName("Apple device attestations")
class AppleAcmeAttestationHelperUnitTest {

    private static final String SERIAL = "C02TESTSERIAL";
    private static final String UDID = "00008103-000A1B2C3D4E5F60";
    private static final String TOKEN = "challenge-token-one";

    private final UUID orderId = UUID.randomUUID();
    private final AttestationAuthority authority = AppleAcmeAttestationTestData.anAuthority();

    private AppleAcmeAttestationHelper helper(AttestationAuthority trusted) {
        return new AppleAcmeAttestationHelper(new AppleAttestationRoot(trusted.root()), new LoggingService());
    }

    @Nested
    @DisplayName("readAttestation")
    class ReadAttestation {

        @Test
        @DisplayName("A chain to the root yields the attested serial, UDID, freshness and key hash")
        void trustedChain_yieldsAttestation() {
            // Arrange
            KeyPair deviceKey = AppleAcmeAttestationTestData.aDeviceKey();
            String attObj = AppleAcmeAttestationTestData.anAttestationObject(authority, deviceKey, SERIAL, UDID, TOKEN);

            // Act
            AppleAcmeAttestation attestation = helper(authority).readAttestation(orderId, attObj);

            // Assert
            assertThat(attestation.serialNumber()).isEqualTo(SERIAL);
            assertThat(attestation.udid()).isEqualTo(UDID);
            assertThat(attestation.freshness()).isEqualTo(DigestUtils.sha256(TOKEN.getBytes(StandardCharsets.UTF_8)));
            assertThat(attestation.keySha256()).isEqualTo(DigestUtils.sha256Hex(deviceKey.getPublic().getEncoded()));
        }

        @Test
        @DisplayName("A chain to another root is refused")
        void otherRoot_refused() {
            // Arrange
            String attObj = AppleAcmeAttestationTestData.anAttestationObject(authority,
                    AppleAcmeAttestationTestData.aDeviceKey(), SERIAL, UDID, TOKEN);

            // Act & Assert
            assertThatThrownBy(() -> helper(AppleAcmeAttestationTestData.anAuthority()).readAttestation(orderId, attObj))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_012");
        }

        @Test
        @DisplayName("A leaf alone, without the intermediate, is refused")
        void leafWithoutIntermediate_refused() {
            // Arrange
            String attObj = AppleAcmeAttestationTestData.anAttestationObject("apple", List.of(
                    AppleAcmeAttestationTestData.aLeaf(authority, AppleAcmeAttestationTestData.aDeviceKey(), SERIAL,
                            UDID, TOKEN)));

            // Act & Assert
            assertThatThrownBy(() -> helper(authority).readAttestation(orderId, attObj))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_012");
        }

        @Test
        @DisplayName("A trusted chain whose leaf lacks the attestation extensions is refused")
        void leafWithoutExtensions_refused() {
            // Arrange
            String attObj = AppleAcmeAttestationTestData.anAttestationObject("apple", List.of(authority.intermediate()));

            // Act & Assert
            assertThatThrownBy(() -> helper(authority).readAttestation(orderId, attObj))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_012");
        }

        @Test
        @DisplayName("Another attestation format is refused")
        void otherFormat_refused() {
            // Arrange
            String attObj = AppleAcmeAttestationTestData.anAttestationObject("packed",
                    List.of(authority.intermediate()));

            // Act & Assert
            assertThatThrownBy(() -> helper(authority).readAttestation(orderId, attObj))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_012");
        }

        @Test
        @DisplayName("A value that is no CBOR is refused")
        void notCbor_refused() {
            // Act & Assert
            assertThatThrownBy(() -> helper(authority).readAttestation(orderId, "bm90LWNib3I"))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_012");
        }

        @Test
        @DisplayName("A chain entry that is no byte string is refused")
        void textChainEntry_refused() {
            // Arrange
            String attObj = AppleAcmeAttestationTestData.anAttestationObjectWithTextChainEntry();

            // Act & Assert
            assertThatThrownBy(() -> helper(authority).readAttestation(orderId, attObj))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_012");
        }

        @Test
        @DisplayName("A missing attestation object is refused")
        void missingObject_refused() {
            // Act & Assert
            assertThatThrownBy(() -> helper(authority).readAttestation(orderId, null))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_012");
        }
    }
}
