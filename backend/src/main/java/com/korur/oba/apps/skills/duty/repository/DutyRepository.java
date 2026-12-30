package com.korur.oba.apps.skills.duty.repository;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;

/**
 * Purpose:
 * Reads and writes the duties of the organizations.
 *
 * Bigger picture:
 * Every read by id or for a request is scoped by organization, so another organization's duty reads as missing. There
 * are two exceptions, both for the server itself, which has no organization: the list of due duties and
 * {@link #clearCheckedDays} span all organizations.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
@Repository
public interface DutyRepository extends JpaRepository<Duty, UUID>, JpaSpecificationExecutor<Duty> {

    /**
     * Purpose:
     * Finds a duty of the organization by its id.
     *
     * Bigger picture:
     * A duty of another organization is not found, the same as an unknown id, so its existence does not leak.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param id             the duty id
     * @param organizationId the organization of the request
     * @return the duty, empty when the organization has no duty with that id
     */
    Optional<Duty> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds a duty of the organization by its id and locks its row until the transaction ends.
     *
     * Bigger picture:
     * The caller waits for a change of the duty that is being saved and then reads the newest state. This must be the
     * first read of the duty in the transaction: a duty that is already loaded is not refreshed, and when it was
     * changed since, the read fails with an optimistic lock failure. A duty of another organization is not found, the
     * same as an unknown id, so its existence does not leak.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param id             the duty id
     * @param organizationId the organization of the request
     * @return the locked duty, empty when the organization has no duty with that id
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Duty d WHERE d.id = :id AND d.organizationId = :organizationId")
    Optional<Duty> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
            @Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Locks the row of a duty of the organization until the transaction ends, and reads only its id.
     *
     * Bigger picture:
     * No duty is loaded, so unlike {@link #findByIdAndOrganizationIdForUpdate} this is safe after an earlier read of
     * the duty in the same transaction. A duty that is already loaded keeps its old values. A duty of another
     * organization is not found, the same as an unknown id, so its existence does not leak.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param id             the duty id
     * @param organizationId the organization of the duty
     * @return the id of the locked duty, empty when the organization has no duty with that id
     */
    @Query(value = """
            SELECT id FROM skills.duties
            WHERE id = :id AND organization_id = :organizationId
            FOR UPDATE
            """, nativeQuery = true)
    Optional<UUID> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Finds one page of the duties of the organization.
     *
     * Bigger picture:
     * A duty of another organization is neither on the page nor in its total, so its existence does not leak.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the organization of the request
     * @param pageable       the page to read and its order
     * @return the page of duties, empty when the organization has none on it
     */
    Page<Duty> findByOrganizationId(UUID organizationId, Pageable pageable);

    /**
     * Purpose:
     * Finds the duties of all organizations in a status that are due from the given day or an earlier one.
     *
     * Bigger picture:
     * Only a job of the server may call this, never a request: the list is not scoped by organization, so an answer to
     * a person would show the duties of others. A duty without a first due day is not found. The order by id is the
     * same on every call.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param status the status the duties have
     * @param day    the calendar day in UTC on which the duties are due at the latest
     * @return the duties of every organization, empty when none is due
     */
    List<Duty> findAllByStatusAndDueFromLessThanEqualOrderByIdAsc(DutyStatus status, LocalDate day);

    /**
     * Purpose:
     * Settles the daily start of a duty of the organization for a day, unless that day or a later one is settled.
     *
     * Bigger picture:
     * Only the settled day is written. The version and the time of the last change stay, so a change a person is making
     * does not conflict with it. The entity cannot write this column, so the update is SQL. A duty loaded earlier in
     * the transaction keeps its old settled day, because the loaded entities are not cleared: that would detach the
     * other entities of the caller.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param id             the duty id
     * @param organizationId the organization of the duty
     * @param day            the calendar day in UTC to settle
     * @return the number of changed rows: 1 when this call settled the day, otherwise 0
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE skills.duties
            SET last_run_day = :day
            WHERE id = :id
              AND organization_id = :organizationId
              AND (last_run_day IS NULL OR last_run_day < :day)
            """, nativeQuery = true)
    int settleRunDay(@Param("id") UUID id, @Param("organizationId") UUID organizationId, @Param("day") LocalDate day);

    /**
     * Purpose:
     * Settles the check of a duty of the organization for a day without a run, unless that day or a later one is
     * settled.
     *
     * Bigger picture:
     * Only the checked day is written. The version and the time of the last change stay, so a change a person is making
     * does not conflict with it. The entity cannot write this column, so the update is SQL. A duty loaded earlier in
     * the transaction keeps its old checked day, because the loaded entities are not cleared: that would detach the
     * other entities of the caller.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param id             the duty id
     * @param organizationId the organization of the duty
     * @param day            the calendar day in UTC to settle
     * @return the number of changed rows: 1 when this call settled the day, otherwise 0
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE skills.duties
            SET last_checked_day = :day
            WHERE id = :id
              AND organization_id = :organizationId
              AND (last_checked_day IS NULL OR last_checked_day < :day)
            """, nativeQuery = true)
    int settleCheckedDay(@Param("id") UUID id, @Param("organizationId") UUID organizationId,
            @Param("day") LocalDate day);

    /**
     * Purpose:
     * Removes the checked day of every duty of all organizations that has one.
     *
     * Bigger picture:
     * Only the server itself may call this, never a request: the update is not scoped by organization. Only the checked
     * day is written; the version and the time of the last change stay. A duty loaded earlier in the transaction keeps
     * its old checked day, as with {@link #settleCheckedDay}.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @return the number of duties whose checked day was removed
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE skills.duties
            SET last_checked_day = NULL
            WHERE last_checked_day IS NOT NULL
            """, nativeQuery = true)
    int clearCheckedDays();
}
