package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.helper.ApnsCsrSigner;
import com.korur.oba.connect.apple.helper.AppleConnectionKeyGenerator;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.mapper.AppleConnectionMapper;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.connect.apple.validator.AppleConnectionValidator;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.audit.dto.request.AuditLogRequest;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

/**
 * Purpose:
 * Pins the admin's writes of an organization's Apple connection: the keys are generated inside the
 * create, a second connection and a connection with enrolled Macs are refused, a push request keeps its
 * key pending beside the active one, only a matching push certificate moves it to active, and each write
 * records exactly one audit row in its own transaction.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing an Apple connection")
class AppleConnectionServiceImplUnitTest {

    private static final String ORGANIZATION_NAME = "Korur B.V.";
    private static final Instant NOW = Instant.parse("2026-12-20T09:30:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String TOPIC = "com.apple.mgmt.External.0f3c";
    // Stand-ins for AES output: the mocked encryption marks a value instead of encrypting it.
    private static final String ENCRYPTED_PREFIX = "encrypted:";
    private static final String ACTIVE_KEY_ENCRYPTED = "encrypted:active-push-key";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleConnectionRepository appleConnectionRepository;

    @Mock
    private AppleConnectionValidator appleConnectionValidator;

    @Mock
    private AppleConnectionKeyGenerator appleConnectionKeyGenerator;

    @Mock
    private OrganizationQueryService organizationQueryService;

    @Mock
    private AuditService auditService;

    @Mock
    private AuditLogMapper auditLogMapper;

    @Mock
    private LoggingService loggingService;

    @Mock
    private ApnsCsrSigner apnsCsrSigner;

    @Mock
    private AESEncryptionService aesEncryptionService;

    private AppleCredentialHelper appleCredentialHelper;
    private User actor;
    private AppleConnectionServiceImpl service;

    @BeforeEach
    void setUp() {
        actor = User.builder().build();
        actor.setId(UUID.randomUUID());
        appleCredentialHelper = new AppleCredentialHelper(new AppleCredentialValidator(loggingService),
                loggingService);
        service = new AppleConnectionServiceImpl(appleConnectionRepository, new AppleConnectionMapper(),
                appleConnectionValidator, appleConnectionKeyGenerator, apnsCsrSigner, appleCredentialHelper,
                aesEncryptionService, CLOCK, organizationQueryService, auditService, auditLogMapper,
                loggingService);
    }

    // A stored connection of the organization, as create left it.
    private AppleConnection aStoredConnection() {
        return AppleConnection.builder()
                .id(connectionId)
                .organizationId(organizationId)
                .deviceCaNotAfter(Instant.parse("2046-12-20T09:30:00Z"))
                .profileSigningNotAfter(Instant.parse("2031-12-20T09:30:00Z"))
                .filevaultEscrowNotAfter(Instant.parse("2046-12-20T09:30:00Z"))
                .abmNotAfter(Instant.parse("2031-12-20T09:30:00Z"))
                .build();
    }

    // A stand-in for the request the audit mapper builds.
    private static AuditLogRequest anAuditRequest() {
        return new AuditLogRequest(UUID.randomUUID(), UUID.randomUUID(), "ACTION", "AppleConnection",
                UUID.randomUUID(), null, null);
    }

    @Nested
    @DisplayName("createConnection")
    class CreateConnection {

        @Test
        @DisplayName("A new connection is created PENDING with its keys, its creator and one audit row")
        void noConnectionYet_createsPendingConnectionWithAudit() {
            // Arrange: the organization has no connection; the store returns what it is given, with an id.
            when(organizationQueryService.getOrganizationEntityById(organizationId))
                    .thenReturn(Organization.builder().name(ORGANIZATION_NAME).build());
            when(appleConnectionRepository.saveAndFlush(any(AppleConnection.class))).thenAnswer(invocation -> {
                AppleConnection saved = invocation.getArgument(0);
                saved.setId(connectionId);
                return saved;
            });
            AuditLogRequest auditRequest = anAuditRequest();
            when(auditLogMapper.toRequest(eq(organizationId), eq(actor.getId()), eq("APPLE_CONNECTION_CREATED"),
                    eq("AppleConnection"), eq(connectionId), isNull(), anyMap())).thenReturn(auditRequest);

            // Act: the admin creates the connection.
            AppleConnectionResponse response = service.createConnection(actor, organizationId);

            // Assert: the keys were generated for the organization's connection, under its name.
            ArgumentCaptor<AppleConnection> generated = ArgumentCaptor.forClass(AppleConnection.class);
            verify(appleConnectionKeyGenerator).generateKeys(generated.capture(), eq(ORGANIZATION_NAME));
            assertThat(generated.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(generated.getValue().getCreatedById()).isEqualTo(actor.getId());
            // Assert: the response is the new PENDING connection.
            assertThat(response.id()).isEqualTo(connectionId);
            assertThat(response.status()).isEqualTo(AppleConnectionStatus.PENDING);
            // Assert: one audit row in the create's transaction.
            verify(auditService).logInCurrentTransaction(auditRequest);
            verify(auditService, never()).log(any());
        }

        @Test
        @DisplayName("The keys are generated after the one-connection check and before the row is written")
        void keysGenerated_betweenCheckAndSave() {
            // Arrange: the organization has no connection.
            when(organizationQueryService.getOrganizationEntityById(organizationId))
                    .thenReturn(Organization.builder().name(ORGANIZATION_NAME).build());
            when(appleConnectionRepository.saveAndFlush(any(AppleConnection.class))).thenAnswer(invocation -> {
                AppleConnection saved = invocation.getArgument(0);
                saved.setId(connectionId);
                return saved;
            });

            // Act: the admin creates the connection.
            service.createConnection(actor, organizationId);

            // Assert: check, generate, save, in that order.
            InOrder order = inOrder(appleConnectionValidator, appleConnectionKeyGenerator, appleConnectionRepository);
            order.verify(appleConnectionValidator).ensureNoConnectionYet(organizationId);
            order.verify(appleConnectionKeyGenerator).generateKeys(any(AppleConnection.class), eq(ORGANIZATION_NAME));
            order.verify(appleConnectionRepository).saveAndFlush(any(AppleConnection.class));
        }

        @Test
        @DisplayName("A second connection is refused before any key is generated")
        void existingConnection_isRefusedWithoutKeys() {
            // Arrange: the organization already has its connection.
            doThrow(new ConflictException(ExceptionDomainAppleError.STA_APPLE_CONNECTION_EXISTS))
                    .when(appleConnectionValidator).ensureNoConnectionYet(organizationId);

            // Act and Assert: the create answers APL_STA_001.
            assertThatThrownBy(() -> service.createConnection(actor, organizationId))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.STA_APPLE_CONNECTION_EXISTS.getCode());
            // Assert: no key, no row, no audit.
            verifyNoInteractions(appleConnectionKeyGenerator, appleConnectionRepository, auditService);
        }

        @Test
        @DisplayName("A concurrent create that won the race answers the same conflict and writes no audit row")
        void lostRace_answersConflict() {
            // Arrange: the unique constraint refuses the row a concurrent create already wrote.
            when(organizationQueryService.getOrganizationEntityById(organizationId))
                    .thenReturn(Organization.builder().name(ORGANIZATION_NAME).build());
            ConstraintViolationException violation = new ConstraintViolationException("duplicate",
                    new SQLException("duplicate"), "apple_connections_organization_id_uk");
            when(appleConnectionRepository.saveAndFlush(any(AppleConnection.class)))
                    .thenThrow(new DataIntegrityViolationException("duplicate", violation));

            // Act and Assert: the create answers APL_STA_001.
            assertThatThrownBy(() -> service.createConnection(actor, organizationId))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.STA_APPLE_CONNECTION_EXISTS.getCode());
            // Assert: no audit row.
            verifyNoInteractions(auditService);
        }

        @Test
        @DisplayName("Another integrity failure goes up as it is")
        void otherIntegrityFailure_isRethrown() {
            // Arrange: the store refuses the row for another constraint.
            when(organizationQueryService.getOrganizationEntityById(organizationId))
                    .thenReturn(Organization.builder().name(ORGANIZATION_NAME).build());
            ConstraintViolationException violation = new ConstraintViolationException("fk",
                    new SQLException("fk"), "apple_connections_organization_id_fk");
            DataIntegrityViolationException failure = new DataIntegrityViolationException("fk", violation);
            when(appleConnectionRepository.saveAndFlush(any(AppleConnection.class))).thenThrow(failure);

            // Act and Assert: the same exception goes up.
            assertThatThrownBy(() -> service.createConnection(actor, organizationId)).isSameAs(failure);
        }
    }

    @Nested
    @DisplayName("deleteConnection")
    class DeleteConnection {

        @Test
        @DisplayName("A connection without enrolled Macs is deleted with one audit row of what it held")
        void noEnrolledMac_deletesWithAudit() {
            // Arrange: the organization has the connection and no enrolled Mac.
            AppleConnection connection = aStoredConnection();
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(connection);
            AuditLogRequest auditRequest = anAuditRequest();
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<String, Object>> oldValues = ArgumentCaptor.forClass(Map.class);
            when(auditLogMapper.toRequest(eq(organizationId), eq(actor.getId()), eq("APPLE_CONNECTION_DELETED"),
                    eq("AppleConnection"), eq(connectionId), oldValues.capture(), isNull())).thenReturn(auditRequest);

            // Act: the admin deletes the connection.
            service.deleteConnection(actor, organizationId, connectionId);

            // Assert: the row is deleted after the enrollment check.
            InOrder order = inOrder(appleConnectionValidator, appleConnectionRepository);
            order.verify(appleConnectionValidator).ensureNoEnrolledMac(connection);
            order.verify(appleConnectionRepository).delete(connection);
            // Assert: one audit row in the delete's transaction, naming what was deleted.
            verify(auditService).logInCurrentTransaction(auditRequest);
            assertThat(oldValues.getValue()).containsEntry("deviceCaNotAfter", "2046-12-20T09:30:00Z");
        }

        @Test
        @DisplayName("A connection of another organization is refused as not found and nothing is deleted")
        void connectionOfAnotherOrganization_isNotFound() {
            // Arrange: the organization has no connection with the id.
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId))
                    .thenThrow(new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND));

            // Act and Assert: the delete answers APL_NOT_001.
            assertThatThrownBy(() -> service.deleteConnection(actor, organizationId, connectionId))
                    .isInstanceOf(NotFoundException.class);
            // Assert: nothing deleted, no audit.
            verifyNoInteractions(appleConnectionRepository, auditService);
        }

        @Test
        @DisplayName("A connection with an enrolled Mac is refused and nothing is deleted or audited")
        void enrolledMac_isRefused() {
            // Arrange: a Mac of the organization is still enrolled.
            AppleConnection connection = aStoredConnection();
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(connection);
            doThrow(new ConflictException(ExceptionDomainAppleError.STA_APPLE_CONNECTION_IN_USE))
                    .when(appleConnectionValidator).ensureNoEnrolledMac(connection);

            // Act and Assert: the delete answers APL_STA_002.
            assertThatThrownBy(() -> service.deleteConnection(actor, organizationId, connectionId))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.STA_APPLE_CONNECTION_IN_USE.getCode());
            // Assert: nothing deleted, no audit.
            verify(appleConnectionRepository, never()).delete(any(AppleConnection.class));
            verifyNoInteractions(auditService);
        }
    }

    // A pending push key as the request stored it, "encrypted" by the mocked encryption.
    private String storePendingKey(AppleConnection connection, KeyPair pendingKey) {
        Credential holder = new Credential(pendingKey, AppleCredentialTestData.rsa("unused",
                NOW.plus(365, ChronoUnit.DAYS)).certificate());
        String pendingKeyPem = holder.pkcs8KeyPem();
        connection.setApnsPendingKeyEncrypted(ENCRYPTED_PREFIX + pendingKeyPem);
        lenient().when(aesEncryptionService.decrypt(ENCRYPTED_PREFIX + pendingKeyPem)).thenReturn(pendingKeyPem);
        return ENCRYPTED_PREFIX + pendingKeyPem;
    }

    private static MockMultipartFile aCertificateFile(String content) {
        return new MockMultipartFile("file", "push.pem", "application/x-pem-file",
                content.getBytes(StandardCharsets.UTF_8));
    }

    @Nested
    @DisplayName("createApnsRequest")
    class CreateApnsRequest {

        @Test
        @DisplayName("The new key is stored pending and encrypted, the active key stays, and one audit row is written")
        void request_storesPendingKeyAndKeepsActiveKey() {
            // Arrange: a connected connection with a working push key.
            AppleConnection connection = aStoredConnection();
            connection.setApnsKeyEncrypted(ACTIVE_KEY_ENCRYPTED);
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            when(organizationQueryService.getOrganizationEntityById(organizationId))
                    .thenReturn(Organization.builder().name(ORGANIZATION_NAME).build());
            when(apnsCsrSigner.createSignedRequest(ORGANIZATION_NAME))
                    .thenReturn(new ApnsCsrSigner.SignedApnsRequest("new-push-key-pem", "signed-request"));
            when(aesEncryptionService.encrypt("new-push-key-pem")).thenReturn("encrypted:new-push-key-pem");
            when(appleConnectionRepository.save(connection)).thenReturn(connection);
            AuditLogRequest auditRequest = anAuditRequest();
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<String, Object>> newValues = ArgumentCaptor.forClass(Map.class);
            when(auditLogMapper.toRequest(eq(organizationId), eq(actor.getId()), eq("APPLE_APNS_REQUEST_CREATED"),
                    eq("AppleConnection"), eq(connectionId), anyMap(), newValues.capture())).thenReturn(auditRequest);

            // Act: the admin asks for a push request.
            String request = service.createApnsRequest(actor, organizationId, connectionId);

            // Assert: the request file is answered; the key is pending, the active key untouched.
            assertThat(request).isEqualTo("signed-request");
            assertThat(connection.getApnsPendingKeyEncrypted()).isEqualTo("encrypted:new-push-key-pem");
            assertThat(connection.getApnsKeyEncrypted()).isEqualTo(ACTIVE_KEY_ENCRYPTED);
            // Assert: one audit row in the request's transaction, without key material.
            verify(auditService).logInCurrentTransaction(auditRequest);
            assertThat(newValues.getValue()).containsEntry("apnsRenewalPending", true);
            assertThat(newValues.getValue().values()).doesNotContain("encrypted:new-push-key-pem", "new-push-key-pem");
        }

        @Test
        @DisplayName("Without the vendor pair the request answers APL_STA_003 and nothing is generated or stored")
        void vendorNotConfigured_isRefused() {
            // Arrange: the vendor identity is not configured.
            AppleConnection connection = aStoredConnection();
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            doThrow(new ConflictException(ExceptionDomainAppleError.STA_APPLE_MDM_VENDOR_NOT_CONFIGURED))
                    .when(appleConnectionValidator).ensureMdmVendorConfigured();

            // Act and Assert: APL_STA_003.
            assertThatThrownBy(() -> service.createApnsRequest(actor, organizationId, connectionId))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.STA_APPLE_MDM_VENDOR_NOT_CONFIGURED.getCode());
            // Assert: no key, no write, no audit.
            verifyNoInteractions(apnsCsrSigner, appleConnectionRepository, auditService);
            assertThat(connection.getApnsPendingKeyEncrypted()).isNull();
        }

        @Test
        @DisplayName("A connection of another organization answers APL_NOT_001 and nothing is generated")
        void connectionOfAnotherOrganization_isNotFound() {
            // Arrange: the organization has no connection with the id.
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenThrow(new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND));

            // Act and Assert: APL_NOT_001.
            assertThatThrownBy(() -> service.createApnsRequest(actor, organizationId, connectionId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(apnsCsrSigner, appleConnectionRepository, auditService);
        }
    }

    @Nested
    @DisplayName("uploadApnsCertificate")
    class UploadApnsCertificate {

        @Test
        @DisplayName("A matching certificate makes the pending key active, sets expiry and topic, and audits once")
        void matchingCertificate_movesPendingToActive() {
            // Arrange: a request is pending and the admin uploads its certificate.
            AppleConnection connection = aStoredConnection();
            connection.setApnsKeyEncrypted(ACTIVE_KEY_ENCRYPTED);
            KeyPair pendingKey = AppleCredentialTestData.rsaKeyPair();
            String pendingEncrypted = storePendingKey(connection, pendingKey);
            Instant notAfter = NOW.plus(365, ChronoUnit.DAYS);
            Credential push = AppleCredentialTestData.pushCertificate(pendingKey, TOPIC, notAfter);
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            when(appleConnectionRepository.save(connection)).thenReturn(connection);
            AuditLogRequest auditRequest = anAuditRequest();
            when(auditLogMapper.toRequest(eq(organizationId), eq(actor.getId()),
                    eq("APPLE_APNS_CERTIFICATE_UPLOADED"), eq("AppleConnection"), eq(connectionId), anyMap(),
                    anyMap())).thenReturn(auditRequest);

            // Act: the admin uploads the push certificate.
            AppleConnectionResponse response = service.uploadApnsCertificate(actor, organizationId, connectionId,
                    aCertificateFile(push.certificatePem()));

            // Assert: the pending key is now the active one, the pending slot is empty.
            assertThat(connection.getApnsKeyEncrypted()).isEqualTo(pendingEncrypted);
            assertThat(connection.getApnsPendingKeyEncrypted()).isNull();
            assertThat(appleCredentialHelper.readCertificate(AppleCredentialSource.STORED, "stored",
                    connection.getApnsCertificate())).isEqualTo(push.certificate());
            assertThat(connection.getApnsCertificateNotAfter()).isEqualTo(notAfter.truncatedTo(ChronoUnit.SECONDS));
            assertThat(connection.getApnsTopic()).isEqualTo(TOPIC);
            assertThat(response.apnsTopic()).isEqualTo(TOPIC);
            assertThat(response.apnsRenewalPending()).isFalse();
            // Assert: the topic was checked, one audit row written.
            verify(appleConnectionValidator).ensureApnsTopic(TOPIC);
            verify(appleConnectionValidator).ensureApnsTopicUnchanged(connection, TOPIC);
            verify(auditService).logInCurrentTransaction(auditRequest);
        }

        @Test
        @DisplayName("Only the certificate is stored, never anything else the uploaded file held")
        void uploadWithExtraBlocks_storesCertificateAlone() {
            // Arrange: the admin uploads the certificate followed by its key.
            AppleConnection connection = aStoredConnection();
            KeyPair pendingKey = AppleCredentialTestData.rsaKeyPair();
            storePendingKey(connection, pendingKey);
            Credential push = AppleCredentialTestData.pushCertificate(pendingKey, TOPIC, NOW.plus(365, ChronoUnit.DAYS));
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            when(appleConnectionRepository.save(connection)).thenReturn(connection);

            // Act: the file holds the certificate and the key.
            service.uploadApnsCertificate(actor, organizationId, connectionId,
                    aCertificateFile(push.certificatePem() + push.pkcs8KeyPem()));

            // Assert: the stored certificate holds no key.
            assertThat(connection.getApnsCertificate()).doesNotContain("PRIVATE KEY")
                    .doesNotContain(AppleCredentialTestData.pemBody(push.pkcs8KeyPem()));
        }

        @Test
        @DisplayName("With an unexpired Apple Business token the connection becomes CONNECTED and its error clears")
        void abmTokenPresent_marksConnected() {
            // Arrange: a FAILING connection with a valid token; a request is pending.
            AppleConnection connection = aStoredConnection();
            connection.setStatus(AppleConnectionStatus.FAILING);
            connection.setLastError("APL_UPS_001");
            connection.setAbmServerTokenEncrypted("encrypted:token");
            connection.setAbmTokenNotAfter(NOW.plus(200, ChronoUnit.DAYS));
            KeyPair pendingKey = AppleCredentialTestData.rsaKeyPair();
            storePendingKey(connection, pendingKey);
            Credential push = AppleCredentialTestData.pushCertificate(pendingKey, TOPIC, NOW.plus(365, ChronoUnit.DAYS));
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            when(appleConnectionRepository.save(connection)).thenReturn(connection);

            // Act: the admin uploads the push certificate.
            AppleConnectionResponse response = service.uploadApnsCertificate(actor, organizationId, connectionId,
                    aCertificateFile(push.certificatePem()));

            // Assert: CONNECTED, no error.
            assertThat(response.status()).isEqualTo(AppleConnectionStatus.CONNECTED);
            assertThat(connection.getLastError()).isNull();
        }

        @Test
        @DisplayName("Without an Apple Business token the connection stays PENDING")
        void noAbmToken_staysPending() {
            // Arrange: a new connection, no token, a request pending.
            AppleConnection connection = aStoredConnection();
            KeyPair pendingKey = AppleCredentialTestData.rsaKeyPair();
            storePendingKey(connection, pendingKey);
            Credential push = AppleCredentialTestData.pushCertificate(pendingKey, TOPIC, NOW.plus(365, ChronoUnit.DAYS));
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            when(appleConnectionRepository.save(connection)).thenReturn(connection);

            // Act
            AppleConnectionResponse response = service.uploadApnsCertificate(actor, organizationId, connectionId,
                    aCertificateFile(push.certificatePem()));

            // Assert
            assertThat(response.status()).isEqualTo(AppleConnectionStatus.PENDING);
        }

        @Test
        @DisplayName("With an expired Apple Business token a FAILING connection stays FAILING")
        void expiredAbmToken_staysFailing() {
            // Arrange: the token expired yesterday.
            AppleConnection connection = aStoredConnection();
            connection.setStatus(AppleConnectionStatus.FAILING);
            connection.setAbmServerTokenEncrypted("encrypted:token");
            connection.setAbmTokenNotAfter(NOW.minus(1, ChronoUnit.DAYS));
            KeyPair pendingKey = AppleCredentialTestData.rsaKeyPair();
            storePendingKey(connection, pendingKey);
            Credential push = AppleCredentialTestData.pushCertificate(pendingKey, TOPIC, NOW.plus(365, ChronoUnit.DAYS));
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            when(appleConnectionRepository.save(connection)).thenReturn(connection);

            // Act
            AppleConnectionResponse response = service.uploadApnsCertificate(actor, organizationId, connectionId,
                    aCertificateFile(push.certificatePem()));

            // Assert
            assertThat(response.status()).isEqualTo(AppleConnectionStatus.FAILING);
        }

        @Test
        @DisplayName("A certificate of another key answers APL_API_004 and the pending and active keys stay")
        void certificateOfAnotherKey_isRefusedAndNothingChanges() {
            // Arrange: the certificate belongs to a key that is not the pending one.
            AppleConnection connection = aStoredConnection();
            connection.setApnsKeyEncrypted(ACTIVE_KEY_ENCRYPTED);
            String pendingEncrypted = storePendingKey(connection, AppleCredentialTestData.rsaKeyPair());
            Credential push = AppleCredentialTestData.pushCertificate(AppleCredentialTestData.rsaKeyPair(), TOPIC,
                    NOW.plus(365, ChronoUnit.DAYS));
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);

            // Act and Assert: APL_API_004.
            assertThatThrownBy(() -> service.uploadApnsCertificate(actor, organizationId, connectionId,
                    aCertificateFile(push.certificatePem())))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.API_APPLE_KEY_CERTIFICATE_MISMATCH.getCode());
            // Assert: nothing replaced, nothing written.
            assertThat(connection.getApnsKeyEncrypted()).isEqualTo(ACTIVE_KEY_ENCRYPTED);
            assertThat(connection.getApnsPendingKeyEncrypted()).isEqualTo(pendingEncrypted);
            assertThat(connection.getApnsCertificate()).isNull();
            verifyNoInteractions(appleConnectionRepository, auditService);
        }

        @Test
        @DisplayName("An unreadable file answers APL_API_002 and nothing changes")
        void unreadableFile_isRefused() {
            // Arrange: a request is pending; the file is no certificate.
            AppleConnection connection = aStoredConnection();
            String pendingEncrypted = storePendingKey(connection, AppleCredentialTestData.rsaKeyPair());
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);

            // Act and Assert: APL_API_002.
            assertThatThrownBy(() -> service.uploadApnsCertificate(actor, organizationId, connectionId,
                    aCertificateFile("plain-text-that-must-never-be-printed")))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.API_APPLE_CERTIFICATE_UNREADABLE.getCode());
            assertThat(connection.getApnsPendingKeyEncrypted()).isEqualTo(pendingEncrypted);
            verifyNoInteractions(appleConnectionRepository, auditService);
        }

        @Test
        @DisplayName("A certificate of another topic answers APL_API_006 and nothing changes")
        void otherTopic_isRefusedAndNothingChanges() {
            // Arrange: the connection has its topic; the certificate names another one.
            AppleConnection connection = aStoredConnection();
            connection.setApnsTopic(TOPIC);
            connection.setApnsKeyEncrypted(ACTIVE_KEY_ENCRYPTED);
            KeyPair pendingKey = AppleCredentialTestData.rsaKeyPair();
            String pendingEncrypted = storePendingKey(connection, pendingKey);
            Credential push = AppleCredentialTestData.pushCertificate(pendingKey, "com.apple.mgmt.External.other",
                    NOW.plus(365, ChronoUnit.DAYS));
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            doThrow(new BadRequestException(ExceptionDomainAppleError.API_APPLE_APNS_TOPIC_CHANGED))
                    .when(appleConnectionValidator).ensureApnsTopicUnchanged(connection, "com.apple.mgmt.External.other");

            // Act and Assert: APL_API_006.
            assertThatThrownBy(() -> service.uploadApnsCertificate(actor, organizationId, connectionId,
                    aCertificateFile(push.certificatePem())))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.API_APPLE_APNS_TOPIC_CHANGED.getCode());
            // Assert: nothing replaced.
            assertThat(connection.getApnsTopic()).isEqualTo(TOPIC);
            assertThat(connection.getApnsKeyEncrypted()).isEqualTo(ACTIVE_KEY_ENCRYPTED);
            assertThat(connection.getApnsPendingKeyEncrypted()).isEqualTo(pendingEncrypted);
            verifyNoInteractions(appleConnectionRepository, auditService);
        }

        @Test
        @DisplayName("With no request pending the upload answers APL_STA_004 before the file is read")
        void noPendingRequest_isRefused() {
            // Arrange: no request waits.
            AppleConnection connection = aStoredConnection();
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            doThrow(new ConflictException(ExceptionDomainAppleError.STA_APPLE_APNS_REQUEST_MISSING))
                    .when(appleConnectionValidator).ensureApnsRequestPending(connection);

            // Act and Assert: APL_STA_004.
            assertThatThrownBy(() -> service.uploadApnsCertificate(actor, organizationId, connectionId,
                    aCertificateFile("plain-text-that-must-never-be-printed")))
                    .isInstanceOf(ConflictException.class);
            verifyNoInteractions(aesEncryptionService, appleConnectionRepository, auditService);
        }
    }
}
