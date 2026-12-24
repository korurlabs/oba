package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.mdm.helper.DeviceActionCommandBuilder;
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.request.DeviceEraseRequest;
import com.korur.oba.shrine.device.dto.request.DeviceLockRequest;
import com.korur.oba.shrine.device.dto.response.DeviceActionResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.helper.DeviceHelper;
import com.korur.oba.shrine.device.mapper.DeviceActionMapper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.validator.DeviceActionValidator;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Locks and erases Macs with the real validators, mapper and command builder over mocked repositories,
 * the command queue and the audit log, so the order of the locks and what reaches the audit row and the
 * logs are those the service writes.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Locking and erasing a Mac")
class DeviceActionServiceImplUnitTest {

    private static final String SERIAL_NUMBER = "C02XK1ABJGH5";
    private static final String REASON = "Reported stolen from the office";
    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();
    private final User owner = User.builder().id(UUID.randomUUID()).email("owner@example.com").build();

    @Mock
    private DeviceCommandRepository deviceCommandRepository;
    @Mock
    private DeviceRepository deviceRepository;
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;
    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;
    @Mock
    private DeviceCommandService deviceCommandService;
    @Mock
    private AuditService auditService;
    @Mock
    private AuditLogMapper auditLogMapper;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private OutboxEventService outboxEventService;
    @Mock
    private LoggingService loggingService;

    private DeviceActionServiceImpl service;

    @BeforeEach
    void setUp() {
        DeviceValidator deviceValidator = new DeviceValidator(deviceRepository, deviceEnrollmentRepository,
                deviceEnrollmentRequestRepository, mock(DeviceProfileRepository.class), loggingService);
        service = new DeviceActionServiceImpl(deviceCommandRepository, deviceCommandService, deviceValidator,
                new DeviceActionValidator(loggingService), new DeviceActionMapper(new DeviceHelper(loggingService)),
                new DeviceActionCommandBuilder(loggingService), auditService, auditLogMapper,
                organizationMemberQueryService, userQueryService, outboxEventService, loggingService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /**
     * Arranges a Mac of the organization, a budget with the given use, and a queue that returns a QUEUED
     * command of the type it is given.
     */
    private void aMacWithActionsInWindow(long actionsInWindow) {
        aMac();
        when(deviceCommandRepository.countByOrganizationIdAndRequestTypeInAndCreatedAtGreaterThanEqual(
                organizationId, List.of(DeviceCommandRequestType.DEVICE_LOCK,
                        DeviceCommandRequestType.ERASE_DEVICE), NOW.minus(Duration.ofHours(1))))
                .thenReturn(actionsInWindow);
    }

    /**
     * Arranges a Mac of the organization under the device-row lock.
     */
    private void aMac() {
        when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId)).thenReturn(Optional.of(
                Device.builder().id(deviceId).organizationId(organizationId).serialNumber(SERIAL_NUMBER).build()));
    }

    /**
     * Makes the queue return a QUEUED command with the arguments it was given.
     */
    private void aQueueThatStoresCommands() {
        when(deviceCommandService.enqueueDeviceAction(eq(organizationId), eq(deviceId),
                any(DeviceCommandRequestType.class), anyString(), anyString(), eq(owner.getId()), any(Instant.class)))
                .thenAnswer(invocation -> DeviceCommand.builder()
                        .commandUuid(UUID.randomUUID())
                        .requestType(invocation.getArgument(2))
                        .status(DeviceCommandStatus.QUEUED)
                        .deadlineAt(invocation.getArgument(6))
                        .build());
    }

