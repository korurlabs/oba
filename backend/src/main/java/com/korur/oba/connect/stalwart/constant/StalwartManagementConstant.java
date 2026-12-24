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

    public static final String VARIANT = "@type";
    public static final String VARIANT_USER = "User";
    public static final String VARIANT_INHERIT = "Inherit";
    public static final String VARIANT_MERGE = "Merge";
    public static final String VARIANT_DISABLED = "Disabled";
}
