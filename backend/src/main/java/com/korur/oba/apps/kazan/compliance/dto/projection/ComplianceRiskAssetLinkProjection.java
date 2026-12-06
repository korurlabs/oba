package com.korur.oba.apps.kazan.compliance.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;

/**
 * One link of a risk to an asset of the organization, read together with the key,
 * title and score of the risk and the key, name and classification of the asset in
 * one query, so either side can show the other. The score is likelihood x impact.
 */
public interface ComplianceRiskAssetLinkProjection {

    UUID getRiskId();

    String getRiskKey();

    String getRiskTitle();

    int getRiskScore();

    UUID getAssetId();

    String getAssetKey();

    String getAssetName();

    ComplianceAssetLevel getConfidentiality();

    ComplianceAssetLevel getIntegrity();

    ComplianceAssetLevel getAvailability();
}
