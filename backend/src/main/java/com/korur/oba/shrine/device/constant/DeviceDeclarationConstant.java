package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Holds the values of Apple's declarative device management protocol that Ulak answers with.
 *
 * Bigger picture:
 * A Mac names the endpoint it asks for in its DeclarativeManagement check-in and sorts declarations into
 * lists by the class their type starts with, so these strings must match Apple's exactly.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
public final class DeviceDeclarationConstant {

    private DeviceDeclarationConstant() {
        // Private constructor to prevent instantiation
    }

    // The endpoints of a DeclarativeManagement check-in that Ulak answers.
    public static final String ENDPOINT_TOKENS = "tokens";
    public static final String ENDPOINT_DECLARATION_ITEMS = "declaration-items";
    public static final String ENDPOINT_STATUS = "status";
    // A declaration is asked for as declaration/{class}/{identifier}, such as declaration/configuration/x.
    public static final String ENDPOINT_DECLARATION_PREFIX = "declaration/";
    public static final String ENDPOINT_SEPARATOR = "/";

    // Every declaration type starts with this, followed by its class and a dot.
    public static final String TYPE_PREFIX_APPLE = "com.apple.";
    public static final String TYPE_CLASS_SEPARATOR = ".";

    // The type prefixes of the four declaration classes; the table's type check allows no other.
    public static final String TYPE_PREFIX_ACTIVATION = "com.apple.activation.";
    public static final String TYPE_PREFIX_ASSET = "com.apple.asset.";
    public static final String TYPE_PREFIX_CONFIGURATION = "com.apple.configuration.";
    public static final String TYPE_PREFIX_MANAGEMENT = "com.apple.management.";

    // The keys of a status report that lead to the declarations item and its four lists.
    public static final String STATUS_KEY_STATUS_ITEMS = "StatusItems";
    public static final String STATUS_KEY_MANAGEMENT = "management";
    public static final String STATUS_KEY_DECLARATIONS = "declarations";
    public static final String STATUS_KEY_ACTIVATIONS = "activations";
    public static final String STATUS_KEY_ASSETS = "assets";
    public static final String STATUS_KEY_CONFIGURATIONS = "configurations";

    // The keys of one declaration in a status report.
    public static final String STATUS_KEY_IDENTIFIER = "identifier";
    public static final String STATUS_KEY_SERVER_TOKEN = "server-token";
    public static final String STATUS_KEY_ACTIVE = "active";
    public static final String STATUS_KEY_VALID = "valid";
    public static final String STATUS_KEY_REASONS = "reasons";

    // The longest server token Ulak hands out, the width of its column.
    public static final int MAX_SERVER_TOKEN_LENGTH = 64;

    // The digest the declarations token is derived with.
    public static final String TOKEN_DIGEST_ALGORITHM = "SHA-256";
}
