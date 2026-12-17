package com.korur.oba.apps.kazan.runbook.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookQueryRequest;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookDetailResponse;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookListResponse;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;

/**
 * Purpose:
 * Reads the runbooks of an organization for the runbook screens and for other domains.
 *
 * Bigger picture:
 * The read side of the runbooks. Other domains, such as vulnerabilities and tickets, reach runbooks only through
 * this service, never through the repository. It depends on no other domain's service, so those domains may depend
 * on it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-17
 */
public interface RunbookQueryService {

    /**
     * Purpose:
     * Lists the live runbooks of the organization that match the filters, in the requested order.
     *
     * Bigger picture:
     * Unpaged; a runbook list is short. Each row carries its step count, not its steps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param query          the search, key and sort
     * @return the matching runbooks
     */
    List<RunbookListResponse> listRunbooks(UUID organizationId, RunbookQueryRequest query);

    /**
     * Purpose:
     * Returns one live runbook of the organization with its steps.
     *
     * Bigger picture:
     * Another organization's or a deleted runbook is answered with 404.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param runbookId      the runbook ID
     * @return the runbook detail
     */
    RunbookDetailResponse getRunbook(UUID organizationId, UUID runbookId);

    /**
     * Purpose:
     * Builds the detail of a runbook the caller already holds.
     *
     * Bigger picture:
     * Used by the command service, so a write answers in the same shape as a read. The linked controls and assets
     * are read as summaries from the compliance domain, one query each.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-17
     * @param runbook  the runbook
     * @return the runbook detail
     */
    RunbookDetailResponse toDetailResponse(Runbook runbook);

    /**
     * Purpose:
     * Returns the live runbook entity of the organization, or refuses with 404.
     *
     * Bigger picture:
     * For services of other features that show a runbook, such as the drill details of a ticket.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param runbookId      the runbook ID
     * @return the runbook
     */
    Runbook getEntityById(UUID organizationId, UUID runbookId);

    /**
     * Purpose:
     * Returns the key of every live runbook of the organization among the given IDs.
     *
     * Bigger picture:
     * Lets another domain check that a runbook it names is a live runbook of its organization (an ID missing from
     * the map is not), and show the key on a whole page with one query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param runbookIds     the runbook IDs; null entries are skipped
     * @return the key of each live runbook of the organization, by ID
     */
    Map<UUID, String> getKeysByIds(UUID organizationId, Collection<UUID> runbookIds);

    /**
     * Purpose:
     * Returns every live runbook of the organization among the given IDs, by ID.
     *
     * Bigger picture:
     * Lets another domain show the key and title of many runbooks with one query, such as the entries of a
     * playbook. An ID missing from the map is a foreign, deleted or unknown runbook; the caller decides whether
     * to skip it, so a runbook deleted in a race does not fail the whole read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param runbookIds     the runbook IDs; null entries are skipped
     * @return each live runbook of the organization, by ID
     */
    Map<UUID, Runbook> getEntitiesByIds(UUID organizationId, Collection<UUID> runbookIds);

    /**
     * Purpose:
     * Returns the distinct inventory assets that the live runbooks of the organization among the given IDs act on.
     *
     * Bigger picture:
     * A playbook has no asset link of its own: its assets are those of its runbooks, so the two never disagree. The
     * playbook domain reads them here in one query, never through the runbook repository.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param organizationId the organization of the request
     * @param runbookIds     the runbook IDs; empty answers without a query
     * @return the ID of each asset at least one of the runbooks acts on, once
     */
    List<UUID> listAssetIdsByRunbookIds(UUID organizationId, Collection<UUID> runbookIds);
}
