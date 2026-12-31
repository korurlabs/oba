package com.korur.oba.apps.kaya.duty.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.dto.request.DutyQueryRequest;
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.dto.response.DutyListResponse;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reads duties: for a person one duty of an organization in full or a page of them as rows, for another Kaya domain the
 * duty itself, optional or required, or a lock on its row, and for a server job the due duties of all organizations.
 *
 * Bigger picture:
 * The read side of the duty domain. Other domains read duties through it, never through the duty table. For a person's
 * read the caller's role and app access are checked before it runs, so it does not check them again; it only adds that
 * the caller is a person, because a duty sets what an agent does every day. The reads for another domain take no user
 * and check no access: that domain has decided that it may act on the duty. Every read is limited to one organization,
 * except the list of due duties, which a request must never use.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-31
 */
public interface DutyQueryService {

    /**
     * Purpose:
     * Reads one duty of the organization, with its agent, its people and its repository by name.
     *
     * Bigger picture:
     * An edit of a duty starts from this read, so it carries the goal and the version. Only a person reads a
     * duty here: an agent is refused before any duty is looked up, whatever its role. The caller still checks the role.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-28
     * @param user           the user who asks for the duty
     * @param organizationId the organization of the request
     * @param dutyId         the duty id
     * @return the duty
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 when the user is an agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_DTY_001 when the organization has
     *         no such duty, including a duty of another organization
     */
    DutyDetailResponse getDuty(User user, UUID organizationId, UUID dutyId);

    /**
     * Purpose:
     * Lists one page of the duties of the organization, newest first, each with its agent, its people and its
     * repository by name.
     *
     * Bigger picture:
     * A person finds here the duty to read or change; the goal and the version come from {@link #getDuty}. A duty of
     * another organization is neither on the page nor in its total. Only a person lists duties: an agent is refused
     * before any duty is looked up, whatever its role. The caller still checks the role.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param user           the user who asks for the list
     * @param organizationId the organization of the request
     * @param request        the page and the amount
     * @return the page of rows with the total of the organization, empty when it has no duties on that page
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 when the user is an agent
     */
    Page<DutyListResponse> listDuties(User user, UUID organizationId, DutyQueryRequest request);

    /**
     * Purpose:
     * Finds a duty of the organization for another Kaya domain.
     *
     * Bigger picture:
     * A missing duty is an empty answer and not an exception, because an exception would mark the caller's transaction
     * for rollback and lose what the caller still has to save. A caller that needs the newest state calls
     * {@link #lockDuty} first and reads the duty for the first time after it: a duty already loaded in the transaction
     * is not refreshed.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the organization of the duty
     * @param dutyId         the duty id
     * @return the duty, empty when the organization has no such duty, including a duty of another organization
     */
    Optional<Duty> findDuty(UUID organizationId, UUID dutyId);

    /**
     * Purpose:
     * Loads a duty of the organization for another Kaya domain, or refuses with 404.
     *
     * Bigger picture:
     * Takes no user and checks no access, like {@link #findDuty}. The refusal marks the caller's transaction for
     * rollback, so a caller that still has to save something uses that read instead.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param organizationId the organization of the duty
     * @param dutyId         the duty id
     * @return the duty
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_DTY_001 when the organization has
     *         no such duty, including a duty of another organization
     */
    Duty getEntityById(UUID organizationId, UUID dutyId);

    /**
     * Purpose:
     * Locks the row of a duty of the organization for another Kaya domain, until the caller's transaction ends.
     *
     * Bigger picture:
     * The caller waits for a change of the duty that is being saved, and later changes wait for the caller. The duty
     * is not loaded, so the lock may also follow an earlier read of it. A missing duty answers false and not an
     * exception, so the caller's transaction can still be saved.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the organization of the duty
     * @param dutyId         the duty id
     * @return true when the duty is locked; false when the organization has no such duty, and then nothing is locked
     * @throws org.springframework.transaction.IllegalTransactionStateException when the caller has no transaction,
     *         because the lock would be released at once
     */
    boolean lockDuty(UUID organizationId, UUID dutyId);

    /**
     * Purpose:
     * Lists the active duties of all organizations that are due from the given day or an earlier one.
     *
     * Bigger picture:
     * Only a job of the server may call this, never a request: the list spans all organizations, takes no user and
     * checks no access. A stopped or paused duty and a duty without a first due day are not on it. The list tells
     * neither whether the start time has passed nor whether the day is settled; the caller checks that per duty.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param day the calendar day in UTC on which the duties are due at the latest
     * @return the due duties in the order of their ids, empty when there are none
     */
    List<Duty> listActiveDutiesDueBy(LocalDate day);
}
