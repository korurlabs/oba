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
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceRetireConstant;
import com.korur.oba.shrine.device.dto.request.DeviceRetireRequest;
import com.korur.oba.shrine.device.dto.response.DeviceActionResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.helper.DeviceHelper;
import com.korur.oba.shrine.device.mapper.DeviceActionMapper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.validator.DeviceActionValidator;
import com.korur.oba.shrine.device.validator.DeviceRetireValidator;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Retires Macs with the real validators and mapper over mocked repositories, the command queue and the
 * audit log, so the order of the locks and what reaches the command, the audit row, the emails and the
 * logs are those the service writes.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Retiring a Mac")
class DeviceRetireServiceImplUnitTest {

    private static final String SERIAL_NUMBER = "C02XK1ABJGH5";
    private static final String REASON = "Owner left the company";
    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final Instant WINDOW_START = NOW.minus(Duration.ofHours(1));

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();
    private final UUID enrollmentId = UUID.randomUUID();
    private final UUID leaverId = UUID.randomUUID();
    private final User owner = User.builder().id(UUID.randomUUID()).email("owner@example.com").build();

    @Mock
    private DeviceRepository deviceRepository;
    @Mock
    private DeviceCommandRepository deviceCommandRepository;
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

    private DeviceRetireServiceImpl service;
    private Device device;

    @BeforeEach
    void setUp() {
        DeviceValidator deviceValidator = new DeviceValidator(deviceRepository, deviceEnrollmentRepository,
                deviceEnrollmentRequestRepository, mock(DeviceProfileRepository.class), loggingService);
        service = new DeviceRetireServiceImpl(deviceRepository, deviceCommandRepository, deviceEnrollmentRepository,
                deviceCommandService, deviceValidator, new DeviceActionValidator(loggingService),
                new DeviceRetireValidator(loggingService), new DeviceActionMapper(new DeviceHelper(loggingService)),
                new DeviceActionCommandBuilder(loggingService), auditService, auditLogMapper, organizationMemberQueryService,
                userQueryService, outboxEventService, loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
        device = Device.builder().id(deviceId).organizationId(organizationId).serialNumber(SERIAL_NUMBER)
                .ownerUserId(leaverId).build();
    }

    /**
     * Arranges an enrolled Mac of the organization under the device-row lock, owned by the leaver.
     */
    private void anEnrolledMac() {
        when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                .thenReturn(Optional.of(device));
        DeviceEnrollment active = DeviceEnrollment.builder().id(enrollmentId).organizationId(organizationId)
                .deviceId(deviceId).status(DeviceEnrollmentStatus.ACTIVE).build();
        when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.of(active));
    }

