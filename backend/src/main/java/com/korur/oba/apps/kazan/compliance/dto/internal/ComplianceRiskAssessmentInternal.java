package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;

/**
 * Purpose:
 * Holds the fields of a risk that its owner approves: the rating, the treatment, the treatment plan, the residual
 * level and the owner of record.
 *
 * Bigger picture:
 * ISO/IEC 27001 6.1.3 f) asks the risk owner to approve the treatment plan and accept the residual risk. The update
 * of a risk compares this snapshot before and after the edit, with the record's equals, so a change to any of these
 * fields sends an approved risk back to its owner while an edit of the title or description keeps the approval.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 * @param likelihood the likelihood, 1 to 5
 * @param impact the impact, 1 to 5
 * @param treatment the chosen treatment
 * @param treatmentPlan the treatment plan, or null
 * @param residualLevel the level left after treatment, or null
 * @param ownerId the user who owns the risk
 */
public record ComplianceRiskAssessmentInternal(

        // How likely the scenario is, 1 to 5.
        int likelihood,

        // How bad the scenario is, 1 to 5.
        int impact,

        // The treatment the owner approves.
        ComplianceRiskTreatment treatment,

        // How the treatment is carried out, or null.
        String treatmentPlan,

        // The residual level the owner accepts, or null while unassessed.
        ComplianceRiskLevel residualLevel,

        // The owner of record, who gave the approval.
        UUID ownerId
) {

    /**
     * Purpose:
     * Takes the approved fields of a risk as they are now.
     *
     * Bigger picture:
     * Called before and after the request's fields are copied, so the two snapshots can be compared.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param risk the risk
     * @return the snapshot of its approved fields
     */
    public static ComplianceRiskAssessmentInternal of(ComplianceRisk risk) {
        return new ComplianceRiskAssessmentInternal(risk.getLikelihood(), risk.getImpact(), risk.getTreatment(),
                risk.getTreatmentPlan(), risk.getResidualLevel(), risk.getOwnerId());
    }
}
