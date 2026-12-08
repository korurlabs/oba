package com.korur.oba.connect.azure.constant.service;

/**
 * Log messages of the Azure Resource Manager query service.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AzureResourceManagerQueryServiceLogConstant {

    private AzureResourceManagerQueryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String LISTING_SUBSCRIPTIONS = "Listing the Azure subscriptions of connection {}";
    public static final String CONNECTION_NOT_FOUND = "Azure connection {} not found for a Resource Manager read";
    public static final String LISTING_RESOURCE_INVENTORY =
            "Listing the subscriptions and resources visible through Azure connection {} of organization {}";
    public static final String READING_POSTGRES_SERVER_WITH_BACKUPS =
            "Reading a PostgreSQL flexible server and its backups through Azure connection {} of organization {}";
    public static final String POSTGRES_SERVER_NOT_FOUND =
            "Azure has no such PostgreSQL flexible server, or the identity cannot see it. Connection: {}";
}
