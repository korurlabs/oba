package com.korur.oba.shrine.mention.constant.helper;

/**
 * Purpose:
 * Log messages of the mention provider registry when it maps each mention type to its provider
 * at startup and when a caller looks up the provider of a type.
 * Arguments are counts, mention types and provider class names only.
 *
 * Bigger picture:
 * Keeps the registry's log text in one place, so a failed start states in the same wording which
 * mention type has no provider or two.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class MentionProviderRegistryLogConstant {

    private MentionProviderRegistryLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String PROVIDERS_REGISTERING =
            "Registering mention providers: providers={}";
    public static final String PROVIDERS_REGISTERED =
            "Registered mention providers: types={}";

    public static final String PROVIDERS_BY_TYPE_BUILDING =
            "Building mention providers by type: providers={}";
    public static final String PROVIDERS_BY_TYPE_BUILT =
            "Built mention providers by type: types={}";
    public static final String PROVIDER_DUPLICATE =
            "Mention provider registration failed because type {} has two providers: {} and {}";

    public static final String TYPE_COVERAGE_CHECKING =
            "Checking mention type coverage: types={}";
    public static final String TYPE_COVERAGE_CHECKED =
            "Checked mention type coverage: types={}";
    public static final String PROVIDER_MISSING =
            "Mention provider registration failed because types have no provider: types={}";

    public static final String PROVIDER_FINDING =
            "Finding mention provider: type={}";
    public static final String PROVIDER_FOUND =
            "Found mention provider: provider={}";
}
