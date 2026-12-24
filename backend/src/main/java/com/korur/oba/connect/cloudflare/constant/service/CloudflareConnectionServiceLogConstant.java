package com.korur.oba.connect.cloudflare.constant.service;

/**
 * Log message constants for the writes to Cloudflare connections. They name ids and versions, never the
 * team domain or the AUD tag, which identify the organization's Cloudflare account, and never the
 * organization, which every log line of a request already carries.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class CloudflareConnectionServiceLogConstant {

    private CloudflareConnectionServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CONNECTION_CREATING = "Creating Cloudflare connection";
    public static final String CONNECTION_CREATED = "Cloudflare connection created: connectionId={}";
    public static final String CONNECTION_UPDATING = "Updating Cloudflare connection: connectionId={}, version={}";
    public static final String CONNECTION_UPDATED = "Cloudflare connection updated: connectionId={}, version={}";
    public static final String CONNECTION_DELETING = "Deleting Cloudflare connection: connectionId={}";
    public static final String CONNECTION_DELETED = "Cloudflare connection deleted: connectionId={}";
    public static final String CONNECTION_SAVING = "Saving Cloudflare connection";
    public static final String CONNECTION_SAVED = "Saved Cloudflare connection: connectionId={}, version={}";
    public static final String CONNECTION_RACE_LOST =
            "Cloudflare connection not saved, a concurrent write took its unique value first: constraint={}";
}
