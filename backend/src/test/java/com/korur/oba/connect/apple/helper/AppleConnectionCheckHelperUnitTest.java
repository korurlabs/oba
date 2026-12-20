package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;

/**
 * Purpose:
 * Pins how the daily check reads the ends of a connection's credentials: a credential not stored yet
 * never counts, the ended one the admin renews first is named, and only the check's own errors are
 * recognized as such.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Reading the ends of an Apple connection's credentials")
class AppleConnectionCheckHelperUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T04:45:00Z");

    // A connection as create left it: the four generated pairs, years away from their end.
    private static AppleConnection aNewConnection() {
        return AppleConnection.builder()
                .id(UUID.randomUUID())
                .organizationId(UUID.randomUUID())
                .deviceCaNotAfter(NOW.plus(3650, ChronoUnit.DAYS))
                .profileSigningNotAfter(NOW.plus(1825, ChronoUnit.DAYS))
                .filevaultEscrowNotAfter(NOW.plus(3650, ChronoUnit.DAYS))
                .abmNotAfter(NOW.plus(1825, ChronoUnit.DAYS))
                .build();
    }

    @Nested
    @DisplayName("findNotAfter")
    class FindNotAfter {

        @Test
        @DisplayName("A token end without the token itself counts as no end")
        void tokenEndWithoutToken_isNull() {
            // Arrange: an end is stored but the token is not.
            AppleConnection connection = aNewConnection();
            connection.setAbmTokenNotAfter(NOW.minus(1, ChronoUnit.DAYS));

            // Act: the token's end is read.
            Instant notAfter = AppleConnectionCheckHelper.findNotAfter(connection, AppleExpiringCredential.ABM_TOKEN);

            // Assert: no end.
            assertThat(notAfter).isNull();
        }
    }

    @Nested
    @DisplayName("findCredentialsEndingBefore")
    class FindCredentialsEndingBefore {

        @Test
        @DisplayName("Ended credentials and those ending within the lead are listed; missing ones are not")
        void endedAndEndingSoon_areListed() {
            // Arrange: the push certificate ends in 10 days, the profile signer ended; no token yet.
            AppleConnection connection = aNewConnection();
            connection.setApnsCertificateNotAfter(NOW.plus(10, ChronoUnit.DAYS));
            connection.setProfileSigningNotAfter(NOW.minus(1, ChronoUnit.DAYS));

            // Act: the credentials ending within 30 days are listed.
            List<AppleExpiringCredential> ending = AppleConnectionCheckHelper.findCredentialsEndingBefore(
                    connection, NOW.plus(30, ChronoUnit.DAYS));

            // Assert: exactly those two, in the enum's order.
            assertThat(ending).containsExactly(AppleExpiringCredential.APNS_CERTIFICATE,
                    AppleExpiringCredential.PROFILE_SIGNER);
        }
    }

    @Nested
    @DisplayName("findExpiredCredential")
    class FindExpiredCredential {

        @Test
        @DisplayName("A credential ending exactly now has ended, and the admin's renewal comes first")
        void severalEnded_namesTheTokenBeforeTheCa() {
            // Arrange: the token ends now and the device CA ended yesterday.
            AppleConnection connection = aNewConnection();
            connection.setAbmServerTokenEncrypted("stored-token");
            connection.setAbmTokenNotAfter(NOW);
            connection.setDeviceCaNotAfter(NOW.minus(1, ChronoUnit.DAYS));

            // Act: the ended credential is found.
            AppleExpiringCredential expired = AppleConnectionCheckHelper.findExpiredCredential(connection, NOW);

            // Assert: the token, which the admin can renew.
            assertThat(expired).isEqualTo(AppleExpiringCredential.ABM_TOKEN);
        }

        @Test
        @DisplayName("A connection whose credentials all outlast now has none ended")
        void nothingEnded_isNull() {
            // Arrange: a new connection.
            AppleConnection connection = aNewConnection();

            // Act: the ended credential is looked for.
            AppleExpiringCredential expired = AppleConnectionCheckHelper.findExpiredCredential(connection, NOW);

            // Assert: none.
            assertThat(expired).isNull();
        }
    }

    @Nested
    @DisplayName("isCheckError")
    class IsCheckError {

        @Test
        @DisplayName("The expired codes and the account call's codes are the check's own")
        void checkCodes_areRecognized() {
            // Act and Assert: an expired code and an upstream code of the account call.
            assertThat(AppleConnectionCheckHelper.isCheckError("APL_STA_011")).isTrue();
            assertThat(AppleConnectionCheckHelper.isCheckError("APL_UPS_001")).isTrue();
        }

        @Test
        @DisplayName("A code another step stores is not the check's")
        void otherCode_isNotRecognized() {
            // Act and Assert: the refused push certificate a push stores.
            assertThat(AppleConnectionCheckHelper.isCheckError("APL_UPS_004")).isFalse();
        }
    }

    @Nested
    @DisplayName("isComplete")
    class IsComplete {

        @Test
        @DisplayName("A connection with an unexpired token and push certificate is complete")
        void tokenAndPushCertificateUnexpired_isComplete() {
            // Arrange: both are stored and end in a year.
            AppleConnection connection = aNewConnection();
            connection.setAbmServerTokenEncrypted("encrypted:token");
            connection.setAbmTokenNotAfter(NOW.plus(365, ChronoUnit.DAYS));
            connection.setApnsCertificateNotAfter(NOW.plus(365, ChronoUnit.DAYS));

            // Act and Assert: complete.
            assertThat(AppleConnectionCheckHelper.isComplete(connection, NOW)).isTrue();
        }

        @Test
        @DisplayName("A connection whose push certificate has ended is not complete")
        void pushCertificateEnded_isNotComplete() {
            // Arrange: the token is valid, the push certificate ended now.
            AppleConnection connection = aNewConnection();
            connection.setAbmServerTokenEncrypted("encrypted:token");
            connection.setAbmTokenNotAfter(NOW.plus(365, ChronoUnit.DAYS));
            connection.setApnsCertificateNotAfter(NOW);

            // Act and Assert: not complete.
            assertThat(AppleConnectionCheckHelper.isComplete(connection, NOW)).isFalse();
        }

        @Test
        @DisplayName("A connection without its token is not complete")
        void tokenMissing_isNotComplete() {
            // Arrange: only the push certificate is stored.
            AppleConnection connection = aNewConnection();
            connection.setApnsCertificateNotAfter(NOW.plus(365, ChronoUnit.DAYS));

            // Act and Assert: not complete.
            assertThat(AppleConnectionCheckHelper.isComplete(connection, NOW)).isFalse();
        }
    }
}
