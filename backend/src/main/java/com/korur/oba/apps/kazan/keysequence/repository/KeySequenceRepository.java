package com.korur.oba.apps.kazan.keysequence.repository;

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
import com.korur.oba.apps.kazan.keysequence.entity.KeySequence;
import com.korur.oba.apps.kazan.keysequence.entity.KeySequenceId;
import com.korur.oba.apps.kazan.keysequence.enums.KeySequenceKind;

/**
 * Purpose:
 * Reads and writes the {@link KeySequence} rows, one per organization and kind: the prefix of new keys and the last
 * number handed out.
 *
 * Bigger picture:
 * Gives every control, asset, risk, evidence, policy and vulnerability its key, such as KCTL-23 or KVE-04. An
 * organization without a row for a kind has the kind's default prefix and counter 0. Every write is a native upsert,
 * so a first claim and a first prefix save cannot both insert the row. Used only by
 * {@link com.korur.oba.apps.kazan.keysequence.service.impl.KeySequenceServiceImpl} and
 * {@link com.korur.oba.apps.kazan.keysequence.service.impl.KeySequenceQueryServiceImpl}; other domains reach the
 * sequences through those services.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Repository
public interface KeySequenceRepository extends JpaRepository<KeySequence, KeySequenceId> {

    /**
     * Purpose:
     * Raises the counter of the organization's sequence of one kind by 1 and returns the new value, the number of the
     * item being created. Creates the row with the given default prefix and counter 1 when the organization has none
     * for the kind.
     *
     * Bigger picture:
     * The upsert takes the row lock of (organization, kind), so concurrent creates of one kind wait for each other and
     * get distinct numbers, while creates of different kinds do not wait. Called inside the create transaction, so a
     * failed insert of the item rolls the number back. The result is read as the query's result, so the method
     * carries no Modifying annotation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization whose counter is raised
     * @param kind           the {@link KeySequenceKind} name of the counter
     * @param defaultPrefix  the prefix a new row gets
     * @return the new counter value, from 1
     */
    // Native SQL: INSERT ... ON CONFLICT DO UPDATE ... RETURNING raises and reads the counter in one statement, so two
    // concurrent creates never get the same number; JPQL has neither ON CONFLICT nor RETURNING.
    @Query(value = """
            INSERT INTO kazan.key_sequences (organization_id, kind, prefix, counter)
            VALUES (:organizationId, CAST(:kind AS kazan_key_sequence_kind_enum), :defaultPrefix, 1)
            ON CONFLICT (organization_id, kind) DO UPDATE
            SET counter = key_sequences.counter + 1
            RETURNING counter
            """, nativeQuery = true)
    int incrementAndGetCounter(@Param("organizationId") UUID organizationId, @Param("kind") String kind,
                               @Param("defaultPrefix") String defaultPrefix);

    /**
     * Purpose:
     * Returns the organization's saved prefix of one kind.
     *
     * Bigger picture:
     * Read as a scalar, so no entity enters the persistence context that a later native write would leave stale. The
     * services fall back to the kind's default prefix when the row is missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization whose prefix is read
     * @param kind           the kind whose prefix is read
     * @return the saved prefix, empty when the organization has no row for the kind
     */
    @Query("SELECT s.prefix FROM KeySequence s WHERE s.organizationId = :organizationId AND s.kind = :kind")
    Optional<String> findPrefixByOrganizationIdAndKind(@Param("organizationId") UUID organizationId,
                                                       @Param("kind") KeySequenceKind kind);

    /**
     * Purpose:
     * Sets the organization's prefix of one kind in one atomic statement and returns the saved prefix. Creates the row
     * with counter 0 when the organization has none for the kind; otherwise changes only the prefix, so the counter
     * goes on.
     *
     * Bigger picture:
     * One INSERT ... ON CONFLICT, because a select followed by an insert fails with a primary key violation when a
     * first create inserts the row through {@link #incrementAndGetCounter} in between. Read as the query's result, as
     * that method is, so it carries no Modifying annotation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization whose prefix is set
     * @param kind           the {@link KeySequenceKind} name of the prefix
     * @param prefix         the new prefix, already validated
     * @return the saved prefix
     */
    // Native SQL: INSERT ... ON CONFLICT DO UPDATE creates or changes the row in one statement, so a prefix save racing
    // a first create of the kind cannot fail on the primary key; JPQL has no upsert.
    @Query(value = """
            INSERT INTO kazan.key_sequences (organization_id, kind, prefix)
            VALUES (:organizationId, CAST(:kind AS kazan_key_sequence_kind_enum), :prefix)
            ON CONFLICT (organization_id, kind) DO UPDATE
            SET prefix = EXCLUDED.prefix
            RETURNING prefix
            """, nativeQuery = true)
    String upsertPrefix(@Param("organizationId") UUID organizationId, @Param("kind") String kind,
                        @Param("prefix") String prefix);
}
