package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlOutcomeRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlStatusRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write service of an organization's controls. The caller's
 * {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#ADMIN}
 * role in the organization is checked before these methods run.
 *
 * A create, a delete and every change of weight, category or outcome
 * recalculates the organization's compliance score in the same transaction; a change
 * of name, texts, sort order or status does not.
 */
public interface ComplianceControlService {

    /**
     * Creates a control and recalculates the score.
     *
     * @param user           the authenticated user, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param request        the control fields
     * @return the created control
     */
    ComplianceControlResponse createControl(User user, UUID organizationId, ComplianceControlRequest request);

    /**
     * Replaces the fields of a control, and recalculates the score when weight,
     * category or outcome changed.
     *
     * @param user           the authenticated user, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId        the control identifier
     * @param request        the control fields
     * @return the updated control
     */
    ComplianceControlResponse updateControl(User user, UUID organizationId, UUID controlId, ComplianceControlRequest request);

    /**
     * Records a control's current outcome, sets the status it implies and
     * recalculates the score when the outcome changed.
     *
     * @param user           the authenticated user, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId        the control identifier
     * @param request        the new outcome
     * @return the updated control
     */
    ComplianceControlResponse setControlOutcome(User user, UUID organizationId, UUID controlId,
                                            ComplianceControlOutcomeRequest request);

    /**
     * Sets a control's workflow status; the score does not change.
     *
     * @param organizationId the organization of the request
     * @param controlId        the control identifier
     * @param request        the new status
     * @return the updated control
     */
    ComplianceControlResponse setControlStatus(UUID organizationId, UUID controlId,
                                           ComplianceControlStatusRequest request);

    /**
     * Deletes a control and recalculates the score.
     *
     * @param user           the authenticated user, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId        the control identifier
     */
    void deleteControl(User user, UUID organizationId, UUID controlId);
}
