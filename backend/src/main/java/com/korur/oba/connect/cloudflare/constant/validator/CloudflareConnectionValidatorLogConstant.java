package com.korur.oba.connect.cloudflare.constant.validator;

/**
 * Log message constants for the refusals of the Cloudflare connection validator.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class CloudflareConnectionValidatorLogConstant {

    private CloudflareConnectionValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CONNECTION_NOT_FOUND = "Cloudflare connection not found: connectionId={}";
    public static final String CONNECTION_EXISTS =
            "Cloudflare connection not created, the organization already has one: connectionId={}";
    public static final String ACCESS_APPLICATION_TAKEN =
            "Cloudflare connection refused, its Access application belongs to connection {}";
    public static final String VERSION_OUTDATED =
            "Cloudflare connection update refused, outdated version: connectionId={}, sent={}, stored={}";
}
