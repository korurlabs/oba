package com.korur.oba.apps.kazan.compliance.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal


/**
 * One link of a risk to a requirement, read together with the requirement's key,
 * code and title in one query.
 */
public interface ComplianceRiskRequirementLinkProjection {

    UUID getRiskId();

    UUID getRequirementId();

    String getRequirementKey();

    String getCode();

    String getTitle();
}
