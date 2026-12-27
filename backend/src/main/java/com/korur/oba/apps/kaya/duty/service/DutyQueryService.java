package com.korur.oba.apps.kaya.duty.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;

/**
 * Purpose:
 * Reads the duties of an organization.
 *
 * Bigger picture:
 * The read side of the duty domain. Other domains read duties through it, never through the duty table.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public interface DutyQueryService {

    /**
     * Purpose:
     * Reads one duty of the organization, with its agent, its people and its repository by name.
     *
     * Bigger picture:
     * An edit of a duty starts from this read, so it carries the goal and the version. The caller checks the role.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param organizationId the organization of the request
     * @param dutyId         the duty id
     * @return the duty
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_DTY_001 when the organization has
     *         no such duty, including a duty of another organization
     */
    DutyDetailResponse getDuty(UUID organizationId, UUID dutyId);
}
