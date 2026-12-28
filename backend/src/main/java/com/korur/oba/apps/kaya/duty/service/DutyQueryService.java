package com.korur.oba.apps.kaya.duty.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.dto.request.DutyQueryRequest;
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.dto.response.DutyListResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reads the duties of an organization for a person: one duty in full, or a page of them as rows.
 *
 * Bigger picture:
 * The read side of the duty domain. Other domains read duties through it, never through the duty table. The caller's
 * role and app access are checked before it runs, so it does not check them again; it only adds that the caller is a
 * person, because a duty sets what an agent does every day.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-28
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
}
