package com.korur.oba.connect.notification.constant.config;

/**
 * Log messages of the Microsoft Graph client configuration. They name the kind of credential
 * only, never an id, a secret or the token file path.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class MsGraphClientConfigLogConstant {

    private MsGraphClientConfigLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String USING_WORKLOAD_IDENTITY =
            "Microsoft Graph mail uses Azure workload identity (federated token file)";
    public static final String USING_CLIENT_SECRET =
            "Microsoft Graph mail uses the client secret of the app registration";
}
