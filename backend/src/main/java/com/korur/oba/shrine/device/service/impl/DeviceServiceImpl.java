package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.service.DeviceServiceLogConstant;
import com.korur.oba.shrine.device.dto.request.DeviceOwnerUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceService;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Writes who owns a managed Mac; see {@link DeviceService}.
 *
 * Bigger picture:
 * Loads the device by id and organization under its row lock, so another organization's device reads as
 * missing and an owner change never interleaves with another change to the same Mac. The membership of
 * the new owner is read through {@link OrganizationMemberQueryService}, never the organization's
 * repositories.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class DeviceServiceImpl implements DeviceService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceServiceImpl.class);

    private final DeviceRepository deviceRepository;
    private final DeviceValidator deviceValidator;
    private final DeviceMapper deviceMapper;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DeviceOwnerResponse assignOwner(User actor, UUID organizationId, UUID deviceId,
                                           DeviceOwnerUpdateRequest request) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceServiceLogConstant.OWNER_ASSIGNING, deviceId,
                request.ownerUserId());
        // A device of another organization answers like a missing one; the row stays locked until commit.
        Device device = deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // The new owner's membership of the device's organization, if any.
        OrganizationMember ownerMember = organizationMemberQueryService
                .findMember(organizationId, request.ownerUserId()).orElse(null);
        // Only an active person of the organization can answer for the Mac.
        deviceValidator.ensureOwnerIsActivePerson(organizationId, request.ownerUserId(), ownerMember);
        // Who owned the Mac before, for the audit row.
        Map<String, Object> oldValues = deviceMapper.toOwnerAuditValues(device);
        // Assign the owner.
        device.setOwnerUserId(request.ownerUserId());
        device = deviceRepository.save(device);
        // One audit row for the change, committed with it.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                DeviceConstant.AUDIT_ACTION_OWNER_ASSIGNED, DeviceConstant.AUDIT_ENTITY_TYPE, deviceId, oldValues,
                deviceMapper.toOwnerAuditValues(device)));
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceServiceLogConstant.OWNER_ASSIGNED, deviceId,
                request.ownerUserId(), actor.getId());
        return deviceMapper.toOwnerResponse(device);
    }

    @Override
    @Transactional
    public void recordSuggestedOwner(UUID organizationId, UUID deviceId, String reportedEmail) {
        // Record what was asked, without the email.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceServiceLogConstant.SUGGESTED_OWNER_RECORDING,
                deviceId);
        // A device of another organization answers like a missing one; the row stays locked until commit.
        Device device = deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // The report in the form an admin compares with member emails, or none.
        String suggestedOwnerEmail = selectSuggestedOwnerEmail(reportedEmail);
        // Keep it as a suggestion only; the owner stays as an admin set it.
        device.setSuggestedOwnerEmail(suggestedOwnerEmail);
        deviceRepository.save(device);
        // Record the outcome without the email.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceServiceLogConstant.SUGGESTED_OWNER_RECORDED,
                deviceId, suggestedOwnerEmail != null);
    }

    /**
     * Turns the email a Mac reports into the stored suggestion: trimmed and in lower case, or null when it
     * is blank or longer than an address can be. The Mac controls the value, so one that cannot be an
     * address is dropped rather than stored cut short.
     */
    private String selectSuggestedOwnerEmail(String reportedEmail) {
        if (reportedEmail == null) {
            return null;
        }
        String email = reportedEmail.trim().toLowerCase(Locale.ROOT);
        if (email.isEmpty() || email.length() > DeviceConstant.SUGGESTED_OWNER_EMAIL_MAX_LENGTH) {
            return null;
        }
        return email;
    }
}
