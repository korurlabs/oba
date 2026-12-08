package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDrill;

/**
 * Purpose:
 * Reads the drills of an organization for the drill screens and for the playbook and risk features.
 *
 * Bigger picture:
 * The read side of the drills. The playbook and risk command services ask it which drills block a delete, so it
 * depends on neither of them; it reads risk and control keys from their repositories and playbook keys through the
 * playbook query service.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface ComplianceDrillQueryService {

    /**
     * Purpose:
     * Lists the live drills of the organization that match the filters, in the requested order.
     *
     * Bigger picture:
     * Unpaged; a drill register is short. Each row carries the risk and playbook keys and the overdue state.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param query          the filters and sort
     * @return the matching drills
     */
    List<ComplianceDrillListResponse> listDrills(UUID organizationId, ComplianceDrillQueryRequest query);

    /**
     * Purpose:
     * Returns one live drill of the organization with its objectives and people.
     *
     * Bigger picture:
     * Another organization's or a deleted drill is answered with 404.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param drillId        the drill ID
     * @return the drill detail
     */
    ComplianceDrillDetailResponse getDrill(UUID organizationId, UUID drillId);

    /**
     * Purpose:
     * Builds the detail of a drill the caller already holds.
     *
     * Bigger picture:
     * Used by the command service, so a write answers in the same shape as a read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param drill the drill
     * @return the drill detail
     */
    ComplianceDrillDetailResponse toDetailResponse(ComplianceDrill drill);

    /**
     * Purpose:
     * Returns the live drill entity of the organization, or refuses with 404.
     *
     * Bigger picture:
     * For services of other features that act on a drill, such as the Start of a drill run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param drillId        the drill ID
     * @return the drill
     */
    ComplianceDrill getEntityById(UUID organizationId, UUID drillId);

    /**
     * Purpose:
     * Returns the keys of the live drills of the organization that exercise a playbook, by drill number.
     *
     * Bigger picture:
     * The playbook delete is refused while this list is not empty, and the keys tell the admin what to change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return the drill keys; empty when no drill uses the playbook
     */
    List<String> getKeysByPlaybookId(UUID organizationId, UUID playbookId);

    /**
     * Purpose:
     * Returns the keys of the live drills of the organization that test a risk, by drill number.
     *
     * Bigger picture:
     * The risk delete is refused while this list is not empty, and the keys tell the admin what to change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param riskId         the risk ID
     * @return the drill keys; empty when no drill tests the risk
     */
    List<String> getKeysByRiskId(UUID organizationId, UUID riskId);
}
