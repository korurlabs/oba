package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.AdditionalAnswers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.dto.response.DeviceFileVaultKeyRevealResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;
import com.korur.oba.shrine.device.entity.DeviceSecretReveal;
import com.korur.oba.shrine.device.enums.DeviceSecretKind;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.helper.DeviceHelper;
import com.korur.oba.shrine.device.mapper.DeviceSecretRevealMapper;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.repository.DeviceSecretRevealRepository;
import com.korur.oba.shrine.device.validator.DeviceSecretRevealValidator;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Reveals FileVault recovery keys with the real validators and mapper over mocked repositories and
 * neighbouring services, so the order of the locks and what reaches the audit log, the emails and the
 * logs are those the service writes.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Revealing a FileVault recovery key")
class DeviceSecretRevealServiceImplUnitTest {

    // Plain words, so a leak into a log, the audit row or an email is easy to spot.
    private static final String RECOVERY_KEY = "AAAA-BBBB-CCCC-DDDD-EEEE-FFFF";
    private static final String ESCROWED_CMS = "escrowed-cms-that-must-never-be-printed";
    private static final String REASON = "Ayse is locked out of her Mac";
    private static final String SERIAL_NUMBER = "C02XK1ABJGH5";
    private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");
    private static final Instant ESCROWED_AT = Instant.parse("2026-12-01T08:00:00Z");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();
    private final UUID secondOwnerId = UUID.randomUUID();
    private final AESEncryptionService aesEncryptionService =
            new AESEncryptionService("unit-test-encryption-secret-0123");

    @Mock
    private DeviceSecretRevealRepository deviceSecretRevealRepository;
    @Mock
    private DeviceRepository deviceRepository;
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;
    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;
    @Mock
    private DeviceFileVaultKeyRepository deviceFileVaultKeyRepository;
    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private AuditService auditService;
    @Mock
    private AuditLogMapper auditLogMapper;
    @Mock
    private OutboxEventService outboxEventService;
    @Mock
    private LoggingService loggingService;

    private User actor;
    private DeviceSecretRevealServiceImpl service;

