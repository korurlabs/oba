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

    public static final String SIGN_IN = "authenticate";
    public static final String RECEIVE = "emailReceive";
    // What an open account has. A person's role lacks the right to sign in, so an account the server makes by itself
    // at a sign-in stays shut.
    public static final List<String> OPENING_PERMISSIONS = List.of(SIGN_IN, RECEIVE, "emailSend");
    // What a blocked account loses. It keeps getting mail: the server accepts mail for every account that exists, and
    // would lose what the account may not take without telling the sender.
    public static final List<String> BLOCKING_PERMISSIONS = List.of(SIGN_IN, "emailSend");

    public static final String VARIANT = "@type";
    public static final String VARIANT_USER = "User";
    public static final String VARIANT_INHERIT = "Inherit";
    public static final String VARIANT_MERGE = "Merge";
    public static final String VARIANT_DISABLED = "Disabled";
}
