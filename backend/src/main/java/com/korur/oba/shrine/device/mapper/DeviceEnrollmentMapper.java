package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceSignerEnrollment;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;

/**
 * Purpose:
 * Builds what other domains see of a device enrollment. No push token, push magic or bootstrap token
 * ever leaves through it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class DeviceEnrollmentMapper {

    /**
     * Purpose:
     * Builds the signer view of an enrollment found by its certificate.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollment the enrollment, or empty
     * @return the signer view, empty when the enrollment is
     */
    public Optional<DeviceSignerEnrollment> toSignerEnrollment(Optional<DeviceEnrollment> enrollment) {
        if (enrollment.isEmpty()) {
            return Optional.empty();
        }
        DeviceEnrollment found = enrollment.get();
        return Optional.of(new DeviceSignerEnrollment(found.getId(), found.getOrganizationId(), found.getDeviceId(),
                found.getStatus()));
    }
}
