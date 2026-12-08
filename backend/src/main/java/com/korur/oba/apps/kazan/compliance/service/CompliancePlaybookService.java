package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Creates, updates and deletes the playbooks of an organization.
 *
 * Bigger picture:
 * The write side of the playbooks; reads go through {@link CompliancePlaybookQueryService}. The organization ADMIN
 * role is checked by the access interceptor before these methods run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface CompliancePlaybookService {

    /**
     * Purpose:
     * Stores a new playbook with the next number and the playbook key prefix in force.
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
     * @return the stored playbook
     */
    CompliancePlaybookDetailResponse createPlaybook(User user, UUID organizationId,
                                                    CompliancePlaybookCreateRequest request);

    /**
     * Purpose:
     * Replaces the title, description and steps of a playbook, based on the version the client read.
     *
     * Bigger picture:
     * A drill run copies the steps at Start, so an update never changes a run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who edits it
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @param request        the new state and the version read
     * @return the saved playbook with its new version
     */
    CompliancePlaybookDetailResponse updatePlaybook(User user, UUID organizationId, UUID playbookId,
                                                    CompliancePlaybookUpdateRequest request);

    /**
     * Purpose:
     * Soft deletes a playbook that no drill and no vulnerability uses.
     *
     * Bigger picture:
     * The number and key are never reused; a playbook in use is refused with 409 naming the users.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who deletes it
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     */
    void deletePlaybook(User user, UUID organizationId, UUID playbookId);
}
