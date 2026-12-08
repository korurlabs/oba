package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookListResponse;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;

/**
 * Purpose:
 * Reads the playbooks of an organization for the playbook screens and for other domains.
 *
 * Bigger picture:
 * The read side of the playbooks. Other domains, such as vulnerabilities and drills, reach playbooks only through
 * this service, never through the repository. It depends on no other domain's service, so those domains may depend
 * on it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface CompliancePlaybookQueryService {

    /**
     * Purpose:
     * Lists the live playbooks of the organization that match the filters, in the requested order.
     *
     * Bigger picture:
     * Unpaged; a playbook list is short. Each row carries its step count, not its steps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param query          the search, key and sort
     * @return the matching playbooks
     */
    List<CompliancePlaybookListResponse> listPlaybooks(UUID organizationId, CompliancePlaybookQueryRequest query);

    /**
     * Purpose:
     * Returns one live playbook of the organization with its steps.
     *
     * Bigger picture:
     * Another organization's or a deleted playbook is answered with 404.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return the playbook detail
     */
    CompliancePlaybookDetailResponse getPlaybook(UUID organizationId, UUID playbookId);

    /**
     * Purpose:
     * Builds the detail of a playbook the caller already holds.
     *
     * Bigger picture:
     * Used by the command service, so a write answers in the same shape as a read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param playbook the playbook
     * @return the playbook detail
     */
    CompliancePlaybookDetailResponse toDetailResponse(CompliancePlaybook playbook);

    /**
     * Purpose:
     * Returns the live playbook entity of the organization, or refuses with 404.
     *
     * Bigger picture:
     * For services of other features that need the steps of a playbook, such as the Start of a drill run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return the playbook
     */
    CompliancePlaybook getEntityById(UUID organizationId, UUID playbookId);

    /**
     * Purpose:
     * Returns the key of every live playbook of the organization among the given IDs.
     *
     * Bigger picture:
     * Lets another domain check that a playbook it names is a live playbook of its organization (an ID missing from
     * the map is not), and show the key on a whole page with one query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param playbookIds    the playbook IDs; null entries are skipped
     * @return the key of each live playbook of the organization, by ID
     */
    Map<UUID, String> getKeysByIds(UUID organizationId, Collection<UUID> playbookIds);
}
