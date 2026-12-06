package com.korur.oba.apps.kazan.compliance.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;

/**
 * One link of an asset or a piece of evidence to a control of the organization, read
 * together with the control's key, name and current outcome in one query. The owner
 * is the linked asset or evidence.
 */
public interface ComplianceControlLinkProjection {

    UUID getOwnerId();

    UUID getControlId();

    String getControlKey();

    String getControlName();

    ComplianceControlOutcome getOutcome();
}
