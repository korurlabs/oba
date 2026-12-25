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

    public static final List<String> USING_MANAGEMENT = List.of(StalwartConstant.CAPABILITY_CORE,
            "urn:stalwart:jmap");

    // What opens an account: signing in with any program, getting mail and sending it. A person's role lacks these, so
    // an account the server makes by itself at a sign-in stays shut, and a blocked one loses them. Its mail stays.
    public static final List<String> OPENING_PERMISSIONS = List.of("authenticate", "emailReceive", "emailSend");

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
