package com.korur.oba.apps.skills.render.dto.embedded;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.render.enums.AgentProvider;
import com.korur.oba.apps.skills.render.enums.ProviderDeliveryMethod;

/**
 * How one source of a {@link ProviderComparison} reaches one provider.
 *
 * @param provider the provider
 * @param path     the path the provider opens, from the repository root, with placeholders in angle brackets;
 *                 null when the delivery is {@link ProviderDeliveryMethod#NOT_READ}
 * @param delivery how the source reaches the provider
 * @param note     why the provider does not read the source when it is {@link ProviderDeliveryMethod#NOT_READ}, else
 *                 what else decides the read; null when nothing
 */
public record ProviderComparisonCell(
        AgentProvider provider,
        String path,
        ProviderDeliveryMethod delivery,
        String note
) {
}
