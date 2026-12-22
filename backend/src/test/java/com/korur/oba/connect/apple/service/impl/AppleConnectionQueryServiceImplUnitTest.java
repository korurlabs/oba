package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.abm.AbmTestData;
import com.korur.oba.connect.apple.abm.dto.AbmSyncState;
import com.korur.oba.connect.apple.abm.dto.api.AbmProfileRequest;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.AppleMdmConnection;
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.helper.FileVaultRecoveryKeyDecryptor;
import com.korur.oba.connect.apple.mdm.helper.ConfigurationProfileSigner;
import com.korur.oba.connect.apple.mapper.AppleConnectionMapper;
import com.korur.oba.connect.apple.mdm.validator.EnrollmentProfileValidator;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.connect.apple.validator.AppleConnectionValidator;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;

/**
 * Purpose:
 * Pins the admin's reads of an organization's Apple connection: at most one in the list, another
 * organization's connection reads as missing, and the download is the public Apple Business certificate
 * only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading an Apple connection")
class AppleConnectionQueryServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
    private static final String ORIGIN = "https://mdm.example.test";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleConnectionRepository appleConnectionRepository;

    @Mock
    private DeviceEnrollmentQueryService deviceEnrollmentQueryService;

    @Mock
    private AESEncryptionService aesEncryptionService;

    @Mock
    private LoggingService loggingService;

    private AppleConnectionQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        AppleConnectionValidator validator = new AppleConnectionValidator(appleConnectionRepository,
                deviceEnrollmentQueryService, new ApplePlatformSettings(null, null, null), loggingService);
        service = buildService(validator, new ApplePlatformSettings(null, null, URI.create(ORIGIN)));
    }

    private AppleConnectionQueryServiceImpl buildService(AppleConnectionValidator validator,
                                                         ApplePlatformSettings platformSettings) {
        AppleCredentialValidator credentialValidator = new AppleCredentialValidator(loggingService);
        AppleCredentialHelper credentialHelper = new AppleCredentialHelper(credentialValidator, loggingService);
        return new AppleConnectionQueryServiceImpl(appleConnectionRepository, new AppleConnectionMapper(),
                validator, credentialHelper,
                new FileVaultRecoveryKeyDecryptor(credentialValidator, loggingService),
                new ConfigurationProfileSigner(credentialHelper, aesEncryptionService, loggingService),
                new EnrollmentProfileValidator(platformSettings, loggingService), platformSettings,
                aesEncryptionService, JsonMapper.builder().build(), Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    private AppleConnection aConnection() {
        return AppleConnection.builder()
                .id(connectionId)
                .organizationId(organizationId)
                .abmCertificate("abm-public-certificate")
                .abmKeyEncrypted("plain-text-that-must-never-be-printed")
                .deviceCaNotAfter(Instant.parse("2046-12-20T09:30:00Z"))
                .build();
    }

    @Nested
    @DisplayName("listConnections")
    class ListConnections {

        @Test
        @DisplayName("The organization's one connection is listed")
        void connectionOfTheOrganization_isListed() {
            // Arrange: the organization has its connection.
            when(appleConnectionRepository.findByOrganizationId(organizationId))
                    .thenReturn(Optional.of(aConnection()));

            // Act: the connections are listed.
            List<AppleConnectionResponse> responses = service.listConnections(organizationId);

            // Assert: exactly the one connection.
            assertThat(responses).extracting(AppleConnectionResponse::id).containsExactly(connectionId);
        }

        @Test
        @DisplayName("An organization without a connection lists nothing")
        void noConnection_listsNothing() {
            // Arrange: the organization has no connection.
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act: the connections are listed.
            List<AppleConnectionResponse> responses = service.listConnections(organizationId);

            // Assert: the list is empty.
            assertThat(responses).isEmpty();
        }
    }

    @Nested
    @DisplayName("getConnection")
    class GetConnection {

        @Test
        @DisplayName("The organization's connection is answered")
        void connectionOfTheOrganization_isAnswered() {
            // Arrange: the organization has the connection.
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.of(aConnection()));

            // Act: the connection is read.
            AppleConnectionResponse response = service.getConnection(organizationId, connectionId);

            // Assert: it is the connection.
            assertThat(response.id()).isEqualTo(connectionId);
            assertThat(response.deviceCaNotAfter()).isEqualTo(Instant.parse("2046-12-20T09:30:00Z"));
        }

        @Test
        @DisplayName("A connection of another organization is refused as not found")
        void connectionOfAnotherOrganization_isNotFound() {
            // Arrange: the organization has no connection with the id.
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the read answers APL_NOT_001.
            assertThatThrownBy(() -> service.getConnection(organizationId, connectionId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("getAbmCertificate")
    class GetAbmCertificate {

        @Test
        @DisplayName("The public Apple Business certificate is answered, never its key")
        void connectionOfTheOrganization_answersPublicCertificate() {
            // Arrange: the organization has the connection.
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.of(aConnection()));

            // Act: the certificate is read.
            String certificate = service.getAbmCertificate(organizationId, connectionId);

            // Assert: it is the public certificate.
            assertThat(certificate).isEqualTo("abm-public-certificate");
        }

        @Test
        @DisplayName("The certificate of another organization's connection is refused as not found")
        void connectionOfAnotherOrganization_isNotFound() {
            // Arrange: the organization has no connection with the id.
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the download answers APL_NOT_001.
            assertThatThrownBy(() -> service.getAbmCertificate(organizationId, connectionId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("findDeviceConnection")
    class FindDeviceConnection {

        private AppleConnection aConnectedConnection() {
            AppleConnection connection = aConnection();
            connection.setStatus(AppleConnectionStatus.CONNECTED);
            connection.setAbmServerTokenEncrypted("encrypted-server-token");
            connection.setAbmTokenNotAfter(Instant.now().plusSeconds(86_400));
            connection.setApnsKeyEncrypted("encrypted-push-key");
            connection.setApnsCertificateNotAfter(Instant.now().plusSeconds(86_400));
            return connection;
        }

        @Test
        @DisplayName("A connected connection with unexpired Apple values is open for enrollment")
        void connectedConnection_isOpenForEnrollment() {
            // Arrange
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.of(aConnectedConnection()));

            // Act
            Optional<AppleDeviceConnection> found = service.findDeviceConnection(connectionId);

            // Assert: the organization comes from the row and enrollment is open.
            assertThat(found).contains(new AppleDeviceConnection(connectionId, organizationId, true));
        }

        @Test
        @DisplayName("A connection whose push certificate expired is found but closed for enrollment")
        void expiredPushCertificate_closesEnrollment() {
            // Arrange
            AppleConnection connection = aConnectedConnection();
            connection.setApnsCertificateNotAfter(Instant.now().minusSeconds(60));
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.of(connection));

            // Act
            Optional<AppleDeviceConnection> found = service.findDeviceConnection(connectionId);

            // Assert
            assertThat(found).contains(new AppleDeviceConnection(connectionId, organizationId, false));
        }

        @Test
        @DisplayName("A PENDING connection is found but closed for enrollment")
        void pendingConnection_closesEnrollment() {
            // Arrange
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.of(aConnection()));

            // Act
            Optional<AppleDeviceConnection> found = service.findDeviceConnection(connectionId);

            // Assert
            assertThat(found).contains(new AppleDeviceConnection(connectionId, organizationId, false));
        }

        @Test
        @DisplayName("An unknown connection is not found")
        void unknownConnection_isNotFound() {
            // Arrange
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.empty());

            // Act
            Optional<AppleDeviceConnection> found = service.findDeviceConnection(connectionId);

            // Assert
            assertThat(found).isEmpty();
        }
    }

    @Nested
    @DisplayName("listConnectionIds")
    class ListConnectionIds {

        @Test
        @DisplayName("Every organization's connection is listed by ID, in the order the store gives")
        void connectionsOfAllOrganizations_areListed() {
            // Arrange: two organizations each have a connection.
            UUID otherConnectionId = UUID.randomUUID();
            when(appleConnectionRepository.findAllIds()).thenReturn(List.of(connectionId, otherConnectionId));

            // Act: the IDs are listed for the daily check.
            List<UUID> connectionIds = service.listConnectionIds();

            // Assert: both IDs, unchanged.
            assertThat(connectionIds).containsExactly(connectionId, otherConnectionId);
        }
    }

    @Nested
    @DisplayName("signProfile")
    class SignProfile {

        private static final String STORED_SIGNER_KEY = "stored-signer-key-that-must-never-be-printed";

        @Test
        @DisplayName("A profile is signed by the organization's connection's profile signer")
        void profile_isSignedByTheConnectionSigner() throws Exception {
            // Arrange: the connection holds a profile signer, its key stored encrypted.
            Credential signer = AppleCredentialTestData.rsa("Ulak Profile Signing", Instant.now().plus(365,
                    ChronoUnit.DAYS));
            AppleConnection connection = aConnection();
            connection.setProfileSigningCertificate(signer.certificatePem());
            connection.setProfileSigningKeyEncrypted(STORED_SIGNER_KEY);
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(connection));
            when(aesEncryptionService.decrypt(STORED_SIGNER_KEY)).thenReturn(signer.pkcs8KeyPem());
            byte[] profile = "<plist>profile</plist>".getBytes(StandardCharsets.UTF_8);

            // Act
            byte[] signedProfile = service.signProfile(organizationId, profile);

            // Assert: the signature encapsulates the profile and names the signer's certificate.
            CMSSignedData signedData = new CMSSignedData(signedProfile);
            assertThat((byte[]) signedData.getSignedContent().getContent()).isEqualTo(profile);
            SignerInformation signerInfo = signedData.getSignerInfos().getSigners().iterator().next();
            assertThat(signerInfo.getSID().getSerialNumber()).isEqualTo(signer.certificate().getSerialNumber());
        }

        @Test
        @DisplayName("An organization without a connection answers 404 and no key is decrypted")
        void organizationWithoutConnection_answersNotFound() {
            // Arrange: no connection.
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.signProfile(organizationId, new byte[] {1}))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND.getCode());
            verifyNoInteractions(aesEncryptionService);
        }
    }

    @Nested
    @DisplayName("openFileVaultRecoveryKey")
    class OpenFileVaultRecoveryKey {

        private static final String RECOVERY_KEY = "plain-recovery-key-that-must-never-be-printed";
        private static final String STORED_ESCROW_KEY = "stored-escrow-key-that-must-never-be-printed";

        @Test
        @DisplayName("A key escrowed to the organization's escrow certificate is opened with its stored pair")
        void escrowedKey_isOpenedWithTheStoredPair() {
            // Arrange: the connection holds an escrow pair, its key stored encrypted, and the Mac sent its key.
            Credential escrow = AppleCredentialTestData.rsa("Ulak FileVault Escrow", Instant.now().plus(3650,
                    ChronoUnit.DAYS));
            AppleConnection connection = aConnection();
            connection.setFilevaultEscrowCertificate(escrow.certificatePem());
            connection.setFilevaultEscrowKeyEncrypted(STORED_ESCROW_KEY);
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(connection));
            when(aesEncryptionService.decrypt(STORED_ESCROW_KEY)).thenReturn(escrow.pkcs8KeyPem());
            String recoveryKeyCms = Base64.getEncoder().encodeToString(AbmTestData.envelope(
                    RECOVERY_KEY.getBytes(StandardCharsets.UTF_8), escrow.certificate()));

            // Act
            String recoveryKey = service.openFileVaultRecoveryKey(organizationId, recoveryKeyCms);

            // Assert
            assertThat(recoveryKey).isEqualTo(RECOVERY_KEY);
        }

        @Test
        @DisplayName("An organization without a connection answers 404")
        void organizationWithoutConnection_answersNotFound() {
            // Arrange: no connection.
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.openFileVaultRecoveryKey(organizationId, "cms"))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("canOpenFileVaultRecoveryKey")
    class CanOpenFileVaultRecoveryKey {

        private static final String RECOVERY_KEY = "plain-recovery-key-that-must-never-be-printed";
        private static final String STORED_ESCROW_KEY = "stored-escrow-key-that-must-never-be-printed";

        private final Credential escrow = AppleCredentialTestData.rsa("Ulak FileVault Escrow",
                Instant.now().plus(3650, ChronoUnit.DAYS));

        private void aConnectionWithTheEscrowPair() {
            AppleConnection connection = aConnection();
            connection.setFilevaultEscrowCertificate(escrow.certificatePem());
            connection.setFilevaultEscrowKeyEncrypted(STORED_ESCROW_KEY);
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(connection));
            when(aesEncryptionService.decrypt(STORED_ESCROW_KEY)).thenReturn(escrow.pkcs8KeyPem());
        }

        @Test
        @DisplayName("A key escrowed to the organization's escrow certificate opens")
        void keyForTheEscrowCertificate_opens() {
            // Arrange: the Mac reported a key encrypted to the organization's escrow certificate.
            aConnectionWithTheEscrowPair();
            String recoveryKeyCms = Base64.getEncoder().encodeToString(AbmTestData.envelope(
                    RECOVERY_KEY.getBytes(StandardCharsets.UTF_8), escrow.certificate()));

            // Act
            boolean opens = service.canOpenFileVaultRecoveryKey(organizationId, recoveryKeyCms);

            // Assert
            assertThat(opens).isTrue();
        }

        @Test
        @DisplayName("A key escrowed to another server's certificate does not open")
        void keyForAnotherCertificate_doesNotOpen() {
            // Arrange: the Mac reported a key encrypted to a certificate the organization does not hold.
            aConnectionWithTheEscrowPair();
            Credential otherEscrow = AppleCredentialTestData.rsa("Other Escrow", Instant.now().plus(3650,
                    ChronoUnit.DAYS));
            String recoveryKeyCms = Base64.getEncoder().encodeToString(AbmTestData.envelope(
                    RECOVERY_KEY.getBytes(StandardCharsets.UTF_8), otherEscrow.certificate()));

            // Act
            boolean opens = service.canOpenFileVaultRecoveryKey(organizationId, recoveryKeyCms);

            // Assert
            assertThat(opens).isFalse();
        }

        @Test
        @DisplayName("An organization without a connection answers 404")
        void organizationWithoutConnection_answersNotFound() {
            // Arrange: no connection.
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.canOpenFileVaultRecoveryKey(organizationId, "cms"))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("getFileVaultEscrowCertificate")
    class GetFileVaultEscrowCertificate {

        @Test
        @DisplayName("The organization's escrow certificate is returned as DER, the form a command carries")
        void storedCertificate_isReturnedAsDer() throws Exception {
            // Arrange: the connection holds an escrow certificate as PEM.
            Credential escrow = AppleCredentialTestData.rsa("Ulak FileVault Escrow", Instant.now().plus(3650,
                    ChronoUnit.DAYS));
            AppleConnection connection = aConnection();
            connection.setFilevaultEscrowCertificate(escrow.certificatePem());
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(connection));

            // Act: ask for the certificate.
            byte[] escrowCertificate = service.getFileVaultEscrowCertificate(organizationId);

            // Assert: the bytes are the certificate's own DER.
            assertThat(escrowCertificate).isEqualTo(escrow.certificate().getEncoded());
        }

        @Test
        @DisplayName("An organization without a connection answers 404")
        void organizationWithoutConnection_answersNotFound() {
            // Arrange: no connection.
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the request is refused as missing.
            assertThatThrownBy(() -> service.getFileVaultEscrowCertificate(organizationId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("listAbmSyncConnectionIds")
    class ListAbmSyncConnectionIds {

        @Test
        @DisplayName("The connections with a token unexpired now are listed")
        void unexpiredTokens_areListed() {
            // Arrange: the store lists one connection for the current time.
            when(appleConnectionRepository.findAbmSyncableIds(NOW)).thenReturn(List.of(connectionId));

            // Act: list them.
            List<UUID> connectionIds = service.listAbmSyncConnectionIds();

            // Assert: the store's answer.
            assertThat(connectionIds).containsExactly(connectionId);
        }
    }

    @Nested
    @DisplayName("getAbmSyncState")
    class GetAbmSyncState {

        @Test
        @DisplayName("The state carries the connection's organization, position, profile and decrypted token")
        void storedConnection_givesItsState() {
            // Arrange: a connection with a stored token mid-way through its first read.
            AppleConnection connection = aConnection();
            connection.setAbmServerTokenEncrypted("encrypted-token");
            connection.setAbmDeviceCursor("cursor-1");
            connection.setAbmProfileUuid("profile-1");
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.of(connection));
            when(aesEncryptionService.decrypt("encrypted-token")).thenReturn("{\"consumer_key\":\"ck\","
                    + "\"consumer_secret\":\"cs\",\"access_token\":\"at\",\"access_secret\":\"as\","
                    + "\"access_token_expiry\":\"2027-12-20T12:00:00Z\"}");

            // Act: read the state.
            AbmSyncState state = service.getAbmSyncState(connectionId);

            // Assert: every value, and a text form without the token or the cursor.
            assertThat(state.organizationId()).isEqualTo(organizationId);
            assertThat(state.deviceCursor()).isEqualTo("cursor-1");
            assertThat(state.devicesFetched()).isFalse();
            assertThat(state.profileUuid()).isEqualTo("profile-1");
            assertThat(state.serverToken().accessToken()).isEqualTo("at");
            assertThat(state.toString()).doesNotContain("cursor-1").doesNotContain("at\"");
        }

        @Test
        @DisplayName("A stored token that no longer reads is a server fault")
        void unreadableToken_isInternalError() {
            // Arrange: the decrypted value is not the token's JSON.
            AppleConnection connection = aConnection();
            connection.setAbmServerTokenEncrypted("encrypted-token");
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.of(connection));
            when(aesEncryptionService.decrypt("encrypted-token")).thenReturn("not json");

            // Act and Assert: APL_INT_001.
            assertThatThrownBy(() -> service.getAbmSyncState(connectionId))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_INT_001");
        }

        @Test
        @DisplayName("A connection deleted meanwhile is not found")
        void deletedConnection_isNotFound() {
            // Arrange: the connection is gone.
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.empty());

            // Act and Assert: APL_NOT_001.
            assertThatThrownBy(() -> service.getAbmSyncState(connectionId)).isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("buildAbmEnrollmentProfile")
    class BuildAbmEnrollmentProfile {

        @Test
        @DisplayName("The profile enrolls at the connection's URL, supervised, mandatory and not removable")
        void connectedConnection_getsTheProfile() {
            // Arrange: the connection has its push topic.
            AppleConnection connection = aConnection();
            connection.setApnsTopic("com.apple.mgmt.External.test");
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.of(connection));

            // Act: build the profile for one Mac.
            AbmProfileRequest profile = service.buildAbmEnrollmentProfile(connectionId, List.of("C02A"));

            // Assert: the settings Setup Assistant needs.
            assertThat(profile.url()).isEqualTo(ORIGIN + "/ulak/mdm/" + connectionId + "/enroll");
            assertThat(profile.isSupervised()).isTrue();
            assertThat(profile.isMandatory()).isTrue();
            assertThat(profile.isMdmRemovable()).isFalse();
            assertThat(profile.awaitDeviceConfigured()).isTrue();
            assertThat(profile.devices()).containsExactly("C02A");
        }

        @Test
        @DisplayName("A connection without a push topic gets no profile")
        void noPushTopic_isRefused() {
            // Arrange: no push certificate uploaded yet.
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.of(aConnection()));

            // Act and Assert: the topic is missing.
            assertThatThrownBy(() -> service.buildAbmEnrollmentProfile(connectionId, List.of("C02A")))
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.STA_APPLE_APNS_TOPIC_MISSING.getCode());
        }

        @Test
        @DisplayName("Without the public device origin no profile is built")
        void noOrigin_isRefused() {
            // Arrange: the platform has no device origin.
            AppleConnection connection = aConnection();
            connection.setApnsTopic("com.apple.mgmt.External.test");
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.of(connection));
            AppleConnectionValidator validator = new AppleConnectionValidator(appleConnectionRepository,
                    deviceEnrollmentQueryService, new ApplePlatformSettings(null, null, null), loggingService);
            AppleConnectionQueryServiceImpl withoutOrigin = buildService(validator,
                    new ApplePlatformSettings(null, null, null));

            // Act and Assert: the origin is missing.
            assertThatThrownBy(() -> withoutOrigin.buildAbmEnrollmentProfile(connectionId, List.of("C02A")))
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.STA_APPLE_ACME_NOT_CONFIGURED.getCode());
        }
    }

    @Nested
    @DisplayName("findMdmConnection")
    class FindMdmConnection {

        @Test
        @DisplayName("A device path's connection is found by its id alone, with its organization and device CA")
        void knownConnection_answersOrganizationAndDeviceCa() {
            // Arrange: the connection exists with a device CA and a push topic.
            AppleCredentialTestData.Credential deviceCa =
                    AppleCredentialTestData.ecP384("Ulak Device CA", Instant.parse("2046-12-20T09:30:00Z"));
            AppleConnection connection = aConnection();
            connection.setDeviceCaCertificate(deviceCa.certificatePem());
            connection.setApnsTopic("com.apple.mgmt.External.test");
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.of(connection));

            // Act: the device path's connection is resolved.
            Optional<AppleMdmConnection> found = service.findMdmConnection(connectionId);

            // Assert: it carries the organization, the CA and the topic.
            assertThat(found).contains(new AppleMdmConnection(connectionId, organizationId, deviceCa.certificate(),
                    "com.apple.mgmt.External.test"));
        }

        @Test
        @DisplayName("An unknown connection id answers nothing")
        void unknownConnection_answersEmpty() {
            // Arrange: no connection has the id.
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.empty());

            // Act: the device path's connection is resolved.
            Optional<AppleMdmConnection> found = service.findMdmConnection(connectionId);

            // Assert: nothing is found.
            assertThat(found).isEmpty();
        }
    }
}
