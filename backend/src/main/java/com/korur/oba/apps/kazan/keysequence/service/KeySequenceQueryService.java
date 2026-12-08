package com.korur.oba.apps.kazan.keysequence.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.keysequence.enums.KeySequenceKind;

/**
 * Purpose:
 * Reads the key sequences of an organization: the prefix in force for new keys of a kind.
 *
 * Bigger picture:
 * Called by the creates that number an item, after they took the number, and by the settings reads of compliance and
 * vulnerabilities. An organization without a row for a kind reads as the kind's default prefix, so nobody has to save
 * settings before creating an item. Writes go through {@link KeySequenceService}; the implementation is
 * {@link com.korur.oba.apps.kazan.keysequence.service.impl.KeySequenceQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface KeySequenceQueryService {

    /**
     * Purpose:
     * Returns the prefix in force for new keys of a kind in the organization.
     *
     * Bigger picture:
     * A create reads it after {@link KeySequenceService#nextNumber} in the same transaction, so a prefix change that
     * committed first is used.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param kind           the kind whose prefix is read
     * @return the saved prefix, or the kind's default prefix when the organization saved none
     */
    String getPrefix(UUID organizationId, KeySequenceKind kind);
}
