package com.korur.oba.connect.cloudflare.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.constant.validator.CloudflareConnectionValidatorLogConstant;
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;
import com.korur.oba.connect.cloudflare.exception.ExceptionDomainCloudflareError;
import com.korur.oba.connect.cloudflare.repository.CloudflareConnectionRepository;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks the rules of an organization's Cloudflare connection that a request annotation cannot express: the
 * connection's organization, one connection per organization, one organization per Access application and
 * the version an update is based on.
 *
 * Bigger picture:
 * Each refusal logs why with the ids and throws, so the services call these methods first and never inline
 * a check.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class CloudflareConnectionValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CloudflareConnectionValidator.class);

    private final CloudflareConnectionRepository cloudflareConnectionRepository;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the organization has the connection and returns it locked until the transaction ends.
     *
     * Bigger picture:
     * A connection of another organization is a missing one, so its id reveals nothing to another tenant.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @return the locked connection
     * @throws NotFoundException NOT_CLOUDFLARE_CONNECTION_FOUND if the organization has no such connection
     */
    public CloudflareConnection ensureConnectionExistsForUpdate(UUID organizationId, UUID connectionId) {
        return cloudflareConnectionRepository.findByIdAndOrganizationIdForUpdate(connectionId, organizationId)
                .orElseThrow(() -> {
                    loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                            CloudflareConnectionValidatorLogConstant.CONNECTION_NOT_FOUND, connectionId);
                    return new NotFoundException(ExceptionDomainCloudflareError.NOT_CLOUDFLARE_CONNECTION_FOUND);
                });
    }

    /**
     * Purpose:
     * Ensures the organization has no connection yet.
     *
     * Bigger picture:
     * Posture requests of one organization come through one Access application, so a second connection
     * would leave it unclear which one Ulak trusts. The unique constraint on organization_id backs this
     * check against a concurrent create.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId organization of the request
     * @throws ConflictException STA_CLOUDFLARE_CONNECTION_EXISTS if the organization already has a connection
     */
    public void ensureNoConnectionYet(UUID organizationId) {
        Optional<CloudflareConnection> existing = cloudflareConnectionRepository.findByOrganizationId(organizationId);
        // An existing connection refuses the create.
        if (existing.isPresent()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    CloudflareConnectionValidatorLogConstant.CONNECTION_EXISTS, existing.get().getId());
            throw new ConflictException(ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_EXISTS);
        }
    }

    /**
     * Purpose:
     * Ensures no other connection trusts the same Access application.
     *
     * Bigger picture:
     * The AUD tag decides the organization of a posture request, so two organizations with one tag would
     * let one read the other's Macs. The unique constraint on aud_tag backs this check against a concurrent
     * write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param audTag       the AUD tag to be stored
     * @param connectionId the connection being updated, or null on create
     * @throws ConflictException STA_CLOUDFLARE_ACCESS_APPLICATION_TAKEN if another connection holds the tag
     */
    public void ensureAccessApplicationFree(String audTag, UUID connectionId) {
        Optional<CloudflareConnection> holder = cloudflareConnectionRepository.findByAudTag(audTag);
        // A tag held by a connection other than the one being written refuses the write.
        if (holder.isPresent() && !holder.get().getId().equals(connectionId)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    CloudflareConnectionValidatorLogConstant.ACCESS_APPLICATION_TAKEN, holder.get().getId());
            throw new ConflictException(ExceptionDomainCloudflareError.STA_CLOUDFLARE_ACCESS_APPLICATION_TAKEN);
        }
    }

    /**
     * Purpose:
     * Ensures the update is based on the stored version of the connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param connection the locked connection
     * @param version    the version the admin read
     * @throws ConflictException STA_CLOUDFLARE_CONNECTION_VERSION_OUTDATED if someone saved it since
     */
    public void ensureVersion(CloudflareConnection connection, long version) {
        // A version other than the stored one means another admin saved since: refuse instead of overwriting.
        if (version != connection.getVersion()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    CloudflareConnectionValidatorLogConstant.VERSION_OUTDATED, connection.getId(), version,
                    connection.getVersion());
            throw new ConflictException(ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_VERSION_OUTDATED);
        }
    }
}
