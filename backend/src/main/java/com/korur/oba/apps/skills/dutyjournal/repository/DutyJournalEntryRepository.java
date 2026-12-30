package com.korur.oba.apps.skills.dutyjournal.repository;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;

/**
 * Purpose:
 * Stores and reads the entries of the journals of duties.
 *
 * Bigger picture:
 * The journal is append-only, so nothing may call the update and delete methods this interface inherits.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
@Repository
public interface DutyJournalEntryRepository
        extends JpaRepository<DutyJournalEntry, UUID>, JpaSpecificationExecutor<DutyJournalEntry> {

    /**
     * Purpose:
     * Finds the newest 50 entries of one duty, newest first, with the id as tie-breaker.
     *
     * Bigger picture:
     * Every run of a duty can add entries, so a journal grows without an end and a reader gets only its latest part.
     * The organization is part of the search, so a duty of another organization gives an empty list.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the organization that owns the duty
     * @param dutyId         the duty whose journal is read
     * @return at most 50 entries, newest first
     */
    List<DutyJournalEntry> findTop50ByOrganizationIdAndDutyIdOrderByCreatedAtDescIdDesc(
            UUID organizationId, UUID dutyId);

    /**
     * Purpose:
     * Reads one page of the journal of a duty, in the order the pageable names.
     *
     * Bigger picture:
     * The organization is part of the search, so a duty of another organization gives an empty page.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param organizationId the organization that owns the duty
     * @param dutyId         the duty whose journal is read
     * @param pageable       the page, its size and the order
     * @return the entries of the page, with the total number of entries of the duty
     */
    Page<DutyJournalEntry> findByOrganizationIdAndDutyId(UUID organizationId, UUID dutyId, Pageable pageable);

    /**
     * Purpose:
     * Counts the entries one run added to the journal of its duty.
     *
     * Bigger picture:
     * A run may add only a limited number of entries. The count is a safe basis for that maximum only while the caller
     * holds the lock on the duty: without it, two adds at the same moment can both count the same free place and both
     * take it. So lock the duty first and count after it, in the same transaction.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param runId the run whose entries are counted
     * @return the number of entries of the run, 0 when it has none
     */
    long countByRunId(UUID runId);
}
