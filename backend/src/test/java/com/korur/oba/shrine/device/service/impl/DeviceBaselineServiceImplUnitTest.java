package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.audit.dto.request.AuditLogRequest;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.request.DeviceBaselineUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.entity.DeviceBaseline;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.mapper.DeviceBaselineMapper;
import com.korur.oba.shrine.device.repository.DeviceBaselineRepository;
import com.korur.oba.shrine.device.service.DeviceBaselineDeliveryService;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.validator.DeviceBaselineValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins how an OWNER replaces the device baseline: the lock, the version check, the stored row, the audit row and
 * the OWNER emails of a change, and that a request equal to the baseline in force writes nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Changing the device baseline")
class DeviceBaselineServiceImplUnitTest {

    private static final DeviceBaselineEntry DEFAULTS = new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true);
    private static final DeviceBaselineResponse DEFAULT_RESPONSE =
            new DeviceBaselineResponse(true, true, 300, 12, 14, "14.0", null, null, null, null, 0L);

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceBaselineRepository deviceBaselineRepository;

    @Mock
    private DeviceBaselineQueryService deviceBaselineQueryService;

    @Mock
    private DeviceBaselineDeliveryService deviceBaselineDeliveryService;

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

    @Captor
    private ArgumentCaptor<Map<String, Object>> valuesBefore;

    @Captor
    private ArgumentCaptor<Map<String, Object>> valuesAfter;

    private DeviceBaselineServiceImpl service;
    private User actor;

    @BeforeEach
    void setUp() {
        DeviceBaselineMapper mapper = new DeviceBaselineMapper(userQueryService, loggingService);
        service = new DeviceBaselineServiceImpl(deviceBaselineRepository, deviceBaselineQueryService, mapper,
                new DeviceBaselineValidator(loggingService), deviceBaselineDeliveryService, auditService, auditLogMapper,
                organizationMemberQueryService, userQueryService, outboxEventService, loggingService);
        actor = aUser("owner@example.com");
    }

    private static User aUser(String email) {
        User user = User.builder().email(email).build();
        user.setId(UUID.randomUUID());
        return user;
    }

    // A baseline with a ten-minute screen lock and a week to update, otherwise the defaults.
    private static DeviceBaselineUpdateRequest aStricterRequest() {
        return new DeviceBaselineUpdateRequest(true, true, 600, 12, 7, "14.0", 0L);
    }

    // An organization on the defaults whose first change is stored under the given id.
    private void anOrganizationOnTheDefaultsWhoseRowIsSavedAs(UUID baselineId) {
        when(deviceBaselineQueryService.getEffectiveBaseline(organizationId)).thenReturn(DEFAULTS);
        when(deviceBaselineRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());
        when(deviceBaselineRepository.save(any(DeviceBaseline.class))).thenAnswer(invocation -> {
            DeviceBaseline saved = invocation.getArgument(0);
            saved.setId(baselineId);
            return saved;
        });
    }

    @Nested
    @DisplayName("Replacing the device baseline")
    class UpdateBaseline {

        @Test
        @DisplayName("The organization's first change starts its row with every value and who changed it")
        void firstChange_startsTheRow() {
            // Arrange: the organization follows the defaults and has no row.
            DeviceBaselineUpdateRequest request = aStricterRequest();
            anOrganizationOnTheDefaultsWhoseRowIsSavedAs(UUID.randomUUID());

            // Act: the OWNER saves a stricter baseline.
            service.updateBaseline(actor, organizationId, request);

            // Assert: one row of the organization holds every requested value and the OWNER.
            ArgumentCaptor<DeviceBaseline> savedBaseline = ArgumentCaptor.forClass(DeviceBaseline.class);
            verify(deviceBaselineRepository).save(savedBaseline.capture());
            assertThat(savedBaseline.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(savedBaseline.getValue().getScreenLockSeconds()).isEqualTo(600);
            assertThat(savedBaseline.getValue().getUpdateDeadlineDays()).isEqualTo(7);
            assertThat(savedBaseline.getValue().getMinimumPasswordLength()).isEqualTo(12);
            assertThat(savedBaseline.getValue().getMinimumMacosVersion()).isEqualTo("14.0");
            assertThat(savedBaseline.getValue().isFileVaultRequired()).isTrue();
            assertThat(savedBaseline.getValue().isFirewallEnabled()).isTrue();
            assertThat(savedBaseline.getValue().getUpdatedByUserId()).isEqualTo(actor.getId());
        }

        @Test
        @DisplayName("A later change updates the organization's stored row, so it keeps its id")
        void laterChange_updatesTheStoredRow() {
            // Arrange: the organization set a baseline before.
            UUID baselineId = UUID.randomUUID();
            DeviceBaseline storedBaseline = DeviceBaseline.builder()
                    .organizationId(organizationId)
                    .fileVaultRequired(true)
                    .firewallEnabled(true)
                    .screenLockSeconds(300)
                    .minimumPasswordLength(12)
                    .updateDeadlineDays(14)
                    .minimumMacosVersion("14.0")
                    .build();
            storedBaseline.setId(baselineId);
            // The stored row is at version 1, which the OWNER read.
            DeviceBaselineUpdateRequest request = new DeviceBaselineUpdateRequest(true, false, 300, 12, 14, "14.0",
                    1L);
            when(deviceBaselineQueryService.getEffectiveBaseline(organizationId)).thenReturn(
                    new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", false));
            when(deviceBaselineRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(storedBaseline));
            when(deviceBaselineRepository.save(storedBaseline)).thenReturn(storedBaseline);

            // Act: the OWNER stops enforcing the firewall.
            service.updateBaseline(actor, organizationId, request);

            // Assert: the stored row itself carries the new value.
            verify(deviceBaselineRepository).save(storedBaseline);
            assertThat(storedBaseline.getId()).isEqualTo(baselineId);
            assertThat(storedBaseline.isFirewallEnabled()).isFalse();
        }

        @Test
        @DisplayName("A change writes one audit row with the baseline before and after, in the change's transaction")
        void change_writesOneAuditRow() {
            // Arrange: the organization follows the defaults.
            UUID baselineId = UUID.randomUUID();
            DeviceBaselineUpdateRequest request = aStricterRequest();
            anOrganizationOnTheDefaultsWhoseRowIsSavedAs(baselineId);
            AuditLogRequest auditRequest = new AuditLogRequest(organizationId, actor.getId(), "DEVICE_BASELINE_CHANGED",
                    "DeviceBaseline", baselineId, null, null);
            when(auditLogMapper.toRequest(any(), any(), any(), any(), any(), anyMap(), anyMap()))
                    .thenReturn(auditRequest);

            // Act: the OWNER saves a stricter baseline.
            service.updateBaseline(actor, organizationId, request);

            // Assert: the audit row names the change, the row and both versions of the screen lock.
            verify(auditLogMapper).toRequest(eq(organizationId),
                    eq(actor.getId()),
                    eq("DEVICE_BASELINE_CHANGED"),
                    eq("DeviceBaseline"), eq(baselineId),
                    valuesBefore.capture(), valuesAfter.capture());
            assertThat(valuesBefore.getValue()).containsEntry("screenLockSeconds", 300);
            assertThat(valuesAfter.getValue()).containsEntry("screenLockSeconds", 600);
            verify(auditService).logInCurrentTransaction(auditRequest);
        }

        @Test
        @DisplayName("A change emails every active OWNER once through the outbox, naming who changed it")
        void change_emailsEveryOwner() {
            // Arrange: the organization has two active OWNERs.
            DeviceBaselineUpdateRequest request = aStricterRequest();
            anOrganizationOnTheDefaultsWhoseRowIsSavedAs(UUID.randomUUID());
            User otherOwner = aUser("second-owner@example.com");
            Set<UUID> owners = new LinkedHashSet<>(List.of(actor.getId(), otherOwner.getId()));
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.OWNER))).thenReturn(owners);
            when(userQueryService.getUserEntityById(actor.getId())).thenReturn(actor);
            when(userQueryService.getUserEntityById(otherOwner.getId())).thenReturn(otherOwner);

            // Act: the OWNER saves a stricter baseline.
            service.updateBaseline(actor, organizationId, request);

            // Assert: two owner emails of the baseline change template, each to one OWNER and naming the actor.
            ArgumentCaptor<OutboxCreateDTO> emails = ArgumentCaptor.forClass(OutboxCreateDTO.class);
            verify(outboxEventService, times(2)).create(emails.capture());
            List<String> recipients = new ArrayList<>();
            for (OutboxCreateDTO email : emails.getAllValues()) {
                EmailRequest emailRequest = (EmailRequest) email.payload();
                assertThat(email.outboxEventType()).isEqualTo(OutboxEventType.ULAK_DEVICE_OWNER_EMAIL);
                assertThat(emailRequest.emailTemplateType()).isEqualTo(EmailTemplateType.DEVICE_BASELINE_CHANGED);
                assertThat(emailRequest.variables()).containsEntry("changedBy", "owner@example.com");
                recipients.addAll(emailRequest.recipients());
            }
            assertThat(recipients).containsExactly("owner@example.com", "second-owner@example.com");
        }

        @Test
        @DisplayName("A request equal to the baseline in force writes, audits and emails nothing")
        void unchangedRequest_writesNothing() {
            // Arrange: the organization follows the defaults and the request repeats them.
            when(deviceBaselineQueryService.getEffectiveBaseline(organizationId)).thenReturn(DEFAULTS);
            when(deviceBaselineQueryService.getBaseline(organizationId)).thenReturn(DEFAULT_RESPONSE);
            DeviceBaselineUpdateRequest request = new DeviceBaselineUpdateRequest(true, true, 300, 12, 14, "14.0", 0L);

            // Act: the OWNER saves without changing anything.
            DeviceBaselineResponse baseline = service.updateBaseline(actor, organizationId, request);

            // Assert: no row, no audit row and no email; the organization still follows the defaults.
            verify(deviceBaselineRepository, never()).save(any());
            verifyNoInteractions(deviceBaselineDeliveryService, auditService, auditLogMapper,
                    organizationMemberQueryService, outboxEventService);
            assertThat(baseline).isEqualTo(DEFAULT_RESPONSE);
        }

        @Test
        @DisplayName("A change made from an older copy than the stored row is refused with 409 and writes nothing")
        void staleVersion_isRefused() {
            // Arrange: the stored row is at version 3, the OWNER read version 2.
            DeviceBaseline storedBaseline = DeviceBaseline.builder()
                    .organizationId(organizationId)
                    .version(3L)
                    .build();
            when(deviceBaselineRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(storedBaseline));
            DeviceBaselineUpdateRequest request = new DeviceBaselineUpdateRequest(true, false, 600, 12, 7, "14.0",
                    2L);

            // Act and Assert: the change is refused with DEV_STA_005.
            assertThatThrownBy(() -> service.updateBaseline(actor, organizationId, request))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDeviceError.STA_DEVICE_BASELINE_VERSION_OUTDATED.getCode());
            verify(deviceBaselineRepository, never()).save(any());
            verifyNoInteractions(deviceBaselineQueryService, auditService, auditLogMapper);
        }

        @Test
        @DisplayName("A first change made from the defaults after another OWNER stored the row is refused with 409")
        void changeFromTheDefaults_afterAnotherOwnerStoredTheRow_isRefused() {
            // Arrange: the OWNER read the defaults (version 0); meanwhile another OWNER stored the first row.
            DeviceBaseline rowOfTheOtherOwner = DeviceBaseline.builder()
                    .organizationId(organizationId)
                    .build();
            when(deviceBaselineRepository.findByOrganizationId(organizationId))
                    .thenReturn(Optional.of(rowOfTheOtherOwner));

            // Act and Assert: the change based on the defaults is refused instead of overwriting the stored row.
            assertThatThrownBy(() -> service.updateBaseline(actor, organizationId, aStricterRequest()))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDeviceError.STA_DEVICE_BASELINE_VERSION_OUTDATED.getCode());
            verify(deviceBaselineRepository, never()).save(any());
        }

        @Test
        @DisplayName("A change is delivered to the Macs after the row is stored, under the baseline lock")
        void change_isDeliveredAfterTheSave() {
            // Arrange: the organization follows the defaults.
            DeviceBaselineUpdateRequest request = aStricterRequest();
            anOrganizationOnTheDefaultsWhoseRowIsSavedAs(UUID.randomUUID());

            // Act: the OWNER saves a stricter baseline.
            service.updateBaseline(actor, organizationId, request);

            // Assert: lock, save, then delivery for the organization.
            InOrder order = inOrder(deviceBaselineRepository, deviceBaselineDeliveryService);
            order.verify(deviceBaselineRepository).lockBaseline("ulak-baseline:" + organizationId);
            order.verify(deviceBaselineRepository).save(any(DeviceBaseline.class));
            order.verify(deviceBaselineDeliveryService).deliverBaseline(organizationId);
        }

        @Test
        @DisplayName("The baseline lock is taken before the stored row and the baseline in force are read")
        void lock_comesBeforeTheRead() {
            // Arrange: the organization follows the defaults and the request repeats them.
            when(deviceBaselineQueryService.getEffectiveBaseline(organizationId)).thenReturn(DEFAULTS);

            // Act: the OWNER saves.
            service.updateBaseline(actor, organizationId,
                    new DeviceBaselineUpdateRequest(true, true, 300, 12, 14, "14.0", 0L));

            // Assert: the lock on the organization's key comes first.
            InOrder order = inOrder(deviceBaselineRepository, deviceBaselineQueryService);
            order.verify(deviceBaselineRepository).lockBaseline("ulak-baseline:" + organizationId);
            order.verify(deviceBaselineRepository).findByOrganizationId(organizationId);
            order.verify(deviceBaselineQueryService).getEffectiveBaseline(organizationId);
        }

        @Test
        @DisplayName("The answer is the baseline in force after the change, read once it is stored")
        void change_answersTheNewBaseline() {
            // Arrange: the organization follows the defaults; once stored, the change is read back with its editor.
            DeviceBaselineUpdateRequest request = aStricterRequest();
            anOrganizationOnTheDefaultsWhoseRowIsSavedAs(UUID.randomUUID());
            DeviceBaselineResponse stored = new DeviceBaselineResponse(true, true, 600, 12, 7, "14.0",
                    Instant.parse("2026-12-22T09:30:00Z"), actor.getId(), "Ayse", "Yilmaz", 1L);
            when(deviceBaselineQueryService.getBaseline(organizationId)).thenReturn(stored);

            // Act: the OWNER saves a stricter baseline.
            DeviceBaselineResponse baseline = service.updateBaseline(actor, organizationId, request);

            // Assert: the response is the baseline read after the save.
            assertThat(baseline).isEqualTo(stored);
            InOrder order = inOrder(deviceBaselineRepository, deviceBaselineQueryService);
            order.verify(deviceBaselineRepository).save(any(DeviceBaseline.class));
            order.verify(deviceBaselineQueryService).getBaseline(organizationId);
        }
    }
}
