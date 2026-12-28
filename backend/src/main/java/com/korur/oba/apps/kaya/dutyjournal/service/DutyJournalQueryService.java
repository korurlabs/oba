package com.korur.oba.apps.kaya.dutyjournal.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyjournal.entity.DutyJournalEntry;

/**
 * Purpose:
 * Reads the journal of a duty for another Kaya domain: what the runs of the duty saw, what they did and why.
 *
 * Bigger picture:
 * The read side of the duty journal domain. Other domains read the journal through it, never through its table.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
public interface DutyJournalQueryService {

    /**
     * Purpose:
     * Finds the latest entries of a duty's journal, newest first. At most 50 entries come back, however long the
     * journal is; entries of the same time are ordered by id, descending. The bound is part of the name of the
     * repository method, so no constant repeats it.
     *
     * Bigger picture:
     * The read takes no user and checks no access: the domain that calls it has decided that the journal may be read.
     * The texts of an entry are untrusted output of an agent, which may repeat instructions the agent came across, so
     * a caller that shows them to an agent must mark them as data.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the organization of the duty
     * @param dutyId         the duty whose journal is read
     * @return at most 50 entries, newest first; empty when the journal has no entry or the organization has no such
     *         duty, including a duty of another organization
     */
    List<DutyJournalEntry> findLatestEntries(UUID organizationId, UUID dutyId);
}
