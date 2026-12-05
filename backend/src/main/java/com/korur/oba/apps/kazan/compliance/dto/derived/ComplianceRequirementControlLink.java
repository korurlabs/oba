package com.korur.oba.apps.kazan.compliance.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;

/**
 * One link of a requirement to a control of the organization, read together with
 * the control's key, name and current outcome in one query.
 *
 * @param requirementId the linked requirement
 * @param controlId     the linked control
 * @param controlKey    the control's key
 * @param controlName   the control's name
 * @param outcome       the control's current outcome
 */
public record ComplianceRequirementControlLink(
        UUID requirementId,
        UUID controlId,
        String controlKey,
        String controlName,
        ComplianceControlOutcome outcome
) {
}
