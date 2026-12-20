package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.abm.client.AbmClient;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;
import com.korur.oba.connect.apple.abm.dto.AbmSession;
import com.korur.oba.connect.apple.constant.AppleConnectionCheckConstant;
import com.korur.oba.connect.apple.constant.service.AppleConnectionCheckServiceLogConstant;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.connect.apple.event.AppleCredentialEndingEvent;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.AppleConnectionCheckHelper;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.connect.apple.service.AppleConnectionCheckService;
import com.korur.oba.connect.apple.service.AppleConnectionService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;

/**
 * Purpose:
 * Checks one Apple connection once a day; see {@link AppleConnectionCheckService}.
 *
 * Bigger picture:
 * Not one transaction: the row is read unlocked, Apple is asked, and only then
 * {@link AppleConnectionService#recordCheckResult} locks the row, reads it again and stores the result,
 * as the server token upload does. The token the call used is handed along, so the refusal of a token an
 * admin replaced meanwhile does not land on the new one. No account call is made while a credential has
 * ended, because the connection is FAILING for that reason whatever Apple answers. The ending credentials
 * of the row as stored are published after the result is stored, and the device domain turns each into a
 * ticket.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class AppleConnectionCheckServiceImpl implements AppleConnectionCheckService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleConnectionCheckServiceImpl.class);

    private final AppleConnectionRepository appleConnectionRepository;
    private final AppleConnectionService appleConnectionService;
    private final AbmClient abmClient;
    private final AESEncryptionService aesEncryptionService;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    public void checkConnection(UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionCheckServiceLogConstant.CHECK_STARTED,
                connectionId);
        // Read the row without a lock; a connection deleted since the run listed it has nothing to check.
        Optional<AppleConnection> found = appleConnectionRepository.findById(connectionId);
        AppleConnection connection = findConnectionToCheck(connectionId, found);
        if (connection == null) {
            return;
        }
        // The time the credentials' ends are judged at.
        Instant now = Instant.now(clock);
        // One account call with the stored token, unless there is none or a credential has ended.
        String accountCallError = findAccountCallError(connection, now);
        // Store the result in a short transaction of its own, the row locked and read again.
        Optional<AppleConnection> stored = appleConnectionService.recordCheckResult(connection.getOrganizationId(),
                connectionId, connection.getAbmServerTokenEncrypted(), accountCallError);
        // The credentials of the stored row that end within the alert lead, ended ones included, so a
        // renewal stored while Apple was asked opens no ticket.
        List<AppleCredentialEndingEvent> endingCredentials = buildEndingCredentials(stored, now);
        // One event per ending credential, which the device domain turns into a ticket.
        publishEndingCredentials(endingCredentials);
        // Record the outcome with codes and counts only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AppleConnectionCheckServiceLogConstant.CHECK_COMPLETED,
                connectionId, accountCallError, endingCredentials.size());
    }

    private AppleConnection findConnectionToCheck(UUID connectionId, Optional<AppleConnection> found) {
        if (found.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AppleConnectionCheckServiceLogConstant.CHECK_SKIPPED_CONNECTION_GONE, connectionId);
            return null;
        }
        return found.get();
    }

    /**
     * Opens a session with the stored token and reads the account, as the token upload proves a new token.
     * Apple's refusal, silence or unreadable answer comes back as its error code, logged by the client
     * without Apple's message. A stored token that no longer decrypts or reads is a server fault, logged at
     * ERROR with the exception's class only, because its message may quote the token, and stored as such:
     * it means the database or the encryption key changed. The check still stores a result and publishes
     * the ending credentials for it.
     */
    private String findAccountCallError(AppleConnection connection, Instant now) {
        if (connection.getAbmServerTokenEncrypted() == null
                || AppleConnectionCheckHelper.findExpiredCredential(connection, now) != null) {
            return null;
        }
        String serverTokenJson;
        try {
            serverTokenJson = aesEncryptionService.decrypt(connection.getAbmServerTokenEncrypted());
        } catch (RuntimeException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AppleConnectionCheckServiceLogConstant.STORED_TOKEN_UNREADABLE, connection.getId(),
                    exception.getClass().getSimpleName());
            return ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE.getCode();
        }
        try {
            AbmServerToken serverToken = objectMapper.readValue(serverTokenJson, AbmServerToken.class);
            AbmSession session = abmClient.openSession(serverToken);
            abmClient.fetchAccount(session);
            return null;
        } catch (JacksonException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AppleConnectionCheckServiceLogConstant.STORED_TOKEN_UNREADABLE, connection.getId(),
                    exception.getClass().getSimpleName());
            return ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE.getCode();
        } catch (ApplicationException exception) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE,
                    AppleConnectionCheckServiceLogConstant.ACCOUNT_CALL_FAILED, connection.getId(),
                    exception.getErrorCode());
            return exception.getErrorCode();
        }
    }

    // One event per credential of the stored row ending before the alert lead; none for a connection
    // deleted meanwhile.
    private static List<AppleCredentialEndingEvent> buildEndingCredentials(Optional<AppleConnection> stored,
                                                                           Instant now) {
        List<AppleCredentialEndingEvent> events = new ArrayList<>();
        if (stored.isEmpty()) {
            return events;
        }
        AppleConnection connection = stored.get();
        List<AppleExpiringCredential> credentials = AppleConnectionCheckHelper.findCredentialsEndingBefore(
                connection, now.plus(AppleConnectionCheckConstant.ALERT_LEAD));
        for (AppleExpiringCredential credential : credentials) {
            events.add(new AppleCredentialEndingEvent(connection.getOrganizationId(), connection.getId(),
                    credential, AppleConnectionCheckHelper.findNotAfter(connection, credential)));
        }
        return events;
    }

    private void publishEndingCredentials(List<AppleCredentialEndingEvent> events) {
        for (AppleCredentialEndingEvent event : events) {
            applicationEventPublisher.publishEvent(event);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AppleConnectionCheckServiceLogConstant.CREDENTIAL_ENDING_PUBLISHED, event.connectionId(),
                    event.credential(), event.notAfter());
        }
    }
}
