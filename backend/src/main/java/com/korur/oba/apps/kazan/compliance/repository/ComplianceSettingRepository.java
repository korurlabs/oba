package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceSetting;

/**
 * Purpose:
 * Reads and writes the {@link ComplianceSetting} row of an organization, keyed by
 * organization ID: its control key prefix and its control key counter.
 *
 * Bigger picture:
 * Gives every control its key, such as KCTL-23. An organization without a row has the
 * default control key prefix and counter 0. Both writes are native upserts, so the
 * first write creates the row without a race. Used by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingServiceImpl}, which also
 * numbers each new control, and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Repository
public interface ComplianceSettingRepository extends JpaRepository<ComplianceSetting, UUID> {

    /**
     * Purpose:
     * Raises the organization's control key counter by 1 and returns the new value,
     * the number of the control being created. Creates the settings row with the
     * default prefix and counter 1 when the organization has none.
     *
     * Bigger picture:
     * The upsert takes the row lock, so concurrent creates in one organization wait
     * for each other and get distinct numbers. Called inside the create transaction,
     * so a failed insert of the control rolls the number back. A native INSERT ...
     * RETURNING, read as the query's result as
     * {@link com.korur.oba.apps.kazan.vulnerability.repository.VulnerabilitySettingRepository#incrementAndGetKeyCounter}
     * does, so it carries no Modifying annotation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization whose counter is raised
     * @return the new counter value, from 1
     */
    // Native SQL: INSERT ... ON CONFLICT DO UPDATE ... RETURNING raises and reads the counter in one statement,
    // so two concurrent creates never get the same number; JPQL has neither ON CONFLICT nor RETURNING.
    @Query(value = """
            INSERT INTO kazan.compliance_settings (organization_id, control_key_counter)
            VALUES (:organizationId, 1)
            ON CONFLICT (organization_id) DO UPDATE
            SET control_key_counter = kazan.compliance_settings.control_key_counter + 1
            RETURNING control_key_counter
            """, nativeQuery = true)
    int incrementAndGetControlKeyCounter(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Returns the organization's saved control key prefix.
     *
     * Bigger picture:
     * Read as a scalar, so no entity enters the persistence context that a later native
     * write ({@link #incrementAndGetControlKeyCounter} or {@link #upsertControlKeyPrefix})
     * would leave stale.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization whose prefix is read
     * @return the saved prefix, empty when the organization has no settings row
     */
    @Query("SELECT s.controlKeyPrefix FROM ComplianceSetting s WHERE s.organizationId = :organizationId")
    Optional<String> findControlKeyPrefixByOrganizationId(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Sets the organization's control key prefix in one atomic statement and returns
     * the saved prefix. Creates the settings row, with the user as creator and last
     * editor and counter 0, when the organization has none; otherwise changes only
     * the prefix, the last editor and the update time, so the creator and the
     * counter stay as they are.
     *
     * Bigger picture:
     * One INSERT ... ON CONFLICT, because a select followed by an insert fails with
     * a primary key violation when a first create inserts the row through
     * {@link #incrementAndGetControlKeyCounter} in between. Read as the query's
     * result, as that method is, so it carries no Modifying annotation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId   the organization whose prefix is set
     * @param controlKeyPrefix the new prefix, already validated
     * @param userId           the user who saves it
     * @return the saved prefix
     */
    // Native SQL: INSERT ... ON CONFLICT DO UPDATE creates or changes the row in one statement, so a prefix
    // save racing a first control create cannot fail on the primary key; JPQL has no upsert.
    @Query(value = """
            INSERT INTO kazan.compliance_settings (organization_id, control_key_prefix, created_by, updated_by)
            VALUES (:organizationId, :controlKeyPrefix, :userId, :userId)
            ON CONFLICT (organization_id) DO UPDATE
            SET control_key_prefix = EXCLUDED.control_key_prefix,
                updated_by = EXCLUDED.updated_by,
                updated_at = CURRENT_TIMESTAMP
            RETURNING control_key_prefix
            """, nativeQuery = true)
    String upsertControlKeyPrefix(@Param("organizationId") UUID organizationId,
                                  @Param("controlKeyPrefix") String controlKeyPrefix, @Param("userId") UUID userId);
}
