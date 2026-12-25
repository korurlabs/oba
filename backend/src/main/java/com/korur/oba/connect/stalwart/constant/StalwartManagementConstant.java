package com.korur.oba.connect.stalwart.constant;

// 3. Java SDK
import java.util.List;

/**
 * The names Stalwart's management API uses for accounts.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class StalwartManagementConstant {

    private StalwartManagementConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CAPABILITY_MANAGEMENT = "urn:stalwart:jmap";
    public static final List<String> USING_MANAGEMENT = List.of(StalwartConstant.CAPABILITY_CORE,
            CAPABILITY_MANAGEMENT);

    // Signing in with any program. An account nobody can sign in to is shut, whatever else it may do.
    public static final String PERMISSION_SIGN_IN = "authenticate";
    public static final String PERMISSION_RECEIVE = "emailReceive";
    public static final String PERMISSION_SEND = "emailSend";
    // What an open account has. A person's role lacks these, so an account the server makes by itself at a sign-in
    // stays shut.
    public static final List<String> OPENING_PERMISSIONS = List.of(PERMISSION_SIGN_IN, PERMISSION_RECEIVE,
            PERMISSION_SEND);
    // What a blocked account loses. It keeps getting mail: the server accepts mail for every account that exists, and
    // would lose what the account may not take without telling the sender.
    public static final List<String> BLOCKING_PERMISSIONS = List.of(PERMISSION_SIGN_IN, PERMISSION_SEND);

    public static final String METHOD_ACCOUNT_GET = "x:Account/get";
    public static final String METHOD_ACCOUNT_QUERY = "x:Account/query";
    public static final String METHOD_ACCOUNT_SET = "x:Account/set";
    public static final String METHOD_DOMAIN_GET = "x:Domain/get";
    public static final String METHOD_DOMAIN_QUERY = "x:Domain/query";

    public static final String FIELD_ALIASES = "aliases";
    public static final String FIELD_CREDENTIALS = "credentials";
    public static final String FIELD_DISABLED_PERMISSIONS = "disabledPermissions";
    public static final String FIELD_DOMAIN_ID = "domainId";
    public static final String FIELD_ENABLED_PERMISSIONS = "enabledPermissions";
    public static final String FIELD_ENCRYPTION_AT_REST = "encryptionAtRest";
    public static final String FIELD_MEMBER_GROUP_IDS = "memberGroupIds";
    public static final String FIELD_PERMISSIONS = "permissions";
    public static final String FIELD_QUOTAS = "quotas";
    public static final String FIELD_ROLES = "roles";

    // The address belongs to an account already, and that account.
    public static final String ERROR_ADDRESS_TAKEN = "primaryKeyViolation";
    public static final String FIELD_OCCUPANT = "objectId";

    // Which of several shapes an object has.
    public static final String FIELD_VARIANT = "@type";
    public static final String VARIANT_USER = "User";
    public static final String VARIANT_INHERIT = "Inherit";
    public static final String VARIANT_MERGE = "Merge";
    public static final String VARIANT_DISABLED = "Disabled";

    // The names Oba gives its own calls and the account in them.
    public static final String CALL_ANSWER = "answer";
    public static final String CALL_ACCOUNT = "account";
}
