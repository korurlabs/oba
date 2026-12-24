package com.korur.oba.shrine.mention.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.constant.helper.MentionProviderRegistryLogConstant;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.provider.MentionProvider;

/**
 * Purpose:
 * Maps each {@link MentionEntityType} to the one {@link MentionProvider} that holds the read rules
 * of that kind of entity, and hands that provider to the mention domain when it searches, resolves
 * or delivers a mention.
 *
 * Bigger picture:
 * The mention domain decides nothing about who may read an entity; it asks the provider of the
 * entity's type. A type without a provider would let mentions of that type be stored with no rule
 * to decide who sees them, and two providers for one type would leave the answer to whichever bean
 * Spring happened to register last. Both are wiring faults no request can repair, so the registry
 * checks every type once at construction and stops the application start, naming every missing
 * type or both doubled providers. After a successful start every type has exactly one provider, so
 * a lookup never comes back empty.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
public class MentionProviderRegistry {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MentionProviderRegistry.class);

    private final Map<MentionEntityType, MentionProvider> providersByType;
    private final LoggingService loggingService;

    /**
     * Registers every mention provider by its type and stops the application when a type has no
     * provider or two.
     *
     * @param providers      every {@link MentionProvider} bean; an empty list fails the coverage check
     * @param loggingService the logging service
     * @throws IllegalStateException when two providers serve one type or a type has no provider
     */
    public MentionProviderRegistry(List<MentionProvider> providers, LoggingService loggingService) {
        // Keep the logging service, which the startup checks below already use.
        this.loggingService = loggingService;
        // Record how many providers the application offers.
        loggingService.observe(LOG_PREFIX, LogLayer.CONFIG, MentionProviderRegistryLogConstant.PROVIDERS_REGISTERING,
                providers.size());
        // Map each mention type to its provider, refusing a type served twice.
        Map<MentionEntityType, MentionProvider> registeredProviders = buildProvidersByType(providers);
        // Refuse to start while any mention type has no provider.
        ensureEveryTypeHasProvider(registeredProviders);
        // Keep the checked mapping for later lookups.
        this.providersByType = registeredProviders;
        // Record which mention types are served.
        loggingService.info(LOG_PREFIX, LogLayer.CONFIG, MentionProviderRegistryLogConstant.PROVIDERS_REGISTERED,
                registeredProviders.keySet());
    }

    /**
     * Finds the provider that holds the read rules of a mention type.
     *
     * @param type the mention entity type, non-null
     * @return the provider of the type; never null, because the start fails when a type has none
     */
    public MentionProvider findProvider(MentionEntityType type) {
        // Record which type is asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionProviderRegistryLogConstant.PROVIDER_FINDING,
                type);
        // Take the provider registered for the type at startup.
        MentionProvider provider = providersByType.get(type);
        // Record which provider serves the type.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionProviderRegistryLogConstant.PROVIDER_FOUND,
                provider.getClass().getName());
        return provider;
    }

    private Map<MentionEntityType, MentionProvider> buildProvidersByType(List<MentionProvider> providers) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONFIG,
                MentionProviderRegistryLogConstant.PROVIDERS_BY_TYPE_BUILDING, providers.size());
        Map<MentionEntityType, MentionProvider> providersByMentionType = new EnumMap<>(MentionEntityType.class);
        for (MentionProvider provider : providers) {
            MentionEntityType type = provider.type();
            MentionProvider previous = providersByMentionType.get(type);
            if (previous != null) {
                String previousClass = previous.getClass().getName();
                String providerClass = provider.getClass().getName();
                loggingService.error(LOG_PREFIX, LogLayer.CONFIG, MentionProviderRegistryLogConstant.PROVIDER_DUPLICATE,
                        type, previousClass, providerClass);
                throw new IllegalStateException(
                        MentionConstant.PROVIDER_DUPLICATE.formatted(type, previousClass, providerClass));
            }
            providersByMentionType.put(type, provider);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CONFIG, MentionProviderRegistryLogConstant.PROVIDERS_BY_TYPE_BUILT,
                providersByMentionType.keySet());
        return providersByMentionType;
    }

    private void ensureEveryTypeHasProvider(Map<MentionEntityType, MentionProvider> registeredProviders) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONFIG, MentionProviderRegistryLogConstant.TYPE_COVERAGE_CHECKING,
                registeredProviders.keySet());
        // Every gap is collected before failing, so one failed start names all of them.
        List<MentionEntityType> typesWithoutProvider = new ArrayList<>();
        for (MentionEntityType type : MentionEntityType.values()) {
            if (registeredProviders.get(type) == null) {
                typesWithoutProvider.add(type);
            }
        }
        if (!typesWithoutProvider.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.CONFIG, MentionProviderRegistryLogConstant.PROVIDER_MISSING,
                    typesWithoutProvider);
            throw new IllegalStateException(MentionConstant.PROVIDER_MISSING.formatted(typesWithoutProvider));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CONFIG, MentionProviderRegistryLogConstant.TYPE_COVERAGE_CHECKED,
                registeredProviders.keySet());
    }
}
