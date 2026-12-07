package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Describes a resource that a Resource Graph query found.
 *
 * Bigger picture:
 * Built by the Resource Manager client from a complete row only, so a caller never handles a row without its
 * id, name, type or subscription. The compliance discovery turns each one into a find.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 * @param id             the resource id, as Azure spells it
 * @param name           the resource name
 * @param type           the resource type, lower-cased
 * @param location       the Azure region, null when Azure gives none
 * @param resourceGroup  the resource group, as Azure spells it
 * @param subscriptionId the subscription id
 * @param tags           the resource's tags, empty when it has none
 */
public record AzureGraphResourcePayload(

        // The resource id, as Azure spells it.
        String id,

        // The resource name.
        String name,

        // The resource type, lower-cased.
        String type,

        // The Azure region, null when Azure gives none.
        String location,

        // The resource group, as Azure spells it.
        String resourceGroup,

        // The subscription id.
        UUID subscriptionId,

        // The resource's tags, empty when it has none.
        Map<String, String> tags
) {
}
