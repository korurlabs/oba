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
    // An Azure Backup vault is read at
    // /subscriptions/{id}/resourceGroups/{group}/providers/Microsoft.DataProtection/backupVaults/{vault},
    // its backup instances, policies and jobs one type and name further.
    public static final String DATA_PROTECTION_PROVIDER = "Microsoft.DataProtection";
    public static final String BACKUP_VAULTS_TYPE = "backupVaults";
    public static final String SEGMENT_BACKUP_INSTANCES = "backupInstances";
    public static final String SEGMENT_BACKUP_POLICIES = "backupPolicies";
    public static final String SEGMENT_BACKUP_JOBS = "backupJobs";
    // The type a parsed backup instance id carries: the vault type and the instance type below it.
    public static final String BACKUP_INSTANCES_TYPE = "backupVaults/backupInstances";
    // The type a parsed backup policy id carries.
    public static final String BACKUP_POLICIES_TYPE = "backupVaults/backupPolicies";
    // A storage account is read at .../providers/Microsoft.Storage/storageAccounts/{account}; its blob
    // service is always named default, and its containers sit below that service.
    public static final String STORAGE_PROVIDER = "Microsoft.Storage";
    public static final String STORAGE_ACCOUNTS_TYPE = "storageAccounts";
    public static final String SEGMENT_BLOB_SERVICES = "blobServices";
    public static final String BLOB_SERVICE_NAME = "default";
    public static final String SEGMENT_CONTAINERS = "containers";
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
    // The newest stable (GA) version of Data Protection, for Backup Vaults - Get, Backup Instances -
    // List and Get, Backup Policies - Get and Jobs - List.
    public static final String DATA_PROTECTION_API_VERSION = "2026-07-01";
    // The newest stable (GA) version of the Storage resource provider, for Blob Services - Get Service
    // Properties and Blob Containers - List.
    public static final String STORAGE_API_VERSION = "2026-09-01";

    // --- Azure Backup ---
    // The datasource type of a backup instance that backs up the blobs of a storage account, as
    // dataSourceInfo.datasourceType carries it (confirmed on a live answer of Backup Instances - List).
    // A vault may also hold other workloads, such as disks or PostgreSQL flexible servers; only an
    // instance of this datasource type becomes a source.
    public static final String STORAGE_BLOB_DATASOURCE_TYPE = "Microsoft.Storage/storageAccounts/blobServices";
    // protectionStatus.status of an instance whose copies to the vault run as the policy says.
    public static final String PROTECTION_CONFIGURED = "ProtectionConfigured";
    // The rule type of an auto-protection rule that leaves out the containers starting with its pattern.
    public static final String AUTO_PROTECTION_RULE_EXCLUDE = "Exclude";
    // objectType of the policy rule that says when a copy is made, and of the one that says how long it is kept.
    public static final String POLICY_RULE_BACKUP = "AzureBackupRule";
    public static final String POLICY_RULE_RETENTION = "AzureRetentionRule";
    // The data store of the copies kept in the vault, as against the operational copies in the account.
    public static final String DATA_STORE_VAULT = "VaultStore";
    // A schedule is written as R/{start with offset}/{ISO 8601 period}, such as R/2025-10-07T04:00:00+00:00/P1D.
    public static final String SCHEDULE_SEPARATOR = "/";
    public static final int SCHEDULE_PARTS = 3;
    public static final int SCHEDULE_START_INDEX = 1;
    public static final int SCHEDULE_PERIOD_INDEX = 2;
    // A schedule period is stored in a column of this length; a longer one is not a period Azure writes.
    public static final int SCHEDULE_PERIOD_MAX_LENGTH = 16;
    public static final String ISO_PERIOD_PREFIX = "P";
    // Days Kazan counts for a month and a year of retention, which Azure writes as P1M or P1Y.
    public static final int DAYS_PER_MONTH = 30;
    public static final int DAYS_PER_YEAR = 365;
    // The operationCategory of a job that copied an instance to the vault.
    public static final String JOB_CATEGORY_BACKUP = "Backup";
    // A job's duration as .NET writes a time span: [days.]hours:minutes:seconds[.fraction].
    public static final Pattern JOB_DURATION_PATTERN =
            Pattern.compile("(?:(\\d+)\\.)?(\\d{1,2}):(\\d{2}):(\\d{2})(?:\\.\\d+)?");
    public static final int SECONDS_PER_MINUTE = 60;
    public static final int SECONDS_PER_HOUR = 3600;
    public static final int SECONDS_PER_DAY = 86400;
    // Azure's error code of a failed job is stored in a column of this length.
    public static final int JOB_ERROR_CODE_MAX_LENGTH = 255;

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
