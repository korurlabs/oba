package com.korur.oba.apps.skills.dutyjournal.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.dutyjournal.dto.internal.DutyJournalTextsInternal;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Adds entries to the journal of a duty for the agent that works on it: what it saw, what it did and why.
 *
 * Bigger picture:
 * The write side of the duty journal domain. The journal is append-only, so adding is all this service offers.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
public interface DutyJournalService {

    /**
     * Purpose:
     * Adds an entry to the journal of the duty that the agent's own running duty run works on. The organization and
     * the duty of the entry come from the run, and the texts are stored exactly as given.
     *
     * Bigger picture:
     * The texts are checked first, then the run and its duty, then the number of entries, and the first refusal
     * stores nothing. One run may add at most 20 entries. A repeated call adds a second entry and uses another place
     * of the run, so a caller that got no answer can not repeat the call without that risk.
     *
     * A caller with its own transaction meets three conditions. The transaction is read-write, because the duty and
     * the run are locked. It has not loaded the duty earlier, because a loaded duty is not refreshed and the check
     * would see its old values. It runs at READ COMMITTED, because at a stricter level the count can miss an entry
     * that was committed while the call waited for the lock, and the run could get more than 20 entries.
     *
     * The stored texts are untrusted output of an agent. They can hold invisible characters, such as zero-width
     * spaces, and characters that change the direction of the text. Whoever shows them to a person or an agent must
     * neutralize those characters.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param agent the calling agent
     * @param runId the run that adds the entry
     * @param texts the three texts as the agent wrote them
     * @return the stored entry with its generated id and time
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException KAY_DTY_005 when the observation is
     *         missing, blank, longer than 2000 characters or holds a NUL character or an unpaired surrogate;
     *         KAY_DTY_006 when the action is; KAY_DTY_007 when the reason is
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_AGW_012 when the agent's
     *         organization has no such run, or the caller is not an agent
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException KAY_AGW_001 when the run belongs to
     *         another agent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_AGW_053 when the run works on a
     *         ticket; KAY_AGW_019 when the run is not RUNNING; KAY_AGW_054 when the duty of the run is stopped, paused,
     *         gone or belongs to another agent; KAY_DTY_008 when the run already added 20 entries
     */
    DutyJournalEntry addEntry(User agent, UUID runId, DutyJournalTextsInternal texts);
}
