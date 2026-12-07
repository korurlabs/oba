package com.korur.oba.connect.azure.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.util.regex.Pattern;

// 4. Internal

/**
 * Endpoint, token scope, paths, API versions, timeouts, resource id segments and error field names
 * of the Azure Resource Manager reads. Public Azure cloud only.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AzureResourceManagerConstant {

    private AzureResourceManagerConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Endpoint and token ---
    public static final String BASE_URL = "https://management.azure.com";
    // A next page link is followed only to this scheme and host, so the bearer token of a connection
    // never leaves Azure Resource Manager whatever link an answer carries.
    public static final String BASE_SCHEME = "https";
    public static final String BASE_HOST = "management.azure.com";
    public static final String TOKEN_SCOPE = "https://management.azure.com/.default";

    // --- Paths ---
    public static final String SUBSCRIPTIONS_PATH = "/subscriptions";
    // A PostgreSQL flexible server is read at
    // /subscriptions/{id}/resourceGroups/{group}/providers/Microsoft.DBforPostgreSQL/flexibleServers/{name},
    // its backups one segment further. Each segment is encoded on its own, never concatenated.
    public static final String POSTGRES_PROVIDER = "Microsoft.DBforPostgreSQL";
    public static final String POSTGRES_FLEXIBLE_SERVERS_TYPE = "flexibleServers";
    public static final String SEGMENT_BACKUPS = "backups";
    // Resource Graph answers queries over many subscriptions at one tenant-level path.
    public static final String RESOURCE_GRAPH_PATH = "/providers/Microsoft.ResourceGraph/resources";

    // --- Query parameters ---
    public static final String PARAM_API_VERSION = "api-version";

    // --- API versions ---
    // The GA version of Subscriptions - List, the only one Microsoft documents for this operation.
    public static final String SUBSCRIPTIONS_API_VERSION = "2022-12-01";
    // The newest stable (GA) version of Azure Database for PostgreSQL flexible server, for Servers - Get
    // and Backups Automatic And On Demand - List By Server.
    public static final String POSTGRES_API_VERSION = "2026-10-01";
    // The newest stable (GA) version of Resource Graph - Resources.
    public static final String RESOURCE_GRAPH_API_VERSION = "2024-04-01";

    // --- Resource Graph ---
    // Rows per page; 1000 is the most Resource Graph returns at once.
    public static final int RESOURCE_GRAPH_PAGE_SIZE = 1000;
    // Rows as JSON objects with named columns, not as a table of positions.
    public static final String RESOURCE_GRAPH_RESULT_FORMAT = "objectArray";
    // How Resource Graph says that it cut a result.
    public static final String RESOURCE_GRAPH_TRUNCATED = "true";
    // Resources of the asked types, ordered by id so the pages of a skip token are stable; each type is
    // a lower-case literal checked against RESOURCE_GRAPH_TYPE_PATTERN, so no caller text changes the query.
    public static final String RESOURCE_GRAPH_QUERY_FORMAT = "Resources | where type in~ (%s) "
            + "| project id, name, type, location, resourceGroup, subscriptionId, tags | order by id asc";
    // Quotes each type into a string literal of the query.
    public static final String RESOURCE_GRAPH_TYPE_QUOTE = "'";
    // Separates the types in the list of the where clause.
    public static final String RESOURCE_GRAPH_TYPE_SEPARATOR = ", ";
    // A lower-case provider and type, such as microsoft.keyvault/vaults; nothing that could end a literal.
    public static final Pattern RESOURCE_GRAPH_TYPE_PATTERN = Pattern.compile("[a-z0-9.]+/[a-z0-9]+");

    // --- Values ---
    // How Azure spells a switched-on setting, such as geoRedundantBackup; matched ignoring case.
    public static final String VALUE_ENABLED = "Enabled";

    // --- Paging ---
    // Bounds the pages read for one list, so a link that keeps pointing on cannot loop forever.
    public static final int MAX_PAGES = 50;

    // --- Resource ids ---
    public static final String RESOURCE_ID_SEPARATOR = "/";
    public static final String SEGMENT_SUBSCRIPTIONS = "subscriptions";
    public static final String SEGMENT_RESOURCE_GROUPS = "resourceGroups";
    public static final String SEGMENT_PROVIDERS = "providers";
    // Segments of a top-level resource id: an empty first one, then subscriptions, the id,
    // resourceGroups, the group, providers, the namespace, the type and the name.
    public static final int TOP_LEVEL_RESOURCE_SEGMENTS = 9;
    // A child resource adds its type and name, as a backup instance inside its backup vault.
    public static final int CHILD_RESOURCE_SEGMENTS = 11;
    // Characters allowed in a free segment of a resource id: the resource group, namespace, types
    // and names. Azure allows letters, digits, . _ ( ) - in resource group names (plus Unicode
    // letters, not accepted here) and letters, digits and - in PostgreSQL flexible server names.
    public static final Pattern RESOURCE_ID_SEGMENT_PATTERN = Pattern.compile("[A-Za-z0-9._()-]+");
    // Segments refused whatever the pattern says, so a parsed id never walks up a path.
    public static final String CURRENT_PATH_SEGMENT = ".";
    public static final String PARENT_PATH_SEGMENT = "..";
    public static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    // --- Token exchange errors ---
    // Entra ID names every refusal with an AADSTS code; only the code is kept, never the message,
    // which can carry the subject and other identifiers of the organization's tenant.
    public static final Pattern AADSTS_CODE_PATTERN = Pattern.compile("AADSTS\\d+");
    // Bounds the walk through the causes of a token exchange failure.
    public static final int MAX_CAUSE_DEPTH = 10;

    // --- Error fields ---
    public static final String FIELD_AADSTS_CODE = "aadstsCode";
    public static final String FIELD_PROVIDER = "provider";
    public static final String FIELD_RESOURCE_TYPE = "resourceType";

    // --- Timeouts ---
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(30);
}
