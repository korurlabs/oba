package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * Holds what the identity of one connection can see: its subscriptions and the resources of the asked
 * types in them.
 *
 * Bigger picture:
 * Returned by the Resource Manager query service to the Azure discovery collector, which merges the
 * inventories of all connections of an organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 * @param subscriptions the subscriptions the identity can read
 * @param resources     the resources of the asked types in those subscriptions
 */
public record AzureResourceInventoryPayload(

        // The subscriptions the identity can read.
        List<AzureSubscriptionPayload> subscriptions,

        // The resources of the asked types in those subscriptions.
        List<AzureGraphResourcePayload> resources
) {
}