    /**
     * Arranges whether the Mac's ACTIVE enrollment already has a retirement.
     */
    private void retirementAlreadyAsked(boolean asked) {
        when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndDeadlineAtIsNotNullAndStatusIn(
                enrollmentId, DeviceCommandRequestType.REMOVE_PROFILE, DeviceRetireConstant.RETIREMENT_ASKED_STATUSES))
                .thenReturn(asked);
    }

    /**
     * Arranges the organization's retirements and forced deactivations in the hour.
     */
    private void budgetUse(long retirements, long forced) {
        when(deviceCommandRepository.countByOrganizationIdAndRequestTypeAndDeadlineAtIsNotNullAndCreatedAtGreaterThanEqual(
                organizationId, DeviceCommandRequestType.REMOVE_PROFILE, WINDOW_START)).thenReturn(retirements);
        when(deviceEnrollmentRepository.countByOrganizationIdAndDeactivationReasonAndDeactivatedAtGreaterThanEqual(
                organizationId, DeviceDeactivationReason.FORCED, WINDOW_START)).thenReturn(forced);
    }

    /**
     * Makes the queue return the QUEUED command it stores, with the type, profile, requester and deadline it
     * is given.
     */
    private void aQueueThatStoresCommands() {
        when(deviceCommandService.enqueueRequestedProfileCommand(eq(organizationId), eq(deviceId),
                any(DeviceCommandRequestType.class), anyString(), anyString(), any(UUID.class), any(Instant.class),
                eq(true)))
                .thenAnswer(invocation -> DeviceCommand.builder()
                        .commandUuid(UUID.randomUUID())
                        .requestType(invocation.getArgument(2))
                        .profileIdentifier(invocation.getArgument(4))
                        .requestedByUserId(invocation.getArgument(5))
                        .deadlineAt(invocation.getArgument(6))
                        .status(DeviceCommandStatus.QUEUED)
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
     * Fails when any log argument holds the text.
     */
    private void assertNeverLogged(String text) {
        for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
            for (Object argument : invocation.getArguments()) {
                assertThat(String.valueOf(argument)).doesNotContain(text);
            }
        }
    }

    /**
     * Fails unless nothing was queued, audited or emailed.
     */
    private void assertNothingWritten() {
        verifyNoInteractions(deviceCommandService, auditService, outboxEventService);
        assertThat(device.getOwnerUserId()).isEqualTo(leaverId);
    }

    @Nested
    @DisplayName("Retiring a Mac for an OWNER")
    class Retire {

        @Test
        @DisplayName("Queues the removal of the enrollment profile, ends the owner link, audits it and emails every OWNER")
        void confirmedRetirement_isQueuedAndAudited() {
            // Arrange: an enrolled Mac, not being retired, with two retirements in the hour.
            anEnrolledMac();
            retirementAlreadyAsked(false);
            budgetUse(1, 1);
            aQueueThatStoresCommands();
            twoOwners();

            // Act: the OWNER retires the Mac, typing its serial back.
            DeviceActionResponse response = service.retire(owner, organizationId, deviceId,
                    new DeviceRetireRequest(" c02xk1abjgh5 ", REASON));

            // Assert: the destructive-action lock comes before the device-row lock.
            InOrder locks = inOrder(deviceCommandRepository, deviceRepository);
            locks.verify(deviceCommandRepository).lockDestructiveActions("ulak-destructive:" + organizationId);
            locks.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            // A RemoveProfile of the Ulak enrollment profile, asked by the OWNER and due in seven days.
            // The requester and the deadline go to the queue, which stores them with the command.
            ArgumentCaptor<String> plist = ArgumentCaptor.forClass(String.class);
            verify(deviceCommandService).enqueueRequestedProfileCommand(eq(organizationId), eq(deviceId),
                    eq(DeviceCommandRequestType.REMOVE_PROFILE), plist.capture(), eq("com.korur.ulak.enrollment"),
                    eq(owner.getId()), eq(NOW.plus(Duration.ofDays(7))), eq(true));
            assertThat(plist.getValue()).contains("RemoveProfile").contains("com.korur.ulak.enrollment");
            assertThat(response.requestType()).isEqualTo(DeviceCommandRequestType.REMOVE_PROFILE);
            assertThat(response.deadlineAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
            // The owner link is ended.
            assertThat(device.getOwnerUserId()).isNull();
            // One audit row with the former owner, the serial, the command and the reason.
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<String, Object>> oldValues = ArgumentCaptor.forClass(Map.class);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<String, Object>> newValues = ArgumentCaptor.forClass(Map.class);
            verify(auditLogMapper).toRequest(eq(organizationId), eq(owner.getId()), eq("DEVICE_RETIRED"),
                    eq("Device"), eq(deviceId), oldValues.capture(), newValues.capture());
            assertThat(oldValues.getValue()).containsEntry("ownerUserId", leaverId);
            assertThat(newValues.getValue()).containsEntry("serialNumber", SERIAL_NUMBER)
                    .containsEntry("commandUuid", response.commandUuid())
                    .containsEntry("reason", REASON);
            verify(auditService).logInCurrentTransaction(any());
            // Every OWNER is emailed the retirement, never the reason.
            ArgumentCaptor<OutboxCreateDTO> events = ArgumentCaptor.forClass(OutboxCreateDTO.class);
            verify(outboxEventService, Mockito.times(2)).create(events.capture());
            List<String> recipients = new ArrayList<>();
            for (OutboxCreateDTO event : events.getAllValues()) {
                EmailRequest email = (EmailRequest) event.payload();
                assertThat(email.emailTemplateType()).isEqualTo(EmailTemplateType.DEVICE_RETIRE_REQUESTED);
                assertThat(email.variables().toString()).doesNotContain(REASON);
                recipients.addAll(email.recipients());
            }
            assertThat(recipients).containsExactlyInAnyOrder("owner@example.com", "second-owner@example.com");
            // The serial, the reason and the requester never reach a log line.
            assertNeverLogged(SERIAL_NUMBER);
            assertNeverLogged(REASON);
            assertNeverLogged(owner.getId().toString());
        }

        @Test
        @DisplayName("A device of another organization answers 404 and queues, audits and emails nothing")
        void deviceOfAnotherOrganization_isNotFound() {
            // Arrange: the device-row lock finds no device of the organization.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the refusal names the missing device.
            assertThatThrownBy(() -> service.retire(owner, organizationId, deviceId,
                    new DeviceRetireRequest(SERIAL_NUMBER, REASON)))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo("DEV_NOT_001");
            assertNothingWritten();
        }

        @Test
        @DisplayName("A wrong serial answers 400 and queues, audits and emails nothing")
        void wrongSerial_isRefused() {
            // Arrange: an enrolled Mac whose serial differs from the one typed back.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));

            // Act and Assert: the refusal names the serial mismatch.
            assertThatThrownBy(() -> service.retire(owner, organizationId, deviceId,
                    new DeviceRetireRequest("C02OTHERMAC1", REASON)))
                    .isInstanceOf(BadRequestException.class)
                    .extracting("errorCode").isEqualTo("DEV_API_001");
            assertNothingWritten();
        }

        @Test
        @DisplayName("A Mac without an ACTIVE enrollment answers 409 and queues, audits and emails nothing")
        void unenrolledMac_isRefused() {
            // Arrange: the Mac has no ACTIVE enrollment.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.empty());

            // Act and Assert: the refusal names the missing enrollment.
            assertThatThrownBy(() -> service.retire(owner, organizationId, deviceId,
                    new DeviceRetireRequest(SERIAL_NUMBER, REASON)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode").isEqualTo("DEV_STA_001");
            assertNothingWritten();
        }

        @Test
        @DisplayName("A Mac already being retired answers 409 and spends no budget")
        void retirementInProgress_isRefused() {
            // Arrange: the Mac's enrollment already has a retirement.
            anEnrolledMac();
            retirementAlreadyAsked(true);

            // Act and Assert: the refusal names the retirement in progress.
            assertThatThrownBy(() -> service.retire(owner, organizationId, deviceId,
                    new DeviceRetireRequest(SERIAL_NUMBER, REASON)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode").isEqualTo("DEV_STA_004");
            assertNothingWritten();
            verify(deviceCommandRepository, never())
                    .countByOrganizationIdAndRequestTypeAndDeadlineAtIsNotNullAndCreatedAtGreaterThanEqual(any(),
                            any(), any());
        }

        @Test
        @DisplayName("A fourth retirement in the hour answers 429 and queues, audits and emails nothing")
        void retirementBudgetSpent_isRefused() {
            // Arrange: three retirements in the hour spend the budget.
            anEnrolledMac();
            retirementAlreadyAsked(false);
            budgetUse(3, 0);

            // Act and Assert: the refusal is the generic budget answer.
            assertThatThrownBy(() -> service.retire(owner, organizationId, deviceId,
                    new DeviceRetireRequest(SERIAL_NUMBER, REASON)))
                    .isInstanceOf(TooManyRequestsException.class);
            assertNothingWritten();
        }

        @Test
        @DisplayName("Forced deactivations count against the retirement budget")
        void forcedDeactivationsSpendBudget_isRefused() {
            // Arrange: one retirement and two forced deactivations in the hour spend the budget.
            anEnrolledMac();
            retirementAlreadyAsked(false);
            budgetUse(1, 2);

            // Act and Assert: the refusal is the generic budget answer.
            assertThatThrownBy(() -> service.retire(owner, organizationId, deviceId,
                    new DeviceRetireRequest(SERIAL_NUMBER, REASON)))
                    .isInstanceOf(TooManyRequestsException.class);
            assertNothingWritten();
        }
    }

    @Nested
    @DisplayName("Finishing a retirement when the Mac checks out")
    class FinishRetirement {

        @Test
        @DisplayName("A Mac being retired is soft deleted after its UNENROLLED status is written")
        void retiringMac_isDeleted() {
            // Arrange: the enrollment that checked out has a retirement.
            retirementAlreadyAsked(true);

            // Act: the ended management is checked for a retirement.
            boolean retired = service.finishRetirement(device, enrollmentId);

            // Assert: the device's state is written before the soft delete marks the row deleted.
            assertThat(retired).isTrue();
            InOrder writes = inOrder(deviceRepository);
            writes.verify(deviceRepository).saveAndFlush(device);
            writes.verify(deviceRepository).delete(device);
        }

        @Test
        @DisplayName("A Mac that checks out without a retirement stays listed")
        void macWithoutRetirement_staysListed() {
            // Arrange: the enrollment that checked out has no retirement.
            retirementAlreadyAsked(false);

            // Act: the ended management is checked for a retirement.
            boolean retired = service.finishRetirement(device, enrollmentId);

            // Assert: nothing is deleted.
            assertThat(retired).isFalse();
            verify(deviceRepository, never()).delete(any(Device.class));
        }
    }
}