    /**
     * Arranges two active OWNERs of the organization, the requester and a second one.
     */
    private void twoOwners() {
        User secondOwner = User.builder().id(UUID.randomUUID()).email("second-owner@example.com").build();
        when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                Set.of(OrganizationMemberRole.OWNER))).thenReturn(Set.of(owner.getId(), secondOwner.getId()));
        when(userQueryService.getUserEntityById(owner.getId())).thenReturn(owner);
        when(userQueryService.getUserEntityById(secondOwner.getId())).thenReturn(secondOwner);
    }

    /**
     * Fails unless one owner-email event with the template went to each of the two OWNERs, none naming the
     * PIN.
     */
    private void assertEmailedBothOwners(EmailTemplateType templateType, String pin) {
        ArgumentCaptor<OutboxCreateDTO> events = ArgumentCaptor.forClass(OutboxCreateDTO.class);
        verify(outboxEventService, Mockito.times(2)).create(events.capture());
        List<String> recipients = new ArrayList<>();
        for (OutboxCreateDTO event : events.getAllValues()) {
            assertThat(event.outboxEventType()).isEqualTo(OutboxEventType.ULAK_DEVICE_OWNER_EMAIL);
            EmailRequest email = (EmailRequest) event.payload();
            assertThat(email.emailTemplateType()).isEqualTo(templateType);
            assertThat(email.variables().toString()).doesNotContain(pin).doesNotContain(REASON);
            recipients.addAll(email.recipients());
        }
        assertThat(recipients).containsExactlyInAnyOrder("owner@example.com", "second-owner@example.com");
    }

    /**
     * Fails when any log argument holds the text.
     */
    private void assertNeverLogged(String text) {
        for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
            for (Object argument : invocation.getArguments()) {
                assertThat(String.valueOf(argument)).doesNotContain(text);
            }
        }
    }

    @Nested
    @DisplayName("lock")
    class Lock {

        @Test
        @DisplayName("An OWNER's lock queues a DeviceLock with a fresh PIN and the message, audits it and emails every OWNER")
        void confirmedLock_isQueuedAndAudited() {
            // Arrange: two actions in the hour leave room for one more.
            aMacWithActionsInWindow(2);
            aQueueThatStoresCommands();
            twoOwners();
            DeviceLockRequest request = new DeviceLockRequest(SERIAL_NUMBER, REASON, "Call Korur");

            // Act
            DeviceActionResponse response = service.lock(owner, organizationId, deviceId, request);

            // Assert: the destructive-action lock comes before the device-row lock.
            InOrder locks = inOrder(deviceCommandRepository, deviceRepository);
            locks.verify(deviceCommandRepository).lockDestructiveActions("ulak-destructive:" + organizationId);
            locks.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            // A DeviceLock with the message, a six-digit PIN kept out of its payload, due in seven days.
            ArgumentCaptor<String> plist = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<String> pin = ArgumentCaptor.forClass(String.class);
            verify(deviceCommandService).enqueueDeviceAction(eq(organizationId), eq(deviceId),
                    eq(DeviceCommandRequestType.DEVICE_LOCK), plist.capture(), pin.capture(), eq(owner.getId()),
                    eq(NOW.plus(Duration.ofDays(7))));
            assertThat(pin.getValue()).matches("[0-9]{6}");
            assertThat(plist.getValue()).contains("DeviceLock").contains("Call Korur").doesNotContain("<key>PIN</key>");
            // One audit row with the serial, the command and the reason, never the PIN.
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<String, Object>> auditValues = ArgumentCaptor.forClass(Map.class);
            verify(auditLogMapper).toRequest(eq(organizationId), eq(owner.getId()), eq("DEVICE_LOCKED"),
                    eq("Device"), eq(deviceId), isNull(), auditValues.capture());
            assertThat(auditValues.getValue()).containsEntry("serialNumber", SERIAL_NUMBER)
                    .containsEntry("commandUuid", response.commandUuid())
                    .containsEntry("reason", REASON);
            assertThat(auditValues.getValue().toString()).doesNotContain(pin.getValue());
            verify(auditService).logInCurrentTransaction(any());
            // Every OWNER is emailed the lock, never the PIN or the reason.
            assertEmailedBothOwners(EmailTemplateType.DEVICE_LOCK_REQUESTED, pin.getValue());
            // The response names the queued lock, and the PIN, reason and message never reach a log line.
            assertThat(response.requestType()).isEqualTo(DeviceCommandRequestType.DEVICE_LOCK);
            assertThat(response.toString()).doesNotContain(pin.getValue());
            assertNeverLogged(pin.getValue());
            assertNeverLogged(REASON);
            assertNeverLogged("Call Korur");
        }

        @Test
        @DisplayName("A wrong serial answers 400 and queues and audits nothing")
        void wrongSerial_isRefused() {
            // Arrange
            aMac();
            DeviceLockRequest request = new DeviceLockRequest("C02OTHER0001", REASON, null);

            // Act and Assert
            assertThatThrownBy(() -> service.lock(owner, organizationId, deviceId, request))
                    .isInstanceOf(BadRequestException.class);
            verifyNoInteractions(deviceCommandService, auditService, outboxEventService);
        }

        @Test
        @DisplayName("A fourth lock or erase in the hour answers 429 and queues and audits nothing")
        void budgetSpent_isRefused() {
            // Arrange
            aMacWithActionsInWindow(3);
            DeviceLockRequest request = new DeviceLockRequest(SERIAL_NUMBER, REASON, null);

            // Act and Assert
            assertThatThrownBy(() -> service.lock(owner, organizationId, deviceId, request))
                    .isInstanceOf(TooManyRequestsException.class);
            verifyNoInteractions(deviceCommandService, auditService, outboxEventService);
        }

        @Test
        @DisplayName("A device of another organization answers 404 and queues and audits nothing")
        void deviceOfAnotherOrganization_isNotFound() {
            // Arrange: the device-row lock finds no device of the organization.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());
            DeviceLockRequest request = new DeviceLockRequest(SERIAL_NUMBER, REASON, null);

            // Act and Assert
            assertThatThrownBy(() -> service.lock(owner, organizationId, deviceId, request))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(deviceCommandService, auditService, outboxEventService);
        }
    }

    @Nested
    @DisplayName("erase")
    class Erase {

        @Test
        @DisplayName("An OWNER's erase queues an EraseDevice with a fresh PIN, audits it and emails every OWNER")
        void confirmedErase_isQueuedAndAudited() {
            // Arrange
            aMacWithActionsInWindow(0);
            aQueueThatStoresCommands();
            twoOwners();

            // Act
            DeviceActionResponse response = service.erase(owner, organizationId, deviceId,
                    new DeviceEraseRequest(SERIAL_NUMBER.toLowerCase(), REASON));

            // Assert: an EraseDevice with a six-digit PIN kept out of its payload, due in seven days.
            ArgumentCaptor<String> plist = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<String> pin = ArgumentCaptor.forClass(String.class);
            verify(deviceCommandService).enqueueDeviceAction(eq(organizationId), eq(deviceId),
                    eq(DeviceCommandRequestType.ERASE_DEVICE), plist.capture(), pin.capture(), eq(owner.getId()),
                    eq(NOW.plus(Duration.ofDays(7))));
            assertThat(pin.getValue()).matches("[0-9]{6}");
            assertThat(plist.getValue()).contains("EraseDevice").doesNotContain("<key>PIN</key>");
            // One audit row with the serial, the command and the reason, never the PIN.
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<String, Object>> auditValues = ArgumentCaptor.forClass(Map.class);
            verify(auditLogMapper).toRequest(eq(organizationId), eq(owner.getId()), eq("DEVICE_ERASED"),
                    eq("Device"), eq(deviceId), isNull(), auditValues.capture());
            assertThat(auditValues.getValue()).containsEntry("serialNumber", SERIAL_NUMBER)
                    .containsEntry("commandUuid", response.commandUuid())
                    .containsEntry("reason", REASON);
            assertThat(auditValues.getValue().toString()).doesNotContain(pin.getValue());
            verify(auditService).logInCurrentTransaction(any());
            assertEmailedBothOwners(EmailTemplateType.DEVICE_ERASE_REQUESTED, pin.getValue());
            // The response names the queued erase, and the PIN and reason never reach a log line.
            assertThat(response.requestType()).isEqualTo(DeviceCommandRequestType.ERASE_DEVICE);
            assertThat(response.toString()).doesNotContain(pin.getValue());
            assertNeverLogged(pin.getValue());
            assertNeverLogged(REASON);
        }

        @Test
        @DisplayName("A device of another organization answers 404 and queues and audits nothing")
        void deviceOfAnotherOrganization_isNotFound() {
            // Arrange: the device-row lock finds no device of the organization.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());
            DeviceEraseRequest request = new DeviceEraseRequest(SERIAL_NUMBER, REASON);

            // Act and Assert
            assertThatThrownBy(() -> service.erase(owner, organizationId, deviceId, request))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(deviceCommandService, auditService, outboxEventService);
        }

        @Test
        @DisplayName("A wrong serial answers 400 and queues and audits nothing")
        void wrongSerial_isRefused() {
            // Arrange
            aMac();

            // Act and Assert
            assertThatThrownBy(() -> service.erase(owner, organizationId, deviceId,
                    new DeviceEraseRequest("C02OTHER0001", REASON))).isInstanceOf(BadRequestException.class);
            verify(deviceCommandService, never()).enqueueDeviceAction(any(), any(), any(), any(), any(), any(),
                    any());
            verifyNoInteractions(auditService);
        }
    }
}
