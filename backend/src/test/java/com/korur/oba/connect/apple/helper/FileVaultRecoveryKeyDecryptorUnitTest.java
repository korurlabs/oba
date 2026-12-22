package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockingDetails;

// 2. Third-party

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

// 4. Internal
import com.korur.oba.connect.apple.abm.AbmTestData;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Opens recovery keys escrowed the way a Mac escrows them: a CMS envelope encrypted to an escrow pair
 * generated at test time and read back from its PEM as the connection stores it.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Opening an escrowed FileVault recovery key")
class FileVaultRecoveryKeyDecryptorUnitTest {

    private static final Instant NOT_AFTER = Instant.now().plus(3650, ChronoUnit.DAYS);
    private static final Credential ESCROW = AppleCredentialTestData.rsa("Ulak FileVault Escrow", NOT_AFTER);
    private static final Credential OTHER_ESCROW = AppleCredentialTestData.rsa("Other Escrow", NOT_AFTER);
    private static final String RECOVERY_KEY = "TEST-ONLY-0000-0000-0000-0001";
    private static final String RECOVERY_KEY_PLIST = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<plist version=\"1.0\">\n<dict>\n\t<key>RecoveryKey</key>\n\t<string>" + RECOVERY_KEY
            + "</string>\n</dict>\n</plist>\n";

    @Mock
    private LoggingService loggingService;

    private FileVaultRecoveryKeyDecryptor decryptor;
    private PrivateKey escrowKey;
    private X509Certificate escrowCertificate;

    @BeforeEach
    void setUp() {
        AppleCredentialValidator validator = new AppleCredentialValidator(loggingService);
        decryptor = new FileVaultRecoveryKeyDecryptor(validator, loggingService);
        // Read the pair back from its PEM, as the reveal reads the stored connection.
        AppleCredentialHelper credentialHelper = new AppleCredentialHelper(validator, loggingService);
        escrowKey = credentialHelper.readPrivateKey(AppleCredentialSource.STORED, "escrow private key",
                ESCROW.pkcs8KeyPem());
        escrowCertificate = credentialHelper.readCertificate(AppleCredentialSource.STORED, "escrow certificate",
                ESCROW.certificatePem());
    }

    private static String escrowed(String content, Credential recipient) {
        byte[] envelope = AbmTestData.envelope(content.getBytes(StandardCharsets.UTF_8), recipient.certificate());
        return Base64.getMimeEncoder().encodeToString(envelope);
    }

    @Nested
    @DisplayName("decrypt")
    class Decrypt {

        @Test
        @DisplayName("A property list with the RecoveryKey string answers the key")
        void plistEnvelope_answersTheKey() {
            // Arrange: the Mac escrowed its key in a property list, base64 wrapped over lines.
            String recoveryKeyCms = escrowed(RECOVERY_KEY_PLIST, ESCROW);

            // Act
            String recoveryKey = decryptor.decrypt(recoveryKeyCms, escrowCertificate, escrowKey);

            // Assert
            assertThat(recoveryKey).isEqualTo(RECOVERY_KEY);
        }

        @Test
        @DisplayName("An envelope that holds the key alone answers the key")
        void bareKeyEnvelope_answersTheKey() {
            // Arrange: the key alone, with a trailing line break.
            String recoveryKeyCms = escrowed(RECOVERY_KEY + "\n", ESCROW);

            // Act
            String recoveryKey = decryptor.decrypt(recoveryKeyCms, escrowCertificate, escrowKey);

            // Assert
            assertThat(recoveryKey).isEqualTo(RECOVERY_KEY);
        }

