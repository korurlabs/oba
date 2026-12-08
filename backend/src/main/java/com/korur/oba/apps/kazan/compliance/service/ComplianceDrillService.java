package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Creates, updates and deletes the drills of an organization.
 *
 * Bigger picture:
 * The write side of the drills; reads go through {@link ComplianceDrillQueryService}. The organization ADMIN role is
 * checked by the access interceptor before these methods run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface ComplianceDrillService {

    /**
     * Purpose:
     * Stores a new drill with the next number and the drill key prefix in force.
     *
     * Bigger picture:
     * The risk, playbook, controls, assignee and reviewer are checked against the organization before a number is
     * taken; the number is taken under the settings row lock, so concurrent creates never share a key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who creates it
     * @param organizationId the organization of the request
     * @param request        the fields of the drill
     * @return the stored drill
     */
    ComplianceDrillDetailResponse createDrill(User user, UUID organizationId, ComplianceDrillCreateRequest request);

    /**
     * Purpose:
     * Replaces the fields of a drill, based on the version the client read.
     *
     * Bigger picture:
     * The same checks as a create apply. A drill run copies the objectives, assignee and reviewer at Start, so an
     * update never changes a run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who edits it
     * @param organizationId the organization of the request
     * @param drillId        the drill ID
     * @param request        the new state and the version read
     * @return the saved drill with its new version
     */
    ComplianceDrillDetailResponse updateDrill(User user, UUID organizationId, UUID drillId,
                                              ComplianceDrillUpdateRequest request);

    /**
     * Purpose:
     * Soft deletes a drill.
     *
     * Bigger picture:
     * The number and key are never reused, so a run or evidence item that cites the key keeps pointing at it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who deletes it
     * @param organizationId the organization of the request
     * @param drillId        the drill ID
     */
    void deleteDrill(User user, UUID organizationId, UUID drillId);
}
