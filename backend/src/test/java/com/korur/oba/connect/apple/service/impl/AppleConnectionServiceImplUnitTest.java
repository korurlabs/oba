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
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.abm.AbmTestData;
import com.korur.oba.connect.apple.abm.client.AbmClient;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;
import com.korur.oba.connect.apple.abm.dto.AbmSession;
import com.korur.oba.connect.apple.abm.helper.AbmServerTokenDecryptor;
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
import com.korur.oba.connect.apple.helper.AppleEnrollmentHelper;
import com.korur.oba.connect.apple.mapper.AppleConnectionMapper;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.connect.apple.validator.AppleConnectionValidator;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.audit.dto.request.AuditLogRequest;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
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
 * @updated 2026-12-22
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

    @Mock
    private AbmClient abmClient;

    @Mock
    private PlatformTransactionManager transactionManager;

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private AppleCredentialHelper appleCredentialHelper;
    private User actor;
    private AppleConnectionServiceImpl service;

    @BeforeEach
    void setUp() {
        actor = User.builder().build();
        actor.setId(UUID.randomUUID());
        AppleCredentialValidator appleCredentialValidator = new AppleCredentialValidator(loggingService);
        appleCredentialHelper = new AppleCredentialHelper(appleCredentialValidator, loggingService);
        // The real decryptor, so the upload is tested with tokens built the way Apple Business builds them.
        AbmServerTokenDecryptor abmServerTokenDecryptor = new AbmServerTokenDecryptor(appleCredentialValidator,
                objectMapper, loggingService);
        service = new AppleConnectionServiceImpl(appleConnectionRepository,
                new AppleConnectionMapper(appleCredentialHelper, new AppleEnrollmentHelper(loggingService),
                        CLOCK),
                appleConnectionValidator, appleConnectionKeyGenerator, apnsCsrSigner, appleCredentialHelper,
                abmServerTokenDecryptor, abmClient, aesEncryptionService, objectMapper,
                new TransactionTemplate(transactionManager), CLOCK, organizationQueryService, auditService,
                auditLogMapper, loggingService);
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
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId)).thenReturn(connection);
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
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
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
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId)).thenReturn(connection);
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

    // ── ABM server token ────────────────────────────────────────────────────

    // The connection's ABM pair, generated once: the key is stored encrypted, the certificate as PEM.
    private static final Credential ABM = AppleCredentialTestData.rsa("Ulak Apple Business Token",
            NOW.plus(1825, ChronoUnit.DAYS));
    private static final Credential OTHER_ABM = AppleCredentialTestData.rsa("Other Apple Business Token",
            NOW.plus(1825, ChronoUnit.DAYS));
    private static final String OLD_TOKEN_ENCRYPTED = "encrypted:old-token";

    // A stored connection holding its ABM pair, the mocked encryption opening its key.
    private AppleConnection aConnectionWithAbmPair() {
        AppleConnection connection = aStoredConnection();
        connection.setAbmCertificate(ABM.certificatePem());
        connection.setAbmKeyEncrypted(ENCRYPTED_PREFIX + ABM.pkcs8KeyPem());
        lenient().when(aesEncryptionService.decrypt(ENCRYPTED_PREFIX + ABM.pkcs8KeyPem())).thenReturn(ABM.pkcs8KeyPem());
        lenient().when(aesEncryptionService.encrypt(any(String.class)))
                .thenAnswer(invocation -> ENCRYPTED_PREFIX + invocation.getArgument(0));
        return connection;
    }

    // The .p7m Apple Business gives, encrypted to the certificate.
    private static MockMultipartFile aServerTokenFile(Credential recipient, String json) {
        byte[] file = AbmTestData.p7mFile(AbmTestData.envelope(AbmTestData.tokenPart(json), recipient.certificate()));
        return new MockMultipartFile("file", "smime.p7m", "application/pkcs7-mime", file);
    }

    // Apple accepts the token: a session opens and the account answers.
    private void appleAcceptsTheToken() {
        AbmSession session = new AbmSession(AbmTestData.serverToken(), AbmTestData.SESSION_VALUE);
        when(abmClient.openSession(AbmTestData.serverToken())).thenReturn(session);
        when(abmClient.fetchAccount(session)).thenReturn(null);
    }

    @Nested
    @DisplayName("uploadAbmToken")
    class UploadAbmToken {

        @Test
        @DisplayName("A token Apple accepts is stored encrypted with its expiry, and one audit row is written")
        void acceptedToken_isStoredEncryptedWithExpiry() {
            // Arrange: the connection holds an older token; Apple accepts the new one.
            AppleConnection unlocked = aConnectionWithAbmPair();
            AppleConnection locked = aConnectionWithAbmPair();
            locked.setAbmServerTokenEncrypted(OLD_TOKEN_ENCRYPTED);
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(unlocked);
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(locked);
            when(appleConnectionRepository.save(locked)).thenReturn(locked);
            appleAcceptsTheToken();
            AuditLogRequest auditRequest = anAuditRequest();
            when(auditLogMapper.toRequest(eq(organizationId), eq(actor.getId()), eq("APPLE_ABM_TOKEN_UPLOADED"),
                    eq("AppleConnection"), eq(connectionId), anyMap(), anyMap())).thenReturn(auditRequest);

            // Act: the admin uploads the .p7m.
            AppleConnectionResponse response = service.uploadAbmToken(actor, organizationId, connectionId,
                    aServerTokenFile(ABM, AbmTestData.TOKEN_JSON));

            // Assert: the locked row holds the decrypted token, encrypted, which reads back to the same token.
            assertThat(locked.getAbmServerTokenEncrypted()).startsWith(ENCRYPTED_PREFIX);
            String storedJson = locked.getAbmServerTokenEncrypted().substring(ENCRYPTED_PREFIX.length());
            assertThat(objectMapper.readValue(storedJson, AbmServerToken.class)).isEqualTo(AbmTestData.serverToken());
            // Assert: the expiry is stored for the expiry warnings and answered.
            assertThat(locked.getAbmTokenNotAfter()).isEqualTo(AbmTestData.ACCESS_TOKEN_EXPIRY);
            assertThat(response.abmTokenNotAfter()).isEqualTo(AbmTestData.ACCESS_TOKEN_EXPIRY);
            // Assert: one audit row in the store's transaction.
            verify(auditService).logInCurrentTransaction(auditRequest);
            verify(auditService, never()).log(any());
        }

        @Test
        @DisplayName("Apple is asked before the row is locked, and the row is stored only after the lock")
        void appleCall_happensBeforeTheLock() {
            // Arrange: Apple accepts the token.
            AppleConnection connection = aConnectionWithAbmPair();
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(connection);
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            when(appleConnectionRepository.save(connection)).thenReturn(connection);
            appleAcceptsTheToken();

            // Act: the admin uploads the .p7m.
            service.uploadAbmToken(actor, organizationId, connectionId, aServerTokenFile(ABM, AbmTestData.TOKEN_JSON));

            // Assert: size check, unlocked read, Apple, then lock and save, in that order.
            InOrder order = inOrder(appleConnectionValidator, abmClient, appleConnectionRepository);
            order.verify(appleConnectionValidator).ensureServerTokenUploadable(any());
            order.verify(appleConnectionValidator).ensureConnectionExists(organizationId, connectionId);
            order.verify(abmClient).openSession(AbmTestData.serverToken());
            order.verify(abmClient).fetchAccount(any(AbmSession.class));
            order.verify(appleConnectionValidator).ensureConnectionExistsForUpdate(organizationId, connectionId);
            order.verify(appleConnectionRepository).save(connection);
        }

        @Test
        @DisplayName("With an unexpired push certificate the connection becomes CONNECTED and its error clears")
        void pushCertificatePresent_marksConnected() {
            // Arrange: a FAILING connection whose push certificate is valid.
            AppleConnection connection = aConnectionWithAbmPair();
            connection.setStatus(AppleConnectionStatus.FAILING);
            connection.setLastError("APL_UPS_002");
            connection.setApnsCertificateNotAfter(NOW.plus(200, ChronoUnit.DAYS));
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(connection);
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            when(appleConnectionRepository.save(connection)).thenReturn(connection);
            appleAcceptsTheToken();

            // Act: the admin uploads the .p7m.
            AppleConnectionResponse response = service.uploadAbmToken(actor, organizationId, connectionId,
                    aServerTokenFile(ABM, AbmTestData.TOKEN_JSON));

            // Assert: CONNECTED, no error.
            assertThat(response.status()).isEqualTo(AppleConnectionStatus.CONNECTED);
            assertThat(connection.getLastError()).isNull();
        }

        @Test
        @DisplayName("Without a push certificate the connection stays PENDING")
        void noPushCertificate_staysPending() {
            // Arrange: a new connection, no push certificate yet.
            AppleConnection connection = aConnectionWithAbmPair();
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(connection);
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            when(appleConnectionRepository.save(connection)).thenReturn(connection);
            appleAcceptsTheToken();

            // Act: the admin uploads the .p7m.
            AppleConnectionResponse response = service.uploadAbmToken(actor, organizationId, connectionId,
                    aServerTokenFile(ABM, AbmTestData.TOKEN_JSON));

            // Assert: still PENDING, the token stored.
            assertThat(response.status()).isEqualTo(AppleConnectionStatus.PENDING);
            assertThat(connection.getAbmServerTokenEncrypted()).isNotNull();
        }

        @Test
        @DisplayName("A token encrypted to another MDM server's key answers APL_API_005 and replaces nothing")
        void tokenOfAnotherKey_isRefusedAndReplacesNothing() {
            // Arrange: the file was made for another connection's certificate.
            AppleConnection connection = aConnectionWithAbmPair();
            connection.setAbmServerTokenEncrypted(OLD_TOKEN_ENCRYPTED);
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(connection);

            // Act and Assert: refused as unreadable.
            assertThatThrownBy(() -> service.uploadAbmToken(actor, organizationId, connectionId,
                    aServerTokenFile(OTHER_ABM, AbmTestData.TOKEN_JSON)))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.API_APPLE_ABM_SERVER_TOKEN_UNREADABLE.getCode());
            // Assert: Apple was not asked, nothing locked, stored or audited.
            assertThat(connection.getAbmServerTokenEncrypted()).isEqualTo(OLD_TOKEN_ENCRYPTED);
            verifyNoInteractions(abmClient, appleConnectionRepository, auditService, transactionManager);
            verify(appleConnectionValidator, never()).ensureConnectionExistsForUpdate(organizationId, connectionId);
        }

        @Test
        @DisplayName("A token without its consumer secret answers APL_API_005 and replaces nothing")
        void tokenLackingField_isRefusedAndReplacesNothing() {
            // Arrange: the JSON lacks consumer_secret.
            AppleConnection connection = aConnectionWithAbmPair();
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(connection);
            String json = AbmTestData.TOKEN_JSON.replace("\"consumer_secret\"", "\"other\"");

            // Act and Assert: refused as unreadable.
            assertThatThrownBy(() -> service.uploadAbmToken(actor, organizationId, connectionId,
                    aServerTokenFile(ABM, json)))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.API_APPLE_ABM_SERVER_TOKEN_UNREADABLE.getCode());
            // Assert: nothing stored or audited.
            verifyNoInteractions(abmClient, appleConnectionRepository, auditService, transactionManager);
        }

        @Test
        @DisplayName("A token Apple refuses answers APL_UPS_002 and replaces nothing")
        void appleRefusesToken_isRefusedAndReplacesNothing() {
            // Arrange: Apple refuses the session with the token.
            AppleConnection connection = aConnectionWithAbmPair();
            connection.setAbmServerTokenEncrypted(OLD_TOKEN_ENCRYPTED);
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(connection);
            when(abmClient.openSession(AbmTestData.serverToken()))
                    .thenThrow(new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_REFUSED));

            // Act and Assert: Apple's refusal answers as it came from the client.
            assertThatThrownBy(() -> service.uploadAbmToken(actor, organizationId, connectionId,
                    aServerTokenFile(ABM, AbmTestData.TOKEN_JSON)))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ExceptionDomainAppleError.UPS_APPLE_REFUSED.getCode());
            // Assert: the old token stays, nothing locked, stored or audited.
            assertThat(connection.getAbmServerTokenEncrypted()).isEqualTo(OLD_TOKEN_ENCRYPTED);
            verifyNoInteractions(appleConnectionRepository, auditService, transactionManager);
            verify(appleConnectionValidator, never()).ensureConnectionExistsForUpdate(organizationId, connectionId);
        }

        @Test
        @DisplayName("An account call Apple refuses answers through the client and replaces nothing")
        void appleRefusesAccount_isRefusedAndReplacesNothing() {
            // Arrange: the session opens, the account call is refused.
            AppleConnection connection = aConnectionWithAbmPair();
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(connection);
            AbmSession session = new AbmSession(AbmTestData.serverToken(), AbmTestData.SESSION_VALUE);
            when(abmClient.openSession(AbmTestData.serverToken())).thenReturn(session);
            when(abmClient.fetchAccount(session))
                    .thenThrow(new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_UNREACHABLE));

            // Act and Assert: the client's error answers.
            assertThatThrownBy(() -> service.uploadAbmToken(actor, organizationId, connectionId,
                    aServerTokenFile(ABM, AbmTestData.TOKEN_JSON)))
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.UPS_APPLE_UNREACHABLE.getCode());
            // Assert: nothing stored or audited.
            verifyNoInteractions(appleConnectionRepository, auditService, transactionManager);
        }

        @Test
        @DisplayName("A connection of another organization answers 404 before the file is read")
        void otherOrganization_isNotFound() {
            // Arrange: the organization has no such connection.
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId))
                    .thenThrow(new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND));

            // Act and Assert: APL_NOT_001.
            assertThatThrownBy(() -> service.uploadAbmToken(actor, organizationId, connectionId,
                    aServerTokenFile(ABM, AbmTestData.TOKEN_JSON)))
                    .isInstanceOf(NotFoundException.class);
            // Assert: no key opened, Apple not asked, nothing stored.
            verifyNoInteractions(aesEncryptionService, abmClient, appleConnectionRepository, auditService);
        }

        @Test
        @DisplayName("A connection deleted while Apple answered answers 404 and stores nothing")
        void connectionDeletedMeanwhile_isNotFound() {
            // Arrange: the unlocked read finds the connection, the locked read no longer does.
            AppleConnection connection = aConnectionWithAbmPair();
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(connection);
            appleAcceptsTheToken();
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenThrow(new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND));

            // Act and Assert: APL_NOT_001.
            assertThatThrownBy(() -> service.uploadAbmToken(actor, organizationId, connectionId,
                    aServerTokenFile(ABM, AbmTestData.TOKEN_JSON)))
                    .isInstanceOf(NotFoundException.class);
            // Assert: nothing stored or audited.
            verifyNoInteractions(appleConnectionRepository, auditService);
        }

        @Test
        @DisplayName("A file above the limit is refused before the connection is read")
        void fileTooLarge_isRefusedFirst() {
            // Arrange: the size check refuses the file.
            MockMultipartFile file = aServerTokenFile(ABM, AbmTestData.TOKEN_JSON);
            doThrow(new ApplicationException(HttpStatus.PAYLOAD_TOO_LARGE, ExceptionApiError.FILE_TOO_LARGE,
                    Map.of("limitBytes", 65536L))).when(appleConnectionValidator).ensureServerTokenUploadable(file);

            // Act and Assert: the check's 413 answers.
            assertThatThrownBy(() -> service.uploadAbmToken(actor, organizationId, connectionId, file))
                    .isInstanceOf(ApplicationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ExceptionApiError.FILE_TOO_LARGE.getCode());
            // Assert: no connection read, no key opened.
            verify(appleConnectionValidator, never()).ensureConnectionExists(organizationId, connectionId);
            verifyNoInteractions(aesEncryptionService, abmClient);
        }

        @Test
        @DisplayName("No log line names a value of the token")
        void upload_logsNoTokenValue() {
            // Arrange: Apple accepts the token.
            AppleConnection connection = aConnectionWithAbmPair();
            when(appleConnectionValidator.ensureConnectionExists(organizationId, connectionId)).thenReturn(connection);
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            when(appleConnectionRepository.save(connection)).thenReturn(connection);
            appleAcceptsTheToken();

            // Act: the admin uploads the .p7m.
            service.uploadAbmToken(actor, organizationId, connectionId, aServerTokenFile(ABM, AbmTestData.TOKEN_JSON));

            // Assert: no argument of any log call holds a value of the token.
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(AbmTestData.CONSUMER_KEY,
                            AbmTestData.CONSUMER_SECRET, AbmTestData.ACCESS_TOKEN, AbmTestData.ACCESS_SECRET);
                }
            }
        }
    }

    @Nested
    @DisplayName("recordCheckResult")
    class RecordCheckResult {

        private static final String CHECKED_TOKEN = "encrypted:checked-token";
        private static final String PUSH_REFUSED_BY_APPLE = "APL_UPS_004";

        // A complete connection with an unexpired token and push certificate, in the given state.
        private AppleConnection aCompleteConnection(AppleConnectionStatus status, String lastError) {
            AppleConnection connection = aStoredConnection();
            connection.setAbmServerTokenEncrypted(CHECKED_TOKEN);
            connection.setAbmTokenNotAfter(NOW.plus(200, ChronoUnit.DAYS));
            connection.setApnsCertificateNotAfter(NOW.plus(200, ChronoUnit.DAYS));
            connection.setStatus(status);
            connection.setLastError(lastError);
            return connection;
        }

        private void lockedReadFinds(AppleConnection connection) {
            when(appleConnectionRepository.findByIdAndOrganizationIdForUpdate(connectionId, organizationId))
                    .thenReturn(Optional.of(connection));
            when(appleConnectionRepository.save(connection)).thenReturn(connection);
        }

        @Test
        @DisplayName("An ended push certificate sets FAILING with its own error code")
        void pushCertificateEnded_setsFailingWithItsCode() {
            // Arrange: the push certificate ended yesterday on a CONNECTED connection.
            AppleConnection connection = aCompleteConnection(AppleConnectionStatus.CONNECTED, null);
            connection.setApnsCertificateNotAfter(NOW.minus(1, ChronoUnit.DAYS));
            lockedReadFinds(connection);

            // Act: the check's result is stored, the account call succeeded.
            service.recordCheckResult(organizationId, connectionId, CHECKED_TOKEN, null);

            // Assert: FAILING with APL_STA_008, saved.
            assertThat(connection.getStatus()).isEqualTo(AppleConnectionStatus.FAILING);
            assertThat(connection.getLastError()).isEqualTo("APL_STA_008");
            verify(appleConnectionRepository).save(connection);
        }

        @Test
        @DisplayName("A refused account call of the stored token sets FAILING with Oba's error code")
        void accountCallRefused_setsFailingWithTheCode() {
            // Arrange: the connection is CONNECTED with the token the call used.
            AppleConnection connection = aCompleteConnection(AppleConnectionStatus.CONNECTED, null);
            lockedReadFinds(connection);

            // Act: Apple refused the call.
            service.recordCheckResult(organizationId, connectionId, CHECKED_TOKEN,
                    ExceptionDomainAppleError.UPS_APPLE_REFUSED.getCode());

            // Assert: FAILING with APL_UPS_002 and no new verified time.
            assertThat(connection.getStatus()).isEqualTo(AppleConnectionStatus.FAILING);
            assertThat(connection.getLastError()).isEqualTo("APL_UPS_002");
            assertThat(connection.getLastVerifiedAt()).isNull();
        }

        @Test
        @DisplayName("The refusal of a token an admin replaced meanwhile does not land on the new token")
        void tokenReplacedMeanwhile_refusalIsDropped() {
            // Arrange: an upload stored a new token after the check read the row.
            AppleConnection connection = aCompleteConnection(AppleConnectionStatus.CONNECTED, null);
            connection.setAbmServerTokenEncrypted("encrypted:new-token");
            lockedReadFinds(connection);

            // Act: the old token's call was refused.
            service.recordCheckResult(organizationId, connectionId, CHECKED_TOKEN,
                    ExceptionDomainAppleError.UPS_APPLE_REFUSED.getCode());

            // Assert: the connection stays CONNECTED without an error.
            assertThat(connection.getStatus()).isEqualTo(AppleConnectionStatus.CONNECTED);
            assertThat(connection.getLastError()).isNull();
        }

        @Test
        @DisplayName("A clean check returns a connection the check had set FAILING to CONNECTED, verified now")
        void cleanCheckAfterOwnFailure_returnsToConnected() {
            // Arrange: yesterday's check found Apple unreachable.
            AppleConnection connection = aCompleteConnection(AppleConnectionStatus.FAILING,
                    ExceptionDomainAppleError.UPS_APPLE_UNREACHABLE.getCode());
            lockedReadFinds(connection);

            // Act: today's check is clean.
            Optional<AppleConnection> stored = service.recordCheckResult(organizationId, connectionId,
                    CHECKED_TOKEN, null);

            // Assert: CONNECTED, the error cleared and the verified time now, the stored row returned.
            assertThat(stored).containsSame(connection);
            assertThat(connection.getStatus()).isEqualTo(AppleConnectionStatus.CONNECTED);
            assertThat(connection.getLastError()).isNull();
            assertThat(connection.getLastVerifiedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("An error another step stored, which the check does not test, stays")
        void failureOfAnotherStep_isKept() {
            // Arrange: a push found the push certificate refused by Apple.
            AppleConnection connection = aCompleteConnection(AppleConnectionStatus.FAILING, PUSH_REFUSED_BY_APPLE);
            lockedReadFinds(connection);

            // Act: the check is clean.
            service.recordCheckResult(organizationId, connectionId, CHECKED_TOKEN, null);

            // Assert: still FAILING with the push error.
            assertThat(connection.getStatus()).isEqualTo(AppleConnectionStatus.FAILING);
            assertThat(connection.getLastError()).isEqualTo(PUSH_REFUSED_BY_APPLE);
        }

        @Test
        @DisplayName("A connection still waiting for its token stays PENDING after a clean check")
        void pendingConnection_staysPending() {
            // Arrange: no token or push certificate yet.
            AppleConnection connection = aStoredConnection();
            lockedReadFinds(connection);

            // Act: the check is clean, no account call was made.
            service.recordCheckResult(organizationId, connectionId, null, null);

            // Assert: PENDING, never verified.
            assertThat(connection.getStatus()).isEqualTo(AppleConnectionStatus.PENDING);
            assertThat(connection.getLastVerifiedAt()).isNull();
        }

        @Test
        @DisplayName("A connection deleted meanwhile is skipped")
        void connectionDeletedMeanwhile_isSkipped() {
            // Arrange: the locked read finds nothing.
            when(appleConnectionRepository.findByIdAndOrganizationIdForUpdate(connectionId, organizationId))
                    .thenReturn(Optional.empty());

            // Act: the result is stored.
            Optional<AppleConnection> stored = service.recordCheckResult(organizationId, connectionId,
                    CHECKED_TOKEN, null);

            // Assert: nothing is saved or returned.
            assertThat(stored).isEmpty();
            verify(appleConnectionRepository, never()).save(any(AppleConnection.class));
        }
    }

    @Nested
    @DisplayName("Apple Business sync records")
    class AbmSyncRecords {

        @Test
        @DisplayName("The device list position is stored on the locked row")
        void devicePosition_isStored() {
            // Arrange: the row is locked and read again.
            AppleConnection connection = aStoredConnection();
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);

            // Act: store a completed read.
            service.recordAbmDevicePosition(organizationId, connectionId, "cursor-2", true);

            // Assert: cursor and flag saved.
            verify(appleConnectionRepository).save(connection);
            assertThat(connection.getAbmDeviceCursor()).isEqualTo("cursor-2");
            assertThat(connection.isAbmDevicesFetched()).isTrue();
        }

        @Test
        @DisplayName("A full read drops the cursor and stores when it started")
        void fullReadStart_isStored() {
            // Arrange: the row is locked and read again, with a completed read.
            AppleConnection connection = aStoredConnection();
            connection.setAbmDeviceCursor("cursor-2");
            connection.setAbmDevicesFetched(true);
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            Instant startedAt = Instant.parse("2026-12-20T10:00:00Z");

            // Act: start a full read.
            service.recordAbmFullReadStarted(organizationId, connectionId, startedAt);

            // Assert: no cursor, the read open, its start saved.
            verify(appleConnectionRepository).save(connection);
            assertThat(connection.getAbmDeviceCursor()).isNull();
            assertThat(connection.isAbmDevicesFetched()).isFalse();
            assertThat(connection.getAbmFullReadStartedAt()).isEqualTo(startedAt);
        }

        @Test
        @DisplayName("The defined enrollment profile is stored")
        void profile_isStored() {
            // Arrange: the row is locked and read again.
            AppleConnection connection = aStoredConnection();
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);

            // Act: store the profile.
            service.recordAbmProfile(organizationId, connectionId, "profile-1");

            // Assert: saved.
            verify(appleConnectionRepository).save(connection);
            assertThat(connection.getAbmProfileUuid()).isEqualTo("profile-1");
        }

        @Test
        @DisplayName("A failed sync stores its code as the last error")
        void failure_storesCode() {
            // Arrange: the row is locked and read again.
            AppleConnection connection = aStoredConnection();
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);

            // Act: store the failure.
            service.recordAbmSyncFailed(organizationId, connectionId, "APL_UPS_002");

            // Assert: the code, saved.
            verify(appleConnectionRepository).save(connection);
            assertThat(connection.getLastError()).isEqualTo("APL_UPS_002");
        }

        @Test
        @DisplayName("A successful sync clears its earlier error")
        void success_clearsError() {
            // Arrange: a connected connection with an earlier sync error.
            AppleConnection connection = aStoredConnection();
            connection.setStatus(AppleConnectionStatus.CONNECTED);
            connection.setLastError("APL_UPS_002");
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);

            // Act: store the success.
            service.recordAbmSyncSucceeded(organizationId, connectionId);

            // Assert: no error.
            assertThat(connection.getLastError()).isNull();
        }

        @Test
        @DisplayName("A successful sync keeps the error of a FAILING connection")
        void success_keepsFailingError() {
            // Arrange: the daily check found the connection failing.
            AppleConnection connection = aStoredConnection();
            connection.setStatus(AppleConnectionStatus.FAILING);
            connection.setLastError("APL_UPS_002");
            when(appleConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);

            // Act: store the success.
            service.recordAbmSyncSucceeded(organizationId, connectionId);

            // Assert: the check's error stays.
            assertThat(connection.getLastError()).isEqualTo("APL_UPS_002");
        }
    }
}
