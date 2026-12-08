package com.korur.oba.connect.azure.constant;

/**
 * Log message constants for refused Azure connection requests.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AzureConnectionExceptionLogConstant {

    private AzureConnectionExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String CONNECTIONS_UNAVAILABLE =
            "Azure connection refused: the OpenID Connect issuer is not configured: organizationId={}";
    public static final String CONNECTION_NOT_FOUND =
            "Azure connection not found: connectionId={}, organizationId={}";
    public static final String CONNECTION_NAME_DUPLICATE =
            "Azure connection name already exists: organizationId={}, name={}";
    public static final String CONNECTION_IDENTITY_DUPLICATE =
            "Azure connection identity already connected: organizationId={}, tenantId={}, clientId={}";
    public static final String CONNECTION_CLIENT_ID_MISSING =
            "Azure connection check refused, no client id: connectionId={}";
    public static final String CONNECTION_NOT_CONNECTED =
            "Azure connection is not connected: connectionId={}, status={}";
    public static final String CONNECTION_IN_USE =
            "Azure connection delete refused, still referenced: connectionId={}";
    public static final String CONNECTION_NAME_RACE_LOST =
            "Azure connection name taken by a concurrent write: organizationId={}, name={}";
    public static final String CONNECTION_IDENTITY_RACE_LOST =
            "Azure connection identity taken by a concurrent write: organizationId={}, tenantId={}, clientId={}";
    public static final String SUBSCRIPTION_NOT_LISTED =
            "Azure subscription not listed for the connection: connectionId={}, subscriptionId={}";
    public static final String RESOURCE_ID_INVALID =
            "Azure resource id refused, a segment is not allowed: connectionId={}";
    public static final String RESOURCE_NOT_POSTGRES_FLEXIBLE_SERVER =
            "Azure resource is not a PostgreSQL flexible server: connectionId={}, provider={}, resourceType={}";
    public static final String RESOURCE_NOT_BACKUP_VAULT =
            "Azure resource is not a backup vault: connectionId={}, provider={}, resourceType={}";
    public static final String RESOURCE_NOT_BACKUP_INSTANCE =
            "Azure resource id of a stored backup instance is not a backup instance: connectionId={}";
    public static final String RESOURCE_NOT_STORAGE_ACCOUNT =
            "Azure named a protected resource that is not a storage account: connectionId={}";
    public static final String RESOURCE_NOT_BACKUP_POLICY =
            "Azure named a backup policy whose id is not a policy of a backup vault: connectionId={}";
}
