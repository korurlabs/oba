package com.korur.oba.apps.skills.dutyjournal.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.dutyjournal.dto.request.DutyJournalEntryQueryRequest;
import com.korur.oba.apps.skills.dutyjournal.dto.response.DutyJournalEntryListResponse;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reads the journal of a duty, what its runs saw, what they did and why: for a person a page of it as rows, and for
 * another Skills domain its latest entries.
 *
 * Bigger picture:
 * The read side of the duty journal domain. Other domains read the journal through it, never through its table. For a
 * person's read the caller's role and app access are checked before it runs, so it does not check them again; it only
 * adds that the caller is a person and that the duty belongs to the organization. The read for another domain takes no
 * user and checks no access: that domain has decided that the journal may be read.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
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

    /**
     * Purpose:
     * Lists one page of the journal of a duty for a person, newest first; entries of the same time are ordered by id,
     * descending.
     *
     * Bigger picture:
     * A person checks here what the agent of a duty does. An agent is refused before any duty is looked up, whatever
     * its role. The caller still checks the role. The texts of a row are untrusted output of an agent: their hidden
     * characters are shown as markers, but HTML and Markdown are not removed, so they must be shown as plain text.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param user           the user who asks for the journal
     * @param organizationId the organization of the request
     * @param dutyId         the duty whose journal is read
     * @param request        the page and the amount
     * @return the page of rows with the total of the journal, empty when it has no entries on that page
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 when the user is an agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_DTY_001 when the organization has
     *         no such duty, including a duty of another organization
     */
    Page<DutyJournalEntryListResponse> listEntries(User user, UUID organizationId, UUID dutyId,
            DutyJournalEntryQueryRequest request);
}
