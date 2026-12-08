package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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
 * organization ID: the key prefixes and key counters of its controls, risks, assets,
 * evidence and policies.
 *
 * Bigger picture:
 * Gives every control, risk, asset, evidence and policy its key, such as KCTL-23 or KPOL-04.
 * An organization without a row has the default prefixes and counters 0. The first
 * write is a native upsert, so it creates the row without a race. Used by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingServiceImpl}, which also
 * numbers each new entity, and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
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
     * does, so it carries no {@link Modifying} annotation.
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
     * result, as that method is, so it carries no {@link Modifying} annotation.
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

    /**
     * Purpose:
     * Raises the organization's risk key counter by 1 and returns the new value, the
     * number of the risk being created.
     *
     * Bigger picture:
     * Works as {@link #incrementAndGetControlKeyCounter} does for controls, under the
     * same row lock, so concurrent risk creates get distinct numbers.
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
            INSERT INTO kazan.compliance_settings (organization_id, risk_key_counter)
            VALUES (:organizationId, 1)
            ON CONFLICT (organization_id) DO UPDATE
            SET risk_key_counter = kazan.compliance_settings.risk_key_counter + 1
            RETURNING risk_key_counter
            """, nativeQuery = true)
    int incrementAndGetRiskKeyCounter(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Raises the organization's asset key counter by 1 and returns the new value, the
     * number of the asset being created.
     *
     * Bigger picture:
     * Works as {@link #incrementAndGetControlKeyCounter} does for controls, under the
     * same row lock, so concurrent asset creates get distinct numbers.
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
            INSERT INTO kazan.compliance_settings (organization_id, asset_key_counter)
            VALUES (:organizationId, 1)
            ON CONFLICT (organization_id) DO UPDATE
            SET asset_key_counter = kazan.compliance_settings.asset_key_counter + 1
            RETURNING asset_key_counter
            """, nativeQuery = true)
    int incrementAndGetAssetKeyCounter(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Returns the organization's saved risk key prefix.
     *
     * Bigger picture:
     * Read as a scalar, as {@link #findControlKeyPrefixByOrganizationId} is, so no
     * entity is left stale by the native writes; the service falls back to the
     * default prefix when the row is missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization whose prefix is read
     * @return the saved prefix, empty when the organization has no settings row
     */
    @Query("SELECT s.riskKeyPrefix FROM ComplianceSetting s WHERE s.organizationId = :organizationId")
    Optional<String> findRiskKeyPrefixByOrganizationId(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Returns the organization's saved asset key prefix.
     *
     * Bigger picture:
     * Read as a scalar, as {@link #findControlKeyPrefixByOrganizationId} is, so no
     * entity is left stale by the native writes; the service falls back to the
     * default prefix when the row is missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization whose prefix is read
     * @return the saved prefix, empty when the organization has no settings row
     */
    @Query("SELECT s.assetKeyPrefix FROM ComplianceSetting s WHERE s.organizationId = :organizationId")
    Optional<String> findAssetKeyPrefixByOrganizationId(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Sets the organization's risk key prefix.
     *
     * Bigger picture:
     * Called after {@link #upsertControlKeyPrefix} in the same transaction, so the row
     * exists and a plain update is enough. Flushes and clears the persistence context,
     * so a later read sees the new prefix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization whose prefix is set
     * @param riskKeyPrefix  the new prefix, already validated
     * @return the number of rows changed
     */
    // Native SQL: a plain one-column UPDATE, written native like the other writes of this table, so every
    // write of the settings row is SQL and no managed entity is involved.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE kazan.compliance_settings SET risk_key_prefix = :riskKeyPrefix
            WHERE organization_id = :organizationId
            """, nativeQuery = true)
    int updateRiskKeyPrefix(@Param("organizationId") UUID organizationId,
                            @Param("riskKeyPrefix") String riskKeyPrefix);

    /**
     * Purpose:
     * Sets the organization's asset key prefix.
     *
     * Bigger picture:
     * Called after {@link #upsertControlKeyPrefix} in the same transaction, so the row
     * exists and a plain update is enough. Flushes and clears the persistence context,
     * so a later read sees the new prefix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization whose prefix is set
     * @param assetKeyPrefix the new prefix, already validated
     * @return the number of rows changed
     */
    // Native SQL: a plain one-column UPDATE, written native like the other writes of this table, so every
    // write of the settings row is SQL and no managed entity is involved.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE kazan.compliance_settings SET asset_key_prefix = :assetKeyPrefix
            WHERE organization_id = :organizationId
            """, nativeQuery = true)
    int updateAssetKeyPrefix(@Param("organizationId") UUID organizationId,
                             @Param("assetKeyPrefix") String assetKeyPrefix);

    /**
     * Purpose:
     * Raises the organization's evidence key counter by 1 and returns the new value,
     * the number of the evidence being created.
     *
     * Bigger picture:
     * Works as {@link #incrementAndGetControlKeyCounter} does for controls, under the
     * same row lock, so concurrent evidence creates get distinct numbers.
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
            INSERT INTO kazan.compliance_settings (organization_id, evidence_key_counter)
            VALUES (:organizationId, 1)
            ON CONFLICT (organization_id) DO UPDATE
            SET evidence_key_counter = kazan.compliance_settings.evidence_key_counter + 1
            RETURNING evidence_key_counter
            """, nativeQuery = true)
    int incrementAndGetEvidenceKeyCounter(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Returns the organization's saved evidence key prefix.
     *
     * Bigger picture:
     * Read as a scalar, as {@link #findControlKeyPrefixByOrganizationId} is, so no
     * entity is left stale by the native writes; the service falls back to the
     * default prefix when the row is missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization whose prefix is read
     * @return the saved prefix, empty when the organization has no settings row
     */
    @Query("SELECT s.evidenceKeyPrefix FROM ComplianceSetting s WHERE s.organizationId = :organizationId")
    Optional<String> findEvidenceKeyPrefixByOrganizationId(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Sets the organization's evidence key prefix.
     *
     * Bigger picture:
     * Called after {@link #upsertControlKeyPrefix} in the same transaction, so the row
     * exists and a plain update is enough. Flushes and clears the persistence context,
     * so a later read sees the new prefix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId    the organization whose prefix is set
     * @param evidenceKeyPrefix the new prefix, already validated
     * @return the number of rows changed
     */
    // Native SQL: a plain one-column UPDATE, written native like the other writes of this table, so every
    // write of the settings row is SQL and no managed entity is involved.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE kazan.compliance_settings SET evidence_key_prefix = :evidenceKeyPrefix
            WHERE organization_id = :organizationId
            """, nativeQuery = true)
    int updateEvidenceKeyPrefix(@Param("organizationId") UUID organizationId,
                                @Param("evidenceKeyPrefix") String evidenceKeyPrefix);

    /**
     * Purpose:
     * Raises the organization's policy key counter by 1 and returns the new value,
     * the number of the policy being created.
     *
     * Bigger picture:
     * Works as {@link #incrementAndGetControlKeyCounter} does for controls, under the
     * same row lock, so concurrent policy creates get distinct numbers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization whose counter is raised
     * @return the new counter value, from 1
     */
    // Native SQL: INSERT ... ON CONFLICT DO UPDATE ... RETURNING raises and reads the counter in one statement,
    // so two concurrent creates never get the same number; JPQL has neither ON CONFLICT nor RETURNING.
    @Query(value = """
            INSERT INTO kazan.compliance_settings (organization_id, policy_key_counter)
            VALUES (:organizationId, 1)
            ON CONFLICT (organization_id) DO UPDATE
            SET policy_key_counter = kazan.compliance_settings.policy_key_counter + 1
            RETURNING policy_key_counter
            """, nativeQuery = true)
    int incrementAndGetPolicyKeyCounter(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Returns the organization's saved policy key prefix.
     *
     * Bigger picture:
     * Read as a scalar, as {@link #findControlKeyPrefixByOrganizationId} is, so no
     * entity is left stale by the native writes; the service falls back to the
     * default prefix when the row is missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization whose prefix is read
     * @return the saved prefix, empty when the organization has no settings row
     */
    @Query("SELECT s.policyKeyPrefix FROM ComplianceSetting s WHERE s.organizationId = :organizationId")
    Optional<String> findPolicyKeyPrefixByOrganizationId(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Sets the organization's policy key prefix.
     *
     * Bigger picture:
     * Called after {@link #upsertControlKeyPrefix} in the same transaction, so the row
     * exists and a plain update is enough. Flushes and clears the persistence context,
     * so a later read sees the new prefix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId  the organization whose prefix is set
     * @param policyKeyPrefix the new prefix, already validated
     * @return the number of rows changed
     */
    // Native SQL: a plain one-column UPDATE, written native like the other writes of this table, so every
    // write of the settings row is SQL and no managed entity is involved.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE kazan.compliance_settings SET policy_key_prefix = :policyKeyPrefix
            WHERE organization_id = :organizationId
            """, nativeQuery = true)
    int updatePolicyKeyPrefix(@Param("organizationId") UUID organizationId,
                              @Param("policyKeyPrefix") String policyKeyPrefix);
}
