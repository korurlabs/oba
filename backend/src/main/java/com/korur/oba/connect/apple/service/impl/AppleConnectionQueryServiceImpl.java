package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.abm.constant.AbmConstant;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;
import com.korur.oba.connect.apple.abm.dto.AbmSyncState;
import com.korur.oba.connect.apple.abm.dto.api.AbmProfileRequest;
import com.korur.oba.connect.apple.constant.AppleConnectionKeyConstant;
import com.korur.oba.connect.apple.constant.service.AppleConnectionQueryServiceLogConstant;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionKeyRole;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.helper.FileVaultRecoveryKeyDecryptor;
import com.korur.oba.connect.apple.mdm.helper.ConfigurationProfileSigner;
import com.korur.oba.connect.apple.dto.AppleMdmConnection;
import com.korur.oba.connect.apple.mapper.AppleConnectionMapper;
import com.korur.oba.connect.apple.mdm.validator.EnrollmentProfileValidator;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.connect.apple.validator.AppleConnectionValidator;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;

/**
 * Purpose:
 * Reads an organization's Apple connection; see {@link AppleConnectionQueryService}.
 *
 * Bigger picture:
 * Every read by id goes through {@link AppleConnectionValidator#ensureConnectionExists}, which loads the
 * connection by id and organization, so another organization's connection answers 404. The one
 * exception is the device path, which has no organization of its own: there the connection defines it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AppleConnectionQueryServiceImpl implements AppleConnectionQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleConnectionQueryServiceImpl.class);

    private final AppleConnectionRepository appleConnectionRepository;
    private final AppleConnectionMapper appleConnectionMapper;
    private final AppleConnectionValidator appleConnectionValidator;
    private final AppleCredentialHelper appleCredentialHelper;
    private final FileVaultRecoveryKeyDecryptor fileVaultRecoveryKeyDecryptor;
    private final ConfigurationProfileSigner configurationProfileSigner;
    private final EnrollmentProfileValidator enrollmentProfileValidator;
    private final ApplePlatformSettings applePlatformSettings;
    private final AESEncryptionService aesEncryptionService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    public List<AppleConnectionResponse> listConnections(UUID organizationId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionQueryServiceLogConstant.CONNECTIONS_LISTING);
        // The organization has at most one connection.
        Optional<AppleConnection> connection = appleConnectionRepository.findByOrganizationId(organizationId);
        // The list holds that one connection, or nothing.
        List<AppleConnection> connections = selectConnections(connection);
        // Build the responses.
        List<AppleConnectionResponse> responses = appleConnectionMapper.toListResponses(connections);
        // Record how many came back.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionQueryServiceLogConstant.CONNECTIONS_LISTED,
                responses.size());
        return responses;
    }

    @Override
    public AppleConnectionResponse getConnection(UUID organizationId, UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionQueryServiceLogConstant.CONNECTION_READING,
                connectionId);
        // A connection of another organization answers like a missing one.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExists(organizationId, connectionId);
        // Build the response.
        AppleConnectionResponse response = appleConnectionMapper.toResponse(connection);
        // Record the state read.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionQueryServiceLogConstant.CONNECTION_READ,
                connectionId, response.status());
        return response;
    }

    @Override
    public String getAbmCertificate(UUID organizationId, UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.ABM_CERTIFICATE_READING, connectionId);
        // A connection of another organization answers like a missing one.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExists(organizationId, connectionId);
        // Only the public certificate leaves; its key stays encrypted in the row.
        String abmCertificate = connection.getAbmCertificate();
        // Record the download.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.ABM_CERTIFICATE_READ, connectionId);
        return abmCertificate;
    }

    @Override
    public List<UUID> listConnectionIds() {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.CONNECTION_IDS_LISTING);
        // Every organization's connection, in ID order.
        List<UUID> connectionIds = appleConnectionRepository.findAllIds();
        // Record how many there are.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.CONNECTION_IDS_LISTED, connectionIds.size());
        return connectionIds;
    }

    @Override
    public List<UUID> listAbmSyncConnectionIds() {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.ABM_SYNC_CONNECTIONS_LISTING);
        // Every organization's connection whose server token is stored and still accepted by Apple.
        List<UUID> connectionIds = appleConnectionRepository.findAbmSyncableIds(clock.instant());
        // Record how many came back.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.ABM_SYNC_CONNECTIONS_LISTED, connectionIds.size());
        return connectionIds;
    }

    @Override
    public AbmSyncState getAbmSyncState(UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.ABM_SYNC_STATE_READING, connectionId);
        // The job spans every organization; the organization comes from the connection itself.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExistsById(connectionId);
        // The server token, decrypted with the application key and read back as Apple gave it.
        AbmServerToken serverToken = readServerToken(connection);
        // Where the sync stands.
        AbmSyncState state = new AbmSyncState(connection.getId(), connection.getOrganizationId(), serverToken,
                connection.getAbmDeviceCursor(), connection.isAbmDevicesFetched(), connection.getAbmProfileUuid(),
                connection.getAbmFullReadStartedAt());
        // Record the state read, without the token or the cursor.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.ABM_SYNC_STATE_READ, connectionId, state.devicesFetched());
        return state;
    }

    @Override
    public AbmProfileRequest buildAbmEnrollmentProfile(UUID connectionId, List<String> serialNumbers) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.ABM_PROFILE_BUILDING, connectionId, serialNumbers.size());
        AppleConnection connection = appleConnectionValidator.ensureConnectionExistsById(connectionId);
        // A Mac given the profile must be able to reach Ulak and to be woken by a push.
        enrollmentProfileValidator.ensureAcmeConfigured(connection);
        enrollmentProfileValidator.ensureApnsTopicPresent(connection);
        // The enroll URL carries the connection, the only way a Mac reaches its organization.
        String enrollUrl = String.format(AbmConstant.ENROLL_URL_FORMAT, applePlatformSettings.getAcmeBaseUrl(),
                connectionId);
        // Supervised and mandatory, management not removable, and Setup Assistant waits for DeviceConfigured.
        AbmProfileRequest profile = new AbmProfileRequest(AbmConstant.PROFILE_NAME, enrollUrl, true, true, false,
                true, null, null, null, null, null, null, null, serialNumbers);
        // Record the profile built.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionQueryServiceLogConstant.ABM_PROFILE_BUILT,
                connectionId);
        return profile;
    }

    /**
     * Reads the stored server token. A token that no longer reads means the database or the application key
     * changed, a server fault the admin cannot fix by an upload, so it is logged at ERROR with the
     * exception's class only, because Jackson's message may quote the token.
     */
    private AbmServerToken readServerToken(AppleConnection connection) {
        try {
            return objectMapper.readValue(aesEncryptionService.decrypt(connection.getAbmServerTokenEncrypted()),
                    AbmServerToken.class);
        } catch (JacksonException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AppleConnectionQueryServiceLogConstant.ABM_SERVER_TOKEN_UNREADABLE, connection.getId(),
                    exception.getClass().getSimpleName());
            throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE);
        }
    }

    @Override
    public Optional<AppleMdmConnection> findMdmConnection(UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.MDM_CONNECTION_FINDING, connectionId);
        // The ID alone names the connection; its organization comes from the row.
        Optional<AppleConnection> connection = appleConnectionRepository.findById(connectionId);
        // Read the device CA the Mac's identity must chain to.
        X509Certificate deviceCaCertificate = readDeviceCaCertificate(connection);
        // Hand on the organization, the anchor and the push topic, never a key.
        Optional<AppleMdmConnection> mdmConnection =
                appleConnectionMapper.toMdmConnection(connection, deviceCaCertificate);
        // Record whether it was found.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.MDM_CONNECTION_FOUND, connectionId, mdmConnection.isPresent());
        return mdmConnection;
    }

    private X509Certificate readDeviceCaCertificate(Optional<AppleConnection> connection) {
        if (connection.isEmpty()) {
            return null;
        }
        String label = String.format(AppleConnectionKeyConstant.CERTIFICATE_LABEL_FORMAT,
                AppleConnectionKeyRole.DEVICE_CA.getLabel());
        return appleCredentialHelper.readCertificate(AppleCredentialSource.STORED, label,
                connection.get().getDeviceCaCertificate());
    }

    private static List<AppleConnection> selectConnections(Optional<AppleConnection> connection) {
        List<AppleConnection> connections = new ArrayList<>();
        if (connection.isPresent()) {
            connections.add(connection.get());
        }
        return connections;
    }

    @Override
    public Optional<AppleDeviceConnection> findDeviceConnection(UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.DEVICE_CONNECTION_FINDING, connectionId);
        // The connection is found by id alone: the device is not authenticated yet.
        Optional<AppleConnection> connection = appleConnectionRepository.findById(connectionId);
        // Only the organization and whether a new Mac may enroll leave the row.
        Optional<AppleDeviceConnection> deviceConnection = buildDeviceConnection(connection, Instant.now());
        // Record whether it was found.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.DEVICE_CONNECTION_FOUND, connectionId,
                deviceConnection.isPresent());
        return deviceConnection;
    }

    private static Optional<AppleDeviceConnection> buildDeviceConnection(Optional<AppleConnection> connection,
            Instant now) {
        if (connection.isEmpty()) {
            return Optional.empty();
        }
        AppleConnection found = connection.get();
        boolean abmTokenValid = found.getAbmServerTokenEncrypted() != null && found.getAbmTokenNotAfter() != null
                && found.getAbmTokenNotAfter().isAfter(now);
        boolean pushCertificateValid = found.getApnsKeyEncrypted() != null
                && found.getApnsCertificateNotAfter() != null && found.getApnsCertificateNotAfter().isAfter(now);
        boolean enrollmentOpen = found.getStatus() != AppleConnectionStatus.PENDING && abmTokenValid
                && pushCertificateValid;
        return Optional.of(new AppleDeviceConnection(found.getId(), found.getOrganizationId(), enrollmentOpen));
    }

    @Override
    public String openFileVaultRecoveryKey(UUID organizationId, String recoveryKeyCms) {
        // Record what was asked; the key and its CMS are never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionQueryServiceLogConstant.RECOVERY_KEY_OPENING);
        // The organization's one connection holds the escrow pair the Mac encrypted its key to.
        AppleConnection connection = appleConnectionValidator.ensureOrganizationConnectionExists(organizationId);
        // Read the escrow certificate as stored.
        X509Certificate escrowCertificate = readEscrowCertificate(connection);
        // Read the escrow private key, which is stored only encrypted.
        PrivateKey escrowPrivateKey = readEscrowPrivateKey(connection);
        // Open the envelope with the pair.
        String recoveryKey = fileVaultRecoveryKeyDecryptor.decrypt(recoveryKeyCms, escrowCertificate,
                escrowPrivateKey);
        // Record which connection opened it.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionQueryServiceLogConstant.RECOVERY_KEY_OPENED,
                connection.getId());
        return recoveryKey;
    }

    @Override
    public boolean canOpenFileVaultRecoveryKey(UUID organizationId, String recoveryKeyCms) {
        // Record what was asked; the key and its CMS are never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.RECOVERY_KEY_CHECKING);
        // The organization's one connection holds the escrow pair the Mac should have encrypted its key to.
        AppleConnection connection = appleConnectionValidator.ensureOrganizationConnectionExists(organizationId);
        // Read the escrow pair as stored.
        X509Certificate escrowCertificate = readEscrowCertificate(connection);
        PrivateKey escrowPrivateKey = readEscrowPrivateKey(connection);
        // Try the envelope with the pair; the opened key is not kept.
        boolean opens = fileVaultRecoveryKeyDecryptor.opens(recoveryKeyCms, escrowCertificate, escrowPrivateKey);
        // Record the answer for the connection.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.RECOVERY_KEY_CHECKED, connection.getId(), opens);
        return opens;
    }

    // The connection's FileVault escrow certificate, read as stored.
    private X509Certificate readEscrowCertificate(AppleConnection connection) {
        return appleCredentialHelper.readCertificate(AppleCredentialSource.STORED,
                String.format(AppleConnectionKeyConstant.CERTIFICATE_LABEL_FORMAT,
                        AppleConnectionKeyRole.FILEVAULT_ESCROW.getLabel()),
                connection.getFilevaultEscrowCertificate());
    }

    // The connection's FileVault escrow private key, which is stored only encrypted and kept only in memory.
    private PrivateKey readEscrowPrivateKey(AppleConnection connection) {
        return appleCredentialHelper.readPrivateKey(AppleCredentialSource.STORED,
                String.format(AppleConnectionKeyConstant.PRIVATE_KEY_LABEL_FORMAT,
                        AppleConnectionKeyRole.FILEVAULT_ESCROW.getLabel()),
                aesEncryptionService.decrypt(connection.getFilevaultEscrowKeyEncrypted()));
    }

    @Override
    public byte[] getFileVaultEscrowCertificate(UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.ESCROW_CERTIFICATE_READING);
        // The organization's one connection holds the escrow certificate every Mac of it encrypts to.
        AppleConnection connection = appleConnectionValidator.ensureOrganizationConnectionExists(organizationId);
        String escrowCertificateLabel = String.format(AppleConnectionKeyConstant.CERTIFICATE_LABEL_FORMAT,
                AppleConnectionKeyRole.FILEVAULT_ESCROW.getLabel());
        // Read the certificate as stored, then write it in the form a command carries.
        X509Certificate escrowCertificate = appleCredentialHelper.readCertificate(AppleCredentialSource.STORED,
                escrowCertificateLabel, connection.getFilevaultEscrowCertificate());
        byte[] escrowCertificateDer = appleCredentialHelper.writeCertificateDer(AppleCredentialSource.STORED,
                escrowCertificateLabel, escrowCertificate);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AppleConnectionQueryServiceLogConstant.ESCROW_CERTIFICATE_READ, connection.getId());
        return escrowCertificateDer;
    }

    @Override
    public byte[] signProfile(UUID organizationId, byte[] profile) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionQueryServiceLogConstant.PROFILE_SIGNING);
        // The organization's one connection holds the profile signer every Mac of it sees.
        AppleConnection connection = appleConnectionValidator.ensureOrganizationConnectionExists(organizationId);
        byte[] signedProfile = configurationProfileSigner.sign(connection, profile);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionQueryServiceLogConstant.PROFILE_SIGNED,
                connection.getId());
        return signedProfile;
    }
}
