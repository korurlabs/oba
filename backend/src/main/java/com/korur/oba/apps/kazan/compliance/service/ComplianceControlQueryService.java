package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;

/**
 * Purpose:
 * Read service of an organization's controls.
 *
 * Bigger picture:
 * Feeds the Controls page and the CLI control list, where admins see what the
 * organization does to meet its requirements and how each control scored. Writes go
 * through {@link ComplianceControlService}; the implementation is
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-09
 */
public interface ComplianceControlQueryService {

    /**
     * Purpose:
     * Lists the organization's controls that match the query.
     *
     * Bigger picture:
     * The default display order is category in declaration order with uncategorized
     * controls last, then number; the request's sortBy and sortDirection can change it.
     * The list is not paged, because an organization has tens of controls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query          the optional status and key filters, search and sort
     * @return the matching controls, as {@link ComplianceControlListResponse} rows
     */
    List<ComplianceControlListResponse> listControls(UUID organizationId, ComplianceControlQueryRequest query);

    /**
     * Purpose:
     * Reads one control of the organization with its version and requirement IDs.
     *
     * Bigger picture:
     * Feeds the edit screen of a control, which sends the version and the requirement
     * IDs of the {@link ComplianceControlDetailResponse} back with its update. A control
     * of another organization reads as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @return the control's detail
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     */
    ComplianceControlDetailResponse getControl(UUID organizationId, UUID controlId);

    /**
     * Purpose:
     * Builds the detail of a control the caller already loaded and checked.
     *
     * Bigger picture:
     * Every write of {@link ComplianceControlService} answers with this detail, so a write
     * and {@link #getControl} return the same fields and the requirement IDs in the same
     * order. The control must belong to the request's organization; this method does not
     * check it again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control, with its requirement set still loadable in this transaction
     * @return the control's {@link ComplianceControlDetailResponse}
     */
    ComplianceControlDetailResponse toDetailResponse(ComplianceControl control);

    /**
     * Purpose:
     * Reads the controls of the organization among the given IDs, by control number.
     *
     * Bigger picture:
     * Lets the ticket domain check and link the controls a DRILL ticket proves: an ID that is missing from the
     * answer is no control of the organization. Performs no access check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param ids            the control IDs; empty answers without a query
     * @return the controls of the organization found, by number; a foreign or unknown ID is absent
     */
    List<ComplianceControl> getEntitiesByIds(UUID organizationId, Collection<UUID> ids);

    /**
     * Purpose:
     * Reads the summaries of the organization's controls among these IDs, for a domain
     * that links to controls, such as tickets.
     *
     * Bigger picture:
     * One call proves that a linked control belongs to the organization, and fills the
     * controls of a whole page of tickets in one query. Other domains read controls only
     * through this service, never through its repository. Controls are deleted for good,
     * so a deleted control simply has no entry.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param controlIds     the controls
     * @return the control summaries per control ID, by control number; IDs of other
     *         organizations or of deleted controls have no entry
     */
    Map<UUID, ComplianceRequirementControlResponse> getSummariesByIds(UUID organizationId,
                                                                      Collection<UUID> controlIds);
}
