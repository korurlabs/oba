package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceEnrollmentRequest;

/**
 * Purpose:
 * Reads and writes the ClientIdentifiers handed to Macs that ask to enroll.
 *
 * Bigger picture:
 * A Mac presents its ClientIdentifier before the organization is known, so the request is found by
 * the hash of the value, which is unique across all organizations.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Repository
public interface DeviceEnrollmentRequestRepository
        extends JpaRepository<DeviceEnrollmentRequest, UUID>, JpaSpecificationExecutor<DeviceEnrollmentRequest> {

    /**
     * Purpose:
     * Finds the request of a ClientIdentifier by the SHA-256 hash of the value.
     *
     * Bigger picture:
     * The caller hashes the value the Mac presents; the value itself is never stored, so a read of the
     * database cannot replay it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param clientIdentifierSha256 the hash in lowercase hex
     * @return the request, empty when no request has that hash
     */
    Optional<DeviceEnrollmentRequest> findByClientIdentifierSha256(String clientIdentifierSha256);
}
