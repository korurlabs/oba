package com.korur.oba.apps.kazan.compliance.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;

/**
 * Purpose:
 * Describes one provider object a discovery collector found, before it is matched to an asset row.
 *
 * Bigger picture:
 * The record step matches it by type and external id to a stored asset, inserts it as a NEW find
 * or refreshes the provider columns of the match. Built in one sync and never stored as is.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-20
 * @param resourceType   the kind of object
 * @param externalId     the provider's stable id: an Azure resource id lower-cased, a subscription
 *                       as /subscriptions/{id}, or GitHub's numeric id as text
 * @param resourceName   the provider's name
 * @param subscriptionId the Azure subscription, null for GitHub
 * @param resourceGroup  the Azure resource group as Azure spells it, null for GitHub and subscriptions
 * @param region         the Azure region, null for GitHub and subscriptions
 * @param tags           Azure tags, or GitHub topics as keys with empty values; empty when none
 * @param detail         short display text, such as "private" or a subscription state; may be null
 * @param ownerId        the member the source names as the owner, such as a Mac's assigned owner; null when
 *                       the source names none, which leaves the owner to the reviewer
 */
public record ComplianceDiscoveredResource(

        // The kind of provider object.
        ComplianceAssetResourceType resourceType,

        // The provider's stable id; with the type it matches the stored asset.
        String externalId,

        // The name the provider gives the object.
        String resourceName,

        // The Azure subscription, null for GitHub.
        UUID subscriptionId,

        // The Azure resource group as Azure spells it, null for GitHub and subscriptions.
        String resourceGroup,

        // The Azure region, null for GitHub and subscriptions.
        String region,

        // Azure tags, or GitHub topics as keys with empty values; empty when none.
        Map<String, String> tags,

        // Short display text, such as "private" or a subscription state; may be null.
        String detail,

        // The member the source names as the owner; null leaves the owner to the reviewer.
        UUID ownerId
) {
}
