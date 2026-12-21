package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import org.springframework.data.domain.Limit;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceEnrollmentQueryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceSignerEnrollment;
import com.korur.oba.shrine.device.dto.LiveEnrollmentRequest;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceEnrollmentRequest;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.mapper.DeviceEnrollmentMapper;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;

/**
 * Purpose:
 * Reads the enrollments of an organization's Macs; see {@link DeviceEnrollmentQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceEnrollmentQueryServiceImpl implements DeviceEnrollmentQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceEnrollmentQueryServiceImpl.class);

    // Every status in which a Mac still uses, or may start to use, an identity of the organization.
    private static final List<DeviceEnrollmentStatus> OPEN_STATUSES = List.of(DeviceEnrollmentStatus.PENDING,
            DeviceEnrollmentStatus.AUTHENTICATED, DeviceEnrollmentStatus.ACTIVE);
    // A command still waiting for the Mac's answer.
    private static final List<DeviceCommandStatus> OPEN_COMMAND_STATUSES =
            List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT, DeviceCommandStatus.NOT_NOW);

    // The statuses of a newer enrollment that is replacing an ACTIVE one.
    private static final List<DeviceEnrollmentStatus> RENEWING_STATUSES = List.of(DeviceEnrollmentStatus.PENDING,
            DeviceEnrollmentStatus.AUTHENTICATED);

    private final DeviceEnrollmentRepository deviceEnrollmentRepository;
    private final DeviceEnrollmentMapper deviceEnrollmentMapper;
    private final DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;
    private final LoggingService loggingService;

    @Override
    public boolean hasOpenEnrollment(UUID organizationId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentQueryServiceLogConstant.OPEN_ENROLLMENT_CHECKING);
        // Any enrollment that is not INACTIVE counts.
        boolean openEnrollmentFound = deviceEnrollmentRepository.existsByOrganizationIdAndStatusIn(organizationId,
                OPEN_STATUSES);
        // Record the answer.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentQueryServiceLogConstant.OPEN_ENROLLMENT_CHECKED, openEnrollmentFound);
        return openEnrollmentFound;
    }

    @Override
    public Optional<DeviceEnrollment> findActiveEnrollment(UUID organizationId, UUID deviceId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentQueryServiceLogConstant.ACTIVE_ENROLLMENT_FINDING, deviceId);
        // Read the one ACTIVE identity of the device, in the organization only.
        Optional<DeviceEnrollment> activeEnrollment = deviceEnrollmentRepository
                .findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId, DeviceEnrollmentStatus.ACTIVE);
        // Record whether the Mac has one.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentQueryServiceLogConstant.ACTIVE_ENROLLMENT_FOUND, deviceId,
                activeEnrollment.isPresent());
        return activeEnrollment;
    }

    @Override
    public List<DeviceEnrollment> listDueForInventory(Instant askedBefore, int limit) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentQueryServiceLogConstant.DUE_INVENTORY_LISTING, askedBefore, limit);
        // DeviceInformation sets the rhythm: an enrollment not asked since the cut-off and with none waiting.
        List<DeviceEnrollment> dueEnrollments = deviceEnrollmentRepository.findDueForInventory(
                DeviceEnrollmentStatus.ACTIVE, DeviceCommandRequestType.DEVICE_INFORMATION, askedBefore,
                OPEN_COMMAND_STATUSES, Limit.of(limit));
        // Record the answer.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentQueryServiceLogConstant.DUE_INVENTORY_LISTED, dueEnrollments.size());
        return dueEnrollments;
    }

    @Override
    public Optional<DeviceSignerEnrollment> findSignerEnrollment(String identityCertificateSha256) {
        // Record what was asked; the fingerprint names a public certificate.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentQueryServiceLogConstant.SIGNER_ENROLLMENT_FINDING, identityCertificateSha256);
        // The fingerprint is unique across every organization.
        Optional<DeviceEnrollment> enrollment =
                deviceEnrollmentRepository.findByIdentityCertificateSha256(identityCertificateSha256);
        // Hand on only what the authentication needs.
        Optional<DeviceSignerEnrollment> signerEnrollment = deviceEnrollmentMapper.toSignerEnrollment(enrollment);
        // Record whether it was found.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentQueryServiceLogConstant.SIGNER_ENROLLMENT_FOUND, signerEnrollment.isPresent());
        return signerEnrollment;
    }

    @Override
    public Optional<LiveEnrollmentRequest> findLiveRequest(UUID organizationId, String clientIdentifierSha256) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentQueryServiceLogConstant.LIVE_REQUEST_FINDING, organizationId);
        // The hash is unique, so at most one request carries it.
        Optional<DeviceEnrollmentRequest> request =
                deviceEnrollmentRequestRepository.findByClientIdentifierSha256(clientIdentifierSha256);
        // Keep it only when it is of this organization, unused and unexpired.
        Optional<LiveEnrollmentRequest> live = selectLive(request, organizationId, Instant.now());
        // Record the answer.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentQueryServiceLogConstant.LIVE_REQUEST_FOUND, organizationId, live.isPresent());
        return live;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeviceEnrollment> listEndingWithoutRenewal(Instant endsBefore) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceEnrollmentQueryServiceLogConstant.EXPIRING_LISTING,
                endsBefore);
        // ACTIVE enrollments ending in the window that no PENDING or AUTHENTICATED renewal replaces.
        List<DeviceEnrollment> ending = deviceEnrollmentRepository.findEndingWithoutRenewal(
                DeviceEnrollmentStatus.ACTIVE, RENEWING_STATUSES, endsBefore);
        // Record the answer.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceEnrollmentQueryServiceLogConstant.EXPIRING_LISTED,
                endsBefore, ending.size());
        return ending;
    }

    private static Optional<LiveEnrollmentRequest> selectLive(Optional<DeviceEnrollmentRequest> request,
                                                              UUID organizationId, Instant now) {
        if (request.isEmpty()) {
            return Optional.empty();
        }
        DeviceEnrollmentRequest found = request.get();
        boolean live = found.getOrganizationId().equals(organizationId)
                && found.getUsedAt() == null
                && found.getExpiresAt().isAfter(now);
        if (!live) {
            return Optional.empty();
        }
        return Optional.of(new LiveEnrollmentRequest(found.getId(), found.getSerialNumber()));
    }
}
