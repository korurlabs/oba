package com.korur.oba.apps.kazan.compliance.constant.collector;

/**
 * Log messages of the compliance discovery collectors.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceDiscoveryCollectorLogConstant {

    private ComplianceDiscoveryCollectorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String AZURE_TYPE_UNKNOWN =
            "Resource Graph returned a resource of a type discovery does not list; left out. Connection: {}";
    public static final String AZURE_COLLECTED =
            "Collected {} Azure finds through {} connections of organization {}";
    public static final String GITHUB_COLLECTED =
            "Collected {} GitHub finds of organization {}";
}
