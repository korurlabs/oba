package com.korur.oba.apps.kazan.playbook.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Creates, updates and deletes the playbooks of an organization.
 *
 * Bigger picture:
 * The write side of the playbooks; reads go through {@link PlaybookQueryService}. The organization ADMIN role is
 * checked by the access interceptor before these methods run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
public interface PlaybookService {

    /**
     * Purpose:
     * Stores a new playbook with the next number and the playbook key prefix in force.
     *
     * Bigger picture:
     * The number is taken under the key sequence row lock, so concurrent creates never share a key. Every runbook is
     * checked to be a live runbook of the organization, named once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param user           the admin who creates it
     * @param organizationId the organization of the request
     * @param request        the title, description and runbook entries
     * @return the stored playbook
     */
    PlaybookDetailResponse createPlaybook(User user, UUID organizationId, PlaybookCreateRequest request);

    /**
     * Purpose:
     * Replaces the title, description and runbook entries of a playbook, based on the version the client read.
     *
     * Bigger picture:
     * The entries are replaced as a whole: afterwards the playbook holds exactly the request's entries in its order.
     * The agent reads the playbook when it works a ticket, so an update reaches every ticket not yet worked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param user           the admin who edits it
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @param request        the new state and the version read
     * @return the saved playbook with its new version
     */
    PlaybookDetailResponse updatePlaybook(User user, UUID organizationId, UUID playbookId,
                                          PlaybookUpdateRequest request);

    /**
     * Purpose:
     * Soft deletes a playbook.
     *
     * Bigger picture:
     * The number and key are never reused, and the entries stay with the deleted row. Refused with 409
     * KAZ_STA_042 while an open incident or drill ticket is worked by the playbook or an alert route names it,
     * naming the ticket keys and the route systems.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param user           the admin who deletes it
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     */
    void deletePlaybook(User user, UUID organizationId, UUID playbookId);
}
