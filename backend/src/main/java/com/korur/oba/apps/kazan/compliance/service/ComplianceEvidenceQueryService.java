package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Read service of an organization's evidence.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceEvidenceController} for the evidence
 * list and the single read, and by {@link ComplianceEvidenceService} to answer a write with
 * the {@link com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceDetailResponse} an edit screen needs.
 * Reads only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceEvidenceQueryService {

    /**
     * Purpose:
     * Lists the evidence of the organization with its controls and collector. Not paged: an organization
     * holds tens of evidence items.
     *
     * Bigger picture:
     * Feeds the evidence register, where an auditor sees which controls each item proves.
     * A ticket shows its key and title only to a reader who can see its board, as in Kazan; for anyone else
     * the item shows only the stored ticket ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user the reader, whose board memberships decide which cited tickets show their key and title
     * @param organizationId the organization of the request
     * @param query the optional search, key, type and control filters and the sort
     * @return the matching evidence
     */
    List<ComplianceEvidenceListResponse> listEvidence(User user, UUID organizationId,
                                                      ComplianceEvidenceQueryRequest query);

    /**
     * Purpose:
     * Builds the response of one evidence item of the organization, with its controls, collector and last
     * editor, for the answer of a write.
     *
     * Bigger picture:
     * Lets a write answer with everything the edit screen needs: the fields of a list row plus
     * the sorted IDs of the controls it proves, so the client can send its next update without
     * reading the evidence again.
     * A ticket shows its key and title only to a reader who can see its board, as in Kazan; for anyone else
     * the item shows only the stored ticket ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user the reader, whose board memberships decide whether a cited ticket shows its key and title
     * @param organizationId the organization of the request
     * @param evidence the evidence
     * @return the detail response
     */
    ComplianceEvidenceDetailResponse toDetailResponse(User user, UUID organizationId, ComplianceEvidence evidence);

    /**
     * Purpose:
     * Reads one live evidence item of the organization with its version and the IDs of
     * the controls it proves.
     *
     * Bigger picture:
     * Feeds the edit screen of an evidence item, which sends the version and the control
     * IDs of the {@link ComplianceEvidenceDetailResponse} back with its update. An item of
     * another organization or a deleted one reads as missing.
     * A ticket shows its key and title only to a reader who can see its board, as in Kazan; for anyone else
     * the item shows only the stored ticket ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user the reader, whose board memberships decide whether a cited ticket shows its key and title
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence item
     * @return the evidence item's detail
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no live evidence item with the ID
     */
    ComplianceEvidenceDetailResponse getEvidence(User user, UUID organizationId, UUID evidenceId);

    /**
     * Purpose:
     * Loads an evidence item of any organization by ID; the caller compares its organization with the one of the
     * request afterwards.
     *
     * Bigger picture:
     * Used by the shared attachment access check for an EVIDENCE entity. A deleted item reads as missing, so its files
     * can no longer be listed, uploaded or deleted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidenceId the evidence
     * @return the evidence
     */
    ComplianceEvidence getEntityById(UUID evidenceId);

    /**
     * Purpose:
     * Checks whether live evidence of the organization cites a run of the backup source, so the backup domain can
     * refuse to delete the source, whose runs go with it.
     *
     * Bigger picture:
     * Lets the backup domain ask the compliance domain through its query service instead of reading the evidence table.
     * Deleted evidence does not count, since it no longer proves anything.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param sourceId the backup source
     * @return true when at least one evidence item refers to one of its runs
     */
    boolean isBackupSourceInUse(UUID organizationId, UUID sourceId);

    /**
     * Purpose:
     * Checks whether live TICKET evidence of the organization cites the ticket.
     *
     * Bigger picture:
     * A finished drill ticket proves its controls once. The drill completion asks this before it records the
     * ticket's evidence, so a ticket reopened and closed again, or one an admin already cited, gets no second
     * item. Deleted evidence does not count, since it no longer proves anything.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the ticket
     * @param ticketId the ticket
     * @return true when at least one live TICKET evidence item cites the ticket
     */
    boolean existsTicketEvidence(UUID organizationId, UUID ticketId);
}
