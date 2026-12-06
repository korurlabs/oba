package com.korur.oba.apps.kazan.compliance.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;

/**
 * One provider object a discovery collector found, before it is matched to an asset row.
 *
 * @param resourceType   the kind of object
 * @param externalId     the provider's stable id: an Azure resource id lower-cased, a subscription
 *                       as /subscriptions/{id}, or GitHub's numeric id as text
 * @param resourceName   the provider's name
 * @param subscriptionId the Azure subscription, null for GitHub
 * @param resourceGroup  the Azure resource group as Azure spells it, null for GitHub and subscriptions
 * @param region         the Azure region, null for GitHub and subscriptions
 * @param tags           Azure tags, or GitHub topics as keys with empty values; empty when none
 * @param detail         short display text, such as "private" or a subscription state; may be null
 */
public record ComplianceDiscoveredResource(
        ComplianceAssetResourceType resourceType,
        String externalId,
        String resourceName,
        UUID subscriptionId,
        String resourceGroup,
        String region,
        Map<String, String> tags,
        String detail
) {
}
