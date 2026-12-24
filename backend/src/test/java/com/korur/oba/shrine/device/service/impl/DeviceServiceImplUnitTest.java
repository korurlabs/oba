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
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.audit.dto.request.AuditLogRequest;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.dto.request.DeviceOwnerUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Unit tests of {@link DeviceServiceImpl}: assigning the owner of a Mac and keeping the owner the Mac
 * reports as a suggestion.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Owning a managed Mac")
class DeviceServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The Mac whose owner changes.
    private final UUID deviceId = UUID.randomUUID();

    // The person who becomes the owner.
    private final UUID ownerUserId = UUID.randomUUID();

    // The admin making the change.
    private final User actor = User.builder().id(UUID.randomUUID()).build();

    // Answers and locks the device.
    @Mock
    private DeviceRepository deviceRepository;

    // Unused by the owner rules; the real validator needs it.
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    // Unused by the owner rules; the real validator needs it.
    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    // Builds the responses and audit values.
    @Mock
    private DeviceMapper deviceMapper;

    // Answers the membership of the new owner.
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    // Takes the audit row.
    @Mock
    private AuditService auditService;

    // Builds the audit request.
    @Mock
    private AuditLogMapper auditLogMapper;

    // Takes the logs.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private DeviceServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real validator over the mocked repositories.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        DeviceValidator deviceValidator = new DeviceValidator(deviceRepository, deviceEnrollmentRepository,
                deviceEnrollmentRequestRepository, mock(DeviceProfileRepository.class), loggingService);
        service = new DeviceServiceImpl(deviceRepository, deviceValidator, deviceMapper,
                organizationMemberQueryService, auditService, auditLogMapper, loggingService);
    }

    /**
     * Purpose:
     * A live device of the organization without an owner, as the device-row lock returns it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the device
     */
    private Device aDevice() {
        return Device.builder().id(deviceId).organizationId(organizationId).serialNumber("C02TEST0001").build();
    }

    /**
     * Purpose:
     * A membership of the organization with the given state.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param status the membership status
     * @param kind   whether the user is a person or an agent
     * @return the membership
     */
    private OrganizationMember aMember(OrganizationMemberStatus status, UserKind kind) {
        User user = User.builder().id(ownerUserId).kind(kind).status(UserStatus.ACTIVE).build();
        return OrganizationMember.builder().user(user).status(status).build();
    }

    /**
     * Purpose:
     * Setting or changing the owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("assignOwner")
    class AssignOwner {

        /**
         * Purpose:
         * An active person of the organization becomes the owner, and the change is audited after the lock.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An active person becomes the owner and the change is audited")
        void activePerson_becomesOwnerAndIsAudited() {
            // Arrange: the device, the person's membership and the mapper's answers.
            Device device = aDevice();
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));
            when(organizationMemberQueryService.findMember(organizationId, ownerUserId))
                    .thenReturn(Optional.of(aMember(OrganizationMemberStatus.ACTIVE, UserKind.HUMAN)));
            when(deviceRepository.save(device)).thenReturn(device);
            Map<String, Object> before = Map.of(DeviceConstant.AUDIT_FIELD_SERIAL_NUMBER, "before");
            Map<String, Object> after = Map.of(DeviceConstant.AUDIT_FIELD_SERIAL_NUMBER, "after");
            when(deviceMapper.toOwnerAuditValues(device)).thenReturn(before, after);
            AuditLogRequest auditRequest = new AuditLogRequest(organizationId, actor.getId(),
                    DeviceConstant.AUDIT_ACTION_OWNER_ASSIGNED, DeviceConstant.AUDIT_ENTITY_TYPE, deviceId, before, after);
            when(auditLogMapper.toRequest(organizationId, actor.getId(), DeviceConstant.AUDIT_ACTION_OWNER_ASSIGNED,
                    DeviceConstant.AUDIT_ENTITY_TYPE, deviceId, before, after)).thenReturn(auditRequest);
            DeviceOwnerResponse mapped = DeviceOwnerResponse.builder().deviceId(deviceId).build();
            when(deviceMapper.toOwnerResponse(device)).thenReturn(mapped);

            // Act
            DeviceOwnerResponse response = service.assignOwner(actor, organizationId, deviceId,
                    new DeviceOwnerUpdateRequest(ownerUserId));

            // Assert: the owner is set, saved and audited in this transaction, after the device-row lock.
            assertThat(response).isSameAs(mapped);
            ArgumentCaptor<Device> saved = ArgumentCaptor.forClass(Device.class);
            InOrder order = inOrder(deviceRepository, organizationMemberQueryService, auditService);
            order.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            order.verify(organizationMemberQueryService).findMember(organizationId, ownerUserId);
            order.verify(deviceRepository).save(saved.capture());
            order.verify(auditService).logInCurrentTransaction(auditRequest);
            assertThat(saved.getValue().getOwnerUserId()).isEqualTo(ownerUserId);
            verify(auditService, never()).log(any());
        }

        /**
         * Purpose:
         * A user without a membership of the organization is refused, and nothing is saved or audited.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A user of another organization is refused with DEV_NOT_002 and nothing changes")
        void userOfAnotherOrganization_isRefused() {
            // Arrange: the device exists; the user has no membership of its organization.
            Device device = aDevice();
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));
            when(organizationMemberQueryService.findMember(organizationId, ownerUserId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.assignOwner(actor, organizationId, deviceId,
                    new DeviceOwnerUpdateRequest(ownerUserId)))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_DEVICE_OWNER_FOUND.getCode());
            assertThat(device.getOwnerUserId()).isNull();
            verify(deviceRepository, never()).save(any());
            verifyNoInteractions(auditService);
        }

        /**
         * Purpose:
         * A device of another organization answers like a missing one, before any membership is read.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device of another organization is refused with DEV_NOT_001")
        void deviceOfAnotherOrganization_isRefused() {
            // Arrange: the organization has no such device.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.assignOwner(actor, organizationId, deviceId,
                    new DeviceOwnerUpdateRequest(ownerUserId)))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_DEVICE_FOUND.getCode());
            verifyNoInteractions(organizationMemberQueryService, auditService);
        }
    }

    /**
     * Purpose:
     * Keeping the owner a Mac reports.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("recordSuggestedOwner")
    class RecordSuggestedOwner {

        /**
         * Purpose:
         * The reported email is kept trimmed and in lower case, and the assigned owner stays.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A reported email is kept as a suggestion and never changes the owner")
        void reportedEmail_isKeptAsSuggestionOnly() {
            // Arrange: the device has an owner an admin assigned.
            Device device = aDevice();
            device.setOwnerUserId(ownerUserId);
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));

            // Act
            service.recordSuggestedOwner(organizationId, deviceId, "  Ayse.Yilmaz@Example.COM ");

            // Assert
            verify(deviceRepository).save(device);
            assertThat(device.getSuggestedOwnerEmail()).isEqualTo("ayse.yilmaz@example.com");
            assertThat(device.getOwnerUserId()).isEqualTo(ownerUserId);
            verifyNoInteractions(auditService, organizationMemberQueryService);
        }

        /**
         * Purpose:
         * A blank report clears an earlier suggestion.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A blank report clears the suggestion")
        void blankReport_clearsSuggestion() {
            // Arrange: the device holds an earlier suggestion.
            Device device = aDevice();
            device.setSuggestedOwnerEmail("earlier@example.com");
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));

            // Act
            service.recordSuggestedOwner(organizationId, deviceId, "   ");

            // Assert
            assertThat(device.getSuggestedOwnerEmail()).isNull();
        }

        /**
         * Purpose:
         * A report longer than an address can be is dropped rather than stored cut short.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A report longer than an address is dropped")
        void overLongReport_isDropped() {
            // Arrange: a report one character over the limit.
            Device device = aDevice();
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));
            String overLong = "a".repeat(DeviceConstant.SUGGESTED_OWNER_EMAIL_MAX_LENGTH - 11) + "@example.com";

            // Act
            service.recordSuggestedOwner(organizationId, deviceId, overLong);

            // Assert
            assertThat(overLong).hasSize(DeviceConstant.SUGGESTED_OWNER_EMAIL_MAX_LENGTH + 1);
            assertThat(device.getSuggestedOwnerEmail()).isNull();
            verify(deviceRepository).save(eq(device));
        }
    }
}
