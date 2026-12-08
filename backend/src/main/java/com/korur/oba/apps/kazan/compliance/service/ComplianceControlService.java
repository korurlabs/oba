package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlOutcomeUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlStatusUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write service of an organization's controls: the things the organization does
 * (a backup check, an MFA policy) to meet the requirements of its frameworks.
 *
 * Bigger picture:
 * The caller's {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#ADMIN}
 * role in the organization is checked before these methods run. A create, a delete
 * and every change of weight, category or outcome recalculates the organization's
 * compliance score in the same transaction; a change of name, texts or status does
 * not. Every change of an existing control names the version the client read, and a
 * change against another version is refused, so two admins cannot overwrite each
 * other unseen. The score itself is kept by {@link ComplianceScoreService}, and the
 * implementation is
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public interface ComplianceControlService {

    /**
     * Purpose:
     * Creates a control and recalculates the score.
     *
     * Bigger picture:
     * A new control changes the weight the score is computed over. It starts at
     * version 0, so {@link ComplianceControlCreateRequest} carries no version. Its key
     * (such as KCTL-23) takes the next control number of
     * {@link com.korur.oba.apps.kazan.keysequence.service.KeySequenceService#nextNumber}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user           the authenticated user, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param request        the control fields
     * @return the created control, as a {@link ComplianceControlDetailResponse} with version 0 and no
     *         requirement IDs
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the organization
     *         already has a control with the name
     */
    ComplianceControlDetailResponse createControl(User user, UUID organizationId,
                                                  ComplianceControlCreateRequest request);

    /**
     * Purpose:
     * Replaces the fields of a control and the full set of assets it protects, and
     * recalculates the score when weight, category or outcome changed.
     *
     * Bigger picture:
     * The {@link ComplianceControlUpdateRequest} carries the asset IDs as a full replace
     * and names the version the client read; a control that changed since is refused
     * with 409 and its stored version. Asset links never move the score.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user           the authenticated user, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId      the control identifier
     * @param request        the control fields, the requirement and asset IDs and the version they are based on
     * @return the updated control, as a {@link ComplianceControlDetailResponse} with its new version,
     *         requirement IDs and asset IDs
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the control changed
     *         since the client read it, or another control has the name
     */
    ComplianceControlDetailResponse updateControl(User user, UUID organizationId, UUID controlId,
                                                  ComplianceControlUpdateRequest request);

    /**
     * Purpose:
     * Records a control's current outcome, sets the status it implies and
     * recalculates the score when the outcome changed.
     *
     * Bigger picture:
     * The {@link ComplianceControlOutcomeUpdateRequest} names the version the client read; a
     * control that changed since is refused with 409 and its stored version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user           the authenticated user, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId      the control identifier
     * @param request        the new outcome and the version it is based on
     * @return the updated control, as a {@link ComplianceControlDetailResponse} with its new version and
     *         requirement IDs
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the control changed
     *         since the client read it
     */
    ComplianceControlDetailResponse setControlOutcome(User user, UUID organizationId, UUID controlId,
                                                      ComplianceControlOutcomeUpdateRequest request);

    /**
     * Purpose:
     * Sets a control's workflow status; the score does not change.
     *
     * Bigger picture:
     * The {@link ComplianceControlStatusUpdateRequest} names the version the client read; a
     * control that changed since is refused with 409 and its stored version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param controlId      the control identifier
     * @param request        the new status and the version it is based on
     * @return the updated control, as a {@link ComplianceControlDetailResponse} with its new version and
     *         requirement IDs
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the control changed
     *         since the client read it
     */
    ComplianceControlDetailResponse setControlStatus(UUID organizationId, UUID controlId,
                                                     ComplianceControlStatusUpdateRequest request);

    /**
     * Purpose:
     * Deletes a control and recalculates the score.
     *
     * Bigger picture:
     * Removing a control changes the weight the score is computed over; its
     * requirement links go with it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user           the authenticated user, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId      the control identifier
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     */
    void deleteControl(User user, UUID organizationId, UUID controlId);
}
