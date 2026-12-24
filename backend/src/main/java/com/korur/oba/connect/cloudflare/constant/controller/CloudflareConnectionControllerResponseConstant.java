package com.korur.oba.connect.cloudflare.constant.controller;

/**
 * Response message constants for the Cloudflare connection controller.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class CloudflareConnectionControllerResponseConstant {

    private CloudflareConnectionControllerResponseConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String RESPONSE_CONNECTION_LIST_RETRIEVED = "Cloudflare connections retrieved successfully";
    public static final String RESPONSE_CONNECTION_CREATED = "Cloudflare connection created successfully";
    public static final String RESPONSE_CONNECTION_UPDATED = "Cloudflare connection updated successfully";
    public static final String RESPONSE_CONNECTION_DELETED = "Cloudflare connection deleted successfully";
}