        @Test
        @DisplayName("A key escrowed to another certificate answers 500 and logs no key")
        void otherCertificate_answersInternalError() {
            // Arrange: an envelope this connection's key cannot open.
            String recoveryKeyCms = escrowed(RECOVERY_KEY_PLIST, OTHER_ESCROW);

            // Act and Assert
            assertThatThrownBy(() -> decryptor.decrypt(recoveryKeyCms, escrowCertificate, escrowKey))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE.getCode());
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(RECOVERY_KEY);
                }
            }
        }

        @Test
        @DisplayName("A stored value that is no envelope answers 500")
        void noEnvelope_answersInternalError() {
            // Act and Assert
            assertThatThrownBy(() -> decryptor.decrypt("not-an-envelope", escrowCertificate, escrowKey))
                    .isInstanceOf(InternalServerErrorException.class);
        }

        @Test
        @DisplayName("A property list without a RecoveryKey answers 500")
        void plistWithoutKey_answersInternalError() {
            // Arrange: a property list that names no key.
            String recoveryKeyCms = escrowed("<plist version=\"1.0\"><dict></dict></plist>", ESCROW);

            // Act and Assert
            assertThatThrownBy(() -> decryptor.decrypt(recoveryKeyCms, escrowCertificate, escrowKey))
                    .isInstanceOf(InternalServerErrorException.class);
        }
    }

    @Nested
    @DisplayName("opens")
    class Opens {

        @Test
        @DisplayName("A key escrowed to the connection's certificate opens")
        void ownCertificate_opens() {
            // Arrange: the Mac escrowed its key in a property list to this connection's certificate.
            String recoveryKeyCms = escrowed(RECOVERY_KEY_PLIST, ESCROW);

            // Act
            boolean opens = decryptor.opens(recoveryKeyCms, escrowCertificate, escrowKey);

            // Assert
            assertThat(opens).isTrue();
        }

        @Test
        @DisplayName("A key escrowed to another certificate does not open, without an error and without logging the key")
        void otherCertificate_doesNotOpen() {
            // Arrange: an envelope made for another server's certificate.
            String recoveryKeyCms = escrowed(RECOVERY_KEY_PLIST, OTHER_ESCROW);

            // Act
            boolean opens = decryptor.opens(recoveryKeyCms, escrowCertificate, escrowKey);

            // Assert: a plain no, and the key never reached a log line.
            assertThat(opens).isFalse();
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(RECOVERY_KEY);
                }
            }
        }

        @Test
        @DisplayName("A reported value that is no envelope does not open")
        void noEnvelope_doesNotOpen() {
            // Act
            boolean opens = decryptor.opens("not-an-envelope", escrowCertificate, escrowKey);

            // Assert
            assertThat(opens).isFalse();
        }

        @Test
        @DisplayName("An envelope for the connection's certificate whose key is malformed does not open")
        void malformedKey_doesNotOpen() {
            // Arrange: the envelope opens, but its text is not in the form the user types at the Mac.
            String recoveryKeyCms = escrowed("not-a-recovery-key", ESCROW);

            // Act
            boolean opens = decryptor.opens(recoveryKeyCms, escrowCertificate, escrowKey);

            // Assert
            assertThat(opens).isFalse();
        }

        @Test
        @DisplayName("An envelope for the connection's certificate whose property list holds a blank key does not open")
        void blankKeyInPlist_doesNotOpen() {
            // Arrange: a property list whose RecoveryKey holds only spaces.
            String recoveryKeyCms = escrowed(
                    "<plist version=\"1.0\"><dict><key>RecoveryKey</key><string>   </string></dict></plist>", ESCROW);

            // Act
            boolean opens = decryptor.opens(recoveryKeyCms, escrowCertificate, escrowKey);

            // Assert
            assertThat(opens).isFalse();
        }

        @Test
        @DisplayName("An envelope whose property list holds no key does not open")
        void plistWithoutKey_doesNotOpen() {
            // Arrange: a property list that names no key.
            String recoveryKeyCms = escrowed("<plist version=\"1.0\"><dict></dict></plist>", ESCROW);

            // Act
            boolean opens = decryptor.opens(recoveryKeyCms, escrowCertificate, escrowKey);

            // Assert
            assertThat(opens).isFalse();
        }
    }
}
