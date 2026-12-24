package com.korur.oba.connect.cloudflare.constant.controller;

/**
 * Log message constants for the Cloudflare connection controller.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class CloudflareConnectionControllerLogConstant {

    private CloudflareConnectionControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CONNECTION_LIST_REQUEST = "Received request to list Cloudflare connections";
    public static final String CONNECTION_LIST_COMPLETED = "List Cloudflare connections request completed";
    public static final String CONNECTION_CREATE_REQUEST = "Received request to create Cloudflare connection";
    public static final String CONNECTION_CREATE_COMPLETED = "Create Cloudflare connection request completed: {}";
    public static final String CONNECTION_UPDATE_REQUEST = "Received request to update Cloudflare connection {}";
    public static final String CONNECTION_UPDATE_COMPLETED = "Update Cloudflare connection {} request completed";
    public static final String CONNECTION_DELETE_REQUEST = "Received request to delete Cloudflare connection {}";
    public static final String CONNECTION_DELETE_COMPLETED = "Delete Cloudflare connection {} request completed";
}
