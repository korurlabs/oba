package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * What the identity of one connection can see: its subscriptions and the resources of the asked
 * types in them.
 *
 * @param subscriptions the subscriptions the identity can read
 * @param resources     the resources of the asked types in those subscriptions
 */
public record AzureResourceInventoryPayload(
        List<AzureSubscriptionPayload> subscriptions,
        List<AzureGraphResourcePayload> resources
) {
}
