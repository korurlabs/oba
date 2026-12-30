package com.korur.oba.connect.google.constant;

// 3. Java SDK
import java.util.regex.Pattern;

/**
 * Purpose:
 * The settings of the deployment's one Google connection: where they are bound, the environment variables an
 * operator sets, and the shape each value must have before it can become part of a request to Google.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
public final class GoogleConstant {

    private GoogleConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROPERTIES_PREFIX = "oba.integrations.google";
    // Stands for all settings in a log line or debug view, because each value identifies the Google project.
    public static final String PROPERTIES_HIDDEN_TEXT = "GoogleConnectionProperties[values hidden]";

    // The environment variables an operator sets, named in the log when one is missing; never their values.
    public static final String PROVIDER_AUDIENCE_KEY = "OBA_GOOGLE_PROVIDER_AUDIENCE";
    public static final String SERVICE_ACCOUNT_KEY = "OBA_GOOGLE_SERVICE_ACCOUNT";
    public static final String ISSUER_URL_KEY = "OBA_OIDC_ISSUER_URL";

    // The shape of a whole value, for Matcher.matches(): find() would accept text around a valid value.
    public static final Pattern PROVIDER_AUDIENCE_PATTERN = Pattern.compile("//iam\\.googleapis\\.com/projects/[0-9]++"
            + "/locations/global/workloadIdentityPools/[a-z0-9-]++/providers/[a-z0-9-]++");
    // A project may hold dots, but at most ten dotted parts: Java matches a repeated group recursively, so without
    // the limit a very long value would end the startup check with a StackOverflowError.
    public static final Pattern SERVICE_ACCOUNT_PATTERN = Pattern.compile(
            "[a-z0-9-]++@[a-z0-9-]++(?:\\.[a-z0-9-]++){0,9}\\.iam\\.gserviceaccount\\.com");
}
