package com.korur.oba.apps.kazan.compliance.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;

/**
 * One link of a control of an organization to a requirement, with the key, name
 * and outcome of the control, as a requirement row shows it.
 */
public interface ComplianceRequirementControlLinkProjection {

    UUID getRequirementId();

    UUID getControlId();

    String getControlKey();

    String getControlName();

    ComplianceControlOutcome getOutcome();
}
