package com.korur.oba.apps.kaya.dutyjournal.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyjournal.entity.DutyJournalEntry;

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
 * @updated 2026-12-28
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
}
