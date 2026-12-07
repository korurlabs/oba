package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceEvidenceLinksInternal;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceEvidenceSpecification;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceEvidenceValidator;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.pullrequest.service.PullRequestShareQueryService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceEvidenceQueryService}: the reads of an organization's
 * evidence.
 *
 * Bigger picture:
 * A list reads the controls, the users and the sources of all listed items in one
 * query each, so the number of queries does not grow with the number of items. The
 * evidence keeps its source, collector and last editor as plain IDs, so the users come
 * from the identity domain and the sources from the pull request, ticket and backup
 * domains, each through its own query service.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceEvidenceQueryServiceImpl implements ComplianceEvidenceQueryService {

    // Reads the organization's evidence and its control links.
    private final ComplianceEvidenceRepository evidenceRepository;

    // Builds the evidence responses with their flat source and user fields.
    private final ComplianceEvidenceMapper evidenceMapper;

    // Looks up evidence by ID for the single read and the attachment checks of shrine.
    private final ComplianceEvidenceValidator evidenceValidator;

    // Groups the control link rows by evidence, keeping the order of the query.
    private final ComplianceLinkGrouper linkGrouper;

    // Loads the collectors and last editors of all listed items in one call.
    private final ComplianceUserLookup userLookup;

    // Reads the pull request shares that PULL_REQUEST items cite, for their display fields.
    private final PullRequestShareQueryService pullRequestShareQueryService;

    // Reads the tickets that TICKET items cite, for their display fields.
    private final TicketQueryService ticketQueryService;

    // Reads the backup runs that BACKUP_RUN items cite, for their display fields.
    private final BackupRunQueryService backupRunQueryService;

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

    /**
     * Purpose:
     * Lists the organization's evidence that matches the filters, in the requested
     * order, with the controls each item proves.
     *
     * Bigger picture:
     * Feeds the evidence register. Not paged, since an organization holds tens to a
     * few hundred items; the control links are read in one query for the whole list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the reader, whose board memberships decide which cited tickets show their key and title
     * @param organizationId the organization of the request
     * @param query the optional search, key, type and control filters and the sort
     * @return the matching evidence
     */
    @Override
    public List<ComplianceEvidenceListResponse> listEvidence(User user, UUID organizationId,
                                                             ComplianceEvidenceQueryRequest query) {
        List<ComplianceEvidence> evidence = evidenceRepository.findAll(
                ComplianceEvidenceSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return toListResponses(user.getId(), organizationId, evidence);
    }

    /**
     * Purpose:
     * Builds the detail response of one evidence item of the organization, with its
     * controls, the sorted IDs of its control set and its version.
     *
     * Bigger picture:
     * Lets a write answer with everything the edit screen needs, so the client can send
     * its next update without reading the item again. The links, users and source are
     * read by {@link #readLinks}, the same reads a list row uses, so a row and a detail
     * show the same values, and {@link #sortedControlIds} reads the control IDs from the
     * item's own link set inside this transaction.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user the reader, whose board memberships decide whether a cited ticket shows its key and title
     * @param organizationId the organization of the request
     * @param evidence the evidence item
     * @return the detail response
     */
    @Override
    public ComplianceEvidenceDetailResponse toDetailResponse(User user, UUID organizationId,
                                                             ComplianceEvidence evidence) {
        ComplianceEvidenceLinksInternal links = readLinks(user.getId(), organizationId, List.of(evidence));
        return evidenceMapper.toDetailResponse(evidence, links.users().get(evidence.getCollectedById()),
                links.users().get(evidence.getUpdatedById()), links.shares().get(evidence.getPullRequestShareId()),
                links.tickets().get(evidence.getTicketId()), links.runs().get(evidence.getBackupRunId()),
                linkGrouper.linksOf(links.controls(), evidence.getId()), sortedControlIds(evidence));
    }

    /**
     * Purpose:
     * Reads one live evidence item of the organization with its controls, version and
     * control IDs.
     *
     * Bigger picture:
     * Backs GET /kazan/compliance/evidence/{evidenceId}, which an edit screen calls before
     * it shows the form. {@link ComplianceEvidenceValidator#ensureEvidenceExists} scopes
     * the read to the organization and leaves deleted items out, so another
     * organization's item and a deleted one both read as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the reader, whose board memberships decide whether a cited ticket shows its key and title
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence item
     * @return the item's {@link ComplianceEvidenceDetailResponse}
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no live evidence item with the ID
     */
    @Override
    public ComplianceEvidenceDetailResponse getEvidence(User user, UUID organizationId, UUID evidenceId) {
        ComplianceEvidence evidence = evidenceValidator.ensureEvidenceExists(organizationId, evidenceId);
        return toDetailResponse(user, organizationId, evidence);
    }

    /**
     * Purpose:
     * Reads an evidence item by ID, whatever its organization.
     *
     * Bigger picture:
     * Used by shrine's attachment checks, which compare the item's organization with
     * the caller's themselves, so files of a FILE item stay inside its organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidenceId the evidence item
     * @return the evidence item
     */
    @Override
    public ComplianceEvidence getEntityById(UUID evidenceId) {
        return evidenceValidator.ensureEvidenceExistsById(evidenceId);
    }

    /**
     * Purpose:
     * Tells whether any evidence of the organization points at a run of this backup
     * source.
     *
     * Bigger picture:
     * Lets the backup domain refuse to delete a source whose runs prove controls, so
     * evidence never loses its source without notice.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param sourceId the backup source
     * @return true when evidence uses a run of the source
     */
    @Override
    public boolean isBackupSourceInUse(UUID organizationId, UUID sourceId) {
        return evidenceRepository.existsByOrganizationIdAndBackupRunSourceId(organizationId, sourceId);
    }

    /**
     * Builds the list rows of these items, in their order, with their controls, users
     * and sources.
     *
     * Step 1 - Answer an empty list at once:
     * No items means nothing to show, so no query runs for nothing.
     *
     * Step 2 - Read the links, users and sources:
     * {@link #readLinks} reads the control links, users and sources of all items in one
     * query each.
     *
     * Step 3 - Build one response per item:
     * Each item gets its controls, an empty list when it proves none, its users and its
     * source, in the order of the input.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param readerId the user who reads the items, whose board memberships decide which tickets show
     * @param organizationId the organization of the request
     * @param evidence the evidence items, in the order of the answer
     * @return one response per item
     */
    private List<ComplianceEvidenceListResponse> toListResponses(UUID readerId, UUID organizationId,
                                                                 List<ComplianceEvidence> evidence) {
        // 1. Answer an empty list at once
        List<ComplianceEvidenceListResponse> responses = new ArrayList<>();
        // No items means nothing to show, so no query runs for nothing.
        if (evidence.isEmpty()) {
            return responses;
        }

        // 2. Read the links, users and sources
        ComplianceEvidenceLinksInternal links = readLinks(readerId, organizationId, evidence);

        // 3. Build one response per item
        // Goal: one response per item in the order of the input, each with its controls, users and source.
        for (ComplianceEvidence item : evidence) {
            responses.add(evidenceMapper.toListResponse(item, links.users().get(item.getCollectedById()),
                    links.users().get(item.getUpdatedById()), links.shares().get(item.getPullRequestShareId()),
                    links.tickets().get(item.getTicketId()), links.runs().get(item.getBackupRunId()),
                    linkGrouper.linksOf(links.controls(), item.getId())));
        }
        return responses;
    }

    /**
     * Reads the control links, users and sources of these items.
     *
     * Step 1 - Collect the IDs:
     * The IDs of all items, of their members and of their sources are collected, each
     * source kind in its own set.
     *
     * Step 2 - Read and group the control links:
     * The control links of all items are read in one query and grouped by item.
     *
     * Step 3 - Load the users and the sources:
     * The collectors and last editors come in one call through
     * {@link ComplianceUserLookup#usersByIds}; the shares, tickets and runs in one call
     * each through {@link PullRequestShareQueryService#findSharesByIds},
     * {@link TicketQueryService#getAccessibleTickets} and
     * {@link BackupRunQueryService#findRunsByIds}. A source deleted since is absent, so
     * its item shows only the stored ID; so is a ticket on a board the reader cannot see,
     * because its key and title are Kazan data only the board's members may read.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param readerId the user who reads the items, whose board memberships decide which tickets show
     * @param organizationId the organization of the request
     * @param evidence the evidence items, never empty
     * @return the links, users and sources of the items
     */
    private ComplianceEvidenceLinksInternal readLinks(UUID readerId, UUID organizationId,
                                                      List<ComplianceEvidence> evidence) {
        // 1. Collect the IDs
        List<UUID> evidenceIds = new ArrayList<>();
        List<UUID> userIds = new ArrayList<>();
        Set<UUID> shareIds = new HashSet<>();
        Set<UUID> ticketIds = new HashSet<>();
        Set<UUID> runIds = new HashSet<>();
        // Goal: read the links, users and sources of all items in one query each. We collect every ID first.
        for (ComplianceEvidence item : evidence) {
            evidenceIds.add(item.getId());
            userIds.add(item.getCollectedById());
            userIds.add(item.getUpdatedById());
            // A PULL_REQUEST item cites a share; the other types leave this ID null.
            if (item.getPullRequestShareId() != null) {
                shareIds.add(item.getPullRequestShareId());
            }
            // A TICKET item cites a ticket; the other types leave this ID null.
            if (item.getTicketId() != null) {
                ticketIds.add(item.getTicketId());
            }
            // A BACKUP_RUN item cites a run; the other types leave this ID null.
            if (item.getBackupRunId() != null) {
                runIds.add(item.getBackupRunId());
            }
        }

        // 2. Read and group the control links
        Map<UUID, List<ComplianceControlLinkProjection>> controls = new HashMap<>();
        // Goal: an auditor sees which controls each item proves. Each link row is added to its item's group.
        for (ComplianceControlLinkProjection link : evidenceRepository.findControlLinksByEvidenceIds(organizationId,
                evidenceIds)) {
            linkGrouper.addTo(controls, link.getOwnerId(), link);
        }

        // 3. Load the users and the sources
        Map<UUID, User> users = userLookup.usersByIds(userIds);
        Map<UUID, PullRequestShare> shares = new HashMap<>();
        // Goal: the register shows the pull request each PULL_REQUEST item cites. We key every found share by its ID.
        for (PullRequestShare share : pullRequestShareQueryService.findSharesByIds(organizationId, shareIds)) {
            shares.put(share.getId(), share);
        }
        Map<UUID, Ticket> tickets = new HashMap<>();
        // Goal: the register shows the ticket each TICKET item cites, but only to a reader who can see its board, as
        // in Kazan. We key every ticket the reader may see by its ID; the others stay absent.
        for (Ticket ticket : ticketQueryService.getAccessibleTickets(readerId, organizationId,
                new ArrayList<>(ticketIds))) {
            tickets.put(ticket.getId(), ticket);
        }
        Map<UUID, BackupRun> runs = new HashMap<>();
        // Goal: the register shows the backup run each BACKUP_RUN item cites. We key every found run by its ID.
        for (BackupRun run : backupRunQueryService.findRunsByIds(organizationId, runIds)) {
            runs.put(run.getId(), run);
        }
        return new ComplianceEvidenceLinksInternal(controls, users, shares, tickets, runs);
    }

    /**
     * Purpose:
     * Lists the IDs of the controls an evidence item proves, sorted by their text form,
     * for its {@link ComplianceEvidenceDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceEvidenceDetailResponse#controlIds()}, the list an edit screen
     * sends back with its next update. The text order is the order PostgreSQL gives UUIDs
     * (Java's {@link UUID#compareTo} compares signed numbers and differs), so a client that
     * sorts the same way sees an unchanged set as an unchanged list. The IDs come from the
     * item's own link set, so the caller must still be inside the transaction that loaded
     * it. A missing set reads as no links, so the answer is never null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param evidence the evidence item, with its control set still loadable in this transaction
     * @return the control IDs, sorted; empty when the item proves none
     */
    private static List<UUID> sortedControlIds(ComplianceEvidence evidence) {
        List<UUID> controlIds = new ArrayList<>();
        // An item built without its link set proves no control, so the answer is an empty list, never null.
        if (evidence.getControls() == null) {
            return controlIds;
        }

        Map<String, UUID> sorted = new TreeMap<>();
        // Goal: a stable order the edit screen can compare with what it sends back. We file each linked control's ID
        // under its text, and the tree map keeps the texts sorted.
        for (ComplianceControl control : evidence.getControls()) {
            sorted.put(control.getId().toString(), control.getId());
        }
        controlIds.addAll(sorted.values());
        return controlIds;
    }
}