    @BeforeEach
    void setUp() {
        actor = User.builder().email("owner@example.com").build();
        actor.setId(UUID.randomUUID());
        service = new DeviceSecretRevealServiceImpl(deviceSecretRevealRepository,
                new DeviceValidator(deviceRepository, deviceEnrollmentRepository, deviceEnrollmentRequestRepository,
                        mock(DeviceProfileRepository.class), loggingService),
                new DeviceSecretRevealValidator(deviceFileVaultKeyRepository, loggingService),
                new DeviceSecretRevealMapper(new DeviceHelper()), appleConnectionQueryService, organizationMemberQueryService,
                userQueryService, auditService, auditLogMapper, outboxEventService, aesEncryptionService,
                loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Device aDevice() {
        return Device.builder().id(deviceId).organizationId(organizationId).serialNumber(SERIAL_NUMBER)
                .name("Ayse's MacBook Pro").build();
    }

    private DeviceFileVaultKey anEscrowedKey() {
        return DeviceFileVaultKey.builder().id(UUID.randomUUID()).organizationId(organizationId).deviceId(deviceId)
                .recoveryKeyCmsEncrypted(aesEncryptionService.encrypt(ESCROWED_CMS)).escrowedAt(ESCROWED_AT)
                .build();
    }

    private void givenTheDeviceWithRevealsInTheLastHour(long reveals) {
        when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                .thenReturn(Optional.of(aDevice()));
        when(deviceSecretRevealRepository.countByOrganizationIdAndRevealedAtGreaterThanEqual(organizationId,
                NOW.minusSeconds(3600))).thenReturn(reveals);
    }

    private void assertNothingRevealed() {
        verify(deviceSecretRevealRepository, never()).save(any());
        verifyNoInteractions(appleConnectionQueryService, auditService, outboxEventService);
    }

    @Nested
    @DisplayName("revealFileVaultKey")
    class RevealFileVaultKey {

        @Test
        @DisplayName("An OWNER within the budget gets the key, and the reveal is recorded, audited and emailed")
        void withinBudget_revealsRecordsAuditsAndEmails() {
            // Arrange: four reveals this hour, an escrowed key and two active OWNERs.
            givenTheDeviceWithRevealsInTheLastHour(4);
            DeviceFileVaultKey escrowedKey = anEscrowedKey();
            when(deviceFileVaultKeyRepository.findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(deviceId,
                    organizationId)).thenReturn(Optional.of(escrowedKey));
            when(appleConnectionQueryService.openFileVaultRecoveryKey(organizationId, ESCROWED_CMS))
                    .thenReturn(RECOVERY_KEY);
            when(deviceSecretRevealRepository.save(any())).then(AdditionalAnswers.returnsFirstArg());
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.OWNER))).thenReturn(Set.of(actor.getId(), secondOwnerId));
            User secondOwner = User.builder().email("second-owner@example.com").build();
            when(userQueryService.getUserEntityById(actor.getId())).thenReturn(actor);
            when(userQueryService.getUserEntityById(secondOwnerId)).thenReturn(secondOwner);

            // Act
            DeviceFileVaultKeyRevealResponse response = service.revealFileVaultKey(actor, organizationId, deviceId,
                    REASON);

            // Assert: the key leaves in the response only.
            assertThat(response.recoveryKey()).isEqualTo(RECOVERY_KEY);
            assertThat(response.escrowedAt()).isEqualTo(ESCROWED_AT);
            assertThat(response.toString()).doesNotContain(RECOVERY_KEY);
            // The organization's reveal lock comes before the device-row lock.
            InOrder locks = inOrder(deviceSecretRevealRepository, deviceRepository);
            locks.verify(deviceSecretRevealRepository).lockReveals("ulak-reveal:" + organizationId);
            locks.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            // The reveal is recorded against the budget.
            ArgumentCaptor<DeviceSecretReveal> reveal = ArgumentCaptor.forClass(DeviceSecretReveal.class);
            verify(deviceSecretRevealRepository).save(reveal.capture());
            assertThat(reveal.getValue().getKind()).isEqualTo(DeviceSecretKind.FILEVAULT_KEY);
            assertThat(reveal.getValue().getRevealedByUserId()).isEqualTo(actor.getId());
            assertThat(reveal.getValue().getRevealedAt()).isEqualTo(NOW);
            // One audit row in the reveal's transaction, with the serial and the reason, never the key.
            ArgumentCaptor<Map<String, Object>> auditValues = ArgumentCaptor.captor();
            verify(auditLogMapper).toRequest(eq(organizationId), eq(actor.getId()),
                    eq("DEVICE_FILEVAULT_KEY_REVEALED"), eq("Device"), eq(deviceId), isNull(), auditValues.capture());
            assertThat(auditValues.getValue()).containsEntry("serialNumber", SERIAL_NUMBER)
                    .containsEntry("reason", REASON);
            assertThat(auditValues.getValue().toString()).doesNotContain(RECOVERY_KEY);
            verify(auditService).logInCurrentTransaction(any());
            verify(auditService, never()).log(any());
            // One email per OWNER, the revealer included, without the key.
            ArgumentCaptor<OutboxCreateDTO> emails = ArgumentCaptor.forClass(OutboxCreateDTO.class);
            verify(outboxEventService, times(2)).create(emails.capture());
            verify(outboxEventService, never()).createAll(any());
            List<String> recipients = new ArrayList<>();
            for (OutboxCreateDTO email : emails.getAllValues()) {
                assertThat(email.outboxEventType()).isEqualTo(OutboxEventType.ULAK_DEVICE_OWNER_EMAIL);
                assertThat(email.connectOutboxSystem()).isEqualTo(ConnectOutboxSystem.NOTIFICATION);
                EmailRequest emailRequest = (EmailRequest) email.payload();
                assertThat(emailRequest.emailTemplateType()).isEqualTo(EmailTemplateType.DEVICE_FILEVAULT_KEY_REVEALED);
                assertThat(emailRequest.variables()).containsEntry("revealedBy", "owner@example.com")
                        .containsEntry("serialNumber", SERIAL_NUMBER).containsEntry("reason", REASON);
                assertThat(emailRequest.toString()).doesNotContain(RECOVERY_KEY);
                recipients.addAll(emailRequest.recipients());
            }
            assertThat(recipients).containsExactlyInAnyOrder("owner@example.com", "second-owner@example.com");
            // Neither the key, its CMS nor the reason reaches a log line.
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(RECOVERY_KEY, ESCROWED_CMS, REASON);
                }
            }
        }

        @Test
        @DisplayName("A sixth reveal within the hour answers 429 and reveals, records and sends nothing")
        void budgetSpent_answersTooManyRequests() {
            // Arrange: five reveals this hour already.
            givenTheDeviceWithRevealsInTheLastHour(5);

            // Act and Assert
            assertThatThrownBy(() -> service.revealFileVaultKey(actor, organizationId, deviceId, REASON))
                    .isInstanceOf(TooManyRequestsException.class);
            assertNothingRevealed();
            verifyNoInteractions(deviceFileVaultKeyRepository);
        }

        @Test
        @DisplayName("A Mac that escrowed no key answers 404 DEV_NOT_003 and records nothing")
        void noEscrowedKey_answersNotFound() {
            // Arrange: budget left, but no key.
            givenTheDeviceWithRevealsInTheLastHour(0);
            when(deviceFileVaultKeyRepository.findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(deviceId,
                    organizationId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.revealFileVaultKey(actor, organizationId, deviceId, REASON))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_FILEVAULT_KEY_FOUND.getCode());
            assertNothingRevealed();
        }

        @Test
        @DisplayName("A stored key that opens to something other than a recovery key answers 500 APL_INT_001 "
                + "and records, audits and sends nothing")
        void malformedOpenedKey_answersInternalError() {
            // Arrange: budget left and a key that opens, but not to a recovery key.
            givenTheDeviceWithRevealsInTheLastHour(0);
            DeviceFileVaultKey escrowedKey = anEscrowedKey();
            when(deviceFileVaultKeyRepository.findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(deviceId,
                    organizationId)).thenReturn(Optional.of(escrowedKey));
            when(appleConnectionQueryService.openFileVaultRecoveryKey(organizationId, ESCROWED_CMS))
                    .thenReturn("text-that-is-not-a-recovery-key");

            // Act and Assert
            assertThatThrownBy(() -> service.revealFileVaultKey(actor, organizationId, deviceId, REASON))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE.getCode());
            verify(deviceSecretRevealRepository, never()).save(any());
            verifyNoInteractions(auditService, outboxEventService);
            // The failure is logged with ids only.
            verify(loggingService).error(any(), any(), any(String.class), eq(deviceId), eq(escrowedKey.getId()));
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain("text-that-is-not-a-recovery-key");
                }
            }
        }

        @Test
        @DisplayName("A device of another organization answers 404 DEV_NOT_001 and records nothing")
        void deviceOfAnotherOrganization_answersNotFound() {
            // Arrange: the organization has no such device.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.revealFileVaultKey(actor, organizationId, deviceId, REASON))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ExceptionDomainDeviceError.NOT_DEVICE_FOUND.getCode());
            assertNothingRevealed();
        }
    }
}
