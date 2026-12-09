package com.korur.oba.apps.kazan.runbook.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookCreateRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookUpdateRequest;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Creates, updates and deletes the runbooks of an organization.
 *
 * Bigger picture:
 * The write side of the runbooks; reads go through {@link RunbookQueryService}. The organization ADMIN
 * role is checked by the access interceptor before these methods run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface RunbookService {

    /**
     * Purpose:
     * Stores a new runbook with the next number and the runbook key prefix in force.
     *
     * Bigger picture:
     * The number is taken under the settings row lock, so concurrent creates never share a key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who creates it
     * @param organizationId the organization of the request
     * @param request        the title, description and steps
     * @return the stored runbook
     */
    RunbookDetailResponse createRunbook(User user, UUID organizationId,
                                        RunbookCreateRequest request);

    /**
     * Purpose:
     * Replaces the title, description and steps of a runbook, based on the version the client read.
     *
     * Bigger picture:
     * The steps are replaced as a whole: the stored steps are deleted and the request's steps are stored as new
     * rows with new IDs. An agent reads the steps when it works a drill ticket, so an update reaches every drill
     * ticket not yet worked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who edits it
     * @param organizationId the organization of the request
     * @param runbookId      the runbook ID
     * @param request        the new state and the version read
     * @return the saved runbook with its new version
     */
    RunbookDetailResponse updateRunbook(User user, UUID organizationId, UUID runbookId,
                                        RunbookUpdateRequest request);

    /**
     * Purpose:
     * Soft deletes a runbook that no open drill ticket, vulnerability or playbook uses.
     *
     * Bigger picture:
     * The number and key are never reused; a runbook in use is refused with 409 naming the users.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who deletes it
     * @param organizationId the organization of the request
     * @param runbookId      the runbook ID
     */
    void deleteRunbook(User user, UUID organizationId, UUID runbookId);
}
