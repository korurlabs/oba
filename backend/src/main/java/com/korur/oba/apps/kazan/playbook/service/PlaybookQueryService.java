package com.korur.oba.apps.kazan.playbook.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookQueryRequest;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookListResponse;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;

/**
 * Purpose:
 * Reads the playbooks of an organization for the playbook screens and for other domains.
 *
 * Bigger picture:
 * The read side of the playbooks. Other domains, such as runbooks, tickets and alert routes, reach playbooks only
 * through this service, never through the repository. It depends on the runbook query service only, never on a
 * command service, so the runbook command service may depend on it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
public interface PlaybookQueryService {

    /**
     * Purpose:
     * Lists the live playbooks of the organization that match the filters, in the requested order.
     *
     * Bigger picture:
     * Unpaged; a playbook list is short. Each row carries its runbook count, not its entries.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param query          the search, key and sort
     * @return the matching playbooks
     */
    List<PlaybookListResponse> listPlaybooks(UUID organizationId, PlaybookQueryRequest query);

    /**
     * Purpose:
     * Returns one live playbook of the organization with its runbook entries.
     *
     * Bigger picture:
     * Another organization's or a deleted playbook is answered with 404.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return the playbook detail
     */
    PlaybookDetailResponse getPlaybook(UUID organizationId, UUID playbookId);

    /**
     * Purpose:
     * Builds the detail of a playbook the caller already holds.
     *
     * Bigger picture:
     * Used by the command service, so a write answers in the same shape as a read. Each entry carries the key and
     * title of its runbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param playbook the playbook
     * @return the playbook detail
     */
    PlaybookDetailResponse toDetailResponse(Playbook playbook);

    /**
     * Purpose:
     * Returns the live playbook entity of the organization, or refuses with 404.
     *
     * Bigger picture:
     * For services of other features that show a playbook, such as an incident ticket or the drill details of a
     * response exercise.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return the playbook
     */
    Playbook getEntityById(UUID organizationId, UUID playbookId);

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
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param playbookIds    the playbook IDs; null entries are skipped
     * @return the key of each live playbook of the organization, by ID
     */
    Map<UUID, String> getKeysByIds(UUID organizationId, Collection<UUID> playbookIds);

    /**
     * Purpose:
     * Returns the detail of every live playbook of the organization among the given IDs, entries in order.
     *
     * Bigger picture:
     * Lets the ticket domain hand an agent the playbook its ticket is worked by, with each runbook and its condition.
     * The playbooks are read with one query; a deleted or foreign playbook has no entry, so the caller shows none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param playbookIds    the playbook IDs; null entries are skipped
     * @return the detail of each live playbook of the organization, by ID
     */
    Map<UUID, PlaybookDetailResponse> getDetailsByIds(UUID organizationId, Collection<UUID> playbookIds);

    /**
     * Purpose:
     * Lists the keys of the live playbooks of the organization that combine the runbook.
     *
     * Bigger picture:
     * Lets the runbook domain refuse to delete a runbook a playbook still runs, naming those playbooks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param runbookId      the runbook ID
     * @return the playbook keys, lowest number first; empty when none uses the runbook
     */
    List<String> listKeysByRunbookId(UUID organizationId, UUID runbookId);
}
