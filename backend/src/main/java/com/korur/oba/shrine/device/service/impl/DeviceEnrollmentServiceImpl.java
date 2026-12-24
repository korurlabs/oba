package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceEnrollmentRequestConstant;
import com.korur.oba.shrine.device.constant.service.DeviceEnrollmentServiceLogConstant;
import com.korur.oba.shrine.device.dto.IssuedEnrollment;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceEnrollmentRequest;
import com.korur.oba.shrine.device.helper.DeviceClientIdentifierHelper;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceEnrollmentService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Writes the enrollments of Macs; see {@link DeviceEnrollmentService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class DeviceEnrollmentServiceImpl implements DeviceEnrollmentService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceEnrollmentServiceImpl.class);

    private final DeviceRepository deviceRepository;
    private final DeviceEnrollmentRepository deviceEnrollmentRepository;
    private final DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;
    private final DeviceValidator deviceValidator;
    private final DeviceClientIdentifierHelper deviceClientIdentifierHelper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public UUID recordIssuance(IssuedEnrollment issued) {
        // Record what was asked; the serial, UDID and fingerprint are never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceEnrollmentServiceLogConstant.ISSUANCE_RECORDING,
                issued.enrollmentRequestId());
        // The request must still be unexpired and unused; it may name the enrollment this one renews.
        Instant now = Instant.now();
        DeviceEnrollmentRequest request =
                deviceValidator.ensureRequestOpen(issued.organizationId(), issued.enrollmentRequestId(), now);
        // The Mac's live device, locked first as every change to its enrollments does; a device made
        // here on the Mac's first enrollment is already held by this transaction.
        Optional<Device> existing = deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(
                issued.organizationId(), issued.serialNumber());
        Device device = selectOrCreateDevice(existing, issued);
        // The PENDING enrollment that binds the certificate's fingerprint to the attested Mac.
        DeviceEnrollment enrollment = deviceEnrollmentRepository.save(DeviceEnrollment.builder()
                .organizationId(issued.organizationId())
                .deviceId(device.getId())
                .identityCertificateSha256(issued.certificateSha256())
                .identityCertificateNotAfter(issued.notAfter())
                .attestedSerialNumber(issued.serialNumber())
                .attestedUdid(issued.udid())
                .renewsEnrollmentId(request.getRenewsEnrollmentId())
                .build());
        // Close every unused ClientIdentifier of the serial, this one included.
        int closed = deviceEnrollmentRequestRepository.markUsedBySerial(issued.organizationId(),
                issued.serialNumber(), now);
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceEnrollmentServiceLogConstant.ISSUANCE_RECORDED,
                enrollment.getId(), device.getId(), closed);
        return enrollment.getId();
    }

    private Device selectOrCreateDevice(Optional<Device> existing, IssuedEnrollment issued) {
        if (existing.isPresent()) {
            return existing.get();
        }
        Device created = deviceRepository.saveAndFlush(Device.builder()
                .organizationId(issued.organizationId())
                .serialNumber(issued.serialNumber())
                .udid(issued.udid())
                .build());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceEnrollmentServiceLogConstant.DEVICE_CREATED,
                created.getId(), issued.organizationId());
        return created;
    }

    @Override
    @Transactional
    public String openEnrollmentRequest(UUID organizationId, String serialNumber) {
        // Record what was asked; the serial is never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentServiceLogConstant.ENROLLMENT_REQUEST_OPENING, organizationId);
        // The live first-enrollment requests of the serial, latest expiry first.
        Instant now = Instant.now();
        List<DeviceEnrollmentRequest> liveRequests =
                deviceEnrollmentRequestRepository.findLiveEnrollRequests(organizationId, serialNumber, now);
        // A live request hands out its value again; without one a new request is written.
        String clientIdentifier = selectOrCreateClientIdentifier(organizationId, serialNumber, liveRequests, now);
        // Record the outcome without the value.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceEnrollmentServiceLogConstant.ENROLLMENT_REQUEST_OPENED, organizationId);
        return clientIdentifier;
    }

    private String selectOrCreateClientIdentifier(UUID organizationId, String serialNumber,
            List<DeviceEnrollmentRequest> liveRequests, Instant now) {
        // A value whose hash no longer matches its row (the platform secret changed) cannot be handed out.
        for (DeviceEnrollmentRequest liveRequest : liveRequests) {
            String derived = deviceClientIdentifierHelper.deriveClientIdentifier(organizationId, serialNumber,
                    liveRequest.getExpiresAt());
            if (deviceClientIdentifierHelper.hashClientIdentifier(derived)
                    .equals(liveRequest.getClientIdentifierSha256())) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                        DeviceEnrollmentServiceLogConstant.ENROLLMENT_REQUEST_REUSED, liveRequest.getId());
                return derived;
            }
        }
        // The database keeps microseconds, so the expiry is cut to them before the value is derived from it.
        Instant expiresAt = now.plus(DeviceEnrollmentRequestConstant.ENROLL_REQUEST_LIFETIME)
                .truncatedTo(ChronoUnit.MICROS);
        String created = deviceClientIdentifierHelper.deriveClientIdentifier(organizationId, serialNumber, expiresAt);
        DeviceEnrollmentRequest saved = deviceEnrollmentRequestRepository.save(DeviceEnrollmentRequest.builder()
                .organizationId(organizationId)
                .clientIdentifierSha256(deviceClientIdentifierHelper.hashClientIdentifier(created))
                .serialNumber(serialNumber)
                .expiresAt(expiresAt)
                .build());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceEnrollmentServiceLogConstant.ENROLLMENT_REQUEST_CREATED,
                saved.getId(), organizationId);
        return created;
    }
}
