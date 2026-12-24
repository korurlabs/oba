package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.shrine.device.entity.AppleCredentialWarning;
import com.korur.oba.shrine.device.repository.AppleCredentialWarningRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Runs the once-only warning insert and the apple_credential_warnings rules against the Flyway-migrated
 * PostgreSQL schema.
 */
class AppleCredentialWarningRepositoryIT extends ObaIntegrationTest {

    private static final Instant NOT_AFTER = Instant.parse("2027-01-19T09:30:00Z");
    private static final Instant TEN_YEARS_ON = Instant.parse("2036-12-20T00:00:00Z");

    @Autowired
    private AppleConnectionRepository appleConnectionRepository;

    @Autowired
    private AppleCredentialWarningRepository appleCredentialWarningRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Organization organization;
    private AppleConnection connection;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        connection = appleConnectionRepository.saveAndFlush(AppleConnection.builder()
                .organizationId(organization.getId())
                .deviceCaCertificate("device-ca-certificate")
                .deviceCaKeyEncrypted("device-ca-key")
                .deviceCaNotAfter(TEN_YEARS_ON)
                .profileSigningCertificate("profile-signing-certificate")
                .profileSigningKeyEncrypted("profile-signing-key")
                .profileSigningNotAfter(TEN_YEARS_ON)
                .filevaultEscrowCertificate("filevault-escrow-certificate")
                .filevaultEscrowKeyEncrypted("filevault-escrow-key")
                .filevaultEscrowNotAfter(TEN_YEARS_ON)
                .abmCertificate("abm-certificate")
                .abmKeyEncrypted("abm-key")
                .abmNotAfter(TEN_YEARS_ON)
                .build());
    }

    private int insert(String credential, Instant notAfter, int thresholdDays) {
        Integer inserted = new TransactionTemplate(transactionManager).execute(status ->
                appleCredentialWarningRepository.insertIfAbsent(organization.getId(), connection.getId(), credential,
                        notAfter, thresholdDays));
        return inserted;
    }

    // The database is shared, so only this test's connection is read.
    private List<AppleCredentialWarning> findWarningsOfConnection() {
        List<AppleCredentialWarning> warnings = new ArrayList<>();
        for (AppleCredentialWarning warning : appleCredentialWarningRepository.findAll()) {
            if (warning.getConnectionId().equals(connection.getId())) {
                warnings.add(warning);
            }
        }
        return warnings;
    }

    @Nested
    @DisplayName("insertIfAbsent")
    class InsertIfAbsent {

        @Test
        @DisplayName("A warning is recorded once per credential, end date and threshold")
        void sameWarning_isRecordedOnce() {
            // Act
            int first = insert("APNS_CERTIFICATE", NOT_AFTER, 30);
            int second = insert("APNS_CERTIFICATE", NOT_AFTER, 30);

            // Assert
            assertEquals(1, first);
            assertEquals(0, second);
        }

        @Test
        @DisplayName("Another threshold, credential or end date is a warning of its own")
        void otherKey_isRecorded() {
            // Arrange
            insert("APNS_CERTIFICATE", NOT_AFTER, 30);

            // Act
            int otherThreshold = insert("APNS_CERTIFICATE", NOT_AFTER, 7);
            int otherCredential = insert("ABM_TOKEN", NOT_AFTER, 30);
            int renewed = insert("APNS_CERTIFICATE", NOT_AFTER.plusSeconds(31_536_000L), 30);

            // Assert
            assertEquals(1, otherThreshold);
            assertEquals(1, otherCredential);
            assertEquals(1, renewed);
        }

        @Test
        @DisplayName("The recorded row reads back as the entity")
        void recordedRow_readsBack() {
            // Act
            insert("ABM_TOKEN", NOT_AFTER, 0);

            // Assert
            List<AppleCredentialWarning> warnings = findWarningsOfConnection();
            assertEquals(1, warnings.size());
            AppleCredentialWarning warning = warnings.get(0);
            assertEquals(AppleExpiringCredential.ABM_TOKEN, warning.getCredential());
            assertEquals(0, warning.getThresholdDays());
            assertEquals(NOT_AFTER, warning.getNotAfter());
        }
    }

    @Nested
    @DisplayName("apple_credential_warnings rules")
    class SchemaRules {

        @Test
        @DisplayName("A negative threshold is refused")
        void negativeThreshold_isRefused() {
            // Act and Assert
            assertThrows(DataIntegrityViolationException.class, () -> insert("ABM_TOKEN", NOT_AFTER, -1));
        }

        @Test
        @DisplayName("Deleting the connection removes its warnings")
        void connectionDeleted_removesWarnings() {
            // Arrange
            insert("ABM_TOKEN", NOT_AFTER, 30);

            // Act
            appleConnectionRepository.deleteById(connection.getId());
            appleConnectionRepository.flush();

            // Assert
            assertEquals(0, findWarningsOfConnection().size());
        }
    }
}
